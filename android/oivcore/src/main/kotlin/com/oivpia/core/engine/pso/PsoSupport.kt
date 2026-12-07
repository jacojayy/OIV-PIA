package com.oivpia.core.engine.pso

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Deflater
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import javax.xml.transform.TransformerFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Minimal PSO/RBF container support.
 *
 * This is deliberately NOT a full CodeWalker Meta/PsoBuilder port: it parses the
 * section container, the PMAP field table and the STRS/STRF name tables, exposes
 * an editable XML view, and writes changed scalar values back at their recorded
 * offsets. Structural edits (adding/removing fields or changing a type) need a
 * full schema rebuild and are rejected instead of corrupting the game file.
 */
object PsoSupport {
    private const val RSC7 = 0x37435352u // little-endian bytes "RSC7"

    data class Mapping(val hash: UInt, val name: String, val offset: Int, val length: Int)

    data class Section(val magic: String, val offset: Int, val length: Int)

    class PsoBinary internal constructor(
        val raw: ByteArray,
        val container: ByteArray,
        val hadResourceHeader: Boolean,
        val resourceHeader: ByteArray?,
        val sections: List<Section>,
        val data: ByteArray,
        val dataStart: Int,
        val mappings: List<Mapping>,
    )

    class UnsupportedEdit(message: String) : IllegalStateException(message)

    /** Returns null when [data] is not a PSO/RBF container (i.e. plain XML). */
    fun parse(data: ByteArray): PsoBinary? {
        var payload = data
        var header: ByteArray? = null
        if (data.size >= 16 && u32le(data, 0) == RSC7) {
            header = data.copyOfRange(0, 16)
            payload = inflateRaw(data.copyOfRange(16, data.size)) ?: return null
        }
        if (payload.size < 16) return null
        val sections = mutableListOf<Section>()
        var pos = 0
        while (pos + 8 <= payload.size) {
            val magic = String(payload, pos, 4, StandardCharsets.US_ASCII)
            if (magic.any { it !in 'A'..'Z' && it !in '0'..'9' }) break
            val length = i32be(payload, pos + 4)
            if (length < 8 || pos + length > payload.size) break
            sections.add(Section(magic, pos, length))
            pos += length
        }
        val dataSection = sections.firstOrNull { it.magic == "PSIN" } ?: return null
        val pmap = sections.firstOrNull { it.magic == "PMAP" }
        val dataStart = dataSection.offset + 8
        val body = payload.copyOfRange(dataStart, dataSection.offset + dataSection.length)

        val names = HashMap<UInt, String>()
        for (sectionName in listOf("STRS", "STRF")) {
            sections.filter { it.magic == sectionName }.forEach { s ->
                var p = s.offset + 8
                val end = s.offset + s.length
                while (p < end) {
                    val start = p
                    while (p < end && payload[p] != 0.toByte()) p++
                    if (p > start) {
                        val str = String(payload, start, p - start, StandardCharsets.UTF_8)
                        names[jenk(str.lowercase())] = str
                        p++
                    } else p++
                }
            }
        }

        val mappings = mutableListOf<Mapping>()
        if (pmap != null) {
            val base = pmap.offset
            var count = u16be(payload, base + 12).toInt()
            var entryStart = base + 16
            if (count <= 0) {
                count = u16be(payload, base + 16).toInt()
                entryStart = base + 24
            }
            for (i in 0 until count) {
                val p = entryStart + i * 16
                if (p + 16 > payload.size) break
                val hash = u32be(payload, p)
                val offset = i32be(payload, p + 4)
                val length = i32be(payload, p + 12)
                val name = names[hash] ?: "field_${hash.toString(16)}"
                mappings.add(Mapping(hash, name, offset, length))
            }
        }
        return PsoBinary(data, payload, header != null, header, sections, body, dataStart, mappings)
    }

    /** Builds the editable XML view (one element per PMAP field). */
    fun toXml(pso: PsoBinary): String {
        val doc = newDocument()
        val root = doc.createElement("pso")
        doc.appendChild(root)
        for (m in pso.mappings) {
            val e = doc.createElement("mapping")
            e.setAttribute("name", m.name)
            e.setAttribute("hash", "0x${m.hash.toString(16).padStart(8, '0')}")
            e.setAttribute("offset", m.offset.toString())
            e.setAttribute("length", m.length.toString())
            val raw = readValue(pso.data, m.offset, m.length)
            e.setAttribute("value", displayValue(raw, m.length))
            e.setAttribute("hex", raw.joinToString("") { "%02X".format(it) })
            root.appendChild(e)
        }
        return serialize(doc)
    }

    /**
     * Applies DOM edits and rebuilds the container. Only scalar, in-place value
     * changes are supported; any structural change throws [UnsupportedEdit].
     */
    fun rebuild(pso: PsoBinary, editedXml: String): ByteArray {
        val doc = parseDocument(editedXml)
        val elements = mutableListOf<Element>()
        val nodes = doc.getElementsByTagName("mapping")
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as? Element ?: continue
            elements.add(e)
        }
        if (elements.size != pso.mappings.size) {
            throw UnsupportedEdit(
                "Adding or removing fields in a binary PSO requires a full schema rebuild; " +
                    "restore the original file and use a plain .xml edit instead."
            )
        }
        val out = pso.data.copyOf()
        val expectedHex = ArrayList<String>(pso.mappings.size)
        for (i in pso.mappings.indices) {
            val m = pso.mappings[i]
            val e = elements[i]
            val hashText = e.getAttribute("hash").removePrefix("0x")
            val hashOK = hashText.equals(m.hash.toString(16), ignoreCase = true) ||
                hashText.equals(m.hash.toString(16).padStart(8, '0'), ignoreCase = true)
            val offsetOK = e.getAttribute("offset").toIntOrNull() == m.offset
            val lengthOK = e.getAttribute("length").toIntOrNull() == m.length
            if (!hashOK || !offsetOK || !lengthOK) {
                throw UnsupportedEdit("Changing a PSO field's type/position is not supported: ${m.name}")
            }
            val oldHex = readValue(pso.data, m.offset, m.length)
                .joinToString("") { "%02X".format(it) }
            val newHex = e.getAttribute("hex")
            val newValue = e.getAttribute("value")
            val bytes: ByteArray = when {
                newHex.isNotEmpty() && !newHex.equals(oldHex, ignoreCase = true) -> parseHex(newHex, m.length)
                newValue.isNotEmpty() && displayValue(oldHex.hexBytes(), m.length) != newValue ->
                    parseValue(newValue, m.length, oldHex.hexBytes())
                else -> oldHex.hexBytes()
            }
            if (m.length <= 0 || m.offset < 0 || m.offset + m.length > out.size) {
                throw UnsupportedEdit("PSO field ${m.name} has no writable in-range data")
            }
            bytes.copyInto(out, m.offset)
            expectedHex.add(bytes.joinToString("") { "%02X".format(it) })
        }

        // Recompile the outer container, keeping every section except PSIN intact.
        val outStream = ByteArrayOutputStream()
        for (s in pso.sections) {
            when (s.magic) {
                "PSIN" -> {
                    // `out` already contains the section's inner ident/length header,
                    // exactly like CodeWalker's PsoDataSection.Data.
                    outStream.write(ascii("PSIN"))
                    writeI32be(outStream, 8 + out.size)
                    outStream.write(out)
                }
                else -> {
                    // Other sections are copied verbatim from the decoded container.
                    val base = s.offset
                    if (base >= 0 && base + s.length <= pso.container.size) {
                        outStream.write(pso.container, base, s.length)
                    }
                }
            }
        }
        val container = outStream.toByteArray()
        val result = if (pso.hadResourceHeader && pso.resourceHeader != null) {
            val header = pso.resourceHeader.copyOf()
            putU32le(header, 0, RSC7)
            header + (deflateRaw(container) ?: throw UnsupportedEdit("Could not compress rebuilt PSO payload"))
        } else container

        // Verification: what we built must decompile back to the same field values.
        val check = parse(result) ?: throw UnsupportedEdit("Rebuilt PSO could not be read back")
        if (check.mappings.size != pso.mappings.size) {
            throw UnsupportedEdit("Rebuilt PSO lost fields; original left untouched")
        }
        for (i in pso.mappings.indices) {
            val expected = expectedHex[i]
            val actual = readValue(check.data, check.mappings[i].offset, check.mappings[i].length)
                .joinToString("") { "%02X".format(it) }
            if (!expected.equals(actual, ignoreCase = true)) {
                throw UnsupportedEdit("Rebuilt PSO changed field ${pso.mappings[i].name}; original left untouched")
            }
        }
        return result
    }

    private fun readValue(data: ByteArray, offset: Int, length: Int): ByteArray {
        if (offset < 0 || length <= 0 || offset >= data.size) return ByteArray(0)
        val n = minOf(length, data.size - offset)
        return data.copyOfRange(offset, offset + n)
    }

    private fun displayValue(raw: ByteArray, length: Int): String = when (length) {
        1 -> (raw.getOrNull(0)?.toInt()?.and(0xFF) ?: 0).toString()
        2 -> u16be(raw, 0).toString()
        4 -> {
            val bits = u32be(raw, 0).toLong()
            val f = java.lang.Float.intBitsToFloat(bits.toInt())
            if (f.isFinite() && kotlin.math.abs(f) > 1e-30f && kotlin.math.abs(f) < 1e30f &&
                f != 0.0f && bits != 0L
            ) f.toString() else bits.toString()
        }
        8 -> {
            val bits = (u32be(raw, 0).toLong() shl 32) or u32be(raw, 4).toLong()
            java.lang.Double.longBitsToDouble(bits).toString()
        }
        else -> raw.joinToString("") { "%02X".format(it) }
    }

    private fun parseValue(text: String, length: Int, original: ByteArray): ByteArray {
        if (length <= 0) return ByteArray(0)
        return when (length) {
            1 -> byteArrayOf(text.toIntOrNull()?.toByte() ?: throw UnsupportedEdit("Bad byte value: $text"))
            2 -> {
                val out = ByteArray(2)
                putU16be(out, 0, text.toIntOrNull()?.toUInt() ?: throw UnsupportedEdit("Bad short value: $text"))
                out
            }
            4 -> {
                val out = ByteArray(4)
                val floatValue = text.toFloatOrNull()
                if (text.contains('.') && floatValue != null) {
                    putU32be(out, 0, java.lang.Float.floatToRawIntBits(floatValue).toUInt())
                } else {
                    putU32be(out, 0, text.toULongOrNull()?.toUInt() ?: throw UnsupportedEdit("Bad int value: $text"))
                }
                out
            }
            8 -> {
                val out = ByteArray(8)
                val doubleValue = text.toDoubleOrNull()
                if (text.contains('.') && doubleValue != null) {
                    val bits = java.lang.Double.doubleToRawLongBits(doubleValue)
                    putU32be(out, 0, (bits ushr 32).toUInt())
                    putU32be(out, 4, bits.toUInt())
                } else {
                    val bits = text.toULongOrNull() ?: throw UnsupportedEdit("Bad long value: $text")
                    putU32be(out, 0, (bits shr 32).toUInt())
                    putU32be(out, 4, bits.toUInt())
                }
                out
            }
            else -> original
        }
    }

    private fun parseHex(text: String, length: Int): ByteArray {
        val clean = text.removePrefix("0x")
        if (clean.length % 2 != 0 || clean.length / 2 != length) {
            throw UnsupportedEdit("Hex value must be exactly $length bytes: $text")
        }
        return ByteArray(length) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun String.hexBytes(): ByteArray {
        val clean = removePrefix("0x")
        if (clean.length % 2 != 0) return ByteArray(0)
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun newDocument(): Document {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().newDocument()
    }

    private fun parseDocument(xml: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(
            org.xml.sax.InputSource(java.io.StringReader(xml.removePrefix("\uFEFF")))
        )
    }

    private fun serialize(doc: Document): String {
        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes")
        }
        val writer = java.io.StringWriter()
        transformer.transform(DOMSource(doc), StreamResult(writer))
        return writer.toString()
    }

    private fun inflateRaw(data: ByteArray): ByteArray? = runCatching {
        InflaterInputStream(ByteArrayInputStream(data), Inflater(true)).use { it.readBytes() }
    }.getOrNull()

    private fun deflateRaw(data: ByteArray): ByteArray? = runCatching {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        deflater.end()
        out.toByteArray()
    }.getOrNull()

    private fun ascii(s: String) = s.toByteArray(StandardCharsets.US_ASCII)

    private fun u32le(b: ByteArray, o: Int): UInt =
        ((b[o].toUInt() and 0xFFu)) or
            ((b[o + 1].toUInt() and 0xFFu) shl 8) or
            ((b[o + 2].toUInt() and 0xFFu) shl 16) or
            ((b[o + 3].toUInt() and 0xFFu) shl 24)

    private fun u32be(b: ByteArray, o: Int): UInt =
        ((b[o].toUInt() and 0xFFu) shl 24) or
            ((b[o + 1].toUInt() and 0xFFu) shl 16) or
            ((b[o + 2].toUInt() and 0xFFu) shl 8) or
            (b[o + 3].toUInt() and 0xFFu)

    private fun i32be(b: ByteArray, o: Int): Int = u32be(b, o).toInt()

    private fun u16be(b: ByteArray, o: Int): UShort =
        (((b[o].toUInt() and 0xFFu) shl 8) or (b[o + 1].toUInt() and 0xFFu)).toUShort()

    private fun putU32le(b: ByteArray, o: Int, v: UInt) {
        b[o] = v.toByte()
        b[o + 1] = (v shr 8).toByte()
        b[o + 2] = (v shr 16).toByte()
        b[o + 3] = (v shr 24).toByte()
    }

    private fun putU32be(b: ByteArray, o: Int, v: UInt) {
        b[o] = (v shr 24).toByte()
        b[o + 1] = (v shr 16).toByte()
        b[o + 2] = (v shr 8).toByte()
        b[o + 3] = v.toByte()
    }

    private fun putU16be(b: ByteArray, o: Int, v: UInt) {
        b[o] = (v shr 8).toByte()
        b[o + 1] = v.toByte()
    }

    private fun jenk(text: String): UInt {
        var h = 0u
        for (c in text) {
            h += c.code.toUInt()
            h += h shl 10
            h = h xor (h shr 6)
        }
        h += h shl 3
        h = h xor (h shr 11)
        h += h shl 15
        return h
    }

    private fun writeI32be(out: ByteArrayOutputStream, value: Int) {
        out.write(value ushr 24)
        out.write(value ushr 16)
        out.write(value ushr 8)
        out.write(value)
    }
}

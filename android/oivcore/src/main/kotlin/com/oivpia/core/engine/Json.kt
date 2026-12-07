package com.oivpia.core.engine

/**
 * Tiny dependency-free JSON reader/writer. Only the shapes used by install.log
 * are supported: objects, arrays, strings, numbers, booleans and null.
 */
internal object Json {
    fun escape(value: String): String {
        val sb = StringBuilder(value.length + 8)
        sb.append('"')
        for (c in value) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c.code < 0x20) sb.append(String.format("%04x", c.code).let { "\\u$it" }) else sb.append(c)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun parse(input: String): Any? {
        val p = Parser(input)
        val result = p.value()
        p.skipWhitespace()
        if (!p.eof()) throw IllegalArgumentException("Trailing data in JSON at ${p.pos()}")
        return result
    }

    @Suppress("UNCHECKED_CAST")
    fun asObject(value: Any?): Map<String, Any?> =
        value as? Map<String, Any?> ?: throw IllegalArgumentException("Expected a JSON object")

    @Suppress("UNCHECKED_CAST")
    fun asArray(value: Any?): List<Any?> =
        value as? List<Any?> ?: emptyList()

    fun asString(value: Any?): String = when (value) {
        is String -> value
        is Number -> value.toString()
        else -> ""
    }

    fun asLong(value: Any?): Long = when (value) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull() ?: 0L
        else -> 0L
    }

    fun asBoolean(value: Any?): Boolean = value as? Boolean ?: false

    private class Parser(private val s: String) {
        private var i = 0

        fun pos() = i
        fun eof() = i >= s.length

        fun skipWhitespace() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun value(): Any? {
            skipWhitespace()
            if (eof()) throw IllegalArgumentException("Unexpected end of JSON")
            return when (s[i]) {
                '{' -> obj()
                '[' -> array()
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> number()
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            if (!s.startsWith(word, i)) throw IllegalArgumentException("Invalid JSON literal at $i")
            i += word.length
            return result
        }

        private fun obj(): Map<String, Any?> {
            i++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (!eof() && s[i] == '}') { i++; return map }
            while (true) {
                skipWhitespace()
                if (eof() || s[i] != '"') throw IllegalArgumentException("Expected JSON key at $i")
                val key = string()
                skipWhitespace()
                if (eof() || s[i] != ':') throw IllegalArgumentException("Expected ':' at $i")
                i++
                map[key] = value()
                skipWhitespace()
                if (eof()) throw IllegalArgumentException("Unterminated JSON object")
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return map }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $i")
                }
            }
        }

        private fun array(): List<Any?> {
            i++ // [
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (!eof() && s[i] == ']') { i++; return list }
            while (true) {
                list.add(value())
                skipWhitespace()
                if (eof()) throw IllegalArgumentException("Unterminated JSON array")
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return list }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $i")
                }
            }
        }

        private fun string(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) throw IllegalArgumentException("Unterminated escape")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) throw IllegalArgumentException("Bad unicode escape")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw IllegalArgumentException("Bad JSON escape: $e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun number(): Any? {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '-' || s[i] == '+' || s[i] == '.' || s[i] == 'e' || s[i] == 'E')) i++
            if (start == i) throw IllegalArgumentException("Invalid JSON value at $i")
            val text = s.substring(start, i)
            return text.toLongOrNull() ?: text.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid JSON number: $text")
        }
    }
}

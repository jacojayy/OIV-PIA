package com.oivpia.app.fs

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.oivpia.core.fs.GameFs
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * [GameFs] backed by an SAF tree URI.
 *
 * SAF has no random in-place file writes, so all structural edits go through
 * the [copyToCache] / [writeFromCache] pair: the engine works on a local copy
 * and streams the finished bytes back through an [OutputStream].
 */
class SafGameFs(private val context: Context, treeUri: Uri) : GameFs {

    private val root: DocumentFile = DocumentFile.fromTreeUri(context, treeUri)
        ?: throw IOException("The selected game folder is no longer available")

    private val cache = HashMap<String, DocumentFile?>()

    override val rootLabel: String get() = root.name ?: "Game folder"

    private fun normalize(relative: String): String =
        relative.replace('\\', '/')
            .split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/")

    private fun resolve(relative: String): DocumentFile? = synchronized(cache) {
        val key = normalize(relative)
        if (key.isEmpty()) return@synchronized root
        if (cache.containsKey(key)) return@synchronized cache[key]
        var current: DocumentFile? = root
        for (part in key.split('/')) {
            current = current?.findFile(part)
            if (current == null) break
        }
        cache[key] = current
        current
    }

    private fun invalidate(relative: String) {
        val key = normalize(relative)
        synchronized(cache) {
            cache.entries.removeAll { it.key == key || it.key.startsWith("$key/") }
            if (key.isEmpty()) cache.clear()
        }
    }

    private fun requireFile(relative: String): DocumentFile =
        resolve(relative) ?: throw IOException("File not found: $relative")

    override fun exists(relative: String): Boolean = resolve(relative) != null

    override fun isDirectory(relative: String): Boolean {
        if (normalize(relative).isEmpty()) return true
        return resolve(relative)?.isDirectory == true
    }

    override fun list(relative: String): List<String> =
        resolve(relative)?.listFiles()?.mapNotNull { it.name } ?: emptyList()

    override fun mkdirs(relative: String) {
        val parts = normalize(relative).split('/').filter { it.isNotBlank() }
        if (parts.isEmpty()) return
        var current = root
        var built = ""
        for (part in parts) {
            built = if (built.isEmpty()) part else "$built/$part"
            current = current.findFile(part) ?: current.createDirectory(part)
                ?: throw IOException("Cannot create folder: $built")
            synchronized(cache) { cache[built] = current }
        }
    }

    override fun openInput(relative: String): InputStream =
        context.contentResolver.openInputStream(requireFile(relative).uri)
            ?: throw IOException("Cannot read: $relative")

    override fun openOutput(relative: String, append: Boolean): OutputStream {
        val key = normalize(relative)
        val parts = key.split('/').filter { it.isNotBlank() }
        require(parts.isNotEmpty()) { "Refusing to write to the tree root" }
        val name = parts.last()
        val parentPath = parts.dropLast(1).joinToString("/")
        mkdirs(parentPath)
        var doc = resolve(key)
        if (doc == null) {
            val parent = resolve(parentPath) ?: throw IOException("Cannot create: $relative")
            doc = parent.createFile("application/octet-stream", name)
                ?: throw IOException("Cannot create: $relative")
            synchronized(cache) { cache[key] = doc }
        } else if (doc.isDirectory) {
            throw IOException("$relative is a directory")
        }
        val mode = if (append) "wa" else "wt"
        return context.contentResolver.openOutputStream(doc.uri, mode)
            ?: throw IOException("Cannot write: $relative")
    }

    override fun delete(relative: String) {
        val doc = resolve(relative) ?: return
        if (doc.delete()) invalidate(relative) else throw IOException("Cannot delete: $relative")
    }

    override fun copyToCache(relative: String, target: File) {
        target.parentFile?.mkdirs()
        openInput(relative).use { input ->
            target.outputStream().use { output -> input.copyTo(output, 256 * 1024) }
        }
    }

    override fun writeFromCache(relative: String, source: File) {
        mkdirs(normalize(relative).substringBeforeLast('/', ""))
        if (exists(relative)) delete(relative)
        openOutput(relative).use { output ->
            source.inputStream().use { input -> input.copyTo(output, 256 * 1024) }
        }
    }

    override fun size(relative: String): Long = resolve(relative)?.length() ?: 0L
}

package me.kumaravel.cloudvideoplayer.util

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Pure URL and validation helpers for app-managed `.m3u` playlist files
 * belonging exclusively to Data Source 2 (Local Library).
 *
 * Format: `local-m3u://playlist/<id>.m3u`
 * Using a `.m3u` path suffix lets [StreamMimeType.isM3uPlaylistUrl] classify
 * local files identically to remote `.m3u` links without widening [UrlValidator.isValidHttpUrl].
 */
object LocalM3uUrl {
    const val SCHEME = "local-m3u"
    const val HOST = "playlist"
    const val PREFIX = "$SCHEME://$HOST/"
    const val MAX_PLAYLIST_BYTES = 5 * 1024 * 1024

    private val ID_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")

    fun isValidId(id: String): Boolean = ID_REGEX.matches(id)

    fun buildUrl(id: String): String {
        require(isValidId(id)) { "Invalid local M3U playlist id." }
        return "$PREFIX$id.m3u"
    }

    fun extractId(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith(PREFIX, ignoreCase = true)) return null
        val rest = trimmed.substring(PREFIX.length)
        if (!rest.endsWith(".m3u", ignoreCase = true)) return null
        val id = rest.substring(0, rest.length - 4)
        return id.takeIf { isValidId(it) }
    }

    fun isLocalM3uUrl(rawUrl: String): Boolean = extractId(rawUrl) != null

    fun titleFromFileName(fileName: String?): String {
        if (fileName.isNullOrBlank()) return "Local Playlist"
        val base = fileName.substringAfterLast('/').substringAfterLast('\\').trim()
        val withoutExt = when {
            base.endsWith(".m3u8", ignoreCase = true) -> base.dropLast(5)
            base.endsWith(".m3u", ignoreCase = true) -> base.dropLast(4)
            else -> base
        }.trim()
        return withoutExt.ifBlank { "Local Playlist" }
    }

    fun readBoundedBytes(input: InputStream, maxBytes: Int = MAX_PLAYLIST_BYTES): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IOException("Playlist file is too large (over ${maxBytes / (1024 * 1024)} MB).")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}

interface LocalM3uStore {
    fun exists(id: String): Boolean
    fun readBytes(id: String): ByteArray?
    fun readContent(id: String): String?
    fun saveBytes(id: String, bytes: ByteArray)
    fun saveContent(id: String, content: String)
    fun delete(id: String): Boolean
}

class FileLocalM3uStore(
    private val directory: File
) : LocalM3uStore {

    private fun fileFor(id: String): File {
        require(LocalM3uUrl.isValidId(id)) { "Invalid local M3U playlist id." }
        return File(directory, "$id.m3u")
    }

    override fun exists(id: String): Boolean {
        if (!LocalM3uUrl.isValidId(id)) return false
        return fileFor(id).let { it.exists() && it.isFile }
    }

    override fun readBytes(id: String): ByteArray? {
        if (!LocalM3uUrl.isValidId(id)) return null
        val file = fileFor(id)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            file.inputStream().use { LocalM3uUrl.readBoundedBytes(it) }
        }.getOrNull()
    }

    override fun readContent(id: String): String? {
        return readBytes(id)?.toString(Charsets.UTF_8)
    }

    override fun saveBytes(id: String, bytes: ByteArray) {
        require(bytes.size <= LocalM3uUrl.MAX_PLAYLIST_BYTES) {
            "Playlist file is too large (over ${LocalM3uUrl.MAX_PLAYLIST_BYTES / (1024 * 1024)} MB)."
        }
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val target = fileFor(id)
        val tmp = File(directory, "$id.m3u.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    override fun saveContent(id: String, content: String) {
        saveBytes(id, content.toByteArray(Charsets.UTF_8))
    }

    override fun delete(id: String): Boolean {
        if (!LocalM3uUrl.isValidId(id)) return false
        val file = fileFor(id)
        return file.exists() && file.delete()
    }
}

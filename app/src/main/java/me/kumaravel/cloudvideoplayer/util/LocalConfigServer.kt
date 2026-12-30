package me.kumaravel.cloudvideoplayer.util

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight embedded HTTP server used only while SettingsScreen is open so users
 * can scan a QR code on their phone to:
 *  - Send a Cloud JSON URL (Data Source 1)
 *  - Add a movie directly to Local Library (Data Source 2)
 *  - View this device's Sync Key for LAN pairing
 */
class LocalConfigServer(
    private val initialUrl: String,
    private val syncKey: String = "",
    private val onUrlReceived: (String) -> Unit,
    private val onLocalMovieReceived: ((title: String, url: String, poster: String?, description: String?, playlist: String?) -> Unit)? = null,
    private val onLocalM3uReceived: ((title: String, playlist: String?, fileName: String?, contentBytes: ByteArray) -> Result<Int>)? = null
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var serverThread: Thread? = null

    val token: String = generateToken()
    var port: Int = -1
        private set
    var setupUrl: String? = null
        private set

    fun start(): String? {
        if (running.get()) return setupUrl
        val host = findLocalIpv4Address() ?: return null

        return try {
            val socket = ServerSocket(0).apply { reuseAddress = true }
            serverSocket = socket
            port = socket.localPort
            setupUrl = "http://$host:$port/?t=$token"
            running.set(true)

            serverThread = Thread({
                while (running.get()) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    try {
                        handleClient(client)
                    } catch (_: Exception) {
                        // Ignore malformed or dropped client requests
                    } finally {
                        runCatching { client.close() }
                    }
                }
            }, "LocalConfigServer").apply {
                isDaemon = true
                start()
            }
            setupUrl
        } catch (_: Exception) {
            stop()
            null
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverThread = null
    }

    private fun handleClient(client: Socket) {
        client.soTimeout = SOCKET_TIMEOUT_MS
        val input = BufferedInputStream(client.getInputStream())
        val output = client.getOutputStream()

        val requestLine = readLineBounded(input, MAX_LINE_BYTES) ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) {
            writeResponse(output, 400, "Bad Request", renderMessagePage("Bad request", isError = true))
            return
        }
        val method = parts[0].uppercase()
        val rawTarget = parts[1]
        val path = rawTarget.substringBefore('?')
        val query = rawTarget.substringAfter('?', missingDelimiterValue = "")

        val headers = mutableMapOf<String, String>()
        var headerCount = 0
        while (headerCount < MAX_HEADERS) {
            val line = readLineBounded(input, MAX_LINE_BYTES) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] =
                    line.substring(colon + 1).trim()
            }
            headerCount++
        }

        if (path == "/favicon.ico") {
            writeEmptyResponse(output, 204, "No Content")
            return
        }

        when {
            method == "GET" && path == "/" -> {
                val queryParams = LocalConfigHttp.parseFormUrlEncoded(query)
                if (!LocalConfigHttp.tokensMatch(token, queryParams["t"])) {
                    writeResponse(
                        output,
                        403,
                        "Forbidden",
                        renderMessagePage("Invalid or expired setup link. Please re-scan the QR code on your TV.", isError = true)
                    )
                    return
                }
                writeResponse(output, 200, "OK", renderFormPage(token, initialUrl, error = null))
            }

            method == "POST" && path == "/save" -> {
                val form = readFormBody(input, headers)
                if (!LocalConfigHttp.tokensMatch(token, form["t"])) {
                    writeResponse(
                        output,
                        403,
                        "Forbidden",
                        renderMessagePage("Invalid session token. Please re-scan the QR code on your TV.", isError = true)
                    )
                    return
                }
                val submittedUrl = form["url"].orEmpty().trim()
                if (!UrlValidator.isValidHttpUrl(submittedUrl)) {
                    writeResponse(
                        output,
                        400,
                        "Bad Request",
                        renderFormPage(token, submittedUrl, error = "Please enter a valid http:// or https:// URL.")
                    )
                    return
                }
                onUrlReceived(submittedUrl)
                writeResponse(
                    output,
                    200,
                    "OK",
                    renderMessagePage("Cloud JSON URL sent to Cloud Video Player! You can close this page.", isError = false)
                )
            }

            method == "POST" && path == "/add-movie" -> {
                val form = readFormBody(input, headers)
                if (!LocalConfigHttp.tokensMatch(token, form["t"])) {
                    writeResponse(
                        output,
                        403,
                        "Forbidden",
                        renderMessagePage("Invalid session token. Please re-scan the QR code on your TV.", isError = true)
                    )
                    return
                }
                val title = form["title"].orEmpty().trim()
                val movieUrl = form["url"].orEmpty().trim()
                val poster = form["poster"]?.trim()?.takeIf { it.isNotBlank() }
                val description = form["description"]?.trim()?.takeIf { it.isNotBlank() }
                val playlist = form["playlist"]?.trim()?.takeIf { it.isNotBlank() }

                if (title.isEmpty() || !UrlValidator.isValidHttpUrl(movieUrl)) {
                    writeResponse(
                        output,
                        400,
                        "Bad Request",
                        renderFormPage(token, initialUrl, error = "Movie title and a valid http:// or https:// video URL are required.")
                    )
                    return
                }
                if (poster != null && !UrlValidator.isValidHttpUrl(poster)) {
                    writeResponse(
                        output,
                        400,
                        "Bad Request",
                        renderFormPage(token, initialUrl, error = "Poster URL must be a valid http:// or https:// URL.")
                    )
                    return
                }
                onLocalMovieReceived?.invoke(title, movieUrl, poster, description, playlist)
                writeResponse(
                    output,
                    200,
                    "OK",
                    renderMessagePage("Added \"$title\" to Local Library! You can go back to add another movie.", isError = false)
                )
            }

            method == "POST" && path == "/upload-m3u" -> {
                val queryParams = LocalConfigHttp.parseFormUrlEncoded(query)
                if (!LocalConfigHttp.tokensMatch(token, queryParams["t"])) {
                    writeJsonResponse(
                        output,
                        403,
                        "Forbidden",
                        LocalConfigHttp.jsonStatus(false, "Invalid session token. Please re-scan the QR code on your TV.")
                    )
                    return
                }
                val handler = onLocalM3uReceived
                if (handler == null) {
                    writeJsonResponse(
                        output,
                        403,
                        "Forbidden",
                        LocalConfigHttp.jsonStatus(false, "Local .m3u upload is only available in Local Library mode.")
                    )
                    return
                }
                val contentLength = headers["content-length"]?.toIntOrNull() ?: -1
                if (contentLength <= 0) {
                    writeJsonResponse(
                        output,
                        400,
                        "Bad Request",
                        LocalConfigHttp.jsonStatus(false, "Please select a non-empty .m3u file.")
                    )
                    return
                }
                if (contentLength > LocalM3uUrl.MAX_PLAYLIST_BYTES) {
                    writeJsonResponse(
                        output,
                        413,
                        "Payload Too Large",
                        LocalConfigHttp.jsonStatus(false, "Playlist file is too large (over 5 MB).")
                    )
                    return
                }
                val bodyBytes = readExactBytes(input, contentLength)
                val fileName = queryParams["filename"]?.trim()?.takeIf { it.isNotBlank() }
                val rawTitle = queryParams["title"]?.trim()?.takeIf { it.isNotBlank() }
                    ?: LocalM3uUrl.titleFromFileName(fileName)
                val playlist = queryParams["playlist"]?.trim()?.takeIf { it.isNotBlank() }

                val result = handler(rawTitle, playlist, fileName, bodyBytes)
                result.fold(
                    onSuccess = { count ->
                        writeJsonResponse(
                            output,
                            200,
                            "OK",
                            LocalConfigHttp.jsonStatus(
                                true,
                                "Loaded \"$rawTitle\" ($count channel${if (count == 1) "" else "s"}) into Local Library!"
                            )
                        )
                    },
                    onFailure = { err ->
                        writeJsonResponse(
                            output,
                            400,
                            "Bad Request",
                            LocalConfigHttp.jsonStatus(false, err.message ?: "Could not load .m3u file.")
                        )
                    }
                )
            }

            method != "GET" && method != "POST" -> {
                writeResponse(output, 405, "Method Not Allowed", renderMessagePage("Method not allowed.", isError = true))
            }

            else -> {
                writeResponse(output, 404, "Not Found", renderMessagePage("Page not found.", isError = true))
            }
        }
    }

    private fun readFormBody(input: BufferedInputStream, headers: Map<String, String>): Map<String, String> {
        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
        val bodyBytes = readExactBytes(input, contentLength)
        val body = String(bodyBytes, Charsets.UTF_8)
        return LocalConfigHttp.parseFormUrlEncoded(body)
    }

    private fun readExactBytes(input: BufferedInputStream, contentLength: Int): ByteArray {
        val bodyBytes = ByteArray(contentLength)
        var read = 0
        while (read < contentLength) {
            val count = input.read(bodyBytes, read, contentLength - read)
            if (count <= 0) break
            read += count
        }
        return if (read == contentLength) bodyBytes else bodyBytes.copyOf(read)
    }

    private fun readLineBounded(input: BufferedInputStream, maxBytes: Int): String? {
        val out = ByteArrayOutputStream()
        var b = input.read()
        if (b == -1) return null
        while (b != -1 && b != '\n'.code) {
            if (b != '\r'.code && out.size() < maxBytes) {
                out.write(b)
            }
            b = input.read()
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun writeResponse(output: OutputStream, statusCode: Int, statusText: String, html: String) {
        writeRawResponse(output, statusCode, statusText, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
    }

    private fun writeJsonResponse(output: OutputStream, statusCode: Int, statusText: String, json: String) {
        writeRawResponse(output, statusCode, statusText, "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
    }

    private fun writeRawResponse(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        bytes: ByteArray
    ) {
        val headers = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-store\r\n")
            append("\r\n")
        }.toByteArray(Charsets.UTF_8)
        output.write(headers)
        output.write(bytes)
        output.flush()
    }

    private fun writeEmptyResponse(output: OutputStream, statusCode: Int, statusText: String) {
        val headers = "HTTP/1.1 $statusCode $statusText\r\nConnection: close\r\n\r\n"
            .toByteArray(Charsets.UTF_8)
        output.write(headers)
        output.flush()
    }

    private fun generateToken(): String {
        val bytes = ByteArray(12)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun findLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            val candidates = mutableListOf<String>()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (addr.isSiteLocalAddress) {
                            candidates.add(0, host)
                        } else {
                            candidates.add(host)
                        }
                    }
                }
            }
            candidates.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private fun renderFormPage(token: String, currentUrl: String, error: String?): String {
        val escapedUrl = LocalConfigHttp.escapeHtml(currentUrl)
        val escapedToken = LocalConfigHttp.escapeHtml(token)
        val escapedKey = LocalConfigHttp.escapeHtml(syncKey)
        val errorHtml = error?.let {
            """<p class="error">${LocalConfigHttp.escapeHtml(it)}</p>"""
        }.orEmpty()
        val syncKeyBlock = if (syncKey.isNotBlank()) {
            """
            <div class="card">
              <h2>LAN Sync Key</h2>
              <p>Enter this same key inside <strong>Settings → Local Library</strong> on your phone to auto-sync both ways:</p>
              <div class="key">$escapedKey</div>
            </div>
            """.trimIndent()
        } else {
            ""
        }
        val addMovieBlock = if (onLocalMovieReceived != null) {
            """
            <div class="card">
              <h2>2. Add Movie to Local Library</h2>
              <p>Adds directly to this device's in-app Local Library (and syncs to paired devices on Wi-Fi).</p>
              <form method="post" action="/add-movie">
                <input type="hidden" name="t" value="$escapedToken" />
                <label for="mtitle">Title (required)</label>
                <input id="mtitle" name="title" type="text" required placeholder="Movie title" />
                <label for="murl">Video URL (required)</label>
                <input id="murl" name="url" type="url" required placeholder="https://example.com/video.mp4" />
                <label for="mplaylist">Playlist / Folder (optional, e.g. Live TV / News)</label>
                <input id="mplaylist" name="playlist" type="text" placeholder="Live TV / News" />
                <label for="mposter">Poster URL (optional)</label>
                <input id="mposter" name="poster" type="url" placeholder="https://example.com/poster.jpg" />
                <label for="mdesc">Description (optional)</label>
                <input id="mdesc" name="description" type="text" placeholder="Short description" />
                <button type="submit">Add Movie to TV</button>
              </form>
            </div>
            """.trimIndent()
        } else {
            ""
        }
        val uploadM3uBlock = if (onLocalM3uReceived != null) {
            """
            <div class="card">
              <h2>Upload .m3u File to Local Library</h2>
              <p>Select a local .m3u playlist file (up to 5 MB) to load it directly into your TV's Local Library.</p>
              <form id="m3uForm">
                <label for="m3ufile">.m3u File (required)</label>
                <input id="m3ufile" type="file" accept=".m3u,.m3u8,audio/x-mpegurl,audio/mpegurl,text/plain" required />
                <label for="m3utitle">Playlist Name (optional, defaults to filename)</label>
                <input id="m3utitle" type="text" placeholder="My IPTV Channels" />
                <label for="m3uplaylist">Folder (optional, e.g. Live TV)</label>
                <input id="m3uplaylist" type="text" placeholder="Live TV" />
                <button type="submit" id="m3uBtn">Upload .m3u to TV</button>
                <p id="m3uStatus" style="margin-top:10px;"></p>
              </form>
              <script>
                document.getElementById('m3uForm').addEventListener('submit', async function(e) {
                  e.preventDefault();
                  var fileInput = document.getElementById('m3ufile');
                  var statusEl = document.getElementById('m3uStatus');
                  var btn = document.getElementById('m3uBtn');
                  var file = fileInput.files && fileInput.files[0];
                  if (!file) {
                    statusEl.style.color = '#ff6b7a';
                    statusEl.textContent = 'Please select a .m3u file first.';
                    return;
                  }
                  if (file.size > ${LocalM3uUrl.MAX_PLAYLIST_BYTES}) {
                    statusEl.style.color = '#ff6b7a';
                    statusEl.textContent = 'File is too large (max 5 MB).';
                    return;
                  }
                  btn.disabled = true;
                  statusEl.style.color = '#cfcfcf';
                  statusEl.textContent = 'Uploading…';
                  try {
                    var params = new URLSearchParams();
                    params.set('t', '$escapedToken');
                    params.set('filename', file.name || 'playlist.m3u');
                    var titleVal = document.getElementById('m3utitle').value.trim();
                    var plVal = document.getElementById('m3uplaylist').value.trim();
                    if (titleVal) params.set('title', titleVal);
                    if (plVal) params.set('playlist', plVal);
                    var resp = await fetch('/upload-m3u?' + params.toString(), {
                      method: 'POST',
                      headers: { 'Content-Type': 'application/octet-stream' },
                      body: file
                    });
                    var data = await resp.json();
                    statusEl.style.color = data.ok ? '#6ee7b7' : '#ff6b7a';
                    statusEl.textContent = data.message || (data.ok ? 'Uploaded!' : 'Upload failed.');
                    if (data.ok) {
                      fileInput.value = '';
                      document.getElementById('m3utitle').value = '';
                    }
                  } catch (err) {
                    statusEl.style.color = '#ff6b7a';
                    statusEl.textContent = 'Upload failed: ' + err.message;
                  } finally {
                    btn.disabled = false;
                  }
                });
              </script>
            </div>
            """.trimIndent()
        } else {
            ""
        }
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>Cloud Video Player Setup</title>
              <style>
                body { font-family: system-ui, sans-serif; background: #121212; color: #fff; margin: 0; padding: 20px; display: flex; flex-direction: column; align-items: center; gap: 16px; }
                .card { width: 100%; max-width: 480px; background: #1e1e1e; border-radius: 12px; padding: 20px; box-sizing: border-box; }
                h1 { margin: 0 0 4px; font-size: 22px; text-align: center; }
                h2 { margin: 0 0 6px; font-size: 18px; }
                p { color: #cfcfcf; font-size: 14px; line-height: 1.4; margin: 6px 0; }
                label { display: block; margin-top: 12px; font-size: 13px; color: #ddd; }
                input[type="url"], input[type="text"], input[type="file"] { width: 100%; margin-top: 6px; padding: 11px; border-radius: 8px; border: 1px solid #444; background: #121212; color: #fff; font-size: 15px; box-sizing: border-box; }
                input:focus { outline: none; border-color: #e50914; }
                button { width: 100%; margin-top: 16px; padding: 12px; border: none; border-radius: 8px; background: #e50914; color: #fff; font-size: 15px; font-weight: 600; cursor: pointer; }
                button:disabled { opacity: 0.6; cursor: default; }
                .key { margin-top: 10px; font-family: ui-monospace, monospace; font-size: 24px; letter-spacing: 4px; font-weight: 700; text-align: center; background: #121212; padding: 12px; border-radius: 8px; border: 1px solid #444; }
                .error { color: #ff6b7a; margin-top: 8px; }
              </style>
            </head>
            <body>
              <h1>Cloud Video Player</h1>
              $errorHtml
              $syncKeyBlock
              $uploadM3uBlock
              <div class="card">
                <h2>1. Cloud JSON Feed URL</h2>
                <p>Paste your hosted movies JSON URL below to send it to your TV.</p>
                <form method="post" action="/save">
                  <input type="hidden" name="t" value="$escapedToken" />
                  <label for="url">JSON Feed URL</label>
                  <input id="url" name="url" type="url" required placeholder="https://example.com/movies.json" value="$escapedUrl" />
                  <button type="submit">Send to TV</button>
                </form>
              </div>
              $addMovieBlock
            </body>
            </html>
        """.trimIndent()
    }

    private fun renderMessagePage(message: String, isError: Boolean): String {
        val color = if (isError) "#ff6b7a" else "#6ee7b7"
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>Cloud Video Player Setup</title>
              <style>
                body { font-family: system-ui, sans-serif; background: #121212; color: #fff; margin: 0; padding: 24px; display: flex; justify-content: center; }
                .card { width: 100%; max-width: 480px; background: #1e1e1e; border-radius: 12px; padding: 24px; box-sizing: border-box; text-align: center; }
                h1 { margin: 0 0 12px; font-size: 22px; }
                p { color: $color; font-size: 16px; line-height: 1.5; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Cloud Video Player</h1>
                <p>${LocalConfigHttp.escapeHtml(message)}</p>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    companion object {
        private const val SOCKET_TIMEOUT_MS = 5000
        private const val MAX_LINE_BYTES = 4096
        private const val MAX_HEADERS = 64
        private const val MAX_BODY_BYTES = 16384
    }
}

object LocalConfigHttp {
    fun parseFormUrlEncoded(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        for (pair in raw.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            val value = if (eq >= 0) pair.substring(eq + 1) else ""
            val decodedKey = runCatching { URLDecoder.decode(key, "UTF-8") }.getOrDefault(key)
            val decodedValue = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
            result[decodedKey] = decodedValue
        }
        return result
    }

    fun tokensMatch(expected: String, actual: String?): Boolean {
        if (actual == null) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            actual.toByteArray(Charsets.UTF_8)
        )
    }

    fun escapeHtml(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    fun escapeJson(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
    }

    fun jsonStatus(ok: Boolean, message: String): String {
        return """{"ok":$ok,"message":"${escapeJson(message)}"}"""
    }
}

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
 * can scan a QR code on their phone and submit a long feed URL to the TV.
 */
class LocalConfigServer(
    private val initialUrl: String,
    private val onUrlReceived: (String) -> Unit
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
                val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
                val bodyBytes = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val count = input.read(bodyBytes, read, contentLength - read)
                    if (count <= 0) break
                    read += count
                }
                val body = String(bodyBytes, 0, read, Charsets.UTF_8)
                val form = LocalConfigHttp.parseFormUrlEncoded(body)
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
                    renderMessagePage("URL sent to Cloud Video Player! You can close this page.", isError = false)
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
        val bytes = html.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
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
        val errorHtml = error?.let {
            """<p class="error">${LocalConfigHttp.escapeHtml(it)}</p>"""
        }.orEmpty()
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>Cloud Video Player Setup</title>
              <style>
                body { font-family: system-ui, sans-serif; background: #121212; color: #fff; margin: 0; padding: 24px; display: flex; justify-content: center; }
                .card { width: 100%; max-width: 480px; background: #1e1e1e; border-radius: 12px; padding: 24px; box-sizing: border-box; }
                h1 { margin: 0 0 8px; font-size: 22px; }
                p { color: #cfcfcf; font-size: 14px; line-height: 1.4; }
                label { display: block; margin-top: 16px; font-size: 14px; color: #ddd; }
                input[type="url"] { width: 100%; margin-top: 8px; padding: 12px; border-radius: 8px; border: 1px solid #444; background: #121212; color: #fff; font-size: 16px; box-sizing: border-box; }
                input[type="url"]:focus { outline: none; border-color: #e50914; }
                button { width: 100%; margin-top: 18px; padding: 13px; border: none; border-radius: 8px; background: #e50914; color: #fff; font-size: 16px; font-weight: 600; cursor: pointer; }
                .error { color: #ff6b7a; margin-top: 10px; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Cloud Video Player</h1>
                <p>Paste your movies JSON feed URL below to send it directly to your TV.</p>
                <form method="post" action="/save">
                  <input type="hidden" name="t" value="$escapedToken" />
                  <label for="url">JSON Feed URL</label>
                  <input id="url" name="url" type="url" required placeholder="https://example.com/movies.json" value="$escapedUrl" />
                  $errorHtml
                  <button type="submit">Send to TV</button>
                </form>
              </div>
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
        private const val MAX_BODY_BYTES = 8192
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
}

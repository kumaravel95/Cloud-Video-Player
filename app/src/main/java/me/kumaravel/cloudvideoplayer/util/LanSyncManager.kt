package me.kumaravel.cloudvideoplayer.util

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
data class SyncPayload(
    val deviceName: String,
    val movies: List<LocalMovie>
)

data class SyncPeer(
    val serviceName: String,
    val deviceName: String,
    val host: String,
    val port: Int
)

sealed class SyncStatus {
    data object Idle : SyncStatus()
    data object Syncing : SyncStatus()
    data class Synced(val peerCount: Int, val timestampMs: Long) : SyncStatus()
    data class Error(val message: String) : SyncStatus()
}

object LocalSyncProtocol {
    const val SERVICE_TYPE = "_cvpsync._tcp."
    const val HEADER_SYNC_KEY = "x-sync-key"
    const val MAX_BODY_BYTES = 512 * 1024

    fun hashSyncKey(rawKey: String): String {
        val normalized = rawKey.trim().uppercase()
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun hashesMatch(expectedHash: String, actualHash: String?): Boolean {
        if (actualHash.isNullOrBlank() || expectedHash.isBlank()) return false
        return MessageDigest.isEqual(
            expectedHash.toByteArray(Charsets.UTF_8),
            actualHash.trim().lowercase().toByteArray(Charsets.UTF_8)
        )
    }

    fun isAllowedLanHost(host: String): Boolean {
        return try {
            val addr = InetAddress.getByName(host)
            addr is Inet4Address && (addr.isSiteLocalAddress || addr.isLoopbackAddress)
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Discovers other Cloud Video Player instances on the same Wi-Fi/Ethernet via NsdManager (mDNS)
 * and performs authenticated two-way Last-Write-Wins sync over a local-only TCP HTTP endpoint.
 */
class LanSyncManager(
    context: Context,
    private val settingsManager: SettingsManager,
    private val localLibraryStore: LocalLibraryStore,
    private val scope: CoroutineScope,
    private val localM3uStore: LocalM3uStore? = null
) {
    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val json = Json { ignoreUnknownKeys = true }

    private val instanceId = UUID.randomUUID().toString().take(8)
    private val serviceNamePrefix = "CloudVideo-"
    private val ourServiceName = "$serviceNamePrefix$instanceId"

    private val isStarted = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var serverThread: Thread? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var periodicJob: Job? = null
    private var pushObserverJob: Job? = null

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private val peerMap = ConcurrentHashMap<String, SyncPeer>()
    private val _peers = MutableStateFlow<List<SyncPeer>>(emptyList())
    val peers: StateFlow<List<SyncPeer>> = _peers.asStateFlow()

    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    @Volatile
    private var cachedKeyHash: String = ""

    fun start() {
        if (!isStarted.compareAndSet(false, true)) return

        scope.launch {
            val key = settingsManager.ensureSyncKey()
            cachedKeyHash = LocalSyncProtocol.hashSyncKey(key)

            val port = startSyncServer()
            if (port <= 0) {
                _status.value = SyncStatus.Error("Could not start local sync server.")
                isStarted.set(false)
                return@launch
            }

            acquireMulticastLock()
            registerService(port)
            startDiscovery()

            pushObserverJob?.cancel()
            pushObserverJob = launch {
                settingsManager.syncKey.distinctUntilChanged().collect { latestKey ->
                    val trimmed = latestKey.trim()
                    if (trimmed.length >= 4) {
                        cachedKeyHash = LocalSyncProtocol.hashSyncKey(trimmed)
                    }
                }
            }

            periodicJob?.cancel()
            periodicJob = launch {
                launch {
                    @Suppress("OPT_IN_USAGE")
                    localLibraryStore.entriesFlow
                        .debounce(400L)
                        .collect {
                            if (peerMap.isNotEmpty()) {
                                syncWithAllPeers()
                            }
                        }
                }
                while (isActive && isStarted.get()) {
                    delay(PERIODIC_SYNC_INTERVAL_MS)
                    if (peerMap.isNotEmpty()) {
                        syncWithAllPeers()
                    }
                }
            }
        }
    }

    fun stop() {
        if (!isStarted.compareAndSet(true, false)) return

        periodicJob?.cancel()
        periodicJob = null
        pushObserverJob?.cancel()
        pushObserverJob = null

        stopDiscovery()
        unregisterService()
        releaseMulticastLock()

        runCatching { serverSocket?.close() }
        serverSocket = null
        serverThread = null
        peerMap.clear()
        _peers.value = emptyList()
    }

    fun syncNow() {
        scope.launch {
            if (!isStarted.get()) {
                start()
                delay(400L)
            }
            syncWithAllPeers()
        }
    }

    private suspend fun syncWithAllPeers() {
        val currentPeers = peerMap.values.toList()
        if (currentPeers.isEmpty()) {
            _status.value = SyncStatus.Idle
            return
        }
        val keyHash = cachedKeyHash
        if (keyHash.isBlank()) return

        _status.value = SyncStatus.Syncing
        var successCount = 0
        var lastError: String? = null

        for (peer in currentPeers) {
            try {
                val synced = syncWithPeer(peer, keyHash)
                if (synced) {
                    successCount++
                }
            } catch (e: Exception) {
                lastError = e.message ?: "Sync failed"
            }
        }

        _status.value = when {
            successCount > 0 -> SyncStatus.Synced(successCount, System.currentTimeMillis())
            lastError != null -> SyncStatus.Error(lastError)
            else -> SyncStatus.Idle
        }
    }

    private suspend fun syncWithPeer(peer: SyncPeer, keyHash: String): Boolean {
        if (!LocalSyncProtocol.isAllowedLanHost(peer.host)) return false

        val localEntries = localLibraryStore.getAllEntries()
        val payloadJson = json.encodeToString(
            SyncPayload.serializer(),
            SyncPayload(deviceName = settingsManager.deviceName, movies = localEntries)
        )

        val response = postJsonOverLanSocket(
            host = peer.host,
            port = peer.port,
            path = "/sync/library",
            body = payloadJson,
            syncKeyHash = keyHash
        ) ?: return false

        if (response.statusCode == 200 && response.body.isNotBlank()) {
            val remotePayload = runCatching {
                json.decodeFromString(SyncPayload.serializer(), response.body)
            }.getOrNull() ?: return false

            peerMap[peer.serviceName] = peer.copy(deviceName = remotePayload.deviceName)
            publishPeers()
            localLibraryStore.mergeRemote(remotePayload.movies)
            fetchMissingLocalM3uFiles(peer, keyHash)
            return true
        }
        return false
    }

    private suspend fun fetchMissingLocalM3uFiles(peer: SyncPeer, keyHash: String) {
        val store = localM3uStore ?: return
        val entries = localLibraryStore.getAllEntries()
        val missingIds = entries
            .filter { !it.deleted }
            .mapNotNull { LocalM3uUrl.extractId(it.url) }
            .distinct()
            .filter { !store.exists(it) }

        for (id in missingIds) {
            val fileResp = getBytesOverLanSocket(
                host = peer.host,
                port = peer.port,
                path = "/sync/m3u/$id",
                syncKeyHash = keyHash,
                maxBytes = LocalM3uUrl.MAX_PLAYLIST_BYTES
            ) ?: continue
            if (fileResp.statusCode == 200 && fileResp.bytes.isNotEmpty()) {
                runCatching { store.saveBytes(id, fileResp.bytes) }
            }
        }
    }

    private fun startSyncServer(): Int {
        return try {
            val socket = ServerSocket(0).apply { reuseAddress = true }
            serverSocket = socket
            val port = socket.localPort

            serverThread = Thread({
                while (isStarted.get()) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    try {
                        handleIncomingRequest(client)
                    } catch (_: Exception) {
                        // Ignore malformed or dropped client sockets
                    } finally {
                        runCatching { client.close() }
                    }
                }
            }, "LanSyncServer").apply {
                isDaemon = true
                start()
            }
            port
        } catch (_: Exception) {
            -1
        }
    }

    private fun handleIncomingRequest(client: Socket) {
        client.soTimeout = SOCKET_TIMEOUT_MS
        val input = BufferedInputStream(client.getInputStream())
        val output = client.getOutputStream()

        val requestLine = readLineBounded(input, MAX_LINE_BYTES) ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) {
            writeJsonResponse(output, 400, "Bad Request", """{"error":"bad_request"}""")
            return
        }
        val method = parts[0].uppercase()
        val path = parts[1].substringBefore('?')

        val headers = mutableMapOf<String, String>()
        var count = 0
        while (count < MAX_HEADERS) {
            val line = readLineBounded(input, MAX_LINE_BYTES) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] =
                    line.substring(colon + 1).trim()
            }
            count++
        }

        val presentedHash = headers[LocalSyncProtocol.HEADER_SYNC_KEY]
        if (!LocalSyncProtocol.hashesMatch(cachedKeyHash, presentedHash)) {
            writeJsonResponse(output, 403, "Forbidden", """{"error":"invalid_sync_key"}""")
            return
        }

        when {
            method == "GET" && path == "/sync/ping" -> {
                val body = """{"deviceName":${json.encodeToString(String.serializer(), settingsManager.deviceName)}}"""
                writeJsonResponse(output, 200, "OK", body)
            }

            method == "GET" && path == "/sync/library" -> {
                val entries = kotlinx.coroutines.runBlocking { localLibraryStore.getAllEntries() }
                val payload = json.encodeToString(
                    SyncPayload.serializer(),
                    SyncPayload(deviceName = settingsManager.deviceName, movies = entries)
                )
                writeJsonResponse(output, 200, "OK", payload)
            }

            method == "POST" && path == "/sync/library" -> {
                val contentLength = headers["content-length"]?.toIntOrNull()
                    ?.coerceIn(0, LocalSyncProtocol.MAX_BODY_BYTES) ?: 0
                val bodyBytes = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = input.read(bodyBytes, read, contentLength - read)
                    if (n <= 0) break
                    read += n
                }
                val body = String(bodyBytes, 0, read, Charsets.UTF_8)
                val incoming = runCatching {
                    json.decodeFromString(SyncPayload.serializer(), body)
                }.getOrNull()

                if (incoming == null) {
                    writeJsonResponse(output, 400, "Bad Request", """{"error":"invalid_payload"}""")
                    return
                }

                val merged = kotlinx.coroutines.runBlocking {
                    localLibraryStore.mergeRemote(incoming.movies)
                    localLibraryStore.getAllEntries()
                }
                val responsePayload = json.encodeToString(
                    SyncPayload.serializer(),
                    SyncPayload(deviceName = settingsManager.deviceName, movies = merged)
                )
                writeJsonResponse(output, 200, "OK", responsePayload)
                _status.value = SyncStatus.Synced(maxOf(1, peerMap.size), System.currentTimeMillis())
            }

            method == "GET" && path.startsWith("/sync/m3u/") -> {
                val id = path.removePrefix("/sync/m3u/")
                val store = localM3uStore
                val bytes = if (store != null && LocalM3uUrl.isValidId(id)) {
                    store.readBytes(id)
                } else {
                    null
                }
                if (bytes != null) {
                    writeBytesResponse(output, 200, "OK", "text/plain; charset=utf-8", bytes)
                } else {
                    writeJsonResponse(output, 404, "Not Found", """{"error":"not_found"}""")
                }
            }

            else -> {
                writeJsonResponse(output, 404, "Not Found", """{"error":"not_found"}""")
            }
        }
    }

    private data class RawHttpResponse(val statusCode: Int, val body: String)
    private data class RawBytesResponse(val statusCode: Int, val bytes: ByteArray)

    private fun getBytesOverLanSocket(
        host: String,
        port: Int,
        path: String,
        syncKeyHash: String,
        maxBytes: Int
    ): RawBytesResponse? {
        if (!LocalSyncProtocol.isAllowedLanHost(host)) return null
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                socket.soTimeout = SOCKET_TIMEOUT_MS

                val out = socket.getOutputStream()
                val reqHeaders = buildString {
                    append("GET $path HTTP/1.1\r\n")
                    append("Host: $host:$port\r\n")
                    append("X-Sync-Key: $syncKeyHash\r\n")
                    append("Connection: close\r\n")
                    append("\r\n")
                }.toByteArray(Charsets.UTF_8)
                out.write(reqHeaders)
                out.flush()

                val input = BufferedInputStream(socket.getInputStream())
                val statusLine = readLineBounded(input, MAX_LINE_BYTES) ?: return null
                val statusCode = statusLine.split(" ").getOrNull(1)?.toIntOrNull() ?: return null

                var contentLength = -1
                var count = 0
                while (count < MAX_HEADERS) {
                    val line = readLineBounded(input, MAX_LINE_BYTES) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val name = line.substring(0, colon).trim().lowercase()
                        if (name == "content-length") {
                            contentLength = line.substring(colon + 1).trim().toIntOrNull() ?: -1
                        }
                    }
                    count++
                }

                if (contentLength > maxBytes) return null
                val respOut = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                val maxRead = if (contentLength >= 0) contentLength else maxBytes
                while (total < maxRead) {
                    val toRead = minOf(buf.size, maxRead - total)
                    val n = input.read(buf, 0, toRead)
                    if (n <= 0) break
                    respOut.write(buf, 0, n)
                    total += n
                }
                RawBytesResponse(statusCode, respOut.toByteArray())
            }
        }.getOrNull()
    }

    private fun postJsonOverLanSocket(
        host: String,
        port: Int,
        path: String,
        body: String,
        syncKeyHash: String
    ): RawHttpResponse? {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = SOCKET_TIMEOUT_MS

            val out = socket.getOutputStream()
            val reqHeaders = buildString {
                append("POST $path HTTP/1.1\r\n")
                append("Host: $host:$port\r\n")
                append("Content-Type: application/json; charset=utf-8\r\n")
                append("Content-Length: ${bodyBytes.size}\r\n")
                append("X-Sync-Key: $syncKeyHash\r\n")
                append("Connection: close\r\n")
                append("\r\n")
            }.toByteArray(Charsets.UTF_8)
            out.write(reqHeaders)
            out.write(bodyBytes)
            out.flush()

            val input = BufferedInputStream(socket.getInputStream())
            val statusLine = readLineBounded(input, MAX_LINE_BYTES) ?: return null
            val statusCode = statusLine.split(" ").getOrNull(1)?.toIntOrNull() ?: return null

            var contentLength = -1
            var count = 0
            while (count < MAX_HEADERS) {
                val line = readLineBounded(input, MAX_LINE_BYTES) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim().lowercase()
                    if (name == "content-length") {
                        contentLength = line.substring(colon + 1).trim().toIntOrNull() ?: -1
                    }
                }
                count++
            }

            val respOut = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            val maxRead = if (contentLength >= 0) {
                contentLength.coerceAtMost(LocalSyncProtocol.MAX_BODY_BYTES)
            } else {
                LocalSyncProtocol.MAX_BODY_BYTES
            }
            while (total < maxRead) {
                val toRead = minOf(buf.size, maxRead - total)
                val n = input.read(buf, 0, toRead)
                if (n <= 0) break
                respOut.write(buf, 0, n)
                total += n
            }
            return RawHttpResponse(statusCode, respOut.toString(Charsets.UTF_8.name()))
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

    private fun writeJsonResponse(output: OutputStream, code: Int, text: String, jsonBody: String) {
        writeBytesResponse(output, code, text, "application/json; charset=utf-8", jsonBody.toByteArray(Charsets.UTF_8))
    }

    private fun writeBytesResponse(
        output: OutputStream,
        code: Int,
        text: String,
        contentType: String,
        bytes: ByteArray
    ) {
        val headers = buildString {
            append("HTTP/1.1 $code $text\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(Charsets.UTF_8)
        output.write(headers)
        output.write(bytes)
        output.flush()
    }

    private fun registerService(port: Int) {
        val manager = nsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = ourServiceName
            serviceType = LocalSyncProtocol.SERVICE_TYPE
            this.port = port
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun unregisterService() {
        val manager = nsdManager ?: return
        registrationListener?.let { listener ->
            runCatching { manager.unregisterService(listener) }
        }
        registrationListener = null
    }

    private fun startDiscovery() {
        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType != LocalSyncProtocol.SERVICE_TYPE) return
                if (!service.serviceName.startsWith(serviceNamePrefix)) return
                if (service.serviceName == ourServiceName) return
                resolvePeer(service)
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                if (peerMap.remove(service.serviceName) != null) {
                    publishPeers()
                }
            }
        }
        discoveryListener = listener
        runCatching { manager.discoverServices(LocalSyncProtocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun stopDiscovery() {
        val manager = nsdManager ?: return
        discoveryListener?.let { listener ->
            runCatching { manager.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
    }

    @Suppress("DEPRECATION")
    private fun resolvePeer(service: NsdServiceInfo) {
        val manager = nsdManager ?: return
        val resolveListener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                val host = serviceInfo.host?.hostAddress ?: return
                val port = serviceInfo.port
                if (!LocalSyncProtocol.isAllowedLanHost(host)) return

                val peer = SyncPeer(
                    serviceName = serviceInfo.serviceName,
                    deviceName = serviceInfo.serviceName,
                    host = host,
                    port = port
                )
                peerMap[peer.serviceName] = peer
                publishPeers()

                scope.launch {
                    syncWithPeer(peer, cachedKeyHash)
                }
            }
        }
        runCatching { manager.resolveService(service, resolveListener) }
    }

    private fun publishPeers() {
        _peers.value = peerMap.values.sortedBy { it.serviceName }
    }

    private fun acquireMulticastLock() {
        val lock = wifiManager?.createMulticastLock("cvp_lan_sync")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }
        multicastLock = lock
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 2500
        private const val SOCKET_TIMEOUT_MS = 4000
        private const val MAX_LINE_BYTES = 4096
        private const val MAX_HEADERS = 64
        private const val PERIODIC_SYNC_INTERVAL_MS = 15_000L
    }
}

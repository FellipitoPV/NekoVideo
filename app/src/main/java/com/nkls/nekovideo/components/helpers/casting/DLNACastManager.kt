package com.nkls.nekovideo.components.helpers

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.util.Log
import com.nkls.nekovideo.MediaPlaybackService
import com.nkls.nekovideo.components.player.PlaybackModeSettings
import com.nkls.nekovideo.components.player.RepeatMode
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.*
import java.util.Locale

/**
 * DLNA/UPnP cast manager — open-source replacement for Google Cast SDK.
 *
 * Discovery: SSDP multicast (UDP 239.255.255.250:1900)
 * File serving: LocalVideoServer (NanoHTTPD, system-assigned available port)
 * Playback control: UPnP AvTransport via SOAP/HTTP
 */
class DLNACastManager(private val context: Context) {

    companion object {
        private const val PROGRESS_PERSIST_INTERVAL_MS = 10_000L
        private const val RECEIVER_POLL_INTERVAL_MS = 1_000L
        private const val RECEIVER_POLL_TIMEOUT_MS = 1_000
        private const val RECEIVER_LOST_TIMEOUT_MS = 5_000L
        private const val MIN_FAILED_POLLS_BEFORE_DISCONNECT = 3
        private const val START_POSITION_SEEK_ATTEMPTS = 4
        private const val START_POSITION_POLL_INTERVAL_MS = 750L
        private const val START_POSITION_READY_TIMEOUT_MS = 30_000L
        private const val START_POSITION_CONFIRM_TIMEOUT_MS = 5_000L

        @Volatile private var instance: DLNACastManager? = null

        fun getInstance(context: Context): DLNACastManager =
            instance ?: synchronized(this) {
                instance ?: DLNACastManager(context.applicationContext).also { instance = it }
            }
    }

    data class DLNADevice(
        val name: String,
        val controlUrl: String,
        val baseUrl: String,
        val localAddress: String? = null
    )

    private var videoServer: LocalVideoServer? = null
    @Volatile private var connectedDevice: DLNADevice? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val seekMutex = Mutex()
    private var pollingJob: Job? = null
    @Volatile private var trackLoadJob: Job? = null
    @Volatile private var manualSeekGeneration = 0L
    @Volatile private var connectionGeneration = 0L

    // Playlist state
    private var playlist = listOf<String>()
    private var playlistTitles = listOf<String>()
    private var playbackMode = PlaybackModeSettings.get(context)
    private var currentIndex = 0

    // Playback state (updated via polling)
    @Volatile var isConnected = false
        private set
    val connectedDeviceName: String get() = connectedDevice?.name ?: ""
    val currentPlaylistIndex: Int get() = currentIndex
    val playlistSize: Int get() = playlist.size
    fun currentPlaylistSnapshot(): List<String> = playlist.toList()
    var isPlaying = false
        private set
    var currentPositionMs = 0L
        private set
    var durationMs = 0L
        private set
    var currentTitle = ""
        private set
    var currentVideoPath = ""
        private set

    var onConnectionStateChanged: ((Boolean) -> Unit)? = null
    var onDevicesFound: ((List<DLNADevice>, isComplete: Boolean) -> Unit)? = null
    var onStateChanged: (() -> Unit)? = null
    // Separate observer for DLNACastService (avoids overwriting onStateChanged from UI)
    var onServiceStateChanged: (() -> Unit)? = null

    private var stoppedByUser = false
    @Volatile private var isLoadingTrack = false
    private var lastProgressPersistAtMs = 0L

    private var connectionListener: ((Boolean) -> Unit)? = null

    fun setConnectionStatusListener(listener: (Boolean) -> Unit) {
        connectionListener = listener
    }

    // ── Discovery ────────────────────────────────────────────────────────────

    fun discoverDevices() {
        scope.launch {
            val discoveredByBaseUrl = java.util.concurrent.ConcurrentHashMap<String, DLNADevice>()
            val wifiManager = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager
            val multicastLock = wifiManager.createMulticastLock("nekovideo_ssdp").apply {
                setReferenceCounted(false)
                acquire()
            }
            try {
                val targets = activeIpv4Interfaces()
                coroutineScope {
                    targets.map { (networkInterface, address) ->
                        async {
                            discoverOnInterface(networkInterface, address) { device ->
                                if (discoveredByBaseUrl.putIfAbsent(device.baseUrl, device) == null) {
                                    val currentDevices = discoveredByBaseUrl.values.toList()
                                    withContext(Dispatchers.Main.immediate) {
                                        onDevicesFound?.invoke(currentDevices, false)
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
                val found = discoveredByBaseUrl.values.toList()

                withContext(Dispatchers.Main) {
                    onDevicesFound?.invoke(found, true)
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    onDevicesFound?.invoke(discoveredByBaseUrl.values.toList(), true)
                }
            } finally {
                multicastLock.release()
            }
        }
    }

    private fun activeIpv4Interfaces(): List<Pair<NetworkInterface, Inet4Address>> =
        NetworkInterface.getNetworkInterfaces()?.asSequence()
            ?.filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            ?.flatMap { networkInterface ->
                networkInterface.inetAddresses.asSequence()
                    .filterIsInstance<Inet4Address>()
                    .filterNot { it.isLoopbackAddress || it.isLinkLocalAddress }
                    .map { networkInterface to it }
            }
            ?.toList()
            .orEmpty()

    private suspend fun discoverOnInterface(
        networkInterface: NetworkInterface,
        localAddress: Inet4Address,
        onDeviceFound: suspend (DLNADevice) -> Unit
    ): List<DLNADevice> {
        val found = mutableListOf<DLNADevice>()
        val localIp = localAddress.hostAddress ?: return found
        val group = InetAddress.getByName("239.255.255.250")
        val search = buildString {
            append("M-SEARCH * HTTP/1.1\r\n")
            append("HOST: 239.255.255.250:1900\r\n")
            append("MAN: \"ssdp:discover\"\r\n")
            append("MX: 3\r\n")
            append("ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n")
        }.toByteArray()

        try {
            MulticastSocket(null).use { socket ->
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(localAddress, 0))
                socket.soTimeout = 500
                socket.networkInterface = networkInterface
                socket.joinGroup(InetSocketAddress(group, 1900), networkInterface)
                repeat(2) {
                    socket.send(DatagramPacket(search, search.size, group, 1900))
                    delay(200)
                }

                val deadline = System.currentTimeMillis() + 4000L
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val buffer = ByteArray(4096)
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)
                        val location = extractHeader(String(packet.data, 0, packet.length), "LOCATION")
                            ?: continue
                        val device = fetchDeviceDescription(location, localIp)
                        if (device != null && found.none { it.baseUrl == device.baseUrl }) {
                            found.add(device)
                            onDeviceFound(device)
                        }
                    } catch (_: SocketTimeoutException) {
                        // Continue receiving until the shared discovery window ends.
                    }
                }
            }
        } catch (_: Exception) {
            // Individual interfaces can reject multicast; keep scanning the others.
        }
        return found
    }

    private fun fetchDeviceDescription(location: String, localAddress: String): DLNADevice? {
        return try {
            val url = URL(location)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2000
            }
            val xml = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val friendlyName = extractXmlTag(xml, "friendlyName") ?: "DLNA Device"
            val baseUrl = "${url.protocol}://${url.host}:${url.port.takeIf { it >= 0 } ?: url.defaultPort}"

            for (block in xml.split("<service>")) {
                if (block.contains("AVTransport", ignoreCase = true)) {
                    val path = extractXmlTag(block, "controlURL") ?: continue
                    val controlUrl = if (path.startsWith("http")) path else URL(url, path).toString()
                    return DLNADevice(friendlyName, controlUrl, baseUrl, localAddress)
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    // ── Connection ───────────────────────────────────────────────────────────

    fun connectToDevice(device: DLNADevice) {
        cancelTrackLoad()
        pollingJob?.cancel()
        connectionGeneration += 1L
        connectedDevice = device
        isConnected = true
        stoppedByUser = false
        connectionListener?.invoke(true)
        onConnectionStateChanged?.invoke(true)
        context.startService(Intent(context, com.nkls.nekovideo.DLNACastService::class.java))
        startPolling(device, connectionGeneration)
    }

    private fun startPolling(device: DLNADevice, generation: Long) {
        pollingJob = scope.launch {
            var wasPlaying = false
            var lastPersistedPositionMs = -1L
            var lastReceiverResponseAtMs = SystemClock.elapsedRealtime()
            var consecutiveFailedPolls = 0

            while (isCurrentConnection(device, generation)) {
                val pollStartedAtMs = SystemClock.elapsedRealtime()
                val positionResponse = sendSoapDetailed(
                    device.controlUrl,
                    "GetPositionInfo",
                    "",
                    timeoutMs = RECEIVER_POLL_TIMEOUT_MS
                )
                if (!isCurrentConnection(device, generation)) return@launch

                val nowElapsedMs = SystemClock.elapsedRealtime()
                if (!positionResponse.receivedHttpResponse) {
                    consecutiveFailedPolls += 1

                    val noResponseForMs = nowElapsedMs - lastReceiverResponseAtMs
                    if (
                        consecutiveFailedPolls >= MIN_FAILED_POLLS_BEFORE_DISCONNECT &&
                        noResponseForMs >= RECEIVER_LOST_TIMEOUT_MS
                    ) {
                        withContext(Dispatchers.Main.immediate) {
                            if (isCurrentConnection(device, generation)) {
                                disconnectAfterReceiverLoss()
                            }
                        }
                        return@launch
                    }
                } else {
                    lastReceiverResponseAtMs = nowElapsedMs
                    consecutiveFailedPolls = 0

                    val positionInfo = positionResponse.body?.let { response ->
                        val relativeTime = extractXmlTag(response, "RelTime")
                        val trackDuration = extractXmlTag(response, "TrackDuration")
                        if (relativeTime != null && trackDuration != null) {
                            parseTimeString(relativeTime) to parseTimeString(trackDuration)
                        } else {
                            null
                        }
                    }

                    if (positionInfo != null) {
                        currentPositionMs = positionInfo.first
                        durationMs = positionInfo.second
                    }

                    val transportResponse = sendSoapDetailed(
                        device.controlUrl,
                        "GetTransportInfo",
                        "",
                        timeoutMs = RECEIVER_POLL_TIMEOUT_MS
                    )
                    if (!isCurrentConnection(device, generation)) return@launch
                    val transportState = transportResponse.body?.let {
                        extractXmlTag(it, "CurrentTransportState")
                    }
                    if (transportResponse.receivedHttpResponse) {
                        lastReceiverResponseAtMs = SystemClock.elapsedRealtime()
                    }

                    if (transportState != null) {
                        isPlaying = transportState == "PLAYING"

                        val now = System.currentTimeMillis()
                        val shouldPersistProgress = !isLoadingTrack && currentTitle.isNotBlank() && durationMs > 0L && (
                            (isPlaying && now - lastProgressPersistAtMs >= PROGRESS_PERSIST_INTERVAL_MS) ||
                                (!isPlaying && currentPositionMs != lastPersistedPositionMs)
                            )
                        if (shouldPersistProgress) {
                            persistCurrentCastProgress()
                            lastPersistedPositionMs = currentPositionMs
                            lastProgressPersistAtMs = now
                        }

                        // Only a real transport-state response can represent normal playback completion.
                        if (wasPlaying && !isPlaying && !stoppedByUser && !isLoadingTrack && playlist.isNotEmpty()
                            && transportState != "PAUSED_PLAYBACK") {
                            withContext(Dispatchers.Main.immediate) {
                                if (isCurrentConnection(device, generation)) {
                                    when {
                                        playbackMode == RepeatMode.REPEAT_ONE ->
                                            loadAndPlay(playlist[currentIndex], playlistTitles.getOrElse(currentIndex) { currentTitle })
                                        currentIndex < playlist.lastIndex || playbackMode == RepeatMode.REPEAT_ALL -> next()
                                    }
                                }
                            }
                        }

                        wasPlaying = isPlaying
                    }

                    withContext(Dispatchers.Main.immediate) {
                        if (isCurrentConnection(device, generation)) {
                            onStateChanged?.invoke()
                            onServiceStateChanged?.invoke()
                        }
                    }
                }

                val pollElapsedMs = SystemClock.elapsedRealtime() - pollStartedAtMs
                val delayUntilNextPollMs = (RECEIVER_POLL_INTERVAL_MS - pollElapsedMs).coerceAtLeast(0L)
                delay(delayUntilNextPollMs)
            }
        }
    }

    private fun isCurrentConnection(device: DLNADevice, generation: Long): Boolean =
        isConnected && connectionGeneration == generation && connectedDevice?.controlUrl == device.controlUrl

    // ── Casting ──────────────────────────────────────────────────────────────

    fun castVideo(videoPath: String, videoTitle: String, startPositionMs: Long = 0L) {
        castPlaylist(listOf(videoPath), listOf(videoTitle), startPositionMs = startPositionMs)
    }

    fun castPlaylist(
        videosPaths: List<String>,
        videosTitles: List<String>,
        startIndex: Int = 0,
        startPositionMs: Long = 0L
    ) {
        playlist = videosPaths.toList()
        playlistTitles = videosTitles.toList()
        currentIndex = startIndex.coerceIn(0, videosPaths.lastIndex.coerceAtLeast(0))
        playbackMode = PlaybackModeSettings.get(context)
        if (playbackMode == RepeatMode.SHUFFLE) shufflePlaylist()
        prepareServer()
        val path = playlist.getOrElse(currentIndex) { return }
        val title = playlistTitles.getOrElse(currentIndex) { File(path.removePrefix("file://")).nameWithoutExtension }
        loadAndPlay(path, title, startPositionMs)
    }

    fun setPlaybackMode(mode: RepeatMode) {
        if (mode == RepeatMode.SHUFFLE && playbackMode != RepeatMode.SHUFFLE) {
            shufflePlaylist()
        }
        playbackMode = mode
        PlaybackModeSettings.set(context, mode)
        onStateChanged?.invoke()
    }

    private fun shufflePlaylist() {
        if (playlist.isEmpty()) return
        val order = listOf(currentIndex) + playlist.indices.filter { it != currentIndex }.shuffled()
        playlistTitles = order.map { playlistTitles.getOrElse(it) { File(playlist[it].removePrefix("file://")).nameWithoutExtension } }
        playlist = order.map { playlist[it] }
        currentIndex = 0
    }

    private fun prepareServer() {
        if (videoServer == null) {
            videoServer = LocalVideoServer(context).also { it.start() }
        }
        videoServer!!.clearVideos()

        playlist.forEach { path ->
            if (path.startsWith("locked://")) {
                val filePath = path.removePrefix("locked://")
                val xorKey = LockedPlaybackSession.getXorKeyForFile(filePath)
                val obfuscatedName = File(filePath).name
                val originalName = LockedPlaybackSession.getOriginalName(obfuscatedName) ?: obfuscatedName
                if (xorKey != null) {
                    videoServer!!.addLockedVideo(filePath, xorKey, originalName)
                } else {
                    videoServer!!.addVideo(filePath)
                }
            } else {
                videoServer!!.addVideo(path.removePrefix("file://"))
            }
        }
    }

    private fun videoUrlFor(videoPath: String): String {
        val name = if (videoPath.startsWith("locked://")) {
            val obfuscated = File(videoPath.removePrefix("locked://")).name
            LockedPlaybackSession.getOriginalName(obfuscated) ?: obfuscated
        } else {
            File(videoPath.removePrefix("file://")).name
        }
        val ip = connectedDevice?.localAddress
            ?: videoServer?.getLocalIpAddress(connectedDevice?.baseUrl)
            ?: "127.0.0.1"
        val encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        val port = videoServer?.listeningPort ?: return ""
        return "http://$ip:$port/video/$encoded"
    }

    private fun mimeTypeFor(videoPath: String): String {
        val name = if (videoPath.startsWith("locked://")) {
            val obfuscated = File(videoPath.removePrefix("locked://")).name
            LockedPlaybackSession.getOriginalName(obfuscated) ?: obfuscated
        } else {
            File(videoPath.removePrefix("file://")).name
        }
        return mimeTypeForVideoFileName(name)
    }

    private fun buildDIDLMetadata(title: String, url: String, mimeType: String): String {
        val didl = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="false"><dc:title>${title.escapeXml()}</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:$mimeType:DLNA.ORG_OP=01;DLNA.ORG_FLAGS=01500000000000000000000000000000">${url.escapeXml()}</res></item></DIDL-Lite>"""
        return didl.escapeXml()
    }

    private fun loadAndPlay(videoPath: String, videoTitle: String, startPositionMs: Long = 0L) {
        val device = connectedDevice ?: return
        trackLoadJob?.cancel()
        val seekGeneration = manualSeekGeneration
        currentTitle = videoTitle
        currentVideoPath = videoPath
        lastProgressPersistAtMs = System.currentTimeMillis()
        stoppedByUser = false
        isLoadingTrack = true
        trackLoadJob = scope.launch(Dispatchers.Main.immediate) {
            try {
                withContext(Dispatchers.IO) {
                    val url = videoUrlFor(videoPath)
                    val playbackStarted = seekMutex.withLock {
                        val mime = mimeTypeFor(videoPath)
                        val metadata = buildDIDLMetadata(videoTitle, url, mime)
                        val loadResponse = sendSoapDetailed(device.controlUrl, "SetAVTransportURI",
                            "<CurrentURI>${url.escapeXml()}</CurrentURI><CurrentURIMetaData>$metadata</CurrentURIMetaData>")
                        if (!loadResponse.successful) return@withLock false

                        delay(500)
                        val playResponse = sendSoapDetailed(device.controlUrl, "Play", "<Speed>1</Speed>")
                        ensureActive()
                        playResponse.successful
                    }
                    if (playbackStarted) {
                        isPlaying = true
                        if (startPositionMs > 0L) seekToStartPosition(device, url, startPositionMs, seekGeneration)
                    }
                }
                // Keep the flag set until the TV has had time to transition to PLAYING.
                // Smart TVs briefly report STOPPED during SetAVTransportURI; without this
                // guard the polling loop would fire next() and skip the intended video.
                delay(1500)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("DLNACastManager", "Failed to load Cast video", e)
            } finally {
                if (isActive) isLoadingTrack = false
            }
        }
    }

    private suspend fun seekToStartPosition(
        device: DLNADevice,
        videoUrl: String,
        positionMs: Long,
        seekGeneration: Long
    ) {
        // Acknowledging Play does not mean that the receiver has started playback.
        val ready = awaitCastPosition(device, videoUrl, seekGeneration, START_POSITION_READY_TIMEOUT_MS) { it > 0L }
        if (!ready) return

        val targetMs = positionMs / 1_000L * 1_000L
        repeat(START_POSITION_SEEK_ATTEMPTS) {
            if (manualSeekGeneration != seekGeneration) return
            val accepted = seekMutex.withLock {
                manualSeekGeneration == seekGeneration && requestSeek(device, targetMs)
            }
            if (accepted) {
                // Macast can echo the Seek target before its player applies it.
                val confirmed = awaitCastPosition(device, videoUrl, seekGeneration, START_POSITION_CONFIRM_TIMEOUT_MS) {
                    it > targetMs && it <= targetMs + START_POSITION_CONFIRM_TIMEOUT_MS
                }
                if (confirmed) return
            } else {
                delay(START_POSITION_POLL_INTERVAL_MS)
            }
        }
    }

    private suspend fun awaitCastPosition(
        device: DLNADevice,
        videoUrl: String,
        seekGeneration: Long,
        timeoutMs: Long,
        matches: (Long) -> Boolean
    ): Boolean = withTimeoutOrNull(timeoutMs) {
        while (manualSeekGeneration == seekGeneration) {
            val response = sendSoapDetailed(device.controlUrl, "GetPositionInfo", "", RECEIVER_POLL_TIMEOUT_MS)
            val body = response.body
            val trackUri = body?.let { extractXmlTag(it, "TrackURI") }
            if (response.successful && body != null &&
                (trackUri.isNullOrBlank() || trackUri == "NOT_IMPLEMENTED" || trackUri == videoUrl)
            ) {
                val position = extractXmlTag(body, "RelTime")?.let(::parseTimeString)
                if (position != null && matches(position)) return@withTimeoutOrNull true
            }
            delay(START_POSITION_POLL_INTERVAL_MS)
        }
        false
    } ?: false

    private fun cancelTrackLoad() {
        trackLoadJob?.cancel()
        trackLoadJob = null
        isLoadingTrack = false
    }

    // ── Playback controls ────────────────────────────────────────────────────

    fun play() {
        val device = connectedDevice ?: return
        scope.launch {
            sendSoap(device.controlUrl, "Play", "<Speed>1</Speed>")
            isPlaying = true
        }
    }

    fun pause() {
        val device = connectedDevice ?: return
        scope.launch {
            sendSoap(device.controlUrl, "Pause", "")
            isPlaying = false
            persistCurrentCastProgress()
        }
    }

    fun seekTo(
        posMs: Long,
        wasPlayingBeforeSeek: Boolean = isPlaying,
        resumePlaybackIfPaused: Boolean = false
    ) {
        val device = connectedDevice ?: return
        val targetTrack = trackLoadJob
        manualSeekGeneration += 1L
        scope.launch {
            seekMutex.withLock {
                if (targetTrack !== trackLoadJob) return@withLock

                val shouldResumePlayback = !wasPlayingBeforeSeek && resumePlaybackIfPaused
                if (shouldResumePlayback) {
                    sendSoap(device.controlUrl, "Play", "<Speed>1</Speed>")
                    isPlaying = true
                    // Kodi and some DLNA receivers need playback to resume before accepting Seek.
                    delay(500)
                }

                if (!requestSeek(device, posMs)) {
                    return@withLock
                }

                currentPositionMs = posMs
                if (!wasPlayingBeforeSeek && !shouldResumePlayback) {
                    // Some renderers resume after a seek even when they were paused.
                    delay(150)
                    sendSoap(device.controlUrl, "Pause", "")
                    isPlaying = false
                }
                persistCurrentCastProgress()
            }
        }
    }

    private fun requestSeek(device: DLNADevice, positionMs: Long): Boolean =
        sendSoapDetailed(device.controlUrl, "Seek",
            "<Unit>REL_TIME</Unit><Target>${msToTimeString(positionMs)}</Target>").successful

    fun next() {
        if (playlist.isEmpty()) return
        currentIndex = (currentIndex + 1) % playlist.size
        val path = playlist[currentIndex]
        val title = playlistTitles.getOrElse(currentIndex) { File(path.removePrefix("file://")).nameWithoutExtension }
        loadAndPlay(path, title)
    }

    fun previous() {
        if (playlist.isEmpty()) return
        currentIndex = (currentIndex - 1 + playlist.size) % playlist.size
        val path = playlist[currentIndex]
        val title = playlistTitles.getOrElse(currentIndex) { File(path.removePrefix("file://")).nameWithoutExtension }
        loadAndPlay(path, title)
    }

    fun stopPlayback() {
        persistCurrentCastProgress()
        stoppedByUser = true
        cancelTrackLoad()
        playlist = listOf()
        playlistTitles = listOf()
        currentIndex = 0
        currentTitle = ""
        currentVideoPath = ""
        isPlaying = false
        currentPositionMs = 0L
        durationMs = 0L
        connectedDevice?.let { scope.launch { sendSoap(it.controlUrl, "Stop", "") } }
        scope.launch(Dispatchers.Main) { onStateChanged?.invoke() }
    }

    fun stopCasting() {
        persistCurrentCastProgress()
        stoppedByUser = true
        connectedDevice?.let { scope.launch { sendSoap(it.controlUrl, "Stop", "") } }
        disconnect()
    }

    /**
     * The local player was paused when playback moved to Cast. If the receiver
     * disappears unexpectedly, restore that same playlist locally at the last
     * position reported by the receiver and keep it paused.
     */
    private fun disconnectAfterReceiverLoss() {
        val castPosition = currentPositionMs.coerceAtLeast(0L)
        val castTitle = currentTitle
        val castPlaylist = playlist.ifEmpty {
            listOfNotNull(currentVideoPath.takeIf(String::isNotBlank))
        }
        val castIndex = currentIndex.coerceIn(0, (castPlaylist.size - 1).coerceAtLeast(0))
        val shouldRestoreLocalPlayback = castTitle.isNotBlank() && castPlaylist.isNotEmpty()

        persistCurrentCastProgress()
        disconnect()

        if (shouldRestoreLocalPlayback) {
            PlaylistManager.setPlaylist(castPlaylist, startIndex = castIndex)
            MediaPlaybackService.startWithPlaylist(
                context = context,
                playlist = castPlaylist,
                initialIndex = castIndex,
                initialPositionMs = castPosition,
                playWhenReady = false
            )
        }
    }

    private fun persistCurrentCastProgress() {
        val videoPath = currentVideoPath
        val title = currentTitle
        val positionMs = currentPositionMs
        val duration = durationMs
        if (videoPath.isBlank() || title.isBlank() || duration <= 0L) return

        ContinueWatchingStore.save(
            context = context,
            videoPath = videoPath,
            title = title,
            positionMs = positionMs,
            durationMs = duration
        )
        VideoProgressStore.save(
            context = context,
            videoPath = videoPath,
            title = title,
            positionMs = positionMs,
            durationMs = duration
        )
    }

    fun disconnect() {
        cancelTrackLoad()
        connectionGeneration += 1L
        isConnected = false
        pollingJob?.cancel()
        pollingJob = null
        isPlaying = false
        connectedDevice = null
        playlist = emptyList()
        playlistTitles = emptyList()
        currentIndex = 0
        currentPositionMs = 0L
        durationMs = 0L
        currentTitle = ""
        currentVideoPath = ""
        connectionListener?.invoke(false)
        onConnectionStateChanged?.invoke(false)
        context.stopService(Intent(context, com.nkls.nekovideo.DLNACastService::class.java))
        stopServer()
    }

    fun destroy() {
        cancelTrackLoad()
        connectionGeneration += 1L
        isConnected = false
        pollingJob?.cancel()
        pollingJob = null
        scope.cancel()
        stopServer()
    }

    private fun stopServer() {
        videoServer?.stop()
        videoServer = null
    }

    // ── SOAP ─────────────────────────────────────────────────────────────────

    private data class SoapResponse(
        val body: String?,
        val receivedHttpResponse: Boolean,
        val successful: Boolean
    )

    private fun sendSoap(controlUrl: String, action: String, args: String): String? =
        sendSoapDetailed(controlUrl, action, args).body

    private fun sendSoapDetailed(
        controlUrl: String,
        action: String,
        args: String,
        timeoutMs: Int = 3000
    ): SoapResponse {
        var connection: HttpURLConnection? = null
        var receivedHttpResponse = false
        return try {
            val soap = """<?xml version="1.0"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"
            s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:$action xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
      $args
    </u:$action>
  </s:Body>
</s:Envelope>"""
            val url = URL(controlUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
                setRequestProperty("SOAPAction",
                    "\"urn:schemas-upnp-org:service:AVTransport:1#$action\"")
            }
            connection = conn
            conn.outputStream.use { it.write(soap.toByteArray(Charsets.UTF_8)) }

            val responseCode = conn.responseCode
            receivedHttpResponse = responseCode >= 100
            val responseStream = if (responseCode in 200..299) conn.inputStream else conn.errorStream
            val response = try {
                responseStream?.bufferedReader()?.use { it.readText() }
            } catch (_: Exception) {
                null
            }
            SoapResponse(response, receivedHttpResponse, responseCode in 200..299)
        } catch (_: Exception) {
            SoapResponse(null, receivedHttpResponse, successful = false)
        } finally {
            connection?.disconnect()
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private fun extractHeader(response: String, header: String): String? =
        response.lines()
            .firstOrNull { it.startsWith("$header:", ignoreCase = true) }
            ?.substringAfter(":")?.trim()

    private fun extractXmlTag(xml: String, tag: String): String? {
        val start = xml.indexOf("<$tag>").takeIf { it >= 0 } ?: return null
        val end = xml.indexOf("</$tag>", start).takeIf { it >= 0 } ?: return null
        return xml.substring(start + tag.length + 2, end).trim()
    }

    private fun msToTimeString(ms: Long): String {
        val s = ms / 1000
        return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    }

    private fun parseTimeString(time: String): Long {
        return try {
            val parts = time.split(":").map { it.toLong() }
            when (parts.size) {
                3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000
                2 -> (parts[0] * 60 + parts[1]) * 1000
                else -> 0L
            }
        } catch (_: Exception) { 0L }
    }

    private fun String.escapeXml() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.wireguard.LogCategory
import com.example.wireguard.LogSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import kotlin.math.min

/**
 * Performs strictly real network monitoring, TCP/ICMP RTT probing, RFC 3550 jitter/loss
 * calculations, and bounded HTTPS download/upload speed tests. Zero simulated numbers.
 */
class NetworkTelemetryEngine(
    context: Context,
    private val logger: (LogSeverity, LogCategory, String) -> Unit
) {
    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(NetworkTelemetryState())
    val state: StateFlow<NetworkTelemetryState> = _state.asStateFlow()

    private var probeJob: Job? = null
    private var speedTestJob: Job? = null
    private var probeHost: String = "1.1.1.1"
    private var probePort: Int = 443
    private var isCallbackRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshNetworkEnvironment()
        override fun onLost(network: Network) = refreshNetworkEnvironment()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
            refreshNetworkEnvironment()
        override fun onLinkPropertiesChanged(network: Network, lp: android.net.LinkProperties) =
            refreshNetworkEnvironment()
    }

    init {
        registerNetworkMonitor()
        refreshNetworkEnvironment()
    }

    private fun registerNetworkMonitor() {
        if (isCallbackRegistered) return
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
            isCallbackRegistered = true
        }.onFailure { err ->
            logger(LogSeverity.WARNING, LogCategory.SYSTEM, "NetworkCallback unavailable: ${err.message}")
        }
    }

    fun refreshNetworkEnvironment() {
        val activeNetwork = connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { connectivityManager.getLinkProperties(it) }

        val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val metered = caps?.let { !it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) } ?: false
        val transport = when {
            caps == null -> NetworkTransport.OFFLINE
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransport.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransport.CELLULAR
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransport.ETHERNET
            connected -> NetworkTransport.OTHER
            else -> NetworkTransport.OFFLINE
        }
        val dns = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()

        _state.update {
            it.copy(
                environment = NetworkEnvironment(
                    transport = transport,
                    isConnected = connected,
                    isVpnActive = vpnActive,
                    isMetered = metered,
                    systemDnsServers = dns
                )
            )
        }
    }

    fun configureProbeTarget(host: String, port: Int) {
        val cleanHost = host.trim().ifBlank { "1.1.1.1" }
        val cleanPort = port.coerceIn(1, 65535)
        if (cleanHost != probeHost || cleanPort != probePort) {
            probeHost = cleanHost
            probePort = cleanPort
            _state.update {
                it.copy(
                    activeProbeTarget = "$probeHost:$probePort",
                    pingHistory = emptyList(),
                    currentPingMs = null,
                    averagePingMs = null,
                    jitterMs = null,
                    packetLossPercent = 0.0,
                    stabilityLevel = StabilityLevel.PROBING
                )
            }
            logger(LogSeverity.INFO, LogCategory.SYSTEM, "Latency probe target set to $probeHost:$probePort.")
        }
    }

    fun startProbing() {
        if (probeJob?.isActive == true) return
        _state.update {
            it.copy(
                isProbing = true,
                activeProbeTarget = "$probeHost:$probePort",
                stabilityLevel = if (it.pingHistory.isEmpty()) StabilityLevel.PROBING else it.stabilityLevel
            )
        }
        probeJob = scope.launch {
            while (isActive) {
                val sample = executeSingleProbe(probeHost, probePort)
                _state.update { prev ->
                    val updatedHistory = (prev.pingHistory + sample).takeLast(MAX_PROBE_WINDOW)
                    val validRtts = updatedHistory.mapNotNull { it.rttMs }
                    val avg = if (validRtts.isNotEmpty()) validRtts.average() else null
                    val jitter = TelemetryMath.calculateJitterMs(validRtts)
                    val loss = TelemetryMath.calculatePacketLossPercent(updatedHistory)
                    val stability = TelemetryMath.evaluateStability(updatedHistory.size, avg, jitter, loss)
                    prev.copy(
                        isProbing = true,
                        activeProbeTarget = "$probeHost:$probePort",
                        probeMethod = sample.method,
                        currentPingMs = sample.rttMs,
                        averagePingMs = avg,
                        jitterMs = jitter,
                        packetLossPercent = loss,
                        stabilityLevel = stability,
                        pingHistory = updatedHistory
                    )
                }
                delay(PROBE_INTERVAL_MS)
            }
        }
    }

    fun stopProbing() {
        probeJob?.cancel()
        probeJob = null
        _state.update { it.copy(isProbing = false) }
    }

    /**
     * Captures a quick 3-sample real baseline snapshot (before VPN or on demand).
     */
    suspend fun captureSnapshot(label: String, isVpnSnapshot: Boolean): TelemetrySnapshot =
        withContext(Dispatchers.IO) {
            val samples = mutableListOf<ProbeSample>()
            repeat(3) {
                samples.add(executeSingleProbe(probeHost, probePort))
                delay(180L)
            }
            val valid = samples.mapNotNull { it.rttMs }
            val snap = TelemetrySnapshot(
                label = label,
                avgPingMs = if (valid.isNotEmpty()) valid.average() else null,
                jitterMs = TelemetryMath.calculateJitterMs(valid),
                packetLossPercent = TelemetryMath.calculatePacketLossPercent(samples),
                probeTarget = "$probeHost:$probePort",
                sampleCount = samples.size
            )
            _state.update { prev ->
                if (isVpnSnapshot) prev.copy(vpnSnapshot = snap) else prev.copy(baselineSnapshot = snap)
            }
            logger(
                LogSeverity.INFO,
                LogCategory.SYSTEM,
                "Captured $label snapshot on ${snap.probeTarget}: ping=${snap.avgPingMs?.let { String.format("%.1f", it) } ?: "timeout"}ms, loss=${snap.packetLossPercent.toInt()}%."
            )
            snap
        }

    fun clearSnapshots() {
        _state.update { it.copy(baselineSnapshot = null, vpnSnapshot = null) }
    }

    private fun executeSingleProbe(host: String, port: Int): ProbeSample {
        val now = System.currentTimeMillis()
        // Prefer TCP handshake RTT because non-root Android apps cannot reliably send raw ICMP.
        try {
            val addr = InetAddress.getByName(host)
            Socket().use { socket ->
                val startNs = System.nanoTime()
                socket.connect(InetSocketAddress(addr, port), PROBE_TIMEOUT_MS)
                val rttMs = (System.nanoTime() - startNs) / 1_000_000.0
                return ProbeSample(timestampMillis = now, rttMs = rttMs, method = "TCP:$port")
            }
        } catch (_: Exception) {
            // Fallback to Java isReachable() (ICMP echo or TCP echo port 7) when the chosen port rejects TCP.
            return try {
                val addr = InetAddress.getByName(host)
                val startNs = System.nanoTime()
                val reachable = addr.isReachable(PROBE_TIMEOUT_MS)
                val rttMs = (System.nanoTime() - startNs) / 1_000_000.0
                ProbeSample(
                    timestampMillis = now,
                    rttMs = if (reachable) rttMs else null,
                    method = "ICMP/Reach"
                )
            } catch (_: Exception) {
                ProbeSample(timestampMillis = now, rttMs = null, method = "TCP:$port")
            }
        }
    }

    /**
     * Runs a genuine bounded HTTPS download & upload speed test against speed.cloudflare.com.
     */
    fun runSpeedTest(sizeMb: Int = 5) {
        if (speedTestJob?.isActive == true) return
        val clampedMb = sizeMb.coerceIn(1, 10)
        val totalBytes = clampedMb * 1_000_000L

        speedTestJob = scope.launch {
            logger(LogSeverity.INFO, LogCategory.SYSTEM, "Starting real HTTPS speed test ($clampedMb MB cap)…")
            _state.update {
                it.copy(
                    speedTest = SpeedTestState(
                        isRunning = true,
                        stage = "Testing download ($clampedMb MB)…",
                        progress = 0.05f,
                        downloadMbps = null,
                        uploadMbps = null,
                        errorMessage = null
                    )
                )
            }

            try {
                // 1. Download test
                val dlUrl = URL("https://speed.cloudflare.com/__down?bytes=$totalBytes")
                val dlConn = (dlUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 15000
                    useCaches = false
                    requestMethod = "GET"
                }
                val dlBytesRead: Long
                val dlStartNs = System.nanoTime()
                try {
                    dlConn.connect()
                    val code = dlConn.responseCode
                    if (code !in 200..299) {
                        throw IllegalStateException("Speed test server returned HTTP $code.")
                    }
                    dlBytesRead = readAllBytesWithProgress(dlConn.inputStream, totalBytes) { frac ->
                        _state.update { prev ->
                            prev.copy(speedTest = prev.speedTest.copy(progress = 0.05f + frac * 0.45f))
                        }
                    }
                } finally {
                    dlConn.disconnect()
                }
                val dlElapsedSec = ((System.nanoTime() - dlStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                val dlMbps = (dlBytesRead * 8.0) / (dlElapsedSec * 1_000_000.0)

                _state.update { prev ->
                    prev.copy(
                        speedTest = prev.speedTest.copy(
                            stage = "Testing upload (${min(clampedMb, 2)} MB)…",
                            progress = 0.55f,
                            downloadMbps = dlMbps
                        )
                    )
                }

                // 2. Upload test (cap upload at 2 MB to stay fast and data-friendly)
                val ulBytes = min(clampedMb, 2) * 1_000_000
                val ulUrl = URL("https://speed.cloudflare.com/__up")
                val ulConn = (ulUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 15000
                    doOutput = true
                    requestMethod = "POST"
                    setFixedLengthStreamingMode(ulBytes)
                    setRequestProperty("Content-Type", "application/octet-stream")
                }
                val chunk = ByteArray(32 * 1024)
                val ulStartNs = System.nanoTime()
                try {
                    ulConn.outputStream.use { out ->
                        var sent = 0
                        while (sent < ulBytes && isActive) {
                            val toWrite = min(chunk.size, ulBytes - sent)
                            out.write(chunk, 0, toWrite)
                            sent += toWrite
                            val frac = sent.toFloat() / ulBytes.toFloat()
                            _state.update { prev ->
                                prev.copy(speedTest = prev.speedTest.copy(progress = 0.55f + frac * 0.40f))
                            }
                        }
                        out.flush()
                    }
                    val ulCode = ulConn.responseCode
                    if (ulCode !in 200..299) {
                        throw IllegalStateException("Upload test server returned HTTP $ulCode.")
                    }
                } finally {
                    ulConn.disconnect()
                }
                val ulElapsedSec = ((System.nanoTime() - ulStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                val ulMbps = (ulBytes * 8.0) / (ulElapsedSec * 1_000_000.0)

                _state.update { prev ->
                    prev.copy(
                        speedTest = SpeedTestState(
                            isRunning = false,
                            stage = "Complete",
                            progress = 1f,
                            downloadMbps = dlMbps,
                            uploadMbps = ulMbps,
                            errorMessage = null,
                            lastCompletedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
                logger(
                    LogSeverity.INFO,
                    LogCategory.SYSTEM,
                    "Speed test complete: DL ${String.format("%.2f", dlMbps)} Mbps, UL ${String.format("%.2f", ulMbps)} Mbps."
                )
            } catch (e: Exception) {
                val msg = e.message ?: "Speed test failed."
                logger(LogSeverity.ERROR, LogCategory.SYSTEM, "Speed test error: $msg")
                _state.update { prev ->
                    prev.copy(
                        speedTest = prev.speedTest.copy(
                            isRunning = false,
                            stage = "Failed",
                            progress = 0f,
                            errorMessage = msg
                        )
                    )
                }
            }
        }
    }

    fun cancelSpeedTest() {
        speedTestJob?.cancel()
        speedTestJob = null
        _state.update { prev ->
            prev.copy(
                speedTest = prev.speedTest.copy(
                    isRunning = false,
                    stage = "Cancelled",
                    progress = 0f
                )
            )
        }
    }

    private fun readAllBytesWithProgress(
        stream: InputStream,
        expectedBytes: Long,
        onProgress: (Float) -> Unit
    ): Long {
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                onProgress((total.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 1f))
            }
        }
        return total
    }

    companion object {
        private const val PROBE_INTERVAL_MS = 1800L
        private const val PROBE_TIMEOUT_MS = 1600
        private const val MAX_PROBE_WINDOW = 20
    }
}

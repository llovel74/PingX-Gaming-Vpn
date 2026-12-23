package com.example.wireguard

import android.content.Context
import android.content.Intent
import com.example.data.PreferencesRepository
import com.example.data.RoutingMode
import com.example.data.TunnelEntity
import com.example.data.TunnelRepository
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ConnectionPhase {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR
}

data class PeerTelemetry(
    val publicKeyBase64: String,
    val endpoint: String,
    val allowedIps: String,
    val persistentKeepalive: Int?,
    val rxBytes: Long,
    val txBytes: Long,
    val latestHandshakeEpochMillis: Long
)

data class ThroughputSample(
    val rxBytesPerSec: Long,
    val txBytesPerSec: Long
)

data class TunnelRuntimeState(
    val phase: ConnectionPhase = ConnectionPhase.DISCONNECTED,
    val activeTunnelId: Long? = null,
    val activeTunnelName: String? = null,
    val connectedSinceMillis: Long? = null,
    val uptimeMillis: Long = 0L,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val rxRateBytesPerSec: Long = 0L,
    val txRateBytesPerSec: Long = 0L,
    val latestHandshakeEpochMillis: Long = 0L,
    val peerStats: List<PeerTelemetry> = emptyList(),
    val throughputHistory: List<ThroughputSample> = emptyList(),
    val lastError: String? = null,
    val backendVersion: String = "—",
    val isVpnPermissionGranted: Boolean = false
)

/**
 * Manages real WireGuard tunnels using the official WireGuard Android GoBackend library.
 * Zero VPN simulation: all state transitions, packets, and byte counters come directly from wireguard-go.
 */
class WireGuardManager(
    private val context: Context,
    private val tunnelRepository: TunnelRepository,
    private val preferencesRepository: PreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val backendLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GoBackend(context.applicationContext)
    }
    private val backend: GoBackend
        get() = backendLazy.value

    private val _runtimeState = MutableStateFlow(TunnelRuntimeState())
    val runtimeState: StateFlow<TunnelRuntimeState> = _runtimeState.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private var activeTunnelHandle: ManagedTunnel? = null
    private var statsPollingJob: Job? = null
    private var lastRxBytes: Long = 0L
    private var lastTxBytes: Long = 0L
    private var lastSampleTimeMillis: Long = 0L

    private class ManagedTunnel(
        val id: Long,
        private val tunnelName: String,
        private val onStateChanged: (Long, String, Tunnel.State) -> Unit
    ) : Tunnel {
        override fun getName(): String = tunnelName
        override fun onStateChange(newState: Tunnel.State) {
            onStateChanged(id, tunnelName, newState)
        }
    }

    init {
        registerAlwaysOnCallback()
        refreshEnvironmentInfo()
        addLog(LogSeverity.INFO, LogCategory.BACKEND, "Initialized GoBackend WireGuard manager.")
    }

    private fun registerAlwaysOnCallback() {
        runCatching {
            GoBackend.setAlwaysOnCallback {
                addLog(LogSeverity.INFO, LogCategory.SYSTEM, "Always-On VPN callback received from Android OS.")
                scope.launch {
                    val prefs = preferencesRepository.preferences.first()
                    if (!prefs.autoResumeAlwaysOn) {
                        addLog(LogSeverity.WARNING, LogCategory.SYSTEM, "Always-On auto-resume is disabled in Settings.")
                        return@launch
                    }
                    val targetId = prefs.lastActiveTunnelId ?: return@launch
                    val entity = tunnelRepository.getTunnelById(targetId)
                    if (entity != null) {
                        connect(entity)
                    } else {
                        addLog(LogSeverity.WARNING, LogCategory.SYSTEM, "Always-On target tunnel was not found.")
                    }
                }
            }
        }.onFailure { err ->
            addLog(LogSeverity.WARNING, LogCategory.BACKEND, "Always-On callback setup skipped: ${err.message}")
        }
    }

    fun refreshEnvironmentInfo() {
        val vpnPrepared = runCatching { GoBackend.VpnService.prepare(context) == null }.getOrDefault(false)
        val version = runCatching { backend.version }.getOrElse { "unavailable" }
        _runtimeState.update {
            it.copy(
                backendVersion = version,
                isVpnPermissionGranted = vpnPrepared
            )
        }
    }

    /**
     * Checks whether the system VPN consent dialog is required.
     * Returns the Intent to launch via StartActivityForResult, or null if already authorized.
     */
    fun prepareVpnIntent(): Intent? {
        return runCatching {
            GoBackend.VpnService.prepare(context)
        }.onFailure { e ->
            addLog(LogSeverity.ERROR, LogCategory.PERMISSION, "Failed to query VpnService.prepare(): ${e.message}")
        }.getOrNull()
    }

    fun reportPermissionDenied() {
        addLog(LogSeverity.WARNING, LogCategory.PERMISSION, "User denied Android VpnService permission request.")
        _runtimeState.update {
            it.copy(
                phase = ConnectionPhase.DISCONNECTED,
                isVpnPermissionGranted = false,
                lastError = "VPN permission was denied. Approve the system dialog to start the tunnel."
            )
        }
    }

    fun clearError() {
        _runtimeState.update {
            it.copy(
                lastError = null,
                phase = if (it.phase == ConnectionPhase.ERROR) ConnectionPhase.DISCONNECTED else it.phase
            )
        }
    }

    suspend fun connect(
        entity: TunnelEntity,
        dnsOverrideServers: String? = null,
        routingMode: RoutingMode = RoutingMode.FULL_TUNNEL,
        targetGamePackage: String? = null
    ): Result<Unit> {
        val currentHandle = activeTunnelHandle
        val currentState = _runtimeState.value
        if (currentState.phase == ConnectionPhase.CONNECTING) {
            return Result.success(Unit)
        }

        // Verify system VPN authorization before calling GoBackend.setState(UP)
        if (prepareVpnIntent() != null) {
            _runtimeState.update { it.copy(isVpnPermissionGranted = false) }
            val msg = "VPN authorization required."
            addLog(LogSeverity.WARNING, LogCategory.PERMISSION, msg)
            return Result.failure(IllegalStateException(msg))
        }

        // Tear down any previously active tunnel before starting the new one
        if (currentHandle != null && currentHandle.id != entity.id) {
            addLog(LogSeverity.INFO, LogCategory.VPN, "Switching active tunnel from '${currentHandle.name}' to '${entity.name}'.")
            disconnect()
        }

        val plainConfig = tunnelRepository.decryptConfig(entity).getOrElse { err ->
            val msg = err.message ?: "Unable to decrypt stored WireGuard configuration."
            addLog(LogSeverity.ERROR, LogCategory.CONFIG, "Decrypt failed for '${entity.name}': $msg")
            _runtimeState.update {
                it.copy(phase = ConnectionPhase.ERROR, lastError = msg)
            }
            return Result.failure(err)
        }

        val baseConfig = WgConfigHelper.parseConfig(plainConfig).getOrElse { err ->
            val msg = err.message ?: "Invalid WireGuard configuration."
            addLog(LogSeverity.ERROR, LogCategory.CONFIG, "Config parse failed for '${entity.name}': $msg")
            _runtimeState.update {
                it.copy(phase = ConnectionPhase.ERROR, lastError = msg)
            }
            return Result.failure(err)
        }

        val parsedConfig = WgConfigHelper.applySessionOverrides(
            baseConfig = baseConfig,
            dnsOverrideServers = dnsOverrideServers,
            routingMode = routingMode,
            targetGamePackage = targetGamePackage
        ).getOrElse { err ->
            val msg = err.message ?: "Failed to apply session routing/DNS options."
            addLog(LogSeverity.ERROR, LogCategory.CONFIG, msg)
            _runtimeState.update { it.copy(phase = ConnectionPhase.ERROR, lastError = msg) }
            return Result.failure(err)
        }

        if (!dnsOverrideServers.isNullOrBlank()) {
            addLog(LogSeverity.INFO, LogCategory.CONFIG, "Session DNS override active: $dnsOverrideServers")
        }
        if (routingMode == RoutingMode.CODM_ONLY && !targetGamePackage.isNullOrBlank()) {
            addLog(LogSeverity.INFO, LogCategory.VPN, "CODM split-tunnel active for package: $targetGamePackage")
        }

        val handle = ManagedTunnel(entity.id, entity.name) { tunnelId, tunnelName, newState ->
            handleTunnelStateChange(tunnelId, tunnelName, newState)
        }
        activeTunnelHandle = handle

        _runtimeState.update {
            it.copy(
                phase = ConnectionPhase.CONNECTING,
                activeTunnelId = entity.id,
                activeTunnelName = entity.name,
                lastError = null,
                isVpnPermissionGranted = true,
                throughputHistory = emptyList(),
                rxRateBytesPerSec = 0L,
                txRateBytesPerSec = 0L,
                totalRxBytes = 0L,
                totalTxBytes = 0L,
                latestHandshakeEpochMillis = 0L
            )
        }
        addLog(LogSeverity.INFO, LogCategory.VPN, "Bringing tunnel '${entity.name}' UP via GoBackend…")

        return withContext(Dispatchers.IO) {
            try {
                val resultState = backend.setState(handle, Tunnel.State.UP, parsedConfig)
                if (resultState == Tunnel.State.UP) {
                    val now = System.currentTimeMillis()
                    lastRxBytes = 0L
                    lastTxBytes = 0L
                    lastSampleTimeMillis = now
                    tunnelRepository.markConnected(entity.id)
                    preferencesRepository.setLastActiveTunnelId(entity.id)
                    _runtimeState.update {
                        it.copy(
                            phase = ConnectionPhase.CONNECTED,
                            activeTunnelId = entity.id,
                            activeTunnelName = entity.name,
                            connectedSinceMillis = now,
                            uptimeMillis = 0L,
                            lastError = null,
                            peerStats = parsedConfig.peers.map { peer ->
                                PeerTelemetry(
                                    publicKeyBase64 = peer.publicKey.toBase64(),
                                    endpoint = peer.endpoint.orElse(null)?.toString() ?: "—",
                                    allowedIps = peer.allowedIps.joinToString(", ") { it.toString() },
                                    persistentKeepalive = if (peer.persistentKeepalive.isPresent) peer.persistentKeepalive.get() else null,
                                    rxBytes = 0L,
                                    txBytes = 0L,
                                    latestHandshakeEpochMillis = 0L
                                )
                            }
                        )
                    }
                    addLog(LogSeverity.INFO, LogCategory.VPN, "Tunnel '${entity.name}' is UP (GoBackend v${runCatching { backend.version }.getOrDefault("?")}).")
                    startStatsPolling(handle, parsedConfig)
                    Result.success(Unit)
                } else {
                    stopStatsPolling()
                    _runtimeState.update {
                        it.copy(phase = ConnectionPhase.DISCONNECTED, activeTunnelId = null, activeTunnelName = null)
                    }
                    addLog(LogSeverity.WARNING, LogCategory.VPN, "Tunnel '${entity.name}' returned state $resultState.")
                    Result.failure(IllegalStateException("Tunnel did not enter UP state ($resultState)."))
                }
            } catch (e: BackendException) {
                val readable = mapBackendError(e)
                addLog(LogSeverity.ERROR, LogCategory.BACKEND, "GoBackend error for '${entity.name}': $readable")
                stopStatsPolling()
                activeTunnelHandle = null
                _runtimeState.update {
                    it.copy(
                        phase = ConnectionPhase.ERROR,
                        activeTunnelId = entity.id,
                        activeTunnelName = entity.name,
                        connectedSinceMillis = null,
                        lastError = readable
                    )
                }
                Result.failure(IllegalStateException(readable, e))
            } catch (e: Exception) {
                val readable = e.message ?: "Unexpected WireGuard backend error."
                addLog(LogSeverity.ERROR, LogCategory.BACKEND, "Failed to start '${entity.name}': $readable")
                stopStatsPolling()
                activeTunnelHandle = null
                _runtimeState.update {
                    it.copy(
                        phase = ConnectionPhase.ERROR,
                        activeTunnelId = entity.id,
                        activeTunnelName = entity.name,
                        connectedSinceMillis = null,
                        lastError = readable
                    )
                }
                Result.failure(e)
            }
        }
    }

    suspend fun disconnect(): Result<Unit> {
        val handle = activeTunnelHandle
        if (handle == null) {
            stopStatsPolling()
            _runtimeState.update {
                it.copy(
                    phase = ConnectionPhase.DISCONNECTED,
                    activeTunnelId = null,
                    activeTunnelName = null,
                    connectedSinceMillis = null,
                    uptimeMillis = 0L,
                    rxRateBytesPerSec = 0L,
                    txRateBytesPerSec = 0L,
                    lastError = null
                )
            }
            return Result.success(Unit)
        }

        _runtimeState.update { it.copy(phase = ConnectionPhase.DISCONNECTING) }
        addLog(LogSeverity.INFO, LogCategory.VPN, "Bringing tunnel '${handle.name}' DOWN…")

        return withContext(Dispatchers.IO) {
            try {
                backend.setState(handle, Tunnel.State.DOWN, null)
                addLog(LogSeverity.INFO, LogCategory.VPN, "Tunnel '${handle.name}' stopped.")
                Result.success(Unit)
            } catch (e: Exception) {
                val msg = (e as? BackendException)?.let { mapBackendError(it) } ?: e.message ?: "Error stopping tunnel."
                addLog(LogSeverity.ERROR, LogCategory.BACKEND, "Disconnect error: $msg")
                Result.failure(e)
            } finally {
                stopStatsPolling()
                activeTunnelHandle = null
                _runtimeState.update {
                    it.copy(
                        phase = ConnectionPhase.DISCONNECTED,
                        activeTunnelId = null,
                        activeTunnelName = null,
                        connectedSinceMillis = null,
                        uptimeMillis = 0L,
                        rxRateBytesPerSec = 0L,
                        txRateBytesPerSec = 0L
                    )
                }
            }
        }
    }

    private fun handleTunnelStateChange(tunnelId: Long, tunnelName: String, newState: Tunnel.State) {
        scope.launch {
            when (newState) {
                Tunnel.State.UP -> {
                    addLog(LogSeverity.INFO, LogCategory.VPN, "State callback: '$tunnelName' -> UP")
                }
                Tunnel.State.DOWN -> {
                    addLog(LogSeverity.INFO, LogCategory.VPN, "State callback: '$tunnelName' -> DOWN")
                    if (_runtimeState.value.activeTunnelId == tunnelId && _runtimeState.value.phase != ConnectionPhase.DISCONNECTING) {
                        stopStatsPolling()
                        activeTunnelHandle = null
                        _runtimeState.update {
                            it.copy(
                                phase = ConnectionPhase.DISCONNECTED,
                                activeTunnelId = null,
                                activeTunnelName = null,
                                connectedSinceMillis = null,
                                uptimeMillis = 0L,
                                rxRateBytesPerSec = 0L,
                                txRateBytesPerSec = 0L
                            )
                        }
                    }
                }
                Tunnel.State.TOGGLE -> Unit
            }
        }
    }

    private fun startStatsPolling(handle: ManagedTunnel, config: com.wireguard.config.Config) {
        stopStatsPolling()
        statsPollingJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    val stats = backend.getStatistics(handle)
                    val now = System.currentTimeMillis()
                    val totalRx = stats.totalRx()
                    val totalTx = stats.totalTx()
                    val dtSec = ((now - lastSampleTimeMillis).coerceAtLeast(250L)) / 1000.0
                    val rxRate = if (totalRx >= lastRxBytes) ((totalRx - lastRxBytes) / dtSec).toLong() else 0L
                    val txRate = if (totalTx >= lastTxBytes) ((totalTx - lastTxBytes) / dtSec).toLong() else 0L

                    lastRxBytes = totalRx
                    lastTxBytes = totalTx
                    lastSampleTimeMillis = now

                    var latestHandshake = 0L
                    val perPeer = config.peers.map { peer ->
                        val key = peer.publicKey
                        val pStats = stats.peer(key)
                        val rx = pStats?.rxBytes() ?: 0L
                        val tx = pStats?.txBytes() ?: 0L
                        val hs = pStats?.latestHandshakeEpochMillis() ?: 0L
                        if (hs > latestHandshake) latestHandshake = hs
                        PeerTelemetry(
                            publicKeyBase64 = key.toBase64(),
                            endpoint = peer.endpoint.orElse(null)?.toString() ?: "—",
                            allowedIps = peer.allowedIps.joinToString(", ") { it.toString() },
                            persistentKeepalive = if (peer.persistentKeepalive.isPresent) peer.persistentKeepalive.get() else null,
                            rxBytes = rx,
                            txBytes = tx,
                            latestHandshakeEpochMillis = hs
                        )
                    }

                    _runtimeState.update { prev ->
                        val updatedHistory = (prev.throughputHistory + ThroughputSample(rxRate, txRate))
                            .takeLast(MAX_HISTORY_SAMPLES)
                        val uptime = prev.connectedSinceMillis?.let { (now - it).coerceAtLeast(0L) } ?: 0L
                        prev.copy(
                            uptimeMillis = uptime,
                            totalRxBytes = totalRx,
                            totalTxBytes = totalTx,
                            rxRateBytesPerSec = rxRate,
                            txRateBytesPerSec = txRate,
                            latestHandshakeEpochMillis = latestHandshake,
                            peerStats = perPeer,
                            throughputHistory = updatedHistory
                        )
                    }
                } catch (e: Exception) {
                    addLog(LogSeverity.WARNING, LogCategory.BACKEND, "Stats poll error: ${e.message}")
                }
                delay(1000L)
            }
        }
    }

    private fun stopStatsPolling() {
        statsPollingJob?.cancel()
        statsPollingJob = null
    }

    private fun mapBackendError(e: BackendException): String {
        val reasonText = when (e.reason) {
            BackendException.Reason.VPN_NOT_AUTHORIZED -> "Android VPN permission is not authorized."
            BackendException.Reason.DNS_RESOLUTION_FAILURE -> "DNS resolution failed for one or more peer endpoints."
            BackendException.Reason.UNABLE_TO_START_VPN -> "Android VpnService could not start the tunnel interface."
            BackendException.Reason.TUNNEL_MISSING_CONFIG -> "Tunnel configuration is missing."
            BackendException.Reason.GO_ACTIVATION_ERROR_CODE -> "wireguard-go returned an activation error code."
            else -> e.reason.name.replace('_', ' ').lowercase()
        }
        return if (e.format.isNotEmpty()) {
            "$reasonText (${e.format.joinToString(", ")})"
        } else {
            reasonText
        }
    }

    fun addLog(severity: LogSeverity, category: LogCategory, message: String) {
        val safeMessage = LogRedactor.redact(message)
        _logs.update { current ->
            (current + LogEntry(severity = severity, category = category, message = safeMessage))
                .takeLast(MAX_LOG_ENTRIES)
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
        addLog(LogSeverity.INFO, LogCategory.SYSTEM, "Diagnostic log cleared.")
    }

    fun formatLogsAsText(): String {
        val formatter = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
        return _logs.value.joinToString("\n") { entry ->
            "${formatter.format(java.util.Date(entry.timestampMillis))} [${entry.severity.name}/${entry.category.name}] ${entry.message}"
        }
    }

    companion object {
        private const val MAX_HISTORY_SAMPLES = 30
        private const val MAX_LOG_ENTRIES = 250
    }
}

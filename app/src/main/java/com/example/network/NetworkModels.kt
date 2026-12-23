package com.example.network

enum class StabilityLevel(val label: String) {
    IDLE("Idle"),
    PROBING("Measuring"),
    OPTIMAL("Optimal"),
    GOOD("Stable"),
    UNSTABLE("Unstable"),
    POOR("High Loss")
}

enum class NetworkTransport(val label: String) {
    WIFI("Wi-Fi"),
    CELLULAR("Cellular"),
    ETHERNET("Ethernet"),
    OTHER("Online"),
    OFFLINE("Offline")
}

data class ProbeSample(
    val timestampMillis: Long,
    val rttMs: Double?,
    val method: String
)

data class TelemetrySnapshot(
    val label: String,
    val avgPingMs: Double?,
    val jitterMs: Double?,
    val packetLossPercent: Double,
    val probeTarget: String,
    val sampleCount: Int,
    val capturedAtMillis: Long = System.currentTimeMillis()
)

data class NetworkEnvironment(
    val transport: NetworkTransport = NetworkTransport.OFFLINE,
    val isConnected: Boolean = false,
    val isVpnActive: Boolean = false,
    val isMetered: Boolean = false,
    val systemDnsServers: List<String> = emptyList()
)

data class SpeedTestState(
    val isRunning: Boolean = false,
    val stage: String = "Ready",
    val progress: Float = 0f,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val serverLabel: String = "speed.cloudflare.com",
    val errorMessage: String? = null,
    val lastCompletedAtMillis: Long? = null
)

data class NetworkTelemetryState(
    val environment: NetworkEnvironment = NetworkEnvironment(),
    val isProbing: Boolean = false,
    val activeProbeTarget: String = "1.1.1.1:443",
    val probeMethod: String = "TCP RTT",
    val currentPingMs: Double? = null,
    val averagePingMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercent: Double = 0.0,
    val stabilityLevel: StabilityLevel = StabilityLevel.IDLE,
    val pingHistory: List<ProbeSample> = emptyList(),
    val baselineSnapshot: TelemetrySnapshot? = null,
    val vpnSnapshot: TelemetrySnapshot? = null,
    val speedTest: SpeedTestState = SpeedTestState()
)

object TelemetryMath {
    /**
     * Computes mean absolute inter-packet delay variation (RFC 3550-style jitter estimate) in ms.
     */
    fun calculateJitterMs(samples: List<Double>): Double? {
        if (samples.size < 2) return null
        var sumDiff = 0.0
        for (i in 1 until samples.size) {
            sumDiff += kotlin.math.abs(samples[i] - samples[i - 1])
        }
        return sumDiff / (samples.size - 1)
    }

    /**
     * Computes packet loss percentage from nullable RTT sample list (null = timeout/failure).
     */
    fun calculatePacketLossPercent(samples: List<ProbeSample>): Double {
        if (samples.isEmpty()) return 0.0
        val lost = samples.count { it.rttMs == null }
        return (lost.toDouble() / samples.size.toDouble()) * 100.0
    }

    /**
     * Classifies connection stability strictly from measured ping, jitter, and packet loss.
     */
    fun evaluateStability(
        sampleCount: Int,
        avgPingMs: Double?,
        jitterMs: Double?,
        packetLossPercent: Double
    ): StabilityLevel {
        if (sampleCount == 0) return StabilityLevel.IDLE
        if (sampleCount < 2 && avgPingMs == null) return StabilityLevel.PROBING
        if (packetLossPercent >= 15.0 || avgPingMs == null || avgPingMs >= 160.0) {
            return StabilityLevel.POOR
        }
        val j = jitterMs ?: 0.0
        return when {
            packetLossPercent >= 5.0 || j >= 30.0 || avgPingMs >= 95.0 -> StabilityLevel.UNSTABLE
            packetLossPercent == 0.0 && j < 12.0 && avgPingMs < 55.0 -> StabilityLevel.OPTIMAL
            else -> StabilityLevel.GOOD
        }
    }
}

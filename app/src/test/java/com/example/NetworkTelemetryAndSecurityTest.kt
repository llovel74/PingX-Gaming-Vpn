package com.example

import com.example.data.RoutingMode
import com.example.network.ProbeSample
import com.example.network.StabilityLevel
import com.example.network.TelemetryMath
import com.example.wireguard.LogRedactor
import com.example.wireguard.PeerDraft
import com.example.wireguard.TunnelDraft
import com.example.wireguard.WgConfigHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkTelemetryAndSecurityTest {

    @Test
    fun jitterCalculation_matchesMeanAbsoluteDelta() {
        val jitter = TelemetryMath.calculateJitterMs(listOf(20.0, 26.0, 22.0, 30.0))
        // deltas: |26-20|=6, |22-26|=4, |30-22|=8 -> average = 6.0
        assertEquals(6.0, jitter!!, 0.001)
    }

    @Test
    fun packetLossCalculation_countsNullSamplesAccurately() {
        val samples = listOf(
            ProbeSample(1L, 25.0, "TCP:443"),
            ProbeSample(2L, null, "TCP:443"),
            ProbeSample(3L, 30.0, "TCP:443"),
            ProbeSample(4L, null, "TCP:443")
        )
        assertEquals(50.0, TelemetryMath.calculatePacketLossPercent(samples), 0.001)
    }

    @Test
    fun stabilityEvaluation_classifiesOptimalAndPoorCorrectly() {
        assertEquals(
            StabilityLevel.OPTIMAL,
            TelemetryMath.evaluateStability(sampleCount = 5, avgPingMs = 32.0, jitterMs = 4.0, packetLossPercent = 0.0)
        )
        assertEquals(
            StabilityLevel.UNSTABLE,
            TelemetryMath.evaluateStability(sampleCount = 5, avgPingMs = 105.0, jitterMs = 15.0, packetLossPercent = 0.0)
        )
        assertEquals(
            StabilityLevel.POOR,
            TelemetryMath.evaluateStability(sampleCount = 5, avgPingMs = 45.0, jitterMs = 5.0, packetLossPercent = 20.0)
        )
    }

    @Test
    fun logRedactor_scrubsPrivateAndPresharedKeys() {
        val (privKey, pubKey) = WgConfigHelper.generateKeyPair()
        val raw = "Failed parse: PrivateKey = $privKey and key $pubKey"
        val redacted = LogRedactor.redact(raw)
        assertFalse(redacted.contains(privKey))
        assertTrue(redacted.contains("[REDACTED]"))
        assertTrue(redacted.contains("[REDACTED_KEY]"))
    }

    @Test
    fun applySessionOverrides_setsDnsAndCodmSplitTunnelWithoutMutatingOriginal() {
        val (clientPriv, _) = WgConfigHelper.generateKeyPair()
        val (_, serverPub) = WgConfigHelper.generateKeyPair()
        val baseConfig = WgConfigHelper.draftToConfig(
            TunnelDraft(
                name = "codm-test",
                privateKey = clientPriv,
                addresses = "10.9.0.2/32",
                dnsServers = "9.9.9.9",
                peers = listOf(
                    PeerDraft(
                        publicKey = serverPub,
                        endpoint = "198.51.100.20:51820",
                        allowedIps = "0.0.0.0/0, ::/0"
                    )
                )
            )
        ).getOrThrow()

        val overridden = WgConfigHelper.applySessionOverrides(
            baseConfig = baseConfig,
            dnsOverrideServers = "1.1.1.1, 1.0.0.1",
            routingMode = RoutingMode.CODM_ONLY,
            targetGamePackage = "com.activision.callofduty.shooter"
        ).getOrThrow()

        // Original stays untouched
        assertEquals(listOf("9.9.9.9"), baseConfig.`interface`.dnsServers.map { it.hostAddress })
        assertTrue(baseConfig.`interface`.includedApplications.isEmpty())

        // Override copy contains DNS override and CODM package inclusion
        assertEquals(listOf("1.1.1.1", "1.0.0.1"), overridden.`interface`.dnsServers.map { it.hostAddress })
        assertTrue(overridden.`interface`.includedApplications.contains("com.activision.callofduty.shooter"))
    }

    @Test
    fun extractEndpointHost_handlesIpv4AndIpv6() {
        assertEquals("198.51.100.20", WgConfigHelper.extractEndpointHost("198.51.100.20:51820"))
        assertEquals("2001:db8::1", WgConfigHelper.extractEndpointHost("[2001:db8::1]:51820 (+1)"))
    }
}

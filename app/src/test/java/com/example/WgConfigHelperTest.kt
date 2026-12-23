package com.example

import com.example.wireguard.PeerDraft
import com.example.wireguard.TunnelDraft
import com.example.wireguard.WgConfigHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WgConfigHelperTest {
    @Test
    fun generateKeyPair_derivesMatchingPublicKey() {
        val (priv, pub) = WgConfigHelper.generateKeyPair()
        assertEquals(44, priv.length)
        assertEquals(44, pub.length)
        assertNotEquals(priv, pub)
        assertEquals(pub, WgConfigHelper.derivePublicKey(priv))
    }

    @Test
    fun generatePresharedKey_isValidBase64Length() {
        val psk = WgConfigHelper.generatePresharedKey()
        assertEquals(44, psk.length)
    }

    @Test
    fun draftToConfig_andRoundTripParse_succeeds() {
        val (clientPriv, _) = WgConfigHelper.generateKeyPair()
        val (_, serverPub) = WgConfigHelper.generateKeyPair()
        val psk = WgConfigHelper.generatePresharedKey()

        val draft = TunnelDraft(
            name = "office-gw",
            privateKey = clientPriv,
            addresses = "10.8.0.2/32",
            dnsServers = "1.1.1.1, 1.0.0.1",
            mtu = "1420",
            peers = listOf(
                PeerDraft(
                    publicKey = serverPub,
                    presharedKey = psk,
                    endpoint = "198.51.100.10:51820",
                    allowedIps = "0.0.0.0/0, ::/0",
                    persistentKeepalive = "25"
                )
            )
        )

        val config = WgConfigHelper.draftToConfig(draft).getOrThrow()
        val wgQuick = config.toWgQuickString()
        val reparsed = WgConfigHelper.parseConfig(wgQuick).getOrThrow()
        val summary = WgConfigHelper.extractSummary(reparsed)

        assertEquals(1, summary.peerCount)
        assertEquals("198.51.100.10:51820", summary.endpointSummary)
        assertEquals(1420, summary.mtu)
        assertEquals("10.8.0.2/32", summary.addressSummary)
    }

    @Test
    fun parseConfig_withoutPeer_fails() {
        val (clientPriv, _) = WgConfigHelper.generateKeyPair()
        val badConf = """
            [Interface]
            PrivateKey = $clientPriv
            Address = 10.0.0.2/32
        """.trimIndent()
        val result = WgConfigHelper.parseConfig(badConf)
        assertTrue(result.isFailure)
    }

    @Test
    fun formatters_produceExpectedUnits() {
        assertEquals("0 B", WgConfigHelper.formatBytes(0L))
        assertEquals("1.0 KiB", WgConfigHelper.formatBytes(1024L))
        assertEquals("02:05", WgConfigHelper.formatDuration(125_000L))
        assertEquals("01:02:03", WgConfigHelper.formatDuration(3723_000L))
    }
}

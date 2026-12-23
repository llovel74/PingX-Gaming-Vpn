package com.example.wireguard

import com.example.data.RoutingMode
import com.wireguard.config.BadConfigException
import com.wireguard.config.Config
import com.wireguard.config.InetEndpoint
import com.wireguard.config.InetNetwork
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyFormatException
import com.wireguard.crypto.KeyPair
import java.io.BufferedReader
import java.io.StringReader
import java.net.InetAddress
import java.security.SecureRandom
import java.util.Locale

data class ConfigSummary(
    val publicKey: String,
    val addressSummary: String,
    val endpointSummary: String,
    val dnsSummary: String,
    val mtu: Int?,
    val peerCount: Int
)

data class PeerDraft(
    val id: String = java.util.UUID.randomUUID().toString(),
    val publicKey: String = "",
    val presharedKey: String = "",
    val endpoint: String = "",
    val allowedIps: String = "0.0.0.0/0, ::/0",
    val persistentKeepalive: String = "25"
)

data class TunnelDraft(
    val name: String = "",
    val privateKey: String = "",
    val addresses: String = "10.0.0.2/32",
    val dnsServers: String = "1.1.1.1, 1.0.0.1",
    val mtu: String = "1420",
    val listenPort: String = "",
    val excludedApps: String = "",
    val peers: List<PeerDraft> = listOf(PeerDraft())
) {
    val derivedPublicKey: String
        get() = WgConfigHelper.derivePublicKey(privateKey) ?: ""
}

object WgConfigHelper {
    private val secureRandom = SecureRandom()

    /**
     * Generates a genuine Curve25519 WireGuard keypair using the official WireGuard crypto library.
     */
    fun generateKeyPair(): Pair<String, String> {
        val kp = KeyPair()
        return kp.privateKey.toBase64() to kp.publicKey.toBase64()
    }

    /**
     * Generates a cryptographically secure 32-byte WireGuard PresharedKey encoded in Base64.
     */
    fun generatePresharedKey(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Key.fromBytes(bytes).toBase64()
    }

    fun derivePublicKey(privateKeyBase64: String): String? {
        val trimmed = privateKeyBase64.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val privKey = Key.fromBase64(trimmed)
            KeyPair(privKey).publicKey.toBase64()
        }.getOrNull()
    }

    fun sanitizeTunnelName(raw: String): String {
        // WireGuard interface names work best with alphanumerics, _, -, =, + and max 15 chars on kernel,
        // GoBackend allows friendly names too; trim whitespace and strip .conf suffix.
        return raw.trim()
            .removeSuffix(".conf")
            .removeSuffix(".CONF")
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .trim()
            .take(32)
    }

    /**
     * Parses a wg-quick formatted configuration string using the official WireGuard Config parser.
     */
    fun parseConfig(wgQuickText: String): Result<Config> {
        return try {
            val config = BufferedReader(StringReader(wgQuickText.trim())).use { reader ->
                Config.parse(reader)
            }
            if (config.peers.isEmpty()) {
                Result.failure(IllegalArgumentException("Configuration must include at least one [Peer] section."))
            } else {
                Result.success(config)
            }
        } catch (e: BadConfigException) {
            Result.failure(
                IllegalArgumentException(
                    "Invalid [${e.section.name}] field '${e.location.name}': ${e.reason.name.replace('_', ' ').lowercase(Locale.ROOT)}"
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException(e.message ?: "Unable to parse WireGuard configuration."))
        }
    }

    fun extractSummary(config: Config): ConfigSummary {
        val iface = config.`interface`
        val addresses = iface.addresses.joinToString(", ") { it.toString() }.ifBlank { "—" }
        val dns = iface.dnsServers.joinToString(", ") { it.hostAddress ?: "" }
            .trim(',', ' ')
            .ifBlank { "None" }
        val endpoints = config.peers.mapNotNull { it.endpoint.orElse(null)?.toString() }
        val endpointSummary = when {
            endpoints.isEmpty() -> "No endpoint"
            endpoints.size == 1 -> endpoints.first()
            else -> "${endpoints.first()} (+${endpoints.size - 1})"
        }
        return ConfigSummary(
            publicKey = iface.keyPair.publicKey.toBase64(),
            addressSummary = addresses,
            endpointSummary = endpointSummary,
            dnsSummary = dns,
            mtu = if (iface.mtu.isPresent) iface.mtu.get() else null,
            peerCount = config.peers.size
        )
    }

    fun configToDraft(name: String, config: Config): TunnelDraft {
        val iface = config.`interface`
        val peers = config.peers.map { peer ->
            PeerDraft(
                publicKey = peer.publicKey.toBase64(),
                presharedKey = peer.preSharedKey.orElse(null)?.toBase64() ?: "",
                endpoint = peer.endpoint.orElse(null)?.toString() ?: "",
                allowedIps = peer.allowedIps.joinToString(", ") { it.toString() },
                persistentKeepalive = if (peer.persistentKeepalive.isPresent) {
                    peer.persistentKeepalive.get().toString()
                } else ""
            )
        }
        return TunnelDraft(
            name = name,
            privateKey = iface.keyPair.privateKey.toBase64(),
            addresses = iface.addresses.joinToString(", ") { it.toString() },
            dnsServers = iface.dnsServers.joinToString(", ") { it.hostAddress ?: "" },
            mtu = if (iface.mtu.isPresent) iface.mtu.get().toString() else "",
            listenPort = if (iface.listenPort.isPresent) iface.listenPort.get().toString() else "",
            excludedApps = iface.excludedApplications.joinToString(", "),
            peers = peers.ifEmpty { listOf(PeerDraft()) }
        )
    }

    fun draftToConfig(draft: TunnelDraft): Result<Config> {
        return try {
            val ifaceBuilder = Interface.Builder()
            val privKeyText = draft.privateKey.trim()
            if (privKeyText.isEmpty()) {
                return Result.failure(IllegalArgumentException("Interface PrivateKey is required."))
            }
            val privateKey = try {
                Key.fromBase64(privKeyText)
            } catch (_: KeyFormatException) {
                return Result.failure(IllegalArgumentException("Interface PrivateKey is not a valid 32-byte Base64 key."))
            }
            ifaceBuilder.parsePrivateKey(privateKey.toBase64())

            val addressTokens = splitList(draft.addresses)
            if (addressTokens.isEmpty()) {
                return Result.failure(IllegalArgumentException("At least one Interface Address CIDR is required (e.g. 10.0.0.2/32)."))
            }
            addressTokens.forEach { addr ->
                ifaceBuilder.addAddress(InetNetwork.parse(addr))
            }

            splitList(draft.dnsServers).forEach { dns ->
                ifaceBuilder.addDnsServer(InetAddress.getByName(dns))
            }

            draft.mtu.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                val mtuVal = raw.toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("MTU must be a number between 1280 and 1500."))
                ifaceBuilder.setMtu(mtuVal)
            }

            draft.listenPort.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                val port = raw.toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("ListenPort must be between 1 and 65535."))
                ifaceBuilder.setListenPort(port)
            }

            splitList(draft.excludedApps).forEach { pkg ->
                ifaceBuilder.excludeApplication(pkg)
            }

            val configBuilder = Config.Builder()
            configBuilder.setInterface(ifaceBuilder.build())

            if (draft.peers.isEmpty()) {
                return Result.failure(IllegalArgumentException("Add at least one peer."))
            }
            draft.peers.forEachIndexed { index, peerDraft ->
                val label = "Peer ${index + 1}"
                val peerBuilder = Peer.Builder()
                val pubKey = peerDraft.publicKey.trim()
                if (pubKey.isEmpty()) {
                    return Result.failure(IllegalArgumentException("$label PublicKey is required."))
                }
                peerBuilder.setPublicKey(Key.fromBase64(pubKey))

                peerDraft.presharedKey.trim().takeIf { it.isNotEmpty() }?.let { psk ->
                    peerBuilder.setPreSharedKey(Key.fromBase64(psk))
                }

                peerDraft.endpoint.trim().takeIf { it.isNotEmpty() }?.let { ep ->
                    peerBuilder.setEndpoint(InetEndpoint.parse(ep))
                }

                val allowedTokens = splitList(peerDraft.allowedIps)
                if (allowedTokens.isEmpty()) {
                    return Result.failure(IllegalArgumentException("$label AllowedIPs cannot be empty (e.g. 0.0.0.0/0, ::/0)."))
                }
                allowedTokens.forEach { cidr ->
                    peerBuilder.addAllowedIp(InetNetwork.parse(cidr))
                }

                peerDraft.persistentKeepalive.trim().takeIf { it.isNotEmpty() }?.let { ka ->
                    val seconds = ka.toIntOrNull()
                        ?: return Result.failure(IllegalArgumentException("$label PersistentKeepalive must be an integer."))
                    peerBuilder.setPersistentKeepalive(seconds)
                }

                configBuilder.addPeer(peerBuilder.build())
            }

            Result.success(configBuilder.build())
        } catch (e: BadConfigException) {
            Result.failure(
                IllegalArgumentException(
                    "Invalid [${e.section.name}] field '${e.location.name}': ${e.reason.name.replace('_', ' ').lowercase(Locale.ROOT)}"
                )
            )
        } catch (e: KeyFormatException) {
            Result.failure(IllegalArgumentException("Invalid WireGuard Base64 key format (expected 44 characters)."))
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException(e.message ?: "Configuration validation failed."))
        }
    }

    private fun splitList(raw: String): List<String> =
        raw.split(',', ';', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun maskKey(key: String, redact: Boolean): String {
        if (!redact || key.length < 12) return key
        return "${key.take(6)}••••••••••••••••••••••••${key.takeLast(6)}"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        val tb = gb * 1024.0
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < mb -> String.format(Locale.US, "%.1f KiB", bytes / kb)
            bytes < gb -> String.format(Locale.US, "%.2f MiB", bytes / mb)
            bytes < tb -> String.format(Locale.US, "%.2f GiB", bytes / gb)
            else -> String.format(Locale.US, "%.2f TiB", bytes / tb)
        }
    }

    fun formatRate(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatDuration(elapsedMillis: Long): String {
        val totalSeconds = (elapsedMillis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatHandshakeAge(handshakeEpochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (handshakeEpochMillis <= 0L) return "Awaiting handshake"
        val diffSec = ((nowMillis - handshakeEpochMillis) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 5L -> "Just now"
            diffSec < 60L -> "${diffSec}s ago"
            diffSec < 3600L -> "${diffSec / 60L}m ${diffSec % 60L}s ago"
            else -> "${diffSec / 3600L}h ${(diffSec % 3600L) / 60L}m ago"
        }
    }

    fun formatMs(ms: Double?): String {
        if (ms == null) return "—"
        return if (ms < 10.0) String.format(Locale.US, "%.1f ms", ms)
        else String.format(Locale.US, "%.0f ms", ms)
    }

    fun extractEndpointHost(endpointSummary: String): String? {
        val cleaned = endpointSummary.substringBefore(" (").trim()
        if (cleaned.isEmpty() || cleaned.equals("No endpoint", ignoreCase = true)) return null
        return if (cleaned.startsWith("[")) {
            cleaned.substringAfter("[").substringBefore("]").takeIf { it.isNotBlank() }
        } else {
            cleaned.substringBeforeLast(":").takeIf { it.isNotBlank() }
        }
    }

    /**
     * Produces a runtime Config copy applying optional session DNS override and CODM-only
     * split tunneling without mutating the user's original stored .conf file.
     */
    fun applySessionOverrides(
        baseConfig: Config,
        dnsOverrideServers: String?,
        routingMode: RoutingMode,
        targetGamePackage: String?
    ): Result<Config> {
        val needsDns = !dnsOverrideServers.isNullOrBlank()
        val needsSplit = routingMode == RoutingMode.CODM_ONLY && !targetGamePackage.isNullOrBlank()
        if (!needsDns && !needsSplit) return Result.success(baseConfig)

        return try {
            val srcIface = baseConfig.`interface`
            val ifaceBuilder = Interface.Builder()
            ifaceBuilder.parsePrivateKey(srcIface.keyPair.privateKey.toBase64())
            srcIface.addresses.forEach { ifaceBuilder.addAddress(it) }
            srcIface.dnsSearchDomains.forEach { ifaceBuilder.addDnsSearchDomain(it) }
            if (srcIface.mtu.isPresent) ifaceBuilder.setMtu(srcIface.mtu.get())
            if (srcIface.listenPort.isPresent) ifaceBuilder.setListenPort(srcIface.listenPort.get())

            if (needsDns) {
                splitList(dnsOverrideServers!!).forEach { dns ->
                    ifaceBuilder.addDnsServer(InetAddress.getByName(dns))
                }
            } else {
                srcIface.dnsServers.forEach { ifaceBuilder.addDnsServer(it) }
            }

            if (needsSplit) {
                // In WireGuard Android, includeApplications and excludeApplications are mutually exclusive.
                ifaceBuilder.includeApplication(targetGamePackage!!.trim())
            } else {
                srcIface.excludedApplications.forEach { ifaceBuilder.excludeApplication(it) }
                srcIface.includedApplications.forEach { ifaceBuilder.includeApplication(it) }
            }

            val configBuilder = Config.Builder()
            configBuilder.setInterface(ifaceBuilder.build())
            baseConfig.peers.forEach { configBuilder.addPeer(it) }
            Result.success(configBuilder.build())
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Failed to apply session override: ${e.message}", e))
        }
    }
}

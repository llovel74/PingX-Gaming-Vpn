package com.example.data

import com.example.security.ConfigCrypto
import com.example.wireguard.WgConfigHelper
import kotlinx.coroutines.flow.Flow

/**
 * Abstracts Room storage while encrypting every WireGuard config payload using Android Keystore AES-256-GCM.
 */
class TunnelRepository(
    private val tunnelDao: TunnelDao,
    private val configCrypto: ConfigCrypto
) {
    val allTunnels: Flow<List<TunnelEntity>> = tunnelDao.observeAll()

    fun observeTunnel(id: Long): Flow<TunnelEntity?> = tunnelDao.observeById(id)

    suspend fun getTunnelById(id: Long): TunnelEntity? = tunnelDao.getById(id)

    suspend fun getTunnelByName(name: String): TunnelEntity? = tunnelDao.getByName(name)

    fun decryptConfig(entity: TunnelEntity): Result<String> {
        return runCatching { configCrypto.decrypt(entity.wgQuickConfig) }
    }

    suspend fun saveTunnel(
        existingId: Long?,
        rawName: String,
        wgQuickConfig: String
    ): Result<TunnelEntity> {
        val cleanName = WgConfigHelper.sanitizeTunnelName(rawName)
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Tunnel name cannot be empty."))
        }
        val parseResult = WgConfigHelper.parseConfig(wgQuickConfig)
        val config = parseResult.getOrElse { return Result.failure(it) }
        val canonicalText = config.toWgQuickString()
        val encryptedText = runCatching { configCrypto.encrypt(canonicalText) }
            .getOrElse { return Result.failure(IllegalStateException("Failed to encrypt tunnel config securely.", it)) }
        val summary = WgConfigHelper.extractSummary(config)
        val now = System.currentTimeMillis()

        val duplicate = tunnelDao.getByName(cleanName)
        if (duplicate != null && duplicate.id != existingId) {
            return Result.failure(IllegalArgumentException("A tunnel named \"$cleanName\" already exists."))
        }

        return runCatching {
            if (existingId != null && existingId > 0L) {
                val previous = tunnelDao.getById(existingId)
                val updated = TunnelEntity(
                    id = existingId,
                    name = cleanName,
                    wgQuickConfig = encryptedText,
                    publicKey = summary.publicKey,
                    addressSummary = summary.addressSummary,
                    endpointSummary = summary.endpointSummary,
                    dnsSummary = summary.dnsSummary,
                    mtu = summary.mtu,
                    peerCount = summary.peerCount,
                    lastConnectedAt = previous?.lastConnectedAt,
                    createdAt = previous?.createdAt ?: now,
                    updatedAt = now
                )
                tunnelDao.update(updated)
                updated
            } else {
                val created = TunnelEntity(
                    name = cleanName,
                    wgQuickConfig = encryptedText,
                    publicKey = summary.publicKey,
                    addressSummary = summary.addressSummary,
                    endpointSummary = summary.endpointSummary,
                    dnsSummary = summary.dnsSummary,
                    mtu = summary.mtu,
                    peerCount = summary.peerCount,
                    createdAt = now,
                    updatedAt = now
                )
                val id = tunnelDao.insert(created)
                created.copy(id = id)
            }
        }
    }

    suspend fun deleteTunnel(id: Long) {
        tunnelDao.deleteById(id)
    }

    suspend fun markConnected(id: Long) {
        tunnelDao.updateLastConnected(id, System.currentTimeMillis())
    }
}

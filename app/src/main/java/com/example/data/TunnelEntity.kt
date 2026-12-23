package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tunnels",
    indices = [Index(value = ["name"], unique = true)]
)
data class TunnelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    /**
     * Encrypted with Android Keystore AES-256-GCM at rest ("ENC:v1:<iv>:<ciphertext>").
     * Never logged or exported unless the user explicitly taps Export .conf or Reveal PrivateKey.
     */
    val wgQuickConfig: String,
    val publicKey: String,
    val addressSummary: String,
    val endpointSummary: String,
    val dnsSummary: String,
    val mtu: Int?,
    val peerCount: Int,
    val lastConnectedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

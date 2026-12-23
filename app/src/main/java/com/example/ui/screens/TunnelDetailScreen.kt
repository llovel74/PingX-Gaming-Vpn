package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.TunnelEntity
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.KeyDisplayRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.MonoFontFamily
import com.example.wireguard.ConnectionPhase
import com.example.wireguard.TunnelRuntimeState
import com.example.wireguard.WgConfigHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunnelDetailScreen(
    tunnel: TunnelEntity?,
    decryptedConfig: String?,
    runtime: TunnelRuntimeState,
    redactKeysByDefault: Boolean,
    onBack: () -> Unit,
    onToggleTunnel: (TunnelEntity) -> Unit,
    onEditTunnel: (Long) -> Unit,
    onExportTunnel: (TunnelEntity) -> Unit,
    onDeleteTunnel: (TunnelEntity) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = AegisTheme.semantic
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = tunnel?.name ?: "Tunnel Detail",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (tunnel != null) {
                        IconButton(
                            onClick = { onExportTunnel(tunnel) },
                            modifier = Modifier.testTag("detail_export_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = "Export .conf")
                        }
                        IconButton(
                            onClick = { onEditTunnel(tunnel.id) },
                            modifier = Modifier.testTag("detail_edit_button")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit tunnel")
                        }
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("detail_delete_button")
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete tunnel",
                                tint = semantic.error
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (tunnel == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Tunnel not found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }

        val parsedConfig = remember(decryptedConfig) {
            decryptedConfig?.let { WgConfigHelper.parseConfig(it).getOrNull() }
        }
        val isThisActive = runtime.activeTunnelId == tunnel.id &&
            (runtime.phase == ConnectionPhase.CONNECTED || runtime.phase == ConnectionPhase.CONNECTING)
        val effectivePhase = if (runtime.activeTunnelId == tunnel.id) runtime.phase else ConnectionPhase.DISCONNECTED

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    GlassSurfaceCard(
                        borderColor = if (effectivePhase == ConnectionPhase.CONNECTED) {
                            semantic.connected.copy(alpha = 0.6f)
                        } else semantic.borderSubtle
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Tunnel Status",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                StatusPill(phase = effectivePhase)
                            }
                            if (effectivePhase == ConnectionPhase.CONNECTED) {
                                Text(
                                    text = WgConfigHelper.formatDuration(runtime.uptimeMillis),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                    color = semantic.connected
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onToggleTunnel(tunnel) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("detail_toggle_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isThisActive) semantic.errorContainer else MaterialTheme.colorScheme.primary,
                                    contentColor = if (isThisActive) semantic.error else MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (isThisActive) "Disconnect" else "Activate Tunnel")
                            }
                            OutlinedButton(
                                onClick = { onExportTunnel(tunnel) },
                                border = BorderStroke(1.dp, semantic.borderSubtle)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(".conf")
                            }
                        }
                    }
                }

                // Interface details
                item {
                    SectionHeader("Interface")
                    GlassSurfaceCard {
                        parsedConfig?.let { cfg ->
                            val iface = cfg.`interface`
                            KeyDisplayRow(
                                label = "Public Key",
                                value = iface.keyPair.publicKey.toBase64(),
                                defaultMasked = false,
                                onCopied = onShowMessage,
                                allowRevealToggle = false
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = semantic.borderSubtle)
                            KeyDisplayRow(
                                label = "Private Key",
                                value = iface.keyPair.privateKey.toBase64(),
                                defaultMasked = redactKeysByDefault,
                                onCopied = onShowMessage,
                                allowRevealToggle = true
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = semantic.borderSubtle)
                            DetailKV("Addresses", tunnel.addressSummary)
                            DetailKV("DNS Servers", tunnel.dnsSummary)
                            DetailKV("MTU", tunnel.mtu?.toString() ?: "Default (1420)")
                            if (iface.listenPort.isPresent) {
                                DetailKV("Listen Port", iface.listenPort.get().toString())
                            }
                            if (iface.excludedApplications.isNotEmpty()) {
                                DetailKV("Excluded Apps", iface.excludedApplications.joinToString(", "))
                            }
                        } ?: Text(
                            text = "Unable to parse saved config.",
                            color = semantic.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                // Peers section with live GoBackend stats
                item {
                    SectionHeader("Peers (${parsedConfig?.peers?.size ?: tunnel.peerCount})")
                }

                if (parsedConfig != null) {
                    itemsIndexed(parsedConfig.peers) { index, peer ->
                        val pubKey = peer.publicKey.toBase64()
                        val live = if (runtime.activeTunnelId == tunnel.id) {
                            runtime.peerStats.firstOrNull { it.publicKeyBase64 == pubKey }
                        } else null

                        GlassSurfaceCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Peer ${index + 1}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (live != null) {
                                        WgConfigHelper.formatHandshakeAge(live.latestHandshakeEpochMillis)
                                    } else "Inactive",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (live != null && live.latestHandshakeEpochMillis > 0L) {
                                        semantic.connected
                                    } else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            KeyDisplayRow(
                                label = "Public Key",
                                value = pubKey,
                                defaultMasked = false,
                                onCopied = onShowMessage,
                                allowRevealToggle = false
                            )
                            if (peer.preSharedKey.isPresent) {
                                KeyDisplayRow(
                                    label = "Preshared Key",
                                    value = peer.preSharedKey.get().toBase64(),
                                    defaultMasked = redactKeysByDefault,
                                    onCopied = onShowMessage,
                                    allowRevealToggle = true
                                )
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = semantic.borderSubtle)
                            DetailKV("Endpoint", peer.endpoint.orElse(null)?.toString() ?: "Not specified")
                            DetailKV("Allowed IPs", peer.allowedIps.joinToString(", ") { it.toString() })
                            if (peer.persistentKeepalive.isPresent) {
                                DetailKV("Persistent Keepalive", "${peer.persistentKeepalive.get()}s")
                            }
                            if (live != null) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text("RX", style = MaterialTheme.typography.labelSmall, color = semantic.rx)
                                            Text(
                                                WgConfigHelper.formatBytes(live.rxBytes),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text("TX", style = MaterialTheme.typography.labelSmall, color = semantic.tx)
                                            Text(
                                                WgConfigHelper.formatBytes(live.txBytes),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && tunnel != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete '${tunnel.name}'?") },
            text = { Text("This removes the local WireGuard configuration and private key from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteTunnel(tunnel)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = semantic.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DetailKV(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

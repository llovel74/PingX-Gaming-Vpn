package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.TunnelEntity
import com.example.network.StabilityLevel
import com.example.ui.AppUiState
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.PingHistoryChart
import com.example.ui.components.StatusPill
import com.example.ui.components.ThroughputSparkline
import com.example.ui.components.TunnelPowerRing
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.MonoFontFamily
import com.example.wireguard.ConnectionPhase
import com.example.wireguard.WgConfigHelper

@Composable
fun DashboardScreen(
    uiState: AppUiState,
    onToggleTunnel: (TunnelEntity) -> Unit,
    onOpenServers: () -> Unit,
    onOpenCodmMode: () -> Unit,
    onCreateTunnel: () -> Unit,
    onImportConf: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = AegisTheme.semantic
    val activeTunnel = uiState.activeOrSelectedTunnel
    val runtime = uiState.runtime
    val tel = uiState.telemetry

    val stabilityColor = when (tel.stabilityLevel) {
        StabilityLevel.OPTIMAL -> semantic.connected
        StabilityLevel.GOOD -> semantic.rx
        StabilityLevel.UNSTABLE -> semantic.connecting
        StabilityLevel.POOR -> semantic.error
        StabilityLevel.PROBING, StabilityLevel.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Brand & Network Status Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "PINGX",
                                style = MaterialTheme.typography.headlineMedium,
                                color = semantic.connected
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "GAMING VPN",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = "${tel.environment.transport.label} • WireGuard GoBackend v${runtime.backendVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(phase = runtime.phase)
                }
            }

            // Inline Error Banner
            item {
                AnimatedVisibility(visible = !runtime.lastError.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = semantic.errorContainer,
                        border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = "Error",
                                tint = semantic.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = runtime.lastError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissError) {
                                Text("Dismiss", color = semantic.error)
                            }
                        }
                    }
                }
            }

            // Primary 3 Gaming KPIs: Ping / Jitter / Packet Loss
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricTile(
                        label = "PING",
                        value = WgConfigHelper.formatMs(tel.currentPingMs ?: tel.averagePingMs),
                        sub = if (tel.currentPingMs != null) tel.probeMethod else "Probing…",
                        accent = if ((tel.currentPingMs ?: 0.0) < 60.0) semantic.connected else semantic.connecting,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "JITTER",
                        value = tel.jitterMs?.let { "${String.format("%.1f", it)} ms" } ?: "—",
                        sub = "RFC 3550",
                        accent = semantic.rx,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "LOSS",
                        value = "${String.format("%.0f", tel.packetLossPercent)}%",
                        sub = "${tel.pingHistory.size} probes",
                        accent = if (tel.packetLossPercent > 0.0) semantic.error else semantic.connected,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Central Hero Connect / Disconnect Card (or Empty State)
            item {
                if (activeTunnel == null) {
                    EmptyServerHero(
                        onImportConf = onImportConf,
                        onCreateTunnel = onCreateTunnel
                    )
                } else {
                    val isThisActive = runtime.activeTunnelId == activeTunnel.id
                    val displayPhase = if (isThisActive) runtime.phase else ConnectionPhase.DISCONNECTED
                    val heroBorder = when (displayPhase) {
                        ConnectionPhase.CONNECTED -> semantic.connected.copy(alpha = 0.65f)
                        ConnectionPhase.CONNECTING, ConnectionPhase.DISCONNECTING -> semantic.connecting.copy(alpha = 0.6f)
                        ConnectionPhase.ERROR -> semantic.error.copy(alpha = 0.6f)
                        ConnectionPhase.DISCONNECTED -> semantic.borderSubtle
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, heroBorder)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            when (displayPhase) {
                                                ConnectionPhase.CONNECTED -> semantic.connectedContainer.copy(alpha = 0.45f)
                                                ConnectionPhase.CONNECTING -> semantic.connectingContainer.copy(alpha = 0.35f)
                                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                                            },
                                            MaterialTheme.colorScheme.surface
                                        )
                                    )
                                )
                                .padding(horizontal = 18.dp, vertical = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                // Selected Server row
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, semantic.borderSubtle),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(onClick = onOpenServers)
                                        .testTag("dashboard_server_selector")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (isThisActive && displayPhase == ConnectionPhase.CONNECTED) semantic.connected else semantic.rx)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = activeTunnel.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = activeTunnel.endpointSummary,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.SwapHoriz,
                                            contentDescription = "Change server",
                                            tint = semantic.rx,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                TunnelPowerRing(
                                    phase = displayPhase,
                                    enabled = true,
                                    onClick = { onToggleTunnel(activeTunnel) }
                                )
                                Spacer(Modifier.height(10.dp))

                                // Duration & Network Stability strip
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "DURATION",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = if (isThisActive && displayPhase == ConnectionPhase.CONNECTED) {
                                                WgConfigHelper.formatDuration(runtime.uptimeMillis)
                                            } else "--:--",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "STABILITY",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = tel.stabilityLevel.label.uppercase(),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = stabilityColor
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "PROBE TARGET",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = tel.activeProbeTarget.substringBefore(":"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = semantic.rx,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Dedicated CODM Gaming Mode Quick Strip
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.connected.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenCodmMode)
                        .testTag("dashboard_codm_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SportsEsports,
                            contentDescription = null,
                            tint = semantic.connected,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Call of Duty Mobile Mode",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${uiState.preferences.routingMode.label} • DNS: ${uiState.preferences.dnsPreset.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "OPEN",
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.connected
                        )
                    }
                }
            }

            // Real Ping History Chart
            item {
                GlassSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LIVE LATENCY (${tel.activeProbeTarget})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Avg ${WgConfigHelper.formatMs(tel.averagePingMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.connected
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    PingHistoryChart(samples = tel.pingHistory)
                }
            }

            // Live WireGuard RX/TX Throughput
            item {
                GlassSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TUNNEL THROUGHPUT",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.ArrowDownward, null, tint = semantic.rx, modifier = Modifier.size(13.dp))
                                Text(
                                    WgConfigHelper.formatRate(runtime.rxRateBytesPerSec),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.rx
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.ArrowUpward, null, tint = semantic.tx, modifier = Modifier.size(13.dp))
                                Text(
                                    WgConfigHelper.formatRate(runtime.txRateBytesPerSec),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.tx
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ThroughputSparkline(samples = runtime.throughputHistory)
                }
            }

            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

@Composable
private fun EmptyServerHero(
    onImportConf: () -> Unit,
    onCreateTunnel: () -> Unit
) {
    val semantic = AegisTheme.semantic
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantic.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Image(
                painter = painterResource(id = R.drawable.img_codm_hero),
                contentDescription = "PingX gaming telemetry radar",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp)
            )
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "No WireGuard Server Configured",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "PingX includes zero hardcoded VPN servers. Import your real .conf file from device storage or create a profile with generated Curve25519 keys.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onImportConf,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("empty_import_conf_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = semantic.connected,
                            contentColor = Color(0xFF021A0D)
                        )
                    ) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import .conf")
                    }
                    OutlinedButton(
                        onClick = onCreateTunnel,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("empty_create_tunnel_button"),
                        border = BorderStroke(1.dp, semantic.rx.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp), tint = semantic.rx)
                        Spacer(Modifier.width(6.dp))
                        Text("Create", color = semantic.rx)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Security, null, tint = semantic.connected, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Configs encrypted locally with Android Keystore AES-256-GCM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, AegisTheme.semantic.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                color = accent,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

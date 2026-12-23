package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DnsPreset
import com.example.data.RoutingMode
import com.example.data.TunnelEntity
import com.example.gaming.GameModeHelper
import com.example.gaming.GamePackageInfo
import com.example.network.TelemetrySnapshot
import com.example.ui.AppUiState
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.MonoFontFamily
import com.example.wireguard.ConnectionPhase
import com.example.wireguard.WgConfigHelper

@Composable
fun CodmModeScreen(
    uiState: AppUiState,
    onConnectAndLaunch: (TunnelEntity, Boolean) -> Unit,
    onLaunchGame: (String) -> Unit,
    onSelectGame: (GamePackageInfo) -> Unit,
    onSetRoutingMode: (RoutingMode) -> Unit,
    onSetDnsPreset: (DnsPreset) -> Unit,
    onSetCustomDns: (String) -> Unit,
    onSetStabilityNotification: (Boolean) -> Unit,
    onCaptureSnapshot: () -> Unit,
    onOpenServers: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantic = AegisTheme.semantic
    val prefs = uiState.preferences
    val tel = uiState.telemetry
    val activeTunnel = uiState.activeOrSelectedTunnel
    val isConnected = uiState.runtime.phase == ConnectionPhase.CONNECTED

    val codmVariants = remember { GameModeHelper.detectCodmInstallations(context) }
    val installedCodm = remember(codmVariants) { codmVariants.filter { it.isInstalled } }
    var showAppPicker by remember { mutableStateOf(false) }
    var customDnsDraft by remember(prefs.customDnsOverride) { mutableStateOf(prefs.customDnsOverride) }

    val selectedGameInfo = codmVariants.firstOrNull { it.packageName == prefs.selectedGamePackage }
        ?: GamePackageInfo(
            packageName = prefs.selectedGamePackage,
            label = prefs.selectedGamePackage.substringAfterLast("."),
            regionLabel = "Manual Selection",
            isInstalled = true,
            isCodmVariant = false
        )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "CODM Gaming Mode",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // Hero Artwork + One-Touch Action
            item {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.connected.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Image(
                            painter = painterResource(id = R.drawable.img_codm_hero),
                            contentDescription = "Call of Duty Mobile optimization telemetry banner",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(136.dp)
                        )
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (installedCodm.isNotEmpty()) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = if (installedCodm.isNotEmpty()) semantic.connected else semantic.connecting,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (installedCodm.isNotEmpty()) {
                                        "Detected: ${installedCodm.joinToString { it.regionLabel }}"
                                    } else {
                                        "CODM not auto-detected — select edition or app manually"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (activeTunnel != null) {
                                            if (isConnected) {
                                                onLaunchGame(prefs.selectedGamePackage)
                                            } else {
                                                onConnectAndLaunch(activeTunnel, true)
                                            }
                                        } else {
                                            onOpenServers()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("codm_launch_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = semantic.connected,
                                        contentColor = Color(0xFF021A0D)
                                    )
                                ) {
                                    Icon(
                                        imageVector = if (isConnected) Icons.Rounded.PlayArrow else Icons.Rounded.RocketLaunch,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = when {
                                            activeTunnel == null -> "Select WireGuard Server"
                                            isConnected -> "Launch Game"
                                            else -> "Connect & Launch"
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Target Game Edition / Manual Picker
            item {
                SectionHeader("Target Game")
                GlassSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${selectedGameInfo.label} (${selectedGameInfo.regionLabel})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = selectedGameInfo.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.rx,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { showAppPicker = true },
                            modifier = Modifier.testTag("codm_pick_app_button")
                        ) {
                            Icon(Icons.Rounded.Apps, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Select")
                        }
                    }
                }
            }

            // Baseline vs VPN Real Comparison
            item {
                SectionHeader(
                    title = "Measured Comparison",
                    trailing = {
                        TextButton(onClick = onCaptureSnapshot) {
                            Icon(Icons.Rounded.CompareArrows, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Measure Now")
                        }
                    }
                )
                GlassSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SnapshotBox("PRE-VPN BASELINE", tel.baselineSnapshot, semantic.rx, Modifier.weight(1f))
                        SnapshotBox("ACTIVE VPN", tel.vpnSnapshot, semantic.connected, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    val base = tel.baselineSnapshot?.avgPingMs
                    val vpn = tel.vpnSnapshot?.avgPingMs
                    if (base != null && vpn != null) {
                        val delta = vpn - base
                        val deltaColor = if (delta <= 0) semantic.connected else semantic.connecting
                        Text(
                            text = "Measured delta: ${if (delta > 0) "+" else ""}${String.format("%.1f", delta)} ms on ${tel.activeProbeTarget}",
                            style = MaterialTheme.typography.labelMedium,
                            color = deltaColor
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "DNS changes and VPN tunnels do not always reduce ping. Always compare real measured latency for your region and ISP.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Routing Mode & Session DNS Override
            item {
                SectionHeader("Routing & Session DNS")
                GlassSurfaceCard {
                    Text("Traffic Routing", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    val modes = RoutingMode.entries
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modes.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = prefs.routingMode == mode,
                                onClick = { onSetRoutingMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                            ) {
                                Text(mode.label, maxLines = 1)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = prefs.routingMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = semantic.borderSubtle)

                    Text("Optional Session DNS Override", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Applies only when connecting; your imported .conf stays untouched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(DnsPreset.CONFIG, DnsPreset.CLOUDFLARE, DnsPreset.GOOGLE).forEach { preset ->
                            FilterChip(
                                selected = prefs.dnsPreset == preset,
                                onClick = { onSetDnsPreset(preset) },
                                label = { Text(preset.label, maxLines = 1) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(DnsPreset.QUAD9, DnsPreset.CUSTOM).forEach { preset ->
                            FilterChip(
                                selected = prefs.dnsPreset == preset,
                                onClick = { onSetDnsPreset(preset) },
                                label = { Text(preset.label, maxLines = 1) }
                            )
                        }
                    }
                    if (prefs.dnsPreset == DnsPreset.CUSTOM) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = customDnsDraft,
                            onValueChange = {
                                customDnsDraft = it
                                onSetCustomDns(it)
                            },
                            label = { Text("Custom DNS (comma-separated)") },
                            placeholder = { Text("1.1.1.1, 9.9.9.9") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = semantic.borderSubtle)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("In-game stability notification", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Shows live ping, jitter, and loss in the shade while playing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.stabilityNotificationEnabled,
                            onCheckedChange = onSetStabilityNotification
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(14.dp)) }
        }
    }

    if (showAppPicker) {
        val installedApps = remember { GameModeHelper.queryInstalledLauncherApps(context) }
        val combined = remember(codmVariants, installedApps) {
            (codmVariants + installedApps).distinctBy { it.packageName }
        }
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text("Select Game or CODM Edition") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(combined, key = { it.packageName }) { app ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (app.packageName == prefs.selectedGamePackage) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectGame(app)
                                    showAppPicker = false
                                }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${app.label} • ${app.regionLabel}${if (app.isInstalled) "" else " (Not Installed)"}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppPicker = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun SnapshotBox(
    title: String,
    snapshot: TelemetrySnapshot?,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, AegisTheme.semantic.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(
                text = WgConfigHelper.formatMs(snapshot?.avgPingMs),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                color = accent
            )
            Text(
                text = if (snapshot != null) {
                    "Jitter ${snapshot.jitterMs?.let { String.format("%.1f", it) } ?: "—"} ms • Loss ${snapshot.packetLossPercent.toInt()}%"
                } else "Not captured yet",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

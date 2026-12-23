package com.example.ui.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.ThemeMode
import com.example.ui.AppUiState
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.MonoFontFamily
import com.example.wireguard.LogEntry
import com.example.wireguard.LogSeverity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    uiState: AppUiState,
    logs: List<LogEntry>,
    onRunSpeedTest: () -> Unit,
    onCancelSpeedTest: () -> Unit,
    onSetSpeedTestSizeMb: (Int) -> Unit,
    onSetProbeTarget: (String, Int) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetRedactKeys: (Boolean) -> Unit,
    onSetAutoResumeAlwaysOn: (Boolean) -> Unit,
    onCopyLogs: () -> String,
    onClearLogs: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantic = AegisTheme.semantic
    val prefs = uiState.preferences
    val env = uiState.telemetry.environment
    val speed = uiState.telemetry.speedTest

    var probeHostDraft by remember(prefs.probeHost) { mutableStateOf(prefs.probeHost) }
    var probePortDraft by remember(prefs.probePort) { mutableStateOf(prefs.probePort.toString()) }
    var severityFilter by remember { mutableStateOf<LogSeverity?>(null) }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    val filteredLogs = remember(logs, severityFilter) {
        val list = if (severityFilter == null) logs else logs.filter { it.severity == severityFilter }
        list.asReversed()
    }

    fun launchSafe(intent: Intent, fallbackMsg: String) {
        if (runCatching { context.startActivity(intent) }.isFailure) {
            onShowMessage(fallbackMsg)
        }
    }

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
                    text = "Diagnostics & Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // Real On-Demand Speed Test
            item {
                SectionHeader("On-Demand Speed Test")
                GlassSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(speed.serverLabel, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = speed.stage,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (speed.errorMessage != null) semantic.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1, 5, 10).forEach { mb ->
                                FilterChip(
                                    selected = prefs.speedTestSizeMb == mb,
                                    onClick = { onSetSpeedTestSizeMb(mb) },
                                    label = { Text("${mb}MB") },
                                    enabled = !speed.isRunning
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SpeedReadout("DOWNLOAD", speed.downloadMbps, semantic.rx, Modifier.weight(1f))
                        SpeedReadout("UPLOAD", speed.uploadMbps, semantic.connected, Modifier.weight(1f))
                    }

                    if (speed.isRunning) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { speed.progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = semantic.connected,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    }
                    if (!speed.errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(speed.errorMessage, style = MaterialTheme.typography.bodySmall, color = semantic.error)
                    }

                    Spacer(Modifier.height(12.dp))
                    if (speed.isRunning) {
                        OutlinedButton(
                            onClick = onCancelSpeedTest,
                            modifier = Modifier.fillMaxWidth().testTag("speed_test_cancel_button")
                        ) {
                            Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel Test")
                        }
                    } else {
                        Button(
                            onClick = onRunSpeedTest,
                            modifier = Modifier.fillMaxWidth().testTag("speed_test_run_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = semantic.rx,
                                contentColor = Color(0xFF021926)
                            )
                        ) {
                            Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Run HTTPS Speed Test (${prefs.speedTestSizeMb} MB)")
                        }
                    }
                }
            }

            // Live Network Environment
            item {
                SectionHeader("Live Network Environment")
                GlassSurfaceCard {
                    DiagRow("Transport", env.transport.label + if (env.isMetered) " (Metered)" else "")
                    DiagRow("VPN Transport Active", if (env.isVpnActive) "Yes" else "No")
                    DiagRow("System DNS", env.systemDnsServers.joinToString(", ").ifBlank { "Auto / Unknown" })
                    DiagRow("WireGuard Engine", "GoBackend v${uiState.runtime.backendVersion}")
                    DiagRow("VPN Permission", if (uiState.runtime.isVpnPermissionGranted) "Authorized" else "Prompt on connect")
                    DiagRow("Android API", "API ${Build.VERSION.SDK_INT} (minSdk 26)")
                }
            }

            // Latency Probe Configuration
            item {
                SectionHeader("Latency Probe Target")
                GlassSurfaceCard {
                    Text(
                        text = "Leave blank to probe active DNS override, WireGuard endpoint host, or 1.1.1.1:443 automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = probeHostDraft,
                            onValueChange = { probeHostDraft = it },
                            label = { Text("Host / IP") },
                            placeholder = { Text("Auto") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier.weight(1.5f)
                        )
                        OutlinedTextField(
                            value = probePortDraft,
                            onValueChange = { probePortDraft = it.filter(Char::isDigit).take(5) },
                            label = { Text("TCP Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier.weight(0.7f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            val port = probePortDraft.toIntOrNull()?.coerceIn(1, 65535) ?: 443
                            onSetProbeTarget(probeHostDraft.trim(), port)
                            onShowMessage("Probe target updated.")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Apply Probe Target")
                    }
                }
            }

            // Security, Theme & System VPN
            item {
                SectionHeader("Security & App Settings")
                GlassSurfaceCard {
                    val modes = listOf(ThemeMode.DARK to "Dark", ThemeMode.LIGHT to "Light", ThemeMode.SYSTEM to "System")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modes.forEachIndexed { idx, (mode, label) ->
                            SegmentedButton(
                                selected = prefs.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                            ) {
                                Text(label)
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = semantic.borderSubtle)
                    SettingSwitch("Mask private keys in UI", "Hide PrivateKey & PresharedKey until revealed", prefs.redactKeysInUi, onSetRedactKeys)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = semantic.borderSubtle)
                    SettingSwitch("Always-On auto-resume", "Reconnect last active tunnel when Android starts Always-On", prefs.autoResumeAlwaysOn, onSetAutoResumeAlwaysOn)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = semantic.borderSubtle)
                    SystemLinkRow(Icons.Rounded.VpnLock, "Android Always-On VPN Settings") {
                        launchSafe(Intent(Settings.ACTION_VPN_SETTINGS), "VPN settings unavailable.")
                    }
                    SystemLinkRow(Icons.Rounded.BatteryChargingFull, "Battery Optimization Exemption") {
                        launchSafe(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), "Battery settings unavailable.")
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, null, tint = semantic.connected, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "PingX v${BuildConfig.VERSION_NAME} • Keystore AES-256-GCM • Zero key logging",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.connected
                        )
                    }
                }
            }

            // Redacted Event Logs
            item {
                SectionHeader(
                    title = "Redacted Event Log (${logs.size})",
                    trailing = {
                        Row {
                            IconButton(
                                onClick = {
                                    copyToClipboard(context, "PingX Logs", onCopyLogs())
                                    onShowMessage("Copied ${logs.size} redacted log lines")
                                },
                                modifier = Modifier.testTag("logs_copy_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy logs", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = onClearLogs,
                                modifier = Modifier.testTag("logs_clear_button")
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear logs", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = severityFilter == null, onClick = { severityFilter = null }, label = { Text("All") })
                    FilterChip(selected = severityFilter == LogSeverity.INFO, onClick = { severityFilter = LogSeverity.INFO }, label = { Text("Info") })
                    FilterChip(selected = severityFilter == LogSeverity.WARNING, onClick = { severityFilter = LogSeverity.WARNING }, label = { Text("Warn") })
                    FilterChip(selected = severityFilter == LogSeverity.ERROR, onClick = { severityFilter = LogSeverity.ERROR }, label = { Text("Error") })
                }
            }

            items(filteredLogs.take(40), key = { it.id }) { entry ->
                val color = when (entry.severity) {
                    LogSeverity.INFO -> semantic.rx
                    LogSeverity.WARNING -> semantic.connecting
                    LogSeverity.ERROR -> semantic.error
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.borderSubtle.copy(alpha = 0.7f))
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${entry.category.name} • ${entry.severity.name}", style = MaterialTheme.typography.labelSmall, color = color)
                            Text(timeFormatter.format(Date(entry.timestampMillis)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(entry.message, style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
                    }
                }
            }

            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun SpeedReadout(label: String, mbps: Double?, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, AegisTheme.semantic.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(
                text = mbps?.let { "${String.format("%.1f", it)} Mbps" } ?: "— Mbps",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                color = accent
            )
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SystemLinkRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

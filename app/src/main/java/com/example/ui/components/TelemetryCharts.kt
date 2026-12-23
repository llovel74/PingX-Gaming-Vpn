package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.network.ProbeSample
import com.example.ui.theme.AegisTheme
import com.example.wireguard.ConnectionPhase
import com.example.wireguard.ThroughputSample
import kotlin.math.max

/**
 * Large central animated CONNECT / DISCONNECT button tied strictly to real WireGuard GoBackend phases.
 */
@Composable
fun TunnelPowerRing(
    phase: ConnectionPhase,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = AegisTheme.semantic
    val accentTarget = when (phase) {
        ConnectionPhase.CONNECTED -> semantic.connected
        ConnectionPhase.CONNECTING, ConnectionPhase.DISCONNECTING -> semantic.connecting
        ConnectionPhase.ERROR -> semantic.error
        ConnectionPhase.DISCONNECTED -> MaterialTheme.colorScheme.secondary
    }
    val accent by animateColorAsState(accentTarget, tween(300), label = "power_accent")

    val infinite = rememberInfiniteTransition(label = "ring_motion")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_pulse"
    )
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_spin"
    )

    val labelText = when (phase) {
        ConnectionPhase.CONNECTED -> "DISCONNECT"
        ConnectionPhase.CONNECTING -> "CONNECTING"
        ConnectionPhase.DISCONNECTING -> "STOPPING"
        ConnectionPhase.ERROR -> "RETRY"
        ConnectionPhase.DISCONNECTED -> "CONNECT"
    }
    val a11yDescription = when (phase) {
        ConnectionPhase.CONNECTED -> "Disconnect WireGuard VPN tunnel"
        ConnectionPhase.CONNECTING -> "WireGuard VPN tunnel connecting"
        ConnectionPhase.DISCONNECTING -> "WireGuard VPN tunnel stopping"
        ConnectionPhase.ERROR -> "Retry connecting WireGuard VPN tunnel"
        ConnectionPhase.DISCONNECTED -> "Connect WireGuard VPN tunnel"
    }

    Box(
        modifier = modifier
            .size(196.dp)
            .semantics { contentDescription = a11yDescription },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = if (phase == ConnectionPhase.CONNECTED) 0.28f else 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius
                ),
                radius = maxRadius,
                center = center
            )

            if (phase == ConnectionPhase.CONNECTED || phase == ConnectionPhase.CONNECTING) {
                val waveRadius = maxRadius * (0.64f + 0.34f * pulse)
                val waveAlpha = (1f - pulse) * 0.5f
                drawCircle(
                    color = accent.copy(alpha = waveAlpha),
                    radius = waveRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Outer orbital track
            drawCircle(
                color = semantic.borderSubtle.copy(alpha = 0.9f),
                radius = maxRadius * 0.74f,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Segmented esports HUD arc
            val arcStroke = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
            val arcSize = Size(maxRadius * 1.48f, maxRadius * 1.48f)
            val arcTopLeft = Offset(center.x - maxRadius * 0.74f, center.y - maxRadius * 0.74f)
            when (phase) {
                ConnectionPhase.CONNECTING, ConnectionPhase.DISCONNECTING -> {
                    rotate(degrees = spin, pivot = center) {
                        drawArc(accent, -90f, 110f, false, arcTopLeft, arcSize, style = arcStroke)
                        drawArc(accent.copy(alpha = 0.4f), 90f, 70f, false, arcTopLeft, arcSize, style = arcStroke)
                    }
                }
                ConnectionPhase.CONNECTED -> {
                    drawArc(accent, 0f, 360f, false, arcTopLeft, arcSize, style = arcStroke)
                }
                else -> {
                    drawArc(accent.copy(alpha = 0.55f), -65f, 130f, false, arcTopLeft, arcSize, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                    drawArc(accent.copy(alpha = 0.35f), 115f, 130f, false, arcTopLeft, arcSize, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }

        Box(
            modifier = Modifier
                .size(122.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .border(2.dp, accent.copy(alpha = if (enabled) 0.85f else 0.3f), CircleShape)
                .clickable(
                    enabled = enabled && phase != ConnectionPhase.DISCONNECTING,
                    role = Role.Button,
                    onClick = onClick
                )
                .testTag("hero_power_button"),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Live latency sparkline plotting genuine measured TCP/ICMP RTT samples and packet-loss drops.
 */
@Composable
fun PingHistoryChart(
    samples: List<ProbeSample>,
    modifier: Modifier = Modifier
) {
    val semantic = AegisTheme.semantic
    val gridColor = semantic.borderSubtle.copy(alpha = 0.5f)
    val lineColor = semantic.connected
    val lossColor = semantic.error

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(86.dp)
    ) {
        val w = size.width
        val h = size.height
        val topPad = 8.dp.toPx()
        val bottomPad = 6.dp.toPx()
        val plotH = (h - topPad - bottomPad).coerceAtLeast(1f)

        for (i in 0..2) {
            val y = topPad + (plotH / 2f) * i
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
        }

        if (samples.isEmpty()) {
            drawLine(
                color = lineColor.copy(alpha = 0.25f),
                start = Offset(0f, h - bottomPad),
                end = Offset(w, h - bottomPad),
                strokeWidth = 1.5.dp.toPx()
            )
            return@Canvas
        }

        val maxRtt = max(60.0, samples.mapNotNull { it.rttMs }.maxOrNull() ?: 60.0).toFloat()
        val stepX = if (samples.size <= 1) w else w / (samples.size - 1)
        val path = Path()
        val fill = Path()
        var started = false
        var lastX = 0f

        samples.forEachIndexed { idx, sample ->
            val x = if (samples.size <= 1) w / 2f else idx * stepX
            val rtt = sample.rttMs
            if (rtt == null) {
                // Draw packet loss marker bar in crimson
                drawLine(
                    color = lossColor.copy(alpha = 0.85f),
                    start = Offset(x, topPad),
                    end = Offset(x, h - bottomPad),
                    strokeWidth = 2.5.dp.toPx()
                )
            } else {
                val y = topPad + plotH * (1f - (rtt.toFloat() / maxRtt).coerceIn(0f, 1f))
                if (!started) {
                    path.moveTo(x, y)
                    fill.moveTo(x, h - bottomPad)
                    fill.lineTo(x, y)
                    started = true
                } else {
                    path.lineTo(x, y)
                    fill.lineTo(x, y)
                }
                lastX = x
            }
        }

        if (started) {
            fill.lineTo(lastX, h - bottomPad)
            fill.close()
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(
                    listOf(lineColor.copy(alpha = 0.20f), Color.Transparent),
                    startY = topPad,
                    endY = h - bottomPad
                )
            )
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * Dual-line real-time throughput chart rendered directly from GoBackend byte-delta samples.
 */
@Composable
fun ThroughputSparkline(
    samples: List<ThroughputSample>,
    modifier: Modifier = Modifier
) {
    val semantic = AegisTheme.semantic
    val gridColor = semantic.borderSubtle.copy(alpha = 0.5f)
    val rxColor = semantic.rx
    val txColor = semantic.tx

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(78.dp)
    ) {
        val w = size.width
        val h = size.height
        val topPad = 6.dp.toPx()
        val bottomPad = 6.dp.toPx()
        val plotH = (h - topPad - bottomPad).coerceAtLeast(1f)

        for (i in 0..2) {
            val y = topPad + (plotH / 2f) * i
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
        }

        if (samples.size < 2) {
            drawLine(
                color = rxColor.copy(alpha = 0.30f),
                start = Offset(0f, h - bottomPad),
                end = Offset(w, h - bottomPad),
                strokeWidth = 1.5.dp.toPx()
            )
            return@Canvas
        }

        val maxVal = max(1024L, samples.maxOf { max(it.rxBytesPerSec, it.txBytesPerSec) }).toFloat()
        val stepX = w / (samples.size - 1).coerceAtLeast(1)

        val rxPath = Path()
        val rxFill = Path()
        val txPath = Path()

        samples.forEachIndexed { idx, sample ->
            val x = idx * stepX
            val rxY = topPad + plotH * (1f - (sample.rxBytesPerSec / maxVal).coerceIn(0f, 1f))
            val txY = topPad + plotH * (1f - (sample.txBytesPerSec / maxVal).coerceIn(0f, 1f))
            if (idx == 0) {
                rxPath.moveTo(x, rxY)
                rxFill.moveTo(x, h - bottomPad)
                rxFill.lineTo(x, rxY)
                txPath.moveTo(x, txY)
            } else {
                rxPath.lineTo(x, rxY)
                rxFill.lineTo(x, rxY)
                txPath.lineTo(x, txY)
            }
            if (idx == samples.lastIndex) {
                rxFill.lineTo(x, h - bottomPad)
                rxFill.close()
            }
        }

        drawPath(
            path = rxFill,
            brush = Brush.verticalGradient(
                listOf(rxColor.copy(alpha = 0.22f), Color.Transparent),
                startY = topPad,
                endY = h - bottomPad
            )
        )
        drawPath(rxPath, rxColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        drawPath(txPath, txColor, style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round))
    }
}

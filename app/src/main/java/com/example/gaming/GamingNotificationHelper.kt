package com.example.gaming

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.network.StabilityLevel

/**
 * Publishes an ongoing low-noise status notification showing live measured ping, jitter,
 * and stability while the user switches into Call of Duty Mobile.
 */
class GamingNotificationHelper(private val context: Context) {
    private val notificationManager = NotificationManagerCompat.from(context)

    init {
        ensureChannel()
    }

    private fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_gaming_status_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_gaming_status_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun updateStatus(
        tunnelName: String,
        pingMs: Double?,
        jitterMs: Double?,
        lossPercent: Double,
        stability: StabilityLevel
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pingLabel = pingMs?.let { "${String.format("%.0f", it)} ms" } ?: "Measuring…"
        val jitterLabel = jitterMs?.let { "${String.format("%.1f", it)} ms" } ?: "—"
        val body = "Ping $pingLabel • Jitter $jitterLabel • Loss ${lossPercent.toInt()}% • ${stability.label}"

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("PingX Active • $tunnelName")
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()

        runCatching { notificationManager.notify(NOTIFICATION_ID, notification) }
    }

    fun cancel() {
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
    }

    companion object {
        private const val CHANNEL_ID = "pingx_gaming_status"
        private const val NOTIFICATION_ID = 4107
    }
}

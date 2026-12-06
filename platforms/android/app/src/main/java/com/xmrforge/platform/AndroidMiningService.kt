package com.xmrforge.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.Locale

/**
 * Lifecycle/notification foundation only.
 *
 * This service deliberately does not start a miner. The native engine, JNI
 * resource guard, and a validated per-session mining-consent flow are not
 * integrated yet. Do not describe this state as mining.
 */
class AndroidMiningService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var telemetry: AndroidResourceTelemetry? = null
    private var serviceStarted = false

    private val sampleTask = object : Runnable {
        override fun run() {
            if (!serviceStarted) return

            val sample = telemetry?.sample()
            val cpuText = sample?.cpuPercent?.let {
                String.format(Locale.US, "%.0f%%", it)
            } ?: "unavailable"
            val thermalText = sample?.thermalStatus?.name ?: "Unknown"
            // 80% is a temporary policy value until persisted user settings
            // are connected. This only evaluates policy; it does not throttle
            // the OS or control a miner (no miner is integrated yet).
            val safetyDecision = NativeResourceGuard.evaluate(sample, 80)

            updateNotification(
                "Service ready · engine not connected",
                "System CPU: $cpuText · Thermal: $thermalText · " +
                    NativeResourceGuard.describe(safetyDecision)
            )
            handler.postDelayed(this, SAMPLE_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServiceSafely()
                return START_NOT_STICKY
            }

            ACTION_PREPARE -> {
                // Called only after a visible UI confirmation. This is NOT
                // mining consent and never authorizes an engine start.
                if (!intent.getBooleanExtra(EXTRA_USER_CONFIRMED_SERVICE, false)) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                startServiceForeground()
                return START_NOT_STICKY
            }

            else -> {
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
    }

    private fun startServiceForeground() {
        if (serviceStarted) return

        createNotificationChannel()
        val initial = buildNotification(
            "Service ready · engine not connected",
            "No mining process is running."
        )
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                initial,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, initial)
        }

        serviceStarted = true
        telemetry = AndroidResourceTelemetry(applicationContext)
        handler.removeCallbacks(sampleTask)
        handler.post(sampleTask)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "XMR Forge service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows native service readiness and device safety telemetry."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, message: String): Notification {
        val stopIntent = Intent(this, AndroidMiningService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            STOP_REQUEST_CODE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Stop service",
                stopPendingIntent
            )
            .build()
    }

    private fun updateNotification(title: String, message: String) {
        if (!serviceStarted) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(title, message))
    }

    private fun stopServiceSafely() {
        serviceStarted = false
        handler.removeCallbacks(sampleTask)
        telemetry?.close()
        telemetry = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        serviceStarted = false
        handler.removeCallbacks(sampleTask)
        telemetry?.close()
        telemetry = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_PREPARE = "com.xmrforge.platform.action.PREPARE_SERVICE"
        const val ACTION_STOP = "com.xmrforge.platform.action.STOP_SERVICE"
        const val EXTRA_USER_CONFIRMED_SERVICE = "user_confirmed_service"

        private const val CHANNEL_ID = "xmr_forge_native_service"
        private const val NOTIFICATION_ID = 4101
        private const val STOP_REQUEST_CODE = 4102
        private const val SAMPLE_INTERVAL_MS = 2_000L

        /**
         * Invoke from a visible Activity only after explaining that this
         * prepares telemetry/notification lifecycle; it does not start mining.
         */
        fun prepareFromUserAction(context: Context) {
            val intent = Intent(context, AndroidMiningService::class.java).apply {
                action = ACTION_PREPARE
                putExtra(EXTRA_USER_CONFIRMED_SERVICE, true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}

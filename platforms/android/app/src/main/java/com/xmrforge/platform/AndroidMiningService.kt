package com.xmrforge.platform

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.xmrforge.MainActivity
import com.xmrforge.miner.MinerEngine
import com.xmrforge.miner.MinerLog
import com.xmrforge.miner.MiningStats
import com.xmrforge.miner.Pool
import java.util.Locale

/** Foreground service running the real RandomX miner after explicit user tap. */
class AndroidMiningService : Service() {
    private var engine: MinerEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var telemetry: AndroidResourceTelemetry? = null
    private var lastNotificationAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        MinerLog.init(this)
        return try {
            handleStart(intent, startId)
        } catch (e: Throwable) {
            MinerLog.log("Service start error: ${e.javaClass.simpleName}: ${e.message}")
            lastStats = MiningStats(status = "Error starting miner: ${e.message} — see log")
            statsListener?.invoke(lastStats)
            try { stopForeground(true) } catch (_: Throwable) {}
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun handleStart(intent: Intent?, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopMining(); stopSelf(); return START_NOT_STICKY }
            ACTION_START -> {
                val wallet = intent.getStringExtra(EXTRA_WALLET).orEmpty()
                val poolName = intent.getStringExtra(EXTRA_POOL).orEmpty()
                val requestedThreads = intent.getIntExtra(EXTRA_THREADS, 1).coerceIn(1, 8)
                val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val memoryInfo = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(memoryInfo)
                // RandomX light mode shares a 256 MiB cache; each VM also has
                // a large scratchpad. Base the cap on currently available RAM,
                // reserve 512 MiB for Android/apps, and cap at 8 workers.
                // This is a conservative estimate; native allocations can still fail.
                val reserveBytes = 512L * 1024L * 1024L
                val estimatedPerWorkerBytes = 320L * 1024L * 1024L
                val memoryWorkers = ((memoryInfo.availMem - reserveBytes).coerceAtLeast(0L) /
                    estimatedPerWorkerBytes).toInt().coerceAtLeast(1)
                val maxThreads = minOf(Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
                    memoryWorkers, 8).coerceAtLeast(1)
                val threads = requestedThreads.coerceIn(1, maxThreads)
                if (threads != requestedThreads) {
                    MinerLog.log("Worker count limited to " + threads + " for available-RAM safety (requested " + requestedThreads + "; available=" + (memoryInfo.availMem / (1024 * 1024)) + " MiB; cap=" + maxThreads + ")")
                }
                val pool = Pool.ALL.firstOrNull { it.name == poolName } ?: Pool.SUPPORTXMR
                startForegroundNotification("Starting miner…")
                // A repeated Start must release the previous engine, wake lock,
                // and telemetry listener before replacing them.
                val previousEngine = engine
                engine = null
                try { previousEngine?.stop() } catch (_: Throwable) {}
                try { wakeLock?.release() } catch (_: Throwable) {}
                wakeLock = null
                val previousTelemetry = telemetry
                telemetry = null
                try { previousTelemetry?.close() } catch (_: Throwable) {}
                telemetry = try { AndroidResourceTelemetry(this) } catch (e: Throwable) {
                    MinerLog.log("Thermal telemetry unavailable: ${e.javaClass.simpleName}: ${e.message}")
                    null
                }
                MinerLog.log("Mining service started ($threads thread(s), pool ${pool.name})")
                MinerLog.log(MinerLog.deviceInfo())
                engine = MinerEngine(wallet, pool, threads) { stats ->
                    lastStats = stats
                    statsListener?.invoke(stats)
                    updateNotification(stats)
                    checkThermal()
                }.also { it.start() }
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "xmrforge:mining").apply {
                    setReferenceCounted(false); acquire(6 * 60 * 60 * 1000L)
                }
                return START_STICKY
            }
            else -> { stopSelf(startId); return START_NOT_STICKY }
        }
    }

    private fun checkThermal() {
        val sample = telemetry?.sample() ?: return
        val status = sample.thermalStatus
        val batteryTemp = sample.batteryTempC
        val platformCritical =
            status == AndroidThermalStatus.Critical || status == AndroidThermalStatus.Shutdown
        // Battery temperature is only a fallback proxy for device heat, not
        // the CPU junction temperature. Stop conservatively at 45 C.
        val batteryHot = batteryTemp != null && batteryTemp >= 45.0f
        if (platformCritical || batteryHot) {
            val reason = if (platformCritical) {
                "thermal status $status"
            } else {
                "battery temperature %.1f C".format(Locale.US, batteryTemp)
            }
            MinerLog.log("Safety stop: $reason")
            stopMining()
            lastStats = MiningStats(status = "Stopped: device too hot ($reason). Let it cool down.")
            statsListener?.invoke(lastStats)
            stopSelf()
        }
    }

    private fun stopMining() {
        // Clear callbacks' dependencies before stopping the engine: stop()
        // emits one final stats update, which must not re-enter this method.
        val activeEngine = engine
        engine = null
        val activeTelemetry = telemetry
        telemetry = null
        try { activeEngine?.stop() } catch (_: Throwable) {}
        try { wakeLock?.release() } catch (_: Exception) {}
        wakeLock = null
        try { activeTelemetry?.close() } catch (_: Throwable) {}
        lastStats = MiningStats(status = "Stopped")
        statsListener?.invoke(lastStats)
    }

    override fun onDestroy() { stopMining(); super.onDestroy() }

    private fun startForegroundNotification(text: String) {
        createChannel()
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun updateNotification(stats: MiningStats) {
        val now = System.currentTimeMillis()
        if (now - lastNotificationAt < 5000) return
        lastNotificationAt = now
        val text = String.format(Locale.US, "%.1f H/s · accepted %d · rejected %d",
            stats.hashrate, stats.accepted, stats.rejected)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification("${stats.status}\n$text"))
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Mining status", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stopIntent = PendingIntent.getService(this, 1,
            Intent(this, AndroidMiningService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
                      else Notification.Builder(this)
        return builder
            .setContentTitle("XMR Forge — mining")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_START = "com.xmrforge.START_MINING"
        const val ACTION_STOP = "com.xmrforge.STOP_MINING"
        const val EXTRA_WALLET = "wallet"
        const val EXTRA_POOL = "pool"
        const val EXTRA_THREADS = "threads"
        private const val CHANNEL_ID = "mining"
        private const val NOTIFICATION_ID = 1001
        @Volatile var lastStats = MiningStats()
        @Volatile var statsListener: ((MiningStats) -> Unit)? = null

        fun startFromUserAction(context: Context, wallet: String, pool: Pool, threads: Int) {
            val intent = Intent(context, AndroidMiningService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_WALLET, wallet)
                .putExtra(EXTRA_POOL, pool.name)
                .putExtra(EXTRA_THREADS, threads)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stopFromUserAction(context: Context) {
            context.startService(Intent(context, AndroidMiningService::class.java).setAction(ACTION_STOP))
        }
    }
}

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
                val threads = intent.getIntExtra(EXTRA_THREADS, 2).coerceIn(1, 8)
                val pool = Pool.ALL.firstOrNull { it.name == poolName } ?: Pool.SUPPORTXMR
                startForegroundNotification("Starting miner…")
                telemetry = try { AndroidResourceTelemetry(this) } catch (e: Throwable) {
                    MinerLog.log("Thermal telemetry unavailable: ${e.javaClass.simpleName}: ${e.message}")
                    null
                }
                MinerLog.log("Mining service started ($threads thread(s), pool ${pool.name})")
                MinerLog.log(MinerLog.deviceInfo())
                try { engine?.stop() } catch (_: Throwable) {}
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
        val status = telemetry?.sample()?.thermalStatus ?: return
        if (status == AndroidThermalStatus.Critical || status == AndroidThermalStatus.Shutdown) {
            stopMining()
            lastStats = MiningStats(status = "Stopped: device too hot ($status). Let it cool down.")
            statsListener?.invoke(lastStats)
            stopSelf()
        }
    }

    private fun stopMining() {
        try { engine?.stop() } catch (_: Throwable) {}; engine = null
        try { wakeLock?.release() } catch (_: Exception) {}
        wakeLock = null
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

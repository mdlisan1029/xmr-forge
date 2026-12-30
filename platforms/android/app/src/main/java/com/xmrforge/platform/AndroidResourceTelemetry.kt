package com.xmrforge.platform

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.io.File
import java.util.concurrent.Executor

/**
 * Reads Android thermal status and system-wide CPU utilization.
 * Telemetry only: this class does not throttle CPU or control a miner.
 * The first CPU sample is null because utilization needs two counter snapshots.
 */
class AndroidResourceTelemetry(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private val powerManager =
        context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    @Volatile
    private var latestThermalStatus = AndroidThermalStatus.Unknown

    private var previousCpuCounters: CpuCounters? = null

    // NOTE: PowerManager.OnThermalStatusChangedListener exists only on API 29+.
    // Referencing it in a field initializer crashes the whole app on Android 9
    // (itel Vision 1 Plus) the moment this class is created. Keep it as Any?
    // and only touch the real type inside the API 29+ guard / helper below.
    private var thermalListener: Any? = null

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            try {
                latestThermalStatus = mapThermalStatus(powerManager.currentThermalStatus)
                thermalListener = ThermalListenerHelper.register(powerManager) { status ->
                    latestThermalStatus = mapThermalStatus(status)
                }
            } catch (_: Throwable) {
                latestThermalStatus = AndroidThermalStatus.Unknown
            }
        }
    }

    @Synchronized
    fun sample(): AndroidResourceSample = AndroidResourceSample(
        cpuPercent = readSystemCpuPercent(),
        thermalStatus = latestThermalStatus,
        batteryTempC = readBatteryTemperatureC(),
    )

    /**
     * Android 9 has no public PowerManager thermal-status API. The battery
     * temperature broadcast is available on older releases and provides a
     * conservative fallback; it is not a direct CPU-die temperature reading.
     */
    private fun readBatteryTemperatureC(): Float? {
        return try {
            val intent = appContext.registerReceiver(
                null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            ) ?: return null
            val tenthsC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            if (tenthsC <= 0 || tenthsC == Int.MIN_VALUE) null else tenthsC / 10.0f
        } catch (_: Throwable) {
            null
        }
    }

    private fun readSystemCpuPercent(): Float? {
        val current = readCpuCounters() ?: return null
        val previous = previousCpuCounters
        previousCpuCounters = current
        if (previous == null) return null

        val totalDelta = current.total - previous.total
        val idleDelta = current.idle - previous.idle
        if (totalDelta <= 0L || idleDelta < 0L || idleDelta > totalDelta) return null

        val busy = totalDelta - idleDelta
        return (busy.toDouble() * 100.0 / totalDelta.toDouble())
            .toFloat()
            .takeIf { it.isFinite() && it in 0.0f..100.0f }
    }

    private fun readCpuCounters(): CpuCounters? {
        return try {
            File("/proc/stat").bufferedReader().use { reader ->
                val line = reader.readLine() ?: return null
                val fields = line.trim().split(Regex("\\s+"))
                if (fields.size < 5 || fields[0] != "cpu") return null

                // Include user, nice, system, idle, iowait, irq, softirq, steal.
                // Guest counters are excluded because Linux includes them in user/nice.
                val values = fields.drop(1).take(8).map { it.toLongOrNull() ?: return null }
                if (values.size < 4 || values.any { it < 0L }) return null

                var total = 0L
                for (value in values) {
                    if (Long.MAX_VALUE - total < value) return null
                    total += value
                }
                val idle = values[3] + (values.getOrNull(4) ?: 0L)
                if (idle < values[3] || idle > total) return null
                CpuCounters(total, idle)
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun close() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            try { ThermalListenerHelper.unregister(powerManager, thermalListener) } catch (_: Throwable) {}
        }
    }

    private fun mapThermalStatus(status: Int): AndroidThermalStatus = when (status) {
        PowerManager.THERMAL_STATUS_NONE,
        PowerManager.THERMAL_STATUS_LIGHT -> AndroidThermalStatus.Normal

        PowerManager.THERMAL_STATUS_MODERATE,
        PowerManager.THERMAL_STATUS_SEVERE -> AndroidThermalStatus.Serious

        PowerManager.THERMAL_STATUS_CRITICAL,
        PowerManager.THERMAL_STATUS_EMERGENCY -> AndroidThermalStatus.Critical

        PowerManager.THERMAL_STATUS_SHUTDOWN -> AndroidThermalStatus.Shutdown
        else -> AndroidThermalStatus.Unknown
    }

    private data class CpuCounters(val total: Long, val idle: Long)
}

enum class AndroidThermalStatus {
    Normal,
    Serious,
    Critical,
    Shutdown,
    Unknown,
}

data class AndroidResourceSample(
    val cpuPercent: Float?,
    val thermalStatus: AndroidThermalStatus,
    val batteryTempC: Float?,
)

/** Only loaded on API 29+; isolates the API-29 listener type from older devices. */
private object ThermalListenerHelper {
    fun register(pm: PowerManager, onStatus: (Int) -> Unit): Any {
        val listener = PowerManager.OnThermalStatusChangedListener { status -> onStatus(status) }
        pm.addThermalStatusListener(Executor { it.run() }, listener)
        return listener
    }

    fun unregister(pm: PowerManager, listener: Any?) {
        if (listener is PowerManager.OnThermalStatusChangedListener) {
            pm.removeThermalStatusListener(listener)
        }
    }
}

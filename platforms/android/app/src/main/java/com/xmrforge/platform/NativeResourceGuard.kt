package com.xmrforge.platform

/**
 * Thin, fail-closed JNI adapter for the Rust ResourceGuard.
 *
 * Native library absence or linkage failure is never treated as permission
 * to mine. Decision codes are a stable contract with xmr-forge-android-bridge.
 */
internal object NativeResourceGuard {
    const val CONTINUE = 0
    const val REDUCE_CPU_LIMIT = 1
    const val REDUCE_CPU_UNAVAILABLE = 2
    const val REDUCE_THERMAL_SERIOUS = 3
    const val STOP_THERMAL_CRITICAL = 10
    const val STOP_THERMAL_SHUTDOWN = 11
    const val STOP_THERMAL_UNKNOWN = 12
    const val STOP_INVALID_CPU = 13
    const val STOP_INVALID_LIMIT = 14
    const val STOP_BRIDGE_ERROR = 15
    const val STOP_NATIVE_UNAVAILABLE = 16

    @Volatile
    private var libraryLoaded = false

    init {
        libraryLoaded = try {
            System.loadLibrary("xmr_forge_android")
            true
        } catch (_: LinkageError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    @JvmStatic
    private external fun nativeEvaluate(
        cpuPercent: Float,
        hasCpu: Boolean,
        thermalCode: Int,
        maxCpuPercent: Int,
    ): Int

    fun evaluate(sample: AndroidResourceSample?, maxCpuPercent: Int): Int {
        if (!libraryLoaded) return STOP_NATIVE_UNAVAILABLE
        if (sample == null) return STOP_BRIDGE_ERROR

        val thermalCode = when (sample.thermalStatus) {
            AndroidThermalStatus.Normal -> 0
            AndroidThermalStatus.Serious -> 1
            AndroidThermalStatus.Critical -> 2
            AndroidThermalStatus.Shutdown -> 3
            AndroidThermalStatus.Unknown -> 4
        }

        return try {
            nativeEvaluate(
                sample.cpuPercent ?: 0.0f,
                sample.cpuPercent != null,
                thermalCode,
                maxCpuPercent,
            )
        } catch (_: LinkageError) {
            STOP_NATIVE_UNAVAILABLE
        } catch (_: RuntimeException) {
            STOP_BRIDGE_ERROR
        }
    }

    fun describe(decision: Int): String = when (decision) {
        CONTINUE -> "Continue · within current policy"
        REDUCE_CPU_LIMIT -> "Reduce load · CPU limit exceeded"
        REDUCE_CPU_UNAVAILABLE -> "Reduce load · CPU telemetry unavailable"
        REDUCE_THERMAL_SERIOUS -> "Reduce load · serious thermal state"
        STOP_THERMAL_CRITICAL -> "STOP · critical thermal state"
        STOP_THERMAL_SHUTDOWN -> "STOP · device thermal shutdown state"
        STOP_THERMAL_UNKNOWN -> "STOP · thermal telemetry unavailable"
        STOP_INVALID_CPU -> "STOP · invalid CPU telemetry"
        STOP_INVALID_LIMIT -> "STOP · invalid CPU limit"
        STOP_BRIDGE_ERROR -> "STOP · native safety bridge error"
        STOP_NATIVE_UNAVAILABLE -> "STOP · native safety library unavailable"
        else -> "STOP · unrecognized safety decision"
    }
}

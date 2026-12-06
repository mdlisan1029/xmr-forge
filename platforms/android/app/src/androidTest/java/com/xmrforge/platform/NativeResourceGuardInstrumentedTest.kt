package com.xmrforge.platform

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on an Android runtime so System.loadLibrary and the exported JNI symbol
 * are exercised together. These tests verify policy mapping only; they do not
 * start or control a mining process.
 */
@RunWith(AndroidJUnit4::class)
class NativeResourceGuardInstrumentedTest {

    @Test
    fun nativeLibraryLoadsAndNormalPolicyContinues() {
        val sample = AndroidResourceSample(
            cpuPercent = 20.0f,
            thermalStatus = AndroidThermalStatus.Normal,
        )

        assertEquals(
            NativeResourceGuard.CONTINUE,
            NativeResourceGuard.evaluate(sample, 80),
        )
    }

    @Test
    fun seriousThermalStateRequestsLoadReduction() {
        val sample = AndroidResourceSample(
            cpuPercent = 20.0f,
            thermalStatus = AndroidThermalStatus.Serious,
        )

        assertEquals(
            NativeResourceGuard.REDUCE_THERMAL_SERIOUS,
            NativeResourceGuard.evaluate(sample, 80),
        )
    }

    @Test
    fun unknownThermalStateFailsClosed() {
        val sample = AndroidResourceSample(
            cpuPercent = 20.0f,
            thermalStatus = AndroidThermalStatus.Unknown,
        )

        assertEquals(
            NativeResourceGuard.STOP_THERMAL_UNKNOWN,
            NativeResourceGuard.evaluate(sample, 80),
        )
    }

    @Test
    fun unavailableCpuTelemetryRequestsLoadReduction() {
        val sample = AndroidResourceSample(
            cpuPercent = null,
            thermalStatus = AndroidThermalStatus.Normal,
        )

        assertEquals(
            NativeResourceGuard.REDUCE_CPU_UNAVAILABLE,
            NativeResourceGuard.evaluate(sample, 80),
        )
    }
}

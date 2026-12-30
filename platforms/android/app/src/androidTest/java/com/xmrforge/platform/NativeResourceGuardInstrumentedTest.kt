package com.xmrforge.platform

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import java.io.File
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
    fun processControllerRejectsInvalidPinnedHashBeforeSpawn() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidProcessController(context)
        val result = controller.startVerified(
            File(context.filesDir, "not-a-real-miner"),
            "not-a-sha256",
            emptyList(),
        )
        assertEquals(AndroidProcessController.StartResult.INVALID_HASH, result)
        assertEquals(AndroidProcessController.StopResult.NOT_RUNNING, controller.stop())
    }

    @Test
    fun processControllerRejectsExecutablesOutsidePrivateAppDirectory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidProcessController(context)
        val result = controller.startVerified(
            File("/system/bin/sh"),
            "a".repeat(64),
            listOf("-c", "exit 0"),
        )
        assertEquals(AndroidProcessController.StartResult.INVALID_PATH, result)
    }

    @Test
    fun nativeLibraryLoadsAndNormalPolicyContinues() {
        val sample = AndroidResourceSample(
            cpuPercent = 20.0f,
            thermalStatus = AndroidThermalStatus.Normal,
            batteryTempC = null,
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
            batteryTempC = null,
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
            batteryTempC = null,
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
            batteryTempC = null,
            batteryTempC = null,
        )

        assertEquals(
            NativeResourceGuard.REDUCE_CPU_UNAVAILABLE,
            NativeResourceGuard.evaluate(sample, 80),
        )
    }
}

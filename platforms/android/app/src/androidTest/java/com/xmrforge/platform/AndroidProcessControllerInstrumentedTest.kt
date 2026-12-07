package com.xmrforge.platform

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises real Android child-process creation and termination using a
 * harmless system sleep command copied into the app-private test directory.
 * No miner, network connection, or external artifact is used.
 */
@RunWith(AndroidJUnit4::class)
class AndroidProcessControllerInstrumentedTest {

    @Test
    fun verifiedChildStartsAndReduceDecisionStopsIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidProcessController(context)
        val executable = createSleepFixture(context, "reduce-stop-fixture")

        assertEquals(
            AndroidProcessController.StartResult.STARTED,
            controller.startVerified(executable, sha256(executable), emptyList()),
        )
        try {
            assertTrue(controller.isRunning())
            assertEquals(
                AndroidProcessController.StopResult.STOPPED,
                controller.enforceSafetyDecision(NativeResourceGuard.REDUCE_THERMAL_SERIOUS),
            )
            assertFalse(controller.isRunning())
            assertEquals(AndroidProcessController.StopResult.NOT_RUNNING, controller.stop())
        } finally {
            controller.stop()
        }
    }

    @Test
    fun continueDecisionLeavesVerifiedChildRunning() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidProcessController(context)
        val executable = createSleepFixture(context, "continue-fixture")

        assertEquals(
            AndroidProcessController.StartResult.STARTED,
            controller.startVerified(executable, sha256(executable), emptyList()),
        )
        try {
            assertEquals(
                AndroidProcessController.StopResult.UNCHANGED,
                controller.enforceSafetyDecision(NativeResourceGuard.CONTINUE),
            )
            assertTrue(controller.isRunning())
            assertEquals(AndroidProcessController.StopResult.STOPPED, controller.stop())
            assertFalse(controller.isRunning())
        } finally {
            controller.stop()
        }
    }

    @Test
    fun unknownSafetyDecisionStopsVerifiedChild() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidProcessController(context)
        val executable = createSleepFixture(context, "unknown-decision-fixture")

        assertEquals(
            AndroidProcessController.StartResult.STARTED,
            controller.startVerified(executable, sha256(executable), emptyList()),
        )
        try {
            assertEquals(
                AndroidProcessController.StopResult.STOPPED,
                controller.enforceSafetyDecision(999),
            )
            assertFalse(controller.isRunning())
        } finally {
            controller.stop()
        }
    }

    @Test
    fun duplicateStartDoesNotCreateSecondChild() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidProcessController(context)
        val executable = createSleepFixture(context, "duplicate-fixture")
        val digest = sha256(executable)

        assertEquals(
            AndroidProcessController.StartResult.STARTED,
            controller.startVerified(executable, digest, emptyList()),
        )
        try {
            assertEquals(
                AndroidProcessController.StartResult.ALREADY_RUNNING,
                controller.startVerified(executable, digest, emptyList()),
            )
            assertTrue(controller.isRunning())
        } finally {
            controller.stop()
        }
    }

    @Test
    fun modifiedExecutableFailsPinnedHashVerification() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidProcessController(context)
        val executable = createSleepFixture(context, "hash-mismatch-fixture")
        val wrongDigest = "0".repeat(64)

        assertEquals(
            AndroidProcessController.StartResult.HASH_MISMATCH,
            controller.startVerified(executable, wrongDigest, emptyList()),
        )
        assertFalse(controller.isRunning())
    }

    private fun createSleepFixture(context: Context, name: String): File {
        val directory = File(context.filesDir, "process-controller-tests").apply {
            check(mkdirs() || isDirectory)
        }
        val fixture = File(directory, name)
        // The script replaces itself with Android's harmless sleep utility.
        // This tests ProcessBuilder and termination without running a miner.
        fixture.writeText("#!/system/bin/sh\nexec /system/bin/sleep 60\n")
        check(fixture.setExecutable(true, true))
        return fixture.canonicalFile
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

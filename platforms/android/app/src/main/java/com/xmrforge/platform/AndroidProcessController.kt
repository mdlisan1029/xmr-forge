package com.xmrforge.platform

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Owns at most one verified native child process.
 *
 * This controller is intentionally not wired to the service yet: the app has
 * no approved/pinned XMRig release artifact or end-to-end mining consent flow.
 * Callers must supply an application-pinned SHA-256, never a digest from UI or
 * a remote response. Arguments must be built by a trusted engine adapter.
 */
internal class AndroidProcessController(context: Context) {
    private val appFilesDir = context.applicationContext.filesDir.canonicalFile
    private val lock = Any()
    private var child: Process? = null

    enum class StartResult {
        STARTED,
        ALREADY_RUNNING,
        INVALID_PATH,
        INVALID_HASH,
        HASH_MISMATCH,
        NOT_EXECUTABLE,
        START_FAILED,
    }

    enum class StopResult {
        STOPPED,
        NOT_RUNNING,
        STOP_FAILED,
        INTERRUPTED,
    }

    fun isRunning(): Boolean = synchronized(lock) {
        val current = child ?: return@synchronized false
        if (current.isAlive) {
            true
        } else {
            child = null
            false
        }
    }

    /**
     * Starts an executable only after canonical-path and SHA-256 verification.
     * No shell is used; each argument is passed as a separate argv element.
     */
    fun startVerified(
        executable: File,
        pinnedSha256: String,
        arguments: List<String>,
    ): StartResult = synchronized(lock) {
        val existing = child
        if (existing != null && existing.isAlive) return@synchronized StartResult.ALREADY_RUNNING
        child = null

        if (!pinnedSha256.matches(Regex("^[0-9a-fA-F]{64}$"))) {
            return@synchronized StartResult.INVALID_HASH
        }

        val canonical = try {
            executable.canonicalFile
        } catch (_: Exception) {
            return@synchronized StartResult.INVALID_PATH
        }
        val root = appFilesDir.path + File.separator
        if (!canonical.path.startsWith(root) || !canonical.isFile) {
            return@synchronized StartResult.INVALID_PATH
        }
        if (!canonical.canExecute()) return@synchronized StartResult.NOT_EXECUTABLE

        val actualHash = try {
            sha256(canonical)
        } catch (_: Exception) {
            return@synchronized StartResult.START_FAILED
        }
        if (!actualHash.equals(pinnedSha256, ignoreCase = true)) {
            return@synchronized StartResult.HASH_MISMATCH
        }

        return@synchronized try {
            val command = ArrayList<String>(arguments.size + 1)
            command.add(canonical.absolutePath)
            command.addAll(arguments)

            val processBuilder = ProcessBuilder(command)
                .directory(appFilesDir)
                .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
            processBuilder.environment().clear()

            val started = processBuilder.start()
            child = started
            StartResult.STARTED
        } catch (_: Exception) {
            child = null
            StartResult.START_FAILED
        }
    }

    /**
     * Stop/Reduce decisions are fail-closed. ReduceLoad stops the process until
     * a verified runtime thread-control API is implemented.
     */
    fun enforceSafetyDecision(decisionCode: Int): StopResult {
        return when (decisionCode) {
            NativeResourceGuard.CONTINUE -> {
                if (isRunning()) StopResult.NOT_RUNNING /* no stop requested */
                else StopResult.NOT_RUNNING
            }
            NativeResourceGuard.REDUCE_CPU_LIMIT,
            NativeResourceGuard.REDUCE_CPU_UNAVAILABLE,
            NativeResourceGuard.REDUCE_THERMAL_SERIOUS,
            NativeResourceGuard.STOP_THERMAL_CRITICAL,
            NativeResourceGuard.STOP_THERMAL_SHUTDOWN,
            NativeResourceGuard.STOP_THERMAL_UNKNOWN,
            NativeResourceGuard.STOP_INVALID_CPU,
            NativeResourceGuard.STOP_INVALID_LIMIT,
            NativeResourceGuard.STOP_BRIDGE_ERROR,
            NativeResourceGuard.STOP_NATIVE_UNAVAILABLE -> stop()
            else -> stop()
        }
    }

    fun stop(): StopResult = synchronized(lock) {
        val current = child ?: return@synchronized StopResult.NOT_RUNNING
        try {
            if (!current.isAlive) {
                child = null
                return@synchronized StopResult.STOPPED
            }

            current.destroy()
            if (!current.waitFor(STOP_GRACE_MS, TimeUnit.MILLISECONDS)) {
                current.destroyForcibly()
                if (!current.waitFor(STOP_FORCE_WAIT_MS, TimeUnit.MILLISECONDS)) {
                    return@synchronized StopResult.STOP_FAILED
                }
            }
            child = null
            StopResult.STOPPED
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            StopResult.INTERRUPTED
        } catch (_: Exception) {
            StopResult.STOP_FAILED
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val STOP_GRACE_MS = 2_000L
        const val STOP_FORCE_WAIT_MS = 2_000L
    }
}

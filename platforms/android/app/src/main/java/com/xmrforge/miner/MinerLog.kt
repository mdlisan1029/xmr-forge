package com.xmrforge.miner

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-app log + crash capture. If anything still crashes, the next launch
 * shows the exact error on screen (copyable) instead of silently exiting.
 */
object MinerLog {
    private const val MAX_LINES = 200
    private val lines = ArrayDeque<String>()
    @Volatile var listener: ((String) -> Unit)? = null
    @Volatile private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        installCrashHandler()
    }

    @Synchronized
    fun log(message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "[$stamp] $message"
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
        try { listener?.invoke(snapshot()) } catch (_: Throwable) {}
    }

    @Synchronized
    fun snapshot(): String = lines.joinToString("\n")

    fun deviceInfo(): String =
        "Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} " +
            "(API ${Build.VERSION.SDK_INT}), ABI: ${Build.SUPPORTED_ABIS.joinToString()}, " +
            "cores: ${Runtime.getRuntime().availableProcessors()}"

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val report = "XMR Forge crash report\n${deviceInfo()}\n" +
                    "Thread: ${thread.name}\n\n$sw\n\n--- recent log ---\n${snapshot()}"
                appContext?.let { File(it.filesDir, "crash.log").writeText(report) }
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, error)
        }
    }

    fun pendingCrash(context: Context): String? = try {
        val file = File(context.filesDir, "crash.log")
        if (file.exists() && file.length() > 0) file.readText() else null
    } catch (_: Throwable) { null }

    fun clearCrash(context: Context) {
        try { File(context.filesDir, "crash.log").delete() } catch (_: Throwable) {}
    }
}

package com.xmrforge.miner

/**
 * Guarded JNI bridge. A native-library load failure must surface as a
 * readable error in the UI/log, never as a silent app exit.
 */
object RandomXBridge {
    val loadError: String?

    init {
        loadError = try {
            System.loadLibrary("xmrforge")
            null
        } catch (e: Throwable) {
            "Native library failed to load (${e.javaClass.simpleName}: ${e.message}). " +
                "This build may not match your phone CPU."
        }
        if (loadError != null) MinerLog.log("ERROR: $loadError")
    }

    private external fun nativeInitCache(seed: ByteArray): Boolean
    private external fun nativeCreateVm(): Long
    private external fun nativeDestroyVm(handle: Long)
    private external fun nativeHash(handle: Long, blob: ByteArray, nonce: Int): ByteArray?
    private external fun nativeLastError(): String

    fun initCache(seed: ByteArray): Boolean {
        if (loadError != null) return false
        return try {
            val ok = nativeInitCache(seed)
            if (!ok) MinerLog.log("RandomX cache init failed: ${lastError()}")
            ok
        } catch (e: Throwable) {
            MinerLog.log("RandomX cache init error: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    fun createVm(): Long {
        if (loadError != null) return 0L
        return try {
            val vm = nativeCreateVm()
            if (vm == 0L) MinerLog.log("RandomX VM create failed: ${lastError()}")
            vm
        } catch (e: Throwable) {
            MinerLog.log("RandomX VM error: ${e.javaClass.simpleName}: ${e.message}")
            0L
        }
    }

    fun destroyVm(handle: Long) {
        if (loadError != null || handle == 0L) return
        try { nativeDestroyVm(handle) } catch (_: Throwable) {}
    }

    fun hash(handle: Long, blob: ByteArray, nonce: Int): ByteArray? {
        if (loadError != null || handle == 0L) return null
        return try { nativeHash(handle, blob, nonce) } catch (e: Throwable) {
            MinerLog.log("RandomX hash error: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }

    private fun lastError(): String = try { nativeLastError() } catch (_: Throwable) { "unknown" }
}

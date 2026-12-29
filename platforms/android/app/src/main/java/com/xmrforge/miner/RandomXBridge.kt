package com.xmrforge.miner

object RandomXBridge {
    init { System.loadLibrary("xmrforge") }
    external fun nativeInitCache(seed: ByteArray): Boolean
    external fun nativeCreateVm(): Long
    external fun nativeDestroyVm(handle: Long)
    external fun nativeHash(handle: Long, blob: ByteArray, nonce: Int): ByteArray?
}

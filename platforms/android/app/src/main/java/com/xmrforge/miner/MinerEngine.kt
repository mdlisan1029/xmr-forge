package com.xmrforge.miner

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

data class Pool(val name: String, val host: String, val port: Int) {
    companion object {
        val SUPPORTXMR = Pool("SupportXMR", "pool.supportxmr.com", 3333)
        val NANOPOOL = Pool("Nanopool EU", "xmr-eu1.nanopool.org", 14444)
        val ALL = listOf(SUPPORTXMR, NANOPOOL)
    }
}

data class MiningStats(
    val running: Boolean = false,
    val status: String = "Stopped",
    val hashrate: Double = 0.0,
    val accepted: Long = 0,
    val rejected: Long = 0,
    val hashes: Long = 0,
    val difficulty: Long = 0,
    val uptimeSec: Long = 0
)

/**
 * Real Monero pool miner: stratum login/job/submit + RandomX light mode.
 * Mining starts only from an explicit user action; nothing runs hidden.
 */
class MinerEngine(
    private val wallet: String,
    private val pool: Pool,
    private val threadCount: Int,
    private val onStats: (MiningStats) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val hashes = AtomicLong(0)
    private val accepted = AtomicLong(0)
    private val rejected = AtomicLong(0)
    @Volatile private var status = "Stopped"
    @Volatile private var difficulty = 0L
    @Volatile private var socket: Socket? = null
    @Volatile private var writer: PrintWriter? = null
    @Volatile private var currentJob: Job? = null
    private var startedAt = 0L
    private var requestId = 1

    private data class Job(val id: String, val blob: ByteArray, val target: Long, val seed: ByteArray)

    fun start() {
        if (!running.compareAndSet(false, true)) return
        startedAt = System.currentTimeMillis()
        thread(name = "stratum", isDaemon = true) { try { stratumLoop() } catch (e: Throwable) { MinerLog.log("Stratum thread error: ${e.javaClass.simpleName}: ${e.message}"); status = "Error: ${e.message}"; running.set(false); emitStats() } }
        thread(name = "stats", isDaemon = true) {
            while (running.get()) { try { emitStats() } catch (_: Throwable) {} ; Thread.sleep(1000) }
        }
    }

    fun stop() {
        running.set(false)
        status = "Stopped"
        try { socket?.close() } catch (_: Exception) {}
        emitStats()
    }

    private fun emitStats() {
        val elapsed = (System.currentTimeMillis() - startedAt) / 1000.0
        onStats(MiningStats(running.get(), status,
            if (elapsed > 2) hashes.get() / elapsed else 0.0,
            accepted.get(), rejected.get(), hashes.get(), difficulty,
            if (startedAt > 0) (System.currentTimeMillis() - startedAt) / 1000 else 0))
    }

    private fun stratumLoop() {
        var backoff = 2000L
        while (running.get()) {
            try {
                status = "Connecting to ${pool.name}…"; MinerLog.log("Connecting to ${pool.host}:${pool.port}"); emitStats()
                val sock = Socket(pool.host, pool.port)
                sock.soTimeout = 120_000
                socket = sock
                writer = PrintWriter(sock.getOutputStream(), true)
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                send(JSONObject().put("id", requestId++).put("jsonrpc", "2.0").put("method", "login")
                    .put("params", JSONObject().put("login", wallet).put("pass", "x")
                        .put("agent", "XMRForge/0.2.1 (education)")))
                status = "Logging in…"; emitStats()
                var sessionId = ""
                while (running.get()) {
                    val line = reader.readLine() ?: throw Exception("Pool closed connection")
                    val msg = JSONObject(line)
                    val result = msg.optJSONObject("result")
                    if (result != null && result.has("id") && result.has("job")) {
                        sessionId = result.getString("id")
                        status = "Mining on ${pool.name}"; backoff = 2000; MinerLog.log("Logged in to ${pool.name}, job received")
                        handleJob(result.getJSONObject("job"), sessionId)
                    } else if (msg.optString("method") == "job") {
                        handleJob(msg.getJSONObject("params"), sessionId)
                    } else if (result != null && result.optString("status") == "OK") {
                        accepted.incrementAndGet(); status = "Share accepted ✓"; MinerLog.log("Share ACCEPTED (total ${accepted.get()})")
                    } else if (msg.has("error") && !msg.isNull("error")) {
                        val err = msg.getJSONObject("error").optString("message", "pool error")
                        if (sessionId.isEmpty()) throw Exception("Login failed: $err")
                        rejected.incrementAndGet(); status = "Share rejected: $err"; MinerLog.log("Share rejected: $err")
                    }
                    emitStats()
                }
            } catch (e: Throwable) {
                if (!running.get()) break
                MinerLog.log("Pool connection error: ${e.javaClass.simpleName}: ${e.message}")
                status = "Reconnecting… (${e.message ?: "network error"})"; emitStats()
                Thread.sleep(backoff); backoff = minOf(backoff * 2, 30_000)
            } finally {
                try { socket?.close() } catch (_: Exception) {}
            }
        }
    }

    @Synchronized private fun send(json: JSONObject) { writer?.println(json.toString()) }

    private var workersStarted = false
    private fun handleJob(jobJson: JSONObject, sessionId: String) {
        val blob = hexToBytes(jobJson.getString("blob"))
        val seed = hexToBytes(jobJson.getString("seed_hash"))
        val targetHex = jobJson.getString("target")
        val targetBytes = hexToBytes(targetHex)
        var target = 0L
        for (i in targetBytes.indices) target = target or ((targetBytes[i].toLong() and 0xFF) shl (8 * i))
        if (target == 0L) target = 0xFFFFFFFFL
        difficulty = 0xFFFFFFFFL / target
        val job = Job(jobJson.getString("job_id"), blob, target, seed)
        val seedChanged = currentJob?.seed?.contentEquals(seed) != true
        currentJob = job
        if (seedChanged) {
            status = "Initializing RandomX cache (256 MB, may take a minute on slow phones)…"; emitStats()
            MinerLog.log("New seed: initializing RandomX cache (256 MB). Slow phones can take 1-3 minutes; please wait, do not close the app.")
            System.gc()
            if (!RandomXBridge.initCache(seed)) {
                status = "RandomX cache failed — see log below (low memory?)"
                MinerLog.log("Cache init failed. Free RAM by closing other apps, then try again with 1 thread.")
                return
            }
            MinerLog.log("RandomX cache ready")
            status = "Mining on ${pool.name}"
        }
        if (!workersStarted) {
            workersStarted = true
            repeat(threadCount) { index ->
                thread(name = "miner-$index", isDaemon = true) { try { mineLoop(index, sessionId) } catch (e: Throwable) { MinerLog.log("Miner thread $index error: ${e.javaClass.simpleName}: ${e.message}") } }
            }
        }
    }

    private fun mineLoop(index: Int, sessionId: String) {
        val vm = RandomXBridge.createVm()
        if (vm == 0L) { status = "RandomX VM failed to start"; return }
        var nonce = index * 1_000_000
        try {
            while (running.get()) {
                val job = currentJob ?: run { Thread.sleep(200); continue }
                val hash = RandomXBridge.hash(vm, job.blob, nonce) ?: run { Thread.sleep(500); continue }
                hashes.incrementAndGet()
                if (meetsTarget(hash, job.target) && currentJob?.id == job.id) {
                    val nonceBytes = byteArrayOf(
                        (nonce and 0xFF).toByte(), ((nonce shr 8) and 0xFF).toByte(),
                        ((nonce shr 16) and 0xFF).toByte(), ((nonce shr 24) and 0xFF).toByte())
                    send(JSONObject().put("id", requestId++).put("jsonrpc", "2.0").put("method", "submit")
                        .put("params", JSONObject().put("id", sessionId).put("job_id", job.id)
                            .put("nonce", bytesToHex(nonceBytes)).put("result", bytesToHex(hash))))
                    status = "Share submitted…"; MinerLog.log("Share found and submitted")
                }
                nonce += threadCount
            }
        } finally { RandomXBridge.destroyVm(vm) }
    }

    companion object {
        fun meetsTarget(hash: ByteArray, target32: Long): Boolean {
            var top = 0uL
            for (i in 0 until 8) top = top or ((hash[24 + i].toULong() and 0xFFuL) shl (8 * i))
            return top <= (target32.toULong() shl 32)
        }
        fun hexToBytes(hex: String): ByteArray =
            ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        fun bytesToHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
    }
}

package com.xmrforge.miner

import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

data class Pool(
    val name: String,
    val host: String,
    val port: Int,
    val tls: Boolean = false
) {
    companion object {
        val SUPPORTXMR = Pool("SupportXMR", "pool.supportxmr.com", 3333)
        // Nanopool's official Monero ports are 10300 (TCP) and 10343 (TLS).
        val NANOPOOL_ASIA = Pool("Nanopool Asia", "xmr-asia1.nanopool.org", 10343, tls = true)
        val NANOPOOL_EU = Pool("Nanopool EU", "xmr-eu1.nanopool.org", 10343, tls = true)
        // Kryptex publishes a Singapore XMR endpoint on port 7029.
        val KRYPTEX_SG = Pool("Kryptex Singapore", "xmr-sg.kryptex.network", 7029)
        val ALL = listOf(SUPPORTXMR, NANOPOOL_ASIA, NANOPOOL_EU, KRYPTEX_SG)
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
    val uptimeSec: Long = 0,
    val connected: Boolean = false,
    val poolName: String = ""
)

/**
 * User-started Monero Stratum client with RandomX light mode.
 * Pool failover is sequential; worker threads survive reconnects and use
 * the current login session rather than retaining a stale session ID.
 */
class MinerEngine(
    private val wallet: String,
    private val pool: Pool,
    private val threadCount: Int,
    private val onStats: (MiningStats) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val connected = AtomicBoolean(false)
    private val hashes = AtomicLong(0)
    private val accepted = AtomicLong(0)
    private val rejected = AtomicLong(0)
    private val requestId = AtomicInteger(1)
    private val workersStarted = AtomicBoolean(false)
    private val pauseWorkers = AtomicBoolean(false)
    private val activeHashes = AtomicInteger(0)
    private val cacheGeneration = AtomicLong(0)

    @Volatile private var status = "Stopped"
    @Volatile private var difficulty = 0L
    @Volatile private var socket: Socket? = null
    @Volatile private var writer: PrintWriter? = null
    @Volatile private var currentJob: Job? = null
    @Volatile private var currentSeed: ByteArray? = null
    @Volatile private var activePool: Pool = pool
    private var startedAt = 0L

    private data class Job(
        val id: String,
        val blob: ByteArray,
        val target: Long,
        val seed: ByteArray,
        val sessionId: String
    )

    fun start() {
        if (!running.compareAndSet(false, true)) return
        startedAt = System.currentTimeMillis()
        thread(name = "stratum", isDaemon = true) {
            try {
                stratumLoop()
            } catch (e: Throwable) {
                MinerLog.log("Stratum thread error: ${e.javaClass.simpleName}: ${e.message}")
                status = "Error: ${e.message}"
                connected.set(false)
                running.set(false)
                emitStats()
            }
        }
        thread(name = "stats", isDaemon = true) {
            while (running.get()) {
                try { emitStats() } catch (_: Throwable) {}
                try { Thread.sleep(1000) } catch (_: InterruptedException) { break }
            }
        }
    }

    fun stop() {
        running.set(false)
        connected.set(false)
        currentJob = null
        status = "Stopped"
        try { socket?.close() } catch (_: Exception) {}
        emitStats()
    }

    private fun emitStats() {
        val elapsed = (System.currentTimeMillis() - startedAt) / 1000.0
        onStats(
            MiningStats(
                running.get(), status,
                if (elapsed > 2) hashes.get() / elapsed else 0.0,
                accepted.get(), rejected.get(), hashes.get(), difficulty,
                if (startedAt > 0) (System.currentTimeMillis() - startedAt) / 1000 else 0,
                connected.get(), activePool.name
            )
        )
    }

    /**
     * Use an explicit no-proxy socket and a bounded connect timeout. This
     * prevents an Android-configured SOCKS proxy from silently redirecting
     * a raw Stratum connection to localhost.
     */
    private fun openPoolSocket(candidate: Pool): Socket {
        val addresses = InetAddress.getAllByName(candidate.host)
        MinerLog.log("DNS ${candidate.host}: ${addresses.joinToString { it.hostAddress ?: "unknown" }}")
        var lastError: Throwable? = null

        for (address in addresses) {
            val raw = Socket(Proxy.NO_PROXY)
            try {
                raw.connect(InetSocketAddress(address, candidate.port), 15_000)
                raw.soTimeout = 120_000
                raw.keepAlive = true
                raw.tcpNoDelay = true

                if (!candidate.tls) return raw

                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val ssl = factory.createSocket(raw, candidate.host, candidate.port, true) as SSLSocket
                val parameters = ssl.sslParameters
                parameters.endpointIdentificationAlgorithm = "HTTPS"
                ssl.sslParameters = parameters
                ssl.soTimeout = 120_000
                ssl.startHandshake()
                return ssl
            } catch (e: Throwable) {
                lastError = e
                try { raw.close() } catch (_: Exception) {}
            }
        }

        throw IOException(
            "Unable to connect to ${candidate.host}:${candidate.port}" +
                (lastError?.message?.let { " — $it" } ?: "")
        )
    }

    private fun stratumLoop() {
        var poolIndex = Pool.ALL.indexOf(pool).let { if (it >= 0) it else 0 }
        var backoff = 2_000L
        var failuresInCycle = 0

        while (running.get()) {
            val candidate = Pool.ALL[poolIndex]
            activePool = candidate
            try {
                status = "Connecting to ${candidate.name}…"
                MinerLog.log("Connecting directly to ${candidate.host}:${candidate.port}" +
                    if (candidate.tls) " (TLS)" else " (TCP)")
                emitStats()

                val sock = openPoolSocket(candidate)
                socket = sock
                writer = PrintWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8), true)
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))

                send(
                    JSONObject()
                        .put("id", requestId.getAndIncrement())
                        .put("jsonrpc", "2.0")
                        .put("method", "login")
                        .put(
                            "params",
                            JSONObject()
                                .put("login", wallet)
                                .put("pass", "x")
                                .put("agent", "XMRForge/0.2.4")
                        )
                )
                status = "Logging in to ${candidate.name}…"
                emitStats()
                var sessionId = ""

                while (running.get()) {
                    val line = reader.readLine() ?: throw IOException("Pool closed connection")
                    val msg = JSONObject(line)
                    val result = msg.optJSONObject("result")

                    if (result != null && result.has("id") && result.has("job")) {
                        sessionId = result.getString("id")
                        connected.set(true)
                        activePool = candidate
                        status = "Connected to ${candidate.name}; initializing job…"
                        failuresInCycle = 0
                        backoff = 2_000L
                        MinerLog.log("Logged in to ${candidate.name}; job received")
                        handleJob(result.getJSONObject("job"), sessionId)
                    } else if (msg.optString("method") == "job") {
                        if (sessionId.isEmpty()) throw IOException("Received job before login")
                        handleJob(msg.getJSONObject("params"), sessionId)
                    } else if (result != null && result.optString("status") == "OK") {
                        accepted.incrementAndGet()
                        status = "Share accepted"
                        MinerLog.log("Share ACCEPTED (total ${accepted.get()})")
                    } else if (msg.has("error") && !msg.isNull("error")) {
                        val error = msg.optJSONObject("error")?.optString("message", "pool error") ?: "pool error"
                        if (sessionId.isEmpty()) throw IOException("Login failed: $error")
                        rejected.incrementAndGet()
                        status = "Share rejected: $error"
                        MinerLog.log("Share rejected: $error")
                    }
                    emitStats()
                }
            } catch (e: Throwable) {
                connected.set(false)
                currentJob = null
                if (!running.get()) break

                MinerLog.log(
                    "Pool ${candidate.name} failed: ${e.javaClass.simpleName}: ${e.message}"
                )
                poolIndex = (poolIndex + 1) % Pool.ALL.size
                status = "Pool unavailable; trying ${Pool.ALL[poolIndex].name}…"
                emitStats()

                failuresInCycle++
                if (failuresInCycle % Pool.ALL.size == 0) {
                    try { Thread.sleep(backoff) } catch (_: InterruptedException) { break }
                    backoff = minOf(backoff * 2, 30_000L)
                }
            } finally {
                connected.set(false)
                writer = null
                try { socket?.close() } catch (_: Exception) {}
                socket = null
            }
        }
    }

    @Synchronized
    private fun send(json: JSONObject) {
        val out = writer ?: throw IOException("Pool socket is not connected")
        out.println(json.toString())
        if (out.checkError()) throw IOException("Failed writing to pool socket")
    }

    private fun handleJob(jobJson: JSONObject, sessionId: String) {
        val blob = hexToBytes(jobJson.getString("blob"))
        val seed = hexToBytes(jobJson.getString("seed_hash"))
        if (seed.isEmpty()) throw IOException("Pool job has no RandomX seed_hash")

        val targetBytes = hexToBytes(jobJson.getString("target"))
        // Monero's standard Stratum target is a 32-bit little-endian value.
        if (targetBytes.size != 4) {
            throw IOException("Pool supplied an unsupported target width: ${targetBytes.size} bytes")
        }
        var target = 0L
        for (i in targetBytes.indices) {
            target = target or ((targetBytes[i].toLong() and 0xFF) shl (8 * i))
        }
        if (target == 0L) throw IOException("Pool supplied a zero target")
        difficulty = 0xFFFFFFFFL / target

        currentJob = Job(jobJson.getString("job_id"), blob, target, seed, sessionId)
        val seedChanged = currentSeed?.contentEquals(seed) != true
        if (seedChanged) {
            pauseWorkers.set(true)
            try {
                while (running.get() && activeHashes.get() > 0) Thread.sleep(10)
                status = "Initializing RandomX light cache (256 MB)…"
                emitStats()
                MinerLog.log("New RandomX seed: initializing 256 MB light cache")
                System.gc()
                if (!RandomXBridge.initCache(seed)) {
                    currentJob = null
                    throw IOException("RandomX cache initialization failed; see native error log")
                }
                currentSeed = seed.copyOf()
                cacheGeneration.incrementAndGet()
                MinerLog.log("RandomX cache ready")
            } finally {
                pauseWorkers.set(false)
            }
        }

        status = "Mining on ${activePool.name}"
        ensureWorkers()
    }

    private fun ensureWorkers() {
        if (!workersStarted.compareAndSet(false, true)) return
        repeat(threadCount.coerceIn(1, 8)) { index ->
            thread(name = "miner-$index", isDaemon = true) {
                try {
                    mineLoop(index)
                } catch (e: Throwable) {
                    MinerLog.log("Miner thread $index error: ${e.javaClass.simpleName}: ${e.message}")
                }
            }
        }
    }

    private fun mineLoop(index: Int) {
        var vm = 0L
        var vmGeneration = -1L
        var nonce = index * 1_000_000

        try {
            while (running.get()) {
                if (pauseWorkers.get()) {
                    Thread.sleep(50)
                    continue
                }

                val generation = cacheGeneration.get()
                if (vm == 0L || vmGeneration != generation) {
                    if (vm != 0L) RandomXBridge.destroyVm(vm)
                    vm = RandomXBridge.createVm()
                    if (vm == 0L) {
                        MinerLog.log("RandomX VM unavailable for worker $index; retrying")
                        Thread.sleep(2_000)
                        continue
                    }
                    vmGeneration = generation
                }

                val job = currentJob ?: run { Thread.sleep(200); continue }
                activeHashes.incrementAndGet()
                val hash = try {
                    if (pauseWorkers.get()) null else RandomXBridge.hash(vm, job.blob, nonce)
                } finally {
                    activeHashes.decrementAndGet()
                }
                if (hash == null) continue

                hashes.incrementAndGet()
                val latest = currentJob
                if (meetsTarget(hash, job.target) &&
                    connected.get() &&
                    latest != null &&
                    latest.id == job.id &&
                    latest.sessionId == job.sessionId
                ) {
                    val nonceBytes = byteArrayOf(
                        (nonce and 0xFF).toByte(),
                        ((nonce shr 8) and 0xFF).toByte(),
                        ((nonce shr 16) and 0xFF).toByte(),
                        ((nonce shr 24) and 0xFF).toByte()
                    )
                    try {
                        send(
                            JSONObject()
                                .put("id", requestId.getAndIncrement())
                                .put("jsonrpc", "2.0")
                                .put("method", "submit")
                                .put(
                                    "params",
                                    JSONObject()
                                        .put("id", job.sessionId)
                                        .put("job_id", job.id)
                                        .put("nonce", bytesToHex(nonceBytes))
                                        .put("result", bytesToHex(hash))
                                )
                        )
                        status = "Share submitted…"
                        MinerLog.log("Share found and submitted to ${activePool.name}")
                    } catch (e: IOException) {
                        // A broken socket must not permanently kill a worker;
                        // the Stratum loop will reconnect and publish a new job.
                        MinerLog.log("Share submit deferred: ${e.message}")
                    }
                }
                nonce += threadCount.coerceAtLeast(1)
            }
        } finally {
            if (vm != 0L) RandomXBridge.destroyVm(vm)
        }
    }

    companion object {
        fun meetsTarget(hash: ByteArray, target32: Long): Boolean {
            if (hash.size < 32) return false
            var top = 0uL
            for (i in 0 until 8) {
                top = top or ((hash[24 + i].toULong() and 0xFFuL) shl (8 * i))
            }
            return top <= (target32.toULong() shl 32)
        }

        fun hexToBytes(hex: String): ByteArray {
            if (hex.length % 2 != 0) throw IllegalArgumentException("Odd-length hex string")
            return ByteArray(hex.length / 2) {
                hex.substring(it * 2, it * 2 + 2).toInt(16).toByte()
            }
        }

        fun bytesToHex(bytes: ByteArray): String =
            bytes.joinToString("") { "%02x".format(it) }
    }
}

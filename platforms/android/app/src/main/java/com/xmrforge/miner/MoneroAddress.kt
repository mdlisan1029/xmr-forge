package com.xmrforge.miner

/** Monero address validation: Base58 block decoding + Keccak-256 checksum. */
object MoneroAddress {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val BLOCK_SIZES = intArrayOf(0, 2, 3, 5, 6, 7, 9, 10, 11)

    fun isValid(address: String): Boolean {
        val trimmed = address.trim()
        if (trimmed.length != 95 && trimmed.length != 106) return false
        val decoded = decodeBase58(trimmed) ?: return false
        if (decoded.size < 5) return false
        val payload = decoded.copyOfRange(0, decoded.size - 4)
        val checksum = decoded.copyOfRange(decoded.size - 4, decoded.size)
        val expected = Keccak256.hash(payload).copyOfRange(0, 4)
        if (!checksum.contentEquals(expected)) return false
        // Mainnet prefixes: 18 standard, 19 integrated, 42 subaddress.
        val prefix = payload[0].toInt() and 0xFF
        return when (trimmed.length) {
            95 -> (prefix == 18 || prefix == 42) && payload.size == 65
            else -> prefix == 19 && payload.size == 73
        }
    }

    private fun decodeBase58(input: String): ByteArray? {
        val out = mutableListOf<Byte>()
        var i = 0
        while (i < input.length) {
            val blockLen = minOf(11, input.length - i)
            val byteLen = BLOCK_SIZES.indexOf(blockLen)
            if (byteLen < 0) return null
            var value = 0L
            for (j in 0 until blockLen) {
                val digit = ALPHABET.indexOf(input[i + j])
                if (digit < 0) return null
                value = value * 58 + digit
            }
            val block = ByteArray(byteLen)
            var v = value
            for (k in byteLen - 1 downTo 0) { block[k] = (v and 0xFF).toByte(); v = v ushr 8 }
            if (v != 0L) return null
            out.addAll(block.toList())
            i += blockLen
        }
        return out.toByteArray()
    }
}

/** Minimal Keccak-256 (original Keccak padding, not SHA3). */
object Keccak256 {
    private val RC = longArrayOf(
        0x0000000000000001uL.toLong(), 0x0000000000008082uL.toLong(), 0x800000000000808AuL.toLong(),
        0x8000000080008000uL.toLong(), 0x000000000000808BuL.toLong(), 0x0000000080000001uL.toLong(),
        0x8000000080008081uL.toLong(), 0x8000000000008009uL.toLong(), 0x000000000000008AuL.toLong(),
        0x0000000000000088uL.toLong(), 0x0000000080008009uL.toLong(), 0x000000008000000AuL.toLong(),
        0x000000008000808BuL.toLong(), 0x800000000000008BuL.toLong(), 0x8000000000008089uL.toLong(),
        0x8000000000008003uL.toLong(), 0x8000000000008002uL.toLong(), 0x8000000000000080uL.toLong(),
        0x000000000000800AuL.toLong(), 0x800000008000000AuL.toLong(), 0x8000000080008081uL.toLong(),
        0x8000000000008080uL.toLong(), 0x0000000080000001uL.toLong(), 0x8000000080008008uL.toLong()
    )
    private val RHO = intArrayOf(0,1,62,28,27,36,44,6,55,20,3,10,43,25,39,41,45,15,21,8,18,2,61,56,14)
    private val PI = intArrayOf(0,10,20,5,15,16,1,11,21,6,7,17,2,12,22,23,8,18,3,13,14,24,9,19,4)

    fun hash(input: ByteArray): ByteArray {
        val rate = 136
        val state = LongArray(25)
        var offset = 0
        while (offset + rate <= input.size) { absorb(state, input, offset, rate); permute(state); offset += rate }
        val block = ByteArray(rate)
        val remaining = input.size - offset
        System.arraycopy(input, offset, block, 0, remaining)
        block[remaining] = 0x01
        block[rate - 1] = (block[rate - 1].toInt() or 0x80).toByte()
        absorb(state, block, 0, rate); permute(state)
        val out = ByteArray(32)
        for (i in 0 until 32) out[i] = (state[i / 8] ushr (8 * (i % 8))).toByte()
        return out
    }

    private fun absorb(state: LongArray, block: ByteArray, offset: Int, length: Int) {
        for (i in 0 until length) {
            state[i / 8] = state[i / 8] xor ((block[offset + i].toLong() and 0xFF) shl (8 * (i % 8)))
        }
    }

    private fun permute(a: LongArray) {
        for (round in 0 until 24) {
            val c = LongArray(5) { x -> a[x] xor a[x + 5] xor a[x + 10] xor a[x + 15] xor a[x + 20] }
            val d = LongArray(5) { x -> c[(x + 4) % 5] xor c[(x + 1) % 5].rotateLeft(1) }
            for (x in 0 until 5) for (y in 0 until 5) a[x + 5 * y] = a[x + 5 * y] xor d[x]
            val b = LongArray(25)
            for (i in 0 until 25) b[PI[i]] = a[i].rotateLeft(RHO[i])
            for (x in 0 until 5) for (y in 0 until 5) {
                a[x + 5 * y] = b[x + 5 * y] xor (b[(x + 1) % 5 + 5 * y].inv() and b[(x + 2) % 5 + 5 * y])
            }
            a[0] = a[0] xor RC[round]
        }
    }
}

package com.xmrforge.miner

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.Locale

/**
 * Read-only Kryptex Pool public API client. No API key is required.
 * Amounts are kept in XMR (not atomic units); missing fields remain null.
 */
object KryptexApiClient {
    data class Payout(val date: String, val amount: Double, val status: String, val txid: String)
    data class Result(
        val confirmed: Double? = null,
        val unconfirmed: Double? = null,
        val total: Double? = null,
        val paid: Double? = null,
        val unpaid: Double? = null,
        val threshold: Double? = null,
        val payouts: List<Payout> = emptyList(),
        val fetchedAt: Long = System.currentTimeMillis(),
        val payoutsError: String? = null,
        val statsError: String? = null,
        val error: String? = null
    )

    fun fetch(address: String): Result {
        require(MoneroAddress.isValid(address)) { "Invalid Monero address" }
        val encoded = URLEncoder.encode(address, "UTF-8").replace("+", "%20")
        val base = "https://pool.kryptex.com/xmr/api/v1/miner"
        val balance = getJson("$base/balance/$encoded")
        val stats = try { getJson("$base/payouts/$encoded/stats") } catch (_: Throwable) { null }
        val payoutPayload = try { getJson("$base/payouts/$encoded") } catch (_: Throwable) { null }

        val confirmed = balance.number("confirmed")
        val unconfirmed = balance.number("unconfirmed")
        val total = balance.number("total")
        val paid = stats?.number("paid")
        val unpaid = stats?.number("unpaid")
        val threshold = balance.number("threshold")
        if (confirmed == null && unconfirmed == null && total == null && paid == null && unpaid == null) {
            throw IllegalStateException("Kryptex response had no recognized balance fields")
        }

        val payouts = mutableListOf<Payout>()
        val results = payoutPayload?.optJSONArray("results")
        if (results != null) {
            for (i in 0 until minOf(results.length(), 20)) {
                val item = results.optJSONObject(i) ?: continue
                val rawDate = item.number("date") ?: 0.0
                val date = if (rawDate > 0) {
                    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                        .format(java.util.Date(if (rawDate < 10_000_000_000) (rawDate * 1000).toLong() else rawDate.toLong()))
                } else "Date unavailable"
                val amount = item.number("received") ?: continue
                payouts.add(Payout(date, amount, item.optString("status", "Unknown"), item.optString("txid", "")))
            }
        }
        return Result(
            confirmed = confirmed, unconfirmed = unconfirmed, total = total,
            paid = paid, unpaid = unpaid, threshold = threshold, payouts = payouts,
            payoutsError = if (payoutPayload == null) "Payout history endpoint unavailable" else null,
            statsError = if (stats == null) "Payout stats endpoint unavailable" else null
        )
    }

    private fun getJson(url: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "XMRForge/0.3.0")
        }
        try {
            val code = connection.responseCode
            if (code != 200) throw IllegalStateException("HTTP $code")
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.number(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key)
        val parsed = when (value) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull()
            else -> null
        }
        return parsed?.takeIf { it.isFinite() && it >= 0.0 }
    }
}

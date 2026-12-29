package com.xmrforge

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import com.xmrforge.miner.MiningStats
import com.xmrforge.miner.MoneroAddress
import com.xmrforge.miner.Pool
import com.xmrforge.platform.AndroidMiningService
import java.util.Locale

/**
 * XMR Forge — real Monero (RandomX) pool mining for education & learning.
 * Mining starts only when the user taps Start with their own wallet address.
 */
class MainActivity : Activity() {
    private lateinit var walletInput: EditText
    private lateinit var poolSpinner: Spinner
    private lateinit var threadLabel: TextView
    private lateinit var threadBar: SeekBar
    private lateinit var statusView: TextView
    private lateinit var statsView: TextView
    private lateinit var startButton: Button
    private var threads = 2

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("xmrforge", MODE_PRIVATE)
        val cores = Runtime.getRuntime().availableProcessors()
        threads = prefs.getInt("threads", minOf(2, cores)).coerceIn(1, cores)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 56, 48, 56)
        }
        fun label(text: String, size: Float = 15f, bold: Boolean = false) = TextView(this).apply {
            this.text = text; textSize = size
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 28, 0, 8)
        }

        root.addView(TextView(this).apply {
            text = "⛏️ XMR Forge"; textSize = 30f; gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Real Monero mining (RandomX) — for education & learning.\n" +
                "A phone earns almost nothing; expect roughly 20–200 H/s on a low-end device. " +
                "Mining heats the phone and drains battery. Never enter a seed phrase — only your public wallet address."
            textSize = 14f; gravity = Gravity.CENTER; setPadding(0, 16, 0, 8)
        })

        root.addView(label("Your Monero wallet address", bold = true))
        walletInput = EditText(this).apply {
            hint = "4… (95 characters)"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(prefs.getString("wallet", ""))
            textSize = 13f
        }
        root.addView(walletInput)

        root.addView(label("Pool", bold = true))
        poolSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                Pool.ALL.map { "${it.name} (${it.host}:${it.port})" })
        }
        root.addView(poolSpinner)

        threadLabel = label("Threads: $threads of $cores cores", bold = true)
        root.addView(threadLabel)
        threadBar = SeekBar(this).apply {
            max = cores - 1; progress = threads - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    threads = value + 1
                    threadLabel.text = "Threads: $threads of $cores cores"
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        root.addView(threadBar)
        root.addView(TextView(this).apply {
            text = "⚠️ More threads = more heat. Keep the phone plugged in, ventilated, and stop if it gets hot. The app auto-stops on critical temperature."
            textSize = 13f; setTextColor(Color.rgb(180, 90, 0))
        })

        startButton = Button(this).apply {
            text = "▶ Start mining"
            textSize = 18f
            setOnClickListener { onStartTapped() }
        }
        root.addView(startButton)
        root.addView(Button(this).apply {
            text = "⏹ Stop"
            setOnClickListener { AndroidMiningService.stopFromUserAction(this@MainActivity) }
        })

        statusView = label("Status: stopped", 16f, bold = true)
        root.addView(statusView)
        statsView = TextView(this).apply { textSize = 16f }
        root.addView(statsView)
        root.addView(TextView(this).apply {
            text = "\nHow it works: the app connects to the pool, receives a block template, " +
                "and your CPU searches for a nonce whose RandomX hash meets the pool target. " +
                "Accepted shares prove real work. Payouts follow the pool's minimum (SupportXMR ~0.01 XMR) — " +
                "on a phone that can take a very long time. This is a learning tool, not income."
            textSize = 13f
        })

        setContentView(ScrollView(this).apply { addView(root) })
        AndroidMiningService.statsListener = { stats -> runOnUiThread { showStats(stats) } }
        showStats(AndroidMiningService.lastStats)
    }

    override fun onDestroy() {
        AndroidMiningService.statsListener = null
        super.onDestroy()
    }

    private fun showStats(stats: MiningStats) {
        statusView.text = "Status: ${stats.status}"
        statsView.text = String.format(Locale.US,
            "Hashrate: %.1f H/s\nShares accepted: %d · rejected: %d\nHashes computed: %,d\nPool difficulty: %,d",
            stats.hashrate, stats.accepted, stats.rejected, stats.hashes, stats.difficulty)
        startButton.isEnabled = !stats.running
    }

    private fun onStartTapped() {
        val wallet = walletInput.text.toString().trim()
        if (!MoneroAddress.isValid(wallet)) {
            statusView.text = "Status: invalid Monero address — check and paste your full public address (starts with 4 or 8, 95 characters)."
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 501)
        }
        getSharedPreferences("xmrforge", MODE_PRIVATE).edit()
            .putString("wallet", wallet).putInt("threads", threads).apply()
        val pool = Pool.ALL[poolSpinner.selectedItemPosition]
        AndroidMiningService.startFromUserAction(this, wallet, pool, threads)
        statusView.text = "Status: starting…"
    }
}

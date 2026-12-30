package com.xmrforge

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.xmrforge.miner.MinerLog
import com.xmrforge.miner.MiningStats
import com.xmrforge.miner.MoneroAddress
import com.xmrforge.miner.Pool
import com.xmrforge.miner.RandomXBridge
import com.xmrforge.platform.AndroidMiningService
import java.util.Locale

/**
 * XMR Forge v0.2.2 — real Monero (RandomX) pool mining for education & learning.
 * Mining starts only when the user taps Start with their own wallet address.
 */
class MainActivity : Activity() {
    private lateinit var walletInput: EditText
    private lateinit var poolSpinner: Spinner
    private lateinit var threadLabel: TextView
    private lateinit var statusPill: TextView
    private lateinit var hashrateView: TextView
    private lateinit var statusView: TextView
    private lateinit var acceptedView: TextView
    private lateinit var rejectedView: TextView
    private lateinit var difficultyView: TextView
    private lateinit var uptimeView: TextView
    private lateinit var hashesView: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var startButton: Button
    private lateinit var stopButton: Button
    private lateinit var minePage: ScrollView
    private lateinit var walletPage: ScrollView
    private lateinit var mineTabButton: Button
    private lateinit var walletTabButton: Button
    private lateinit var walletSummaryView: TextView
    private lateinit var walletStatusView: TextView
    private lateinit var walletSharesView: TextView
    private lateinit var minWithdrawView: TextView
    private var threads = 1

    private val bg = Color.rgb(13, 17, 23)
    private val card = Color.rgb(22, 27, 34)
    private val border = Color.rgb(48, 54, 61)
    private val textMain = Color.rgb(230, 237, 243)
    private val textDim = Color.rgb(139, 148, 158)
    private val accent = Color.rgb(255, 102, 0) // Monero orange
    private val green = Color.rgb(46, 160, 67)
    private val red = Color.rgb(218, 54, 51)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(fill: Int, stroke: Int = border, radius: Int = 14): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(fill)
            setStroke(dp(1), stroke)
        }

    private fun text(value: String, size: Float, color: Int = textMain, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun cardLayout(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(card)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }
    }

    private fun statCard(title: String): Pair<LinearLayout, TextView> {
        val value = text("0", 20f, textMain, bold = true)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(card)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(text(title, 11f, textDim, bold = true))
            addView(value)
        }
        return box to value
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MinerLog.init(this)
        val prefs = getSharedPreferences("xmrforge", MODE_PRIVATE)
        val cores = Runtime.getRuntime().availableProcessors()
        val totalRamGb = try {
            val info = ActivityManager.MemoryInfo()
            (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
            info.totalMem / (1024.0 * 1024 * 1024)
        } catch (_: Throwable) { 0.0 }
        val defaultThreads = if (totalRamGb in 0.1..2.6) 1 else minOf(2, cores)
        threads = prefs.getInt("threads", defaultThreads).coerceIn(1, cores)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }

        // Header
        root.addView(text("⛏️ XMR Forge", 28f, textMain, bold = true).apply { gravity = Gravity.CENTER })
        root.addView(text("Real Monero mining · RandomX · v0.2.2", 13f, accent, bold = true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(2), 0, 0)
        })
        root.addView(text(
            "For education and learning — a phone earns almost nothing, " +
                "a low-end phone does ~20-200 H/s. Only your public wallet address — never a seed phrase.",
            13f, textDim).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), 0) })

        // Hashrate hero card
        val hero = cardLayout().apply { gravity = Gravity.CENTER_HORIZONTAL }
        statusPill = text("● STOPPED", 12f, textDim, bold = true).apply {
            background = rounded(Color.rgb(33, 38, 45), border, 20)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            gravity = Gravity.CENTER
        }
        hero.addView(statusPill)
        hashrateView = text("0.0", 52f, textMain, bold = true).apply { gravity = Gravity.CENTER }
        hero.addView(hashrateView)
        hero.addView(text("H/s  ·  hashrate", 13f, textDim).apply { gravity = Gravity.CENTER })
        statusView = text("Status: stopped", 14f, textDim).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0)
        }
        hero.addView(statusView)
        root.addView(hero)

        // Stats grid
        val (acceptedCard, accepted) = statCard("✓ ACCEPTED SHARES")
        val (rejectedCard, rejected) = statCard("✗ REJECTED")
        acceptedView = accepted; rejectedView = rejected
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
            addView(acceptedCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = dp(6) })
            addView(rejectedCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(6) })
        })
        val (diffCard, diff) = statCard("POOL DIFFICULTY")
        val (upCard, up) = statCard("UPTIME")
        difficultyView = diff; uptimeView = up
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
            addView(diffCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = dp(6) })
            addView(upCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(6) })
        })
        hashesView = text("Hashes computed: 0", 13f, textDim).apply { setPadding(0, dp(10), 0, 0) }
        root.addView(hashesView)

        // Controls card
        val controls = cardLayout()
        controls.addView(text("Wallet", 13f, textDim, bold = true))
        walletSummaryView = text("", 13f, textMain).apply { setPadding(0, dp(6), 0, 0) }
        controls.addView(walletSummaryView)
        controls.addView(text("Set your address in the Wallet tab below.", 12f, textDim)
            .apply { setPadding(0, dp(4), 0, 0) })

        controls.addView(text("Pool", 13f, textDim, bold = true).apply { setPadding(0, dp(14), 0, dp(6)) })
        poolSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                Pool.ALL.map { "${it.name} (${it.host}:${it.port})" })
            background = rounded(Color.rgb(13, 17, 23))
            setPadding(dp(8), dp(6), dp(8), dp(6))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    updateMinWithdraw()
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
        }
        controls.addView(poolSpinner)

        threadLabel = text("Threads: $threads of $cores cores", 13f, textDim, bold = true).apply {
            setPadding(0, dp(14), 0, 0)
        }
        controls.addView(threadLabel)
        controls.addView(SeekBar(this).apply {
            max = (cores - 1).coerceAtLeast(0); progress = threads - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    threads = value + 1
                    threadLabel.text = "Threads: $threads of $cores cores" +
                        if (threads > 2) "  ⚠️ more heat" else ""
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })
        controls.addView(text(
            "Warning: the phone will heat up and drain battery. Keep it plugged in, in a ventilated place. " +
                "On a 2GB RAM phone, 1 thread is best. The app stops itself at critical temperature.",
            12f, Color.rgb(210, 153, 34)))
        root.addView(controls)

        // Start / Stop
        startButton = Button(this).apply {
            text = "▶  START MINING"
            textSize = 18f; setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(accent, accent, 16)
            setPadding(0, dp(14), 0, dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
            setOnClickListener { onStartTapped() }
        }
        root.addView(startButton)
        stopButton = Button(this).apply {
            text = "⏹  STOP"
            textSize = 16f; setTextColor(textMain)
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(Color.rgb(33, 38, 45), border, 16)
            setPadding(0, dp(12), 0, dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            setOnClickListener {
                try { AndroidMiningService.stopFromUserAction(this@MainActivity) } catch (_: Throwable) {}
                MinerLog.log("Stop tapped")
            }
        }
        root.addView(stopButton)

        // Log console
        val logCard = cardLayout()
        val logHeader = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        logHeader.addView(text("Log", 13f, textDim, bold = true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        logHeader.addView(Button(this).apply {
            text = "Copy log"; textSize = 12f; setTextColor(accent)
            background = rounded(Color.rgb(33, 38, 45), border, 10)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { copyToClipboard("XMR Forge log", MinerLog.deviceInfo() + "\n" + MinerLog.snapshot()) }
        })
        logCard.addView(logHeader)
        logView = TextView(this).apply {
            textSize = 11f; setTextColor(Color.rgb(126, 231, 135))
            typeface = Typeface.MONOSPACE
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        logScroll = ScrollView(this).apply {
            background = rounded(Color.rgb(5, 8, 12), border, 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(180)
            ).apply { topMargin = dp(8) }
            addView(logView)
        }
        logCard.addView(logScroll)
        root.addView(logCard)

        root.addView(text(
            "\nHow it works: the app connects to a pool, gets a block template, and the CPU searches " +
                "for a RandomX hash that meets the pool target. An accepted share is proof of real work. " +
                "Payout needs the pool minimum (SupportXMR ~0.01 XMR) - a phone takes a very long time to " +
                "reach it. This is a learning tool, not income.",
            12f, textDim))

        minePage = ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        walletPage = buildWalletPage(prefs.getString("wallet", "") ?: "")
        walletPage.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        walletPage.visibility = View.GONE

        mineTabButton = tabButton("⛏  Mine") { selectTab(false) }
        walletTabButton = tabButton("👛  Wallet") { selectTab(true) }
        val bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(card)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(mineTabButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = dp(4) })
            addView(walletTabButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(4) })
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            addView(minePage)
            addView(walletPage)
            addView(bottomNav)
        })
        selectTab(false)
        updateWalletSummary()

        MinerLog.listener = { snapshot -> runOnUiThread { showLog(snapshot) } }
        MinerLog.log("XMR Forge v0.2.2 opened")
        MinerLog.log(MinerLog.deviceInfo() +
            String.format(Locale.US, ", RAM: %.1f GB", totalRamGb))
        RandomXBridge.loadError?.let { MinerLog.log("ERROR: $it") }
        showLog(MinerLog.snapshot())

        AndroidMiningService.statsListener = { stats -> runOnUiThread { showStats(stats) } }
        showStats(AndroidMiningService.lastStats)
        showPendingCrash()
    }

    override fun onDestroy() {
        AndroidMiningService.statsListener = null
        MinerLog.listener = null
        super.onDestroy()
    }

    private fun showLog(snapshot: String) {
        logView.text = snapshot
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun showStats(stats: MiningStats) {
        statusView.text = "Status: ${stats.status}"
        hashrateView.text = String.format(Locale.US, "%.1f", stats.hashrate)
        acceptedView.text = stats.accepted.toString()
        rejectedView.text = stats.rejected.toString()
        difficultyView.text = String.format(Locale.US, "%,d", stats.difficulty)
        val up = stats.uptimeSec
        uptimeView.text = String.format(Locale.US, "%d:%02d:%02d", up / 3600, (up % 3600) / 60, up % 60)
        hashesView.text = String.format(Locale.US, "Hashes computed: %,d", stats.hashes)
        if (::walletSharesView.isInitialized) {
            walletSharesView.text = String.format(Locale.US,
                "Accepted shares this session: %,d", stats.accepted)
        }
        startButton.isEnabled = !stats.running
        startButton.alpha = if (stats.running) 0.45f else 1f
        stopButton.isEnabled = stats.running
        stopButton.alpha = if (stats.running) 1f else 0.45f
        if (stats.running) {
            statusPill.text = "● MINING"
            statusPill.setTextColor(green)
        } else {
            statusPill.text = "● STOPPED"
            statusPill.setTextColor(textDim)
        }
    }


    private fun tabButton(label: String, onTap: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 16f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(10), 0, dp(10))
        setOnClickListener { onTap() }
    }

    private fun selectTab(wallet: Boolean) {
        minePage.visibility = if (wallet) View.GONE else View.VISIBLE
        walletPage.visibility = if (wallet) View.VISIBLE else View.GONE
        mineTabButton.background = rounded(if (wallet) Color.rgb(33, 38, 45) else accent,
            if (wallet) border else accent, 12)
        mineTabButton.setTextColor(if (wallet) textDim else Color.WHITE)
        walletTabButton.background = rounded(if (wallet) accent else Color.rgb(33, 38, 45),
            if (wallet) accent else border, 12)
        walletTabButton.setTextColor(if (wallet) Color.WHITE else textDim)
        if (wallet) updateMinWithdraw()
    }

    private fun updateWalletSummary() {
        val wallet = if (::walletInput.isInitialized) walletInput.text.toString().trim() else ""
        walletSummaryView.text = when {
            wallet.isEmpty() -> "No wallet address set yet"
            wallet.length > 16 -> wallet.take(8) + "…" + wallet.takeLast(8)
            else -> wallet
        }
    }

    private fun updateMinWithdraw() {
        if (!::minWithdrawView.isInitialized || !::poolSpinner.isInitialized) return
        val pool = Pool.ALL[poolSpinner.selectedItemPosition]
        minWithdrawView.text = when (pool.name) {
            "SupportXMR" -> "Minimum withdraw: ~0.01 XMR (SupportXMR pool minimum)"
            else -> "Minimum withdraw: set by the ${pool.name} pool — check the pool website"
        }
    }

    private fun buildWalletPage(savedWallet: String): ScrollView {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }
        page.addView(text("👛 Wallet", 28f, textMain, bold = true).apply { gravity = Gravity.CENTER })
        page.addView(text("Your Monero wallet", 13f, accent, bold = true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(2), 0, 0)
        })

        // Balance card
        val balanceCard = cardLayout().apply { gravity = Gravity.CENTER_HORIZONTAL }
        balanceCard.addView(text("TOTAL MINED", 11f, textDim, bold = true).apply { gravity = Gravity.CENTER })
        balanceCard.addView(text("0.00000000 XMR", 34f, textMain, bold = true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0)
        })
        balanceCard.addView(text(
            "Estimated on this device. Your real balance is held by the pool — " +
                "check it on the pool website with your address.",
            12f, textDim).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(6), dp(8), 0) })
        walletSharesView = text("Accepted shares this session: 0", 13f, textDim).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0)
        }
        balanceCard.addView(walletSharesView)
        minWithdrawView = text("", 13f, Color.rgb(210, 153, 34), bold = true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0)
        }
        balanceCard.addView(minWithdrawView)
        page.addView(balanceCard)

        // Address card
        val addressCard = cardLayout()
        addressCard.addView(text("Wallet address (your Monero address)", 13f, textDim, bold = true))
        walletInput = EditText(this).apply {
            hint = "4… (95 characters)"
            setHintTextColor(textDim); setTextColor(textMain); textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT
            background = rounded(Color.rgb(13, 17, 23))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setText(savedWallet)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        addressCard.addView(walletInput)
        walletStatusView = text(
            if (savedWallet.isNotEmpty() && MoneroAddress.isValid(savedWallet))
                "✓ Address saved and valid" else "Paste your full public address, then tap Save.",
            12f, textDim).apply { setPadding(0, dp(8), 0, 0) }
        addressCard.addView(walletStatusView)
        addressCard.addView(Button(this).apply {
            text = "Save address"
            textSize = 16f; setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(accent, accent, 14)
            setPadding(0, dp(12), 0, dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
            setOnClickListener {
                val wallet = walletInput.text.toString().trim()
                if (!MoneroAddress.isValid(wallet)) {
                    walletStatusView.text =
                        "✗ Invalid Monero address — full public address, 95 characters, starts with 4 or 8."
                    walletStatusView.setTextColor(red)
                    return@setOnClickListener
                }
                getSharedPreferences("xmrforge", MODE_PRIVATE).edit()
                    .putString("wallet", wallet).apply()
                walletStatusView.text = "✓ Address saved and valid"
                walletStatusView.setTextColor(green)
                updateWalletSummary()
                MinerLog.log("Wallet address saved from Wallet tab")
            }
        })
        addressCard.addView(Button(this).apply {
            text = "Copy address"
            textSize = 15f; setTextColor(textMain)
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(Color.rgb(33, 38, 45), border, 14)
            setPadding(0, dp(11), 0, dp(11))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            setOnClickListener {
                val wallet = walletInput.text.toString().trim()
                if (wallet.isEmpty()) {
                    Toast.makeText(this@MainActivity, "No address to copy", Toast.LENGTH_SHORT).show()
                } else copyToClipboard("Monero address", wallet)
            }
        })
        page.addView(addressCard)

        page.addView(text(
            "\nFor education and learning only. A phone earns almost nothing and reaching the " +
                "pool minimum withdraw can take a very long time. Only ever enter your public " +
                "wallet address — never a seed phrase or private key.",
            12f, textDim))

        return ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(page)
        }
    }

    private fun onStartTapped() {
        try {
            val wallet = walletInput.text.toString().trim()
            if (!MoneroAddress.isValid(wallet)) {
                statusView.text = "Status: invalid Monero address - enter your full public address (starts with 4 or 8, 95 characters). Set it in the Wallet tab."
                MinerLog.log("Start blocked: invalid wallet address (length ${wallet.length})")
                return
            }
            RandomXBridge.loadError?.let {
                statusView.text = "Status: $it"
                MinerLog.log("Start blocked: $it")
                return
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 501)
            }
            getSharedPreferences("xmrforge", MODE_PRIVATE).edit()
                .putString("wallet", wallet).putInt("threads", threads).apply()
            val pool = Pool.ALL[poolSpinner.selectedItemPosition]
            MinerLog.log("Start tapped: pool=${pool.name}, threads=$threads")
            MinerLog.log("Building the RandomX cache (256 MB) can take 1-3 minutes on a slow phone - please wait, do not close the app.")
            AndroidMiningService.startFromUserAction(this, wallet, pool, threads)
            statusView.text = "Status: starting…"
        } catch (e: Throwable) {
            MinerLog.log("Start error: ${e.javaClass.simpleName}: ${e.message}")
            statusView.text = "Status: error - ${e.message} (see log)"
        }
    }

    private fun showPendingCrash() {
        val crash = MinerLog.pendingCrash(this) ?: return
        MinerLog.clearCrash(this)
        MinerLog.log("Previous crash detected — report shown")
        AlertDialog.Builder(this)
            .setTitle("The app crashed last time")
            .setMessage("Copy the report below and send it so the exact cause can be fixed:\n\n" +
                crash.take(3000))
            .setPositiveButton("Copy report") { _, _ -> copyToClipboard("XMR Forge crash", crash) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun copyToClipboard(label: String, content: String) {
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, content))
            Toast.makeText(this, "Copied ✓", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {}
    }
}

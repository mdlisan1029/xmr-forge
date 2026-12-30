package com.xmrforge

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.xmrforge.miner.KryptexApiClient
import com.xmrforge.miner.MinerLog
import com.xmrforge.miner.MiningStats
import com.xmrforge.miner.MoneroAddress
import com.xmrforge.miner.Pool
import com.xmrforge.miner.RandomXBridge
import com.xmrforge.platform.AndroidMiningService
import java.util.Locale

/**
 * XMR Forge v0.2.5 — real Monero (RandomX) pool mining for education & learning.
 * Mining starts only when the user taps Start with their own wallet address.
 */
class MainActivity : Activity() {
    private lateinit var walletInput: EditText
    private lateinit var poolSpinner: Spinner
    private lateinit var threadLabel: TextView
    private lateinit var statusPill: TextView
    private lateinit var statusDot: LineIconView
    private lateinit var heatIcon: LineIconView
    private lateinit var miningAnimation: MiningAnimationView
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
    private lateinit var poolApiDataView: TextView
    private lateinit var poolApiStatusView: TextView
    private var poolApiLoading = false
    private var poolApiGeneration = 0
    private val walletRefreshHandler = Handler(Looper.getMainLooper())
    private val walletRefreshRunnable = object : Runnable {
        override fun run() {
            if (::walletPage.isInitialized && walletPage.visibility == View.VISIBLE) {
                refreshKryptexBalance()
                walletRefreshHandler.postDelayed(this, 60_000L)
            }
        }
    }
    private var threads = 1
    private var safeMaxThreads = 1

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

    private fun statCard(title: String, icon: LineIcon? = null, iconColor: Int = textDim):
            Pair<LinearLayout, TextView> {
        val value = text("0", 20f, textMain, bold = true)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(card)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                if (icon != null) {
                    addView(LineIconView(this@MainActivity, icon, iconColor, dp(14)))
                    addView(View(this@MainActivity), LinearLayout.LayoutParams(dp(6), 1))
                }
                addView(text(title, 11f, textDim, bold = true))
            })
            addView(value)
        }
        return box to value
    }

    /** Centered header row: line icon + title text. */
    private fun headerRow(icon: LineIcon, title: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_xmr_forge)
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                contentDescription = "XMR Forge mining logo"
            })
            addView(View(this@MainActivity), LinearLayout.LayoutParams(dp(10), 1))
            addView(text(title, 28f, textMain, bold = true))
        }

    private fun iconDrawable(icon: LineIcon, color: Int, sizeDp: Int = 20): LineIconDrawable =
        LineIconDrawable(icon, color, dp(sizeDp)).apply {
            setBounds(0, 0, dp(sizeDp), dp(sizeDp))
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
        val availableRamBytes = try {
            val info = ActivityManager.MemoryInfo()
            (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
            info.availMem
        } catch (_: Throwable) { 768L * 1024L * 1024L }
        safeMaxThreads = workerLimit(cores, availableRamBytes)
        val defaultThreads = minOf(safeMaxThreads, maxOf(1, cores - 1))
        threads = prefs.getInt("threads", defaultThreads).coerceIn(1, safeMaxThreads)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }

        // Header
        root.addView(headerRow(LineIcon.PICKAXE, "XMR Forge"))
        root.addView(text("Real Monero mining · RandomX · v0.3.0", 13f, accent, bold = true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(2), 0, 0)
        })
        root.addView(text(
            "For education and learning. Actual hashrate and payout depend on your device and pool. " +
                "Only enter your public wallet address — never a seed phrase or private key.",
            13f, textDim).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), 0) })

        // Mining animation (pickaxe + rock, Canvas; runs while mining, gentle idle pulse)
        miningAnimation = MiningAnimationView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(104)
            ).apply { topMargin = dp(6) }
        }
        root.addView(miningAnimation)

        // Hashrate hero card
        val hero = cardLayout().apply { gravity = Gravity.CENTER_HORIZONTAL }
        statusDot = LineIconView(this, LineIcon.DOT, textDim, dp(10))
        statusPill = text("STOPPED", 12f, textDim, bold = true)
        hero.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.rgb(33, 38, 45), border, 20)
            setPadding(dp(14), dp(5), dp(14), dp(5))
            addView(statusDot)
            addView(View(this@MainActivity), LinearLayout.LayoutParams(dp(7), 1))
            addView(statusPill)
        })
        hashrateView = text("0.0", 52f, textMain, bold = true).apply { gravity = Gravity.CENTER }
        hero.addView(hashrateView)
        hero.addView(text("H/s  ·  hashrate", 13f, textDim).apply { gravity = Gravity.CENTER })
        statusView = text("Status: stopped", 14f, textDim).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0)
        }
        hero.addView(statusView)
        root.addView(hero)

        // Stats grid
        val (acceptedCard, accepted) = statCard("ACCEPTED SHARES", LineIcon.CHECK, green)
        val (rejectedCard, rejected) = statCard("REJECTED", LineIcon.CROSS, red)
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
                    refreshKryptexBalance()
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
        }
        controls.addView(poolSpinner)

        threadLabel = text("Workers: $threads (recommended limit: $safeMaxThreads)", 13f, textDim, bold = true)
        heatIcon = LineIconView(this, LineIcon.WARNING, Color.rgb(210, 153, 34), dp(16)).apply {
            visibility = View.GONE
        }
        controls.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, 0)
            addView(threadLabel)
            addView(View(this@MainActivity), LinearLayout.LayoutParams(dp(8), 1))
            addView(heatIcon)
            addView(text(" more heat", 13f, Color.rgb(210, 153, 34), bold = true).apply {
                visibility = View.GONE
                heatIcon.tag = this
            })
        })
        controls.addView(SeekBar(this).apply {
            max = (safeMaxThreads - 1).coerceAtLeast(0); progress = threads - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    threads = value + 1
                    threadLabel.text = "Workers: $threads (recommended limit: $safeMaxThreads)"
                    val hot = threads > 2
                    heatIcon.visibility = if (hot) View.VISIBLE else View.GONE
                    (heatIcon.tag as? View)?.visibility = if (hot) View.VISIBLE else View.GONE
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })
        controls.addView(text(
            "Worker guidance: 1-2 workers is a conservative starting point; 2-4 may suit devices " +
                "with more free RAM and CPU capacity. More workers are not always faster. The app " +
                "limits the selectable count using currently available memory; heat and battery use increase.",
            12f, Color.rgb(210, 153, 34)))
        root.addView(controls)

        // Start / Stop
        startButton = Button(this).apply {
            text = "START MINING"
            compoundDrawablePadding = dp(10)
            setCompoundDrawables(iconDrawable(LineIcon.PLAY, Color.WHITE), null, null, null)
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
            text = "STOP"
            compoundDrawablePadding = dp(10)
            setCompoundDrawables(iconDrawable(LineIcon.STOP, textMain), null, null, null)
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
            "\nHow it works: the app submits valid RandomX shares to the selected pool. " +
                "The pool calculates your balance and handles payouts under its own current rules. " +
                "This app does not hold funds or initiate withdrawals.",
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

        mineTabButton = tabButton("Mine", LineIcon.PICKAXE) { selectTab(false) }
        walletTabButton = tabButton("Wallet", LineIcon.WALLET) { selectTab(true) }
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
        MinerLog.log("XMR Forge v0.2.5 opened; worker limit=$safeMaxThreads")
        MinerLog.log(MinerLog.deviceInfo() +
            String.format(Locale.US, ", RAM: %.1f GB", totalRamGb))
        RandomXBridge.loadError?.let { MinerLog.log("ERROR: $it") }
        showLog(MinerLog.snapshot())

        AndroidMiningService.statsListener = { stats -> runOnUiThread { showStats(stats) } }
        showStats(AndroidMiningService.lastStats)
        showPendingCrash()
    }

    override fun onPause() {
        super.onPause()
        walletRefreshHandler.removeCallbacks(walletRefreshRunnable)
        if (::miningAnimation.isInitialized) miningAnimation.active = false
    }

    override fun onResume() {
        super.onResume()
        if (::miningAnimation.isInitialized &&
            ::minePage.isInitialized && minePage.visibility == View.VISIBLE) {
            miningAnimation.active = true
        }
        if (::walletPage.isInitialized && walletPage.visibility == View.VISIBLE) {
            walletRefreshHandler.removeCallbacks(walletRefreshRunnable)
            walletRefreshHandler.post(walletRefreshRunnable)
        }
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
        if (::miningAnimation.isInitialized) miningAnimation.mining = stats.running
        startButton.isEnabled = !stats.running
        startButton.alpha = if (stats.running) 0.45f else 1f
        stopButton.isEnabled = stats.running
        stopButton.alpha = if (stats.running) 1f else 0.45f
        when {
            stats.connected -> {
                statusPill.text = "MINING"
                statusPill.setTextColor(green)
                statusDot.setIconColor(green)
            }
            stats.running -> {
                statusPill.text = "CONNECTING"
                statusPill.setTextColor(Color.rgb(210, 153, 34))
                statusDot.setIconColor(Color.rgb(210, 153, 34))
            }
            else -> {
                statusPill.text = "STOPPED"
                statusPill.setTextColor(textDim)
                statusDot.setIconColor(textDim)
            }
        }
    }


    private fun tabButton(label: String, icon: LineIcon, onTap: () -> Unit): Button = Button(this).apply {
        text = label
        compoundDrawablePadding = dp(8)
        setCompoundDrawables(iconDrawable(icon, textDim), null, null, null)
        tag = icon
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
        mineTabButton.setCompoundDrawables(
            iconDrawable(LineIcon.PICKAXE, if (wallet) textDim else Color.WHITE), null, null, null)
        walletTabButton.background = rounded(if (wallet) accent else Color.rgb(33, 38, 45),
            if (wallet) accent else border, 12)
        walletTabButton.setTextColor(if (wallet) Color.WHITE else textDim)
        walletTabButton.setCompoundDrawables(
            iconDrawable(LineIcon.WALLET, if (wallet) Color.WHITE else textDim), null, null, null)
        if (::miningAnimation.isInitialized) miningAnimation.active = !wallet
        if (wallet) {
            updateMinWithdraw()
            refreshKryptexBalance()
            walletRefreshHandler.removeCallbacks(walletRefreshRunnable)
            walletRefreshHandler.postDelayed(walletRefreshRunnable, 60_000L)
        } else {
            walletRefreshHandler.removeCallbacks(walletRefreshRunnable)
        }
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
            "Kryptex Singapore" -> "Kryptex payout threshold will be read from the pool API below."
            else -> "${pool.name}: payout threshold, fees and schedule are controlled by the pool."
        }
    }

    private fun buildWalletPage(savedWallet: String): ScrollView {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }
        page.addView(headerRow(LineIcon.WALLET, "Wallet"))
        page.addView(text("Your Monero wallet", 13f, accent, bold = true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(2), 0, 0)
        })

        // Pool balance is deliberately not fabricated: it is held and calculated by the pool.
        val balanceCard = cardLayout().apply { gravity = Gravity.CENTER_HORIZONTAL }
        balanceCard.addView(text("POOL-REPORTED BALANCE", 11f, textDim, bold = true).apply {
            gravity = Gravity.CENTER
        })
        balanceCard.addView(text("Pool balance is not loaded yet", 20f, textMain, bold = true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0)
        })
        poolApiStatusView = text("Live API: not checked", 12f, textDim).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0)
        }
        balanceCard.addView(poolApiStatusView)
        poolApiDataView = text(
            "Live balance is available in-app for Kryptex only. Other pools are not queried.",
            13f, textDim).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), 0) }
        balanceCard.addView(poolApiDataView)
        walletSharesView = text("Accepted shares this session: 0", 13f, textDim).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0)
        }
        balanceCard.addView(walletSharesView)
        minWithdrawView = text("", 13f, Color.rgb(210, 153, 34), bold = true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0)
        }
        balanceCard.addView(minWithdrawView)
        balanceCard.addView(Button(this).apply {
            text = "Refresh pool data"
            textSize = 14f; setTextColor(Color.WHITE)
            background = rounded(accent, accent, 12)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            setOnClickListener { refreshKryptexBalance(force = true) }
        })
        page.addView(balanceCard)

        page.addView(Button(this).apply {
            text = "Open selected pool dashboard"
            textSize = 15f; setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(accent, accent, 14)
            setPadding(0, dp(12), 0, dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
            setOnClickListener {
                val wallet = walletInput.text.toString().trim()
                if (!MoneroAddress.isValid(wallet)) {
                    Toast.makeText(this@MainActivity, "Save a valid Monero address first", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val pool = Pool.ALL[poolSpinner.selectedItemPosition]
                val url = when (pool.name) {
                    "SupportXMR" -> "https://www.supportxmr.com/"
                    "Nanopool Asia", "Nanopool EU" -> "https://xmr.nanopool.org/"
                    else -> "https://pool.kryptex.com/xmr"
                }
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    Toast.makeText(this@MainActivity,
                        "Search your saved wallet address on the pool site",
                        Toast.LENGTH_LONG).show()
                } catch (e: Throwable) {
                    Toast.makeText(this@MainActivity, "Could not open pool website: ${e.message}",
                        Toast.LENGTH_LONG).show()
                }
            }
        })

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
        val savedValid = savedWallet.isNotEmpty() && MoneroAddress.isValid(savedWallet)
        walletStatusView = text(
            if (savedValid) "Address saved and valid"
            else "Paste your full public address, then tap Save.",
            12f, if (savedValid) green else textDim).apply {
            setPadding(0, dp(8), 0, 0)
            compoundDrawablePadding = dp(6)
            if (savedValid) setCompoundDrawables(
                iconDrawable(LineIcon.CHECK, green, 15), null, null, null)
        }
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
                        "Invalid Monero address — full public address, 95 characters, starts with 4 or 8."
                    walletStatusView.setTextColor(red)
                    walletStatusView.setCompoundDrawables(
                        iconDrawable(LineIcon.CROSS, red, 15), null, null, null)
                    return@setOnClickListener
                }
                getSharedPreferences("xmrforge", MODE_PRIVATE).edit()
                    .putString("wallet", wallet).apply()
                walletStatusView.text = "Address saved and valid"
                walletStatusView.setTextColor(green)
                walletStatusView.setCompoundDrawables(
                    iconDrawable(LineIcon.CHECK, green, 15), null, null, null)
                updateWalletSummary()
                refreshKryptexBalance(force = true)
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
            "\nWithdrawals are not initiated by this app. Pools pay according to their own " +
                "current payout conditions; thresholds, timing and fees vary and can change. " +
                "Only enter your public wallet address — never a seed phrase or private key.",
            12f, textDim))

        return ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(page)
        }
    }

    private fun refreshKryptexBalance(force: Boolean = false) {
        if (!::walletInput.isInitialized || !::poolSpinner.isInitialized || !::poolApiStatusView.isInitialized) return
        val selected = Pool.ALL.getOrNull(poolSpinner.selectedItemPosition) ?: return
        if (selected.name != "Kryptex Singapore") {
            poolApiGeneration++
            poolApiLoading = false
            poolApiStatusView.text = "Live API disabled for ${selected.name}"
            poolApiDataView.text = "No balance is requested or inferred for this pool. Open its official dashboard for account data."
            return
        }
        val wallet = walletInput.text.toString().trim()
        if (!MoneroAddress.isValid(wallet)) {
            poolApiGeneration++
            poolApiLoading = false
            poolApiStatusView.text = "Enter and save a valid Monero address to load Kryptex data."
            poolApiDataView.text = "No wallet balance available."
            return
        }
        val mining = AndroidMiningService.lastStats
        if (mining.running && mining.connected && mining.poolName != "Kryptex Singapore") {
            poolApiGeneration++
            poolApiLoading = false
            poolApiStatusView.text = "Pool mismatch: connected to ${mining.poolName}"
            poolApiDataView.text = "Kryptex data is hidden while mining is connected to another pool. This prevents showing a balance for the wrong pool."
            return
        }
        if (poolApiLoading) return
        poolApiLoading = true
        val generation = ++poolApiGeneration
        poolApiStatusView.text = "Connecting to Kryptex public API…"
        Thread {
            val result = try { KryptexApiClient.fetch(wallet) } catch (e: Throwable) {
                KryptexApiClient.Result(error = e.message ?: e.javaClass.simpleName)
            }
            runOnUiThread {
                if (generation != poolApiGeneration || isFinishing) return@runOnUiThread
                poolApiLoading = false
                if (result.error != null) {
                    poolApiStatusView.text = "API unavailable: ${result.error}"
                    return@runOnUiThread
                }
                val fetched = java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date(result.fetchedAt))
                poolApiStatusView.text = "Kryptex API updated at $fetched · refreshes every 60 sec"
                val lines = mutableListOf<String>()
                result.confirmed?.let { lines.add("Confirmed: ${String.format(Locale.US, "%.8f", it)} XMR") }
                result.unconfirmed?.let { lines.add("Unconfirmed: ${String.format(Locale.US, "%.8f", it)} XMR") }
                result.total?.let { lines.add("Pool total: ${String.format(Locale.US, "%.8f", it)} XMR") }
                result.paid?.let { lines.add("Paid total: ${String.format(Locale.US, "%.8f", it)} XMR") }
                result.unpaid?.let { lines.add("Unpaid: ${String.format(Locale.US, "%.8f", it)} XMR") }
                result.threshold?.let { lines.add("Payout threshold: ${String.format(Locale.US, "%.8f", it)} XMR") }
                if (result.payouts.isNotEmpty()) {
                    lines.add("")
                    lines.add("Recent payouts:")
                    result.payouts.take(5).forEach { payout ->
                        lines.add("${payout.date} · ${String.format(Locale.US, "%.8f", payout.amount)} XMR · ${payout.status}${if (payout.txid.isNotBlank()) " · ${payout.txid.take(12)}…" else ""}")
                    }
                }
                poolApiDataView.text = if (lines.isEmpty()) "Kryptex API responded, but no recognized balance fields were returned. No amount is estimated." else lines.joinToString("\n")
                if (result.statsError != null) poolApiStatusView.text = poolApiStatusView.text.toString() + " · payout stats unavailable"
                if (result.payoutsError != null) poolApiStatusView.text = poolApiStatusView.text.toString() + " · payout list unavailable"
            }
        }.start()
    }

    override fun onDestroy() {
        walletRefreshHandler.removeCallbacks(walletRefreshRunnable)
        poolApiGeneration++
        super.onDestroy()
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

    /**
     * RandomX light mode shares a 256 MiB cache; each worker also needs a
     * substantial scratchpad. Reserve memory for Android/UI and cap at 8.
     * This is a conservative estimate, not a guarantee against OOM.
     */
    private fun workerLimit(cores: Int, availableBytes: Long): Int {
        val reserve = 512L * 1024L * 1024L
        val estimatedPerWorker = 320L * 1024L * 1024L
        val memoryWorkers = ((availableBytes - reserve).coerceAtLeast(0L) / estimatedPerWorker)
            .toInt().coerceAtLeast(1)
        return minOf(cores.coerceAtLeast(1), memoryWorkers, 8).coerceAtLeast(1)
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
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {}
    }
}

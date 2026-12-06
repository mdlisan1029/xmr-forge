package com.xmrforge

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.xmrforge.platform.AndroidMiningService

/**
 * Minimal launcher used to verify the Android project and service wiring.
 * The prepare action starts telemetry/service lifecycle only; it never mines.
 */
class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 48, 32, 48)
        }

        val title = TextView(this).apply {
            text = "XMR Forge"
            textSize = 28f
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "Native engine is not connected. No mining is running."
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }

        val prepare = Button(this).apply {
            text = "Prepare device service"
            setOnClickListener { requestNotificationPermissionThenPrepare() }
        }
        val stop = Button(this).apply {
            text = "Stop service"
            setOnClickListener {
                stopService(Intent(this@MainActivity, AndroidMiningService::class.java))
                status.text = "Service stopped. No mining process was running."
            }
        }

        root.addView(title)
        root.addView(status)
        root.addView(prepare)
        root.addView(stop)
        setContentView(root)
    }

    private fun requestNotificationPermissionThenPrepare() {
        if (
            Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            return
        }
        prepareService()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS) {
            // A foreground service can technically run without this permission,
            // but we require it in this prototype so the user can see its status.
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                prepareService()
            } else {
                status.text = "Notification permission is required for this prototype service."
            }
        }
    }

    private fun prepareService() {
        try {
            AndroidMiningService.prepareFromUserAction(this)
            status.text = "Service requested. Engine is not connected; no mining is running."
        } catch (error: Exception) {
            status.text = "Could not start service: ${error.javaClass.simpleName}"
        }
    }

    companion object {
        private const val REQUEST_NOTIFICATIONS = 501
    }
}

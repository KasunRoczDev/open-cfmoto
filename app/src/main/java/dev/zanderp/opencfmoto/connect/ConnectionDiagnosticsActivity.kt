// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of OpenCfMoto. Free software under the GNU AGPL v3 or later; see LICENSE and NOTICE.
package dev.zanderp.opencfmoto.connect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

/** Connection method, Android Auto server status, Shizuku and the diagnostics checklist in one screen. */
class ConnectionDiagnosticsActivity : AppCompatActivity() {
    private lateinit var checksView: TextView
    private lateinit var shizukuBtn: Button
    private var lastReport = ""

    private val permListener = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { refresh() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Connection & diagnostics"
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(16), px(16), px(24))
        }
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom); insets
        }

        fun header(t: String) = TextView(this).apply {
            text = t; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setPadding(0, px(18), 0, px(6))
        }.also(root::addView)

        header("Connection method")
        val group = RadioGroup(this)
        val current = AaConnectionMethod.get(this)
        AaConnectionMethod.entries.forEach { m ->
            group.addView(RadioButton(this).apply {
                id = View.generateViewId(); tag = m
                text = "${m.label}\n${m.description}"; isChecked = m == current
            })
        }
        group.setOnCheckedChangeListener { g, id ->
            val m = g.findViewById<View>(id).tag as AaConnectionMethod
            AaConnectionMethod.set(this, m)
            Toast.makeText(this, "${m.label} — applies on next connect", Toast.LENGTH_SHORT).show()
            refresh()
        }
        root.addView(group)

        header("Bluetooth")
        root.addView(Switch(this).apply {
            text = "Auto-detect motorcycle Bluetooth"
            isChecked = BikeBluetooth.autoDetectEnabled(this@ConnectionDiagnosticsActivity)
            setOnCheckedChangeListener { _: CompoundButton, on: Boolean ->
                BikeBluetooth.setAutoDetect(this@ConnectionDiagnosticsActivity, on); refresh()
            }
        })

        header("Shizuku (optional)")
        shizukuBtn = Button(this).apply {
            setOnClickListener {
                when (ShizukuAssist.state(this@ConnectionDiagnosticsActivity)) {
                    ShizukuAssist.State.PERMISSION_NEEDED -> ShizukuAssist.requestPermission()
                    ShizukuAssist.State.READY -> thread {
                        ShizukuAssist.prepareGearhead(applicationContext, dev.zanderp.opencfmoto.LogBus::log)
                        runOnUiThread { refresh() }
                    }
                    else -> packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                        ?.let { startActivity(it) }
                        ?: Toast.makeText(context, "Install Shizuku from Google Play / GitHub", Toast.LENGTH_LONG).show()
                }
            }
        }
        root.addView(shizukuBtn)

        header("Status")
        checksView = TextView(this).apply { textSize = 14f; setTypeface(Typeface.MONOSPACE) }
        root.addView(checksView, ViewGroup.LayoutParams(-1, -2))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply { text = "Re-run"; setOnClickListener { refresh() } })
        row.addView(Button(this).apply {
            text = "Copy report"
            setOnClickListener {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("diagnostics", lastReport))
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            }
        })
        row.addView(Button(this).apply {
            text = "Share"
            setOnClickListener {
                startActivity(Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, lastReport), null))
            }
        })
        root.addView(row)

        try { Shizuku.addRequestPermissionResultListener(permListener) } catch (_: Throwable) {}
    }

    override fun onResume() { super.onResume(); refresh() }

    override fun onDestroy() {
        try { Shizuku.removeRequestPermissionResultListener(permListener) } catch (_: Throwable) {}
        super.onDestroy()
    }

    private fun refresh() {
        val st = ShizukuAssist.state(this)
        shizukuBtn.text = when (st) {
            ShizukuAssist.State.READY -> "Shizuku ready — prepare Android Auto now"
            ShizukuAssist.State.PERMISSION_NEEDED -> "Grant Shizuku permission"
            else -> "${st.label} — open Shizuku"
        }
        thread {
            val status = AaServerStatus.probe(applicationContext)
            val checks = ConnectionDiagnostics.checks(applicationContext, status)
            val report = ConnectionDiagnostics.report(applicationContext, status)
            val text = checks.joinToString("\n\n") {
                val mark = when (it.ok) { true -> "✔"; false -> "✘"; null -> "–" }
                "$mark ${it.title}\n   ${it.detail}"
            }
            runOnUiThread { lastReport = report; checksView.text = text }
        }
    }
}

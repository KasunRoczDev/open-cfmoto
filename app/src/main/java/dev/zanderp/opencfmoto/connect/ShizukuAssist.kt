// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of OpenCfMoto. Free software under the GNU AGPL v3 or later; see LICENSE and NOTICE.
package dev.zanderp.opencfmoto.connect

import android.content.Context
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/**
 * Optional Shizuku fallback. Shell privileges can do what a normal app cannot:
 *  - enable Android Auto's wireless-startup components that AA 17.4+ ships disabled,
 *  - exempt this app from background restrictions so the bike can trigger a connect with the app closed.
 * Everything is best-effort and logged; nothing here is required for the native path.
 */
object ShizukuAssist {
    const val GEARHEAD = "com.google.android.projection.gearhead"
    private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
    const val REQUEST_CODE = 5277

    private val GEARHEAD_COMPONENTS = listOf(
        "com.google.android.apps.auto.wireless.setup.receiver.WirelessStartupReceiver",
        "com.google.android.apps.auto.wireless.setup.service.impl.WirelessStartupActivity",
        "com.google.android.apps.auto.wireless.bluetooth.WifiBluetoothReceiver",
    )

    enum class State(val label: String) {
        NOT_INSTALLED("Shizuku not installed"),
        NOT_RUNNING("Shizuku installed but not running"),
        PERMISSION_NEEDED("Running — permission not granted"),
        READY("Ready"),
        UNSUPPORTED("Shizuku too old (needs v11+)"),
    }

    fun state(ctx: Context): State {
        return try {
            if (!Shizuku.pingBinder()) {
                if (installed(ctx)) State.NOT_RUNNING else State.NOT_INSTALLED
            } else if (Shizuku.isPreV11()) {
                State.UNSUPPORTED
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                State.READY
            } else {
                State.PERMISSION_NEEDED
            }
        } catch (_: Throwable) {
            if (installed(ctx)) State.NOT_RUNNING else State.NOT_INSTALLED
        }
    }

    fun isReady(ctx: Context) = state(ctx) == State.READY

    fun requestPermission() {
        try { Shizuku.requestPermission(REQUEST_CODE) } catch (_: Throwable) {}
    }

    private fun installed(ctx: Context) = try {
        ctx.packageManager.getPackageInfo(SHIZUKU_PKG, 0); true
    } catch (_: Exception) { false }

    data class Result(val exit: Int, val output: String)

    /** Run [cmd] as the shell user via Shizuku. Blocking — call off the main thread. */
    fun exec(vararg cmd: String): Result = try {
        // Shizuku 13 made newProcess private; it is still the supported way to run a one-off command.
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java,
        ).apply { isAccessible = true }
        val p = m.invoke(null, arrayOf(*cmd), null, null) as Process
        val out = p.inputStream.bufferedReader().readText() + p.errorStream.bufferedReader().readText()
        Result(p.waitFor(), out.trim())
    } catch (t: Throwable) {
        Result(-1, "${t.javaClass.simpleName}: ${t.cause?.message ?: t.message}")
    }

    /**
     * Prepare Android Auto for the native handshake. Returns true if Shizuku was usable (even if an
     * individual command failed — failures are logged, the handshake still runs afterwards).
     */
    fun prepareGearhead(ctx: Context, log: (String) -> Unit): Boolean {
        val st = state(ctx)
        if (st != State.READY) { log("[SHIZUKU] skipped — ${st.label}"); return false }
        for (c in GEARHEAD_COMPONENTS) {
            val r = exec("pm", "enable", "--user", "0", "$GEARHEAD/$c")
            log("[SHIZUKU] pm enable ${c.substringAfterLast('.')} → exit=${r.exit} ${r.output.take(120)}")
        }
        exemptSelfFromBackgroundLimits(ctx, log)
        return true
    }

    /** Lets the BT trigger start a connect with the app closed (no overlay/battery prompts needed). */
    fun exemptSelfFromBackgroundLimits(ctx: Context, log: (String) -> Unit) {
        if (!isReady(ctx)) return
        val pkg = ctx.packageName
        listOf(
            arrayOf("cmd", "appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", "allow"),
            arrayOf("cmd", "appops", "set", pkg, "SYSTEM_ALERT_WINDOW", "allow"),
            arrayOf("cmd", "deviceidle", "whitelist", "+$pkg"),
        ).forEach {
            val r = exec(*it)
            log("[SHIZUKU] ${it.drop(1).joinToString(" ")} → exit=${r.exit} ${r.output.take(80)}")
        }
    }
}

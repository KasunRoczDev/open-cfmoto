// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of OpenCfMoto. Free software under the GNU AGPL v3 or later; see LICENSE and NOTICE.
package dev.zanderp.opencfmoto.connect

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.zanderp.opencfmoto.AppSettings
import dev.zanderp.opencfmoto.BikeMemory
import dev.zanderp.opencfmoto.LogBus
import dev.zanderp.opencfmoto.WifiGate

/** Builds the plain-text report shown in the diagnostics screen and shared with bug reports. */
object ConnectionDiagnostics {
    /** One checklist line: status, what, and what to do when it is not OK. */
    data class Check(val ok: Boolean?, val title: String, val detail: String)

    fun checks(ctx: Context, s: AaServerStatus): List<Check> {
        val method = AaConnectionMethod.get(ctx)
        val shizuku = ShizukuAssist.state(ctx)
        val btPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        return buildList {
            add(Check(s.gearheadInstalled, "Android Auto installed",
                s.gearheadVersion ?: "Install Android Auto from Google Play."))
            add(Check(btPerm, "Bluetooth (Nearby) permission",
                if (btPerm) "Granted" else "Grant Nearby devices — needed to detect the bike and for START_WIRELESS_PROJECTION."))
            add(Check(BikeMemory.hasSaved(ctx), "Bike paired",
                BikeMemory.lastBikeName(ctx) ?: "Scan the bike QR once."))
            val bikes = BikeBluetooth.bondedBikes(ctx)
            add(Check(bikes.isNotEmpty() || AppSettings.btTriggerMac(ctx) != null, "Motorcycle Bluetooth",
                when {
                    AppSettings.btTriggerMac(ctx) != null -> "Trigger device: ${AppSettings.btTriggerName(ctx)}"
                    bikes.isNotEmpty() -> "Auto-detected: ${bikes.joinToString()}"
                    else -> "No bonded bike found. Pair the bike in Bluetooth settings or pick a trigger device."
                }))
            add(Check(WifiGate.isWifiEnabled(ctx), "Wi-Fi on", "Needed to join the bike hotspot."))
            add(Check(s.receiverServiceRunning, "Receiver service (:5288)",
                if (s.receiverServiceRunning) "Running" else "Not running — it starts on Connect."))
            add(Check(s.sessionLive, "Android Auto session",
                when { s.decoding -> "Live and decoding video"; s.sessionLive -> "Connected, waiting for video"; else -> "No session" }))
            if (method.pokesGearhead) {
                add(Check(s.wirelessReceiverEnabled, "Wireless startup receiver",
                    when (s.wirelessReceiverEnabled) {
                        true -> "Enabled"
                        false -> "Disabled by Android Auto 17.4+. Use Shizuku mode to enable it, or the :5277 server."
                        null -> "State unknown (default)."
                    }))
            }
            if (method.dialsHeadunitServer) {
                add(Check(s.headunitServer5277Open, "Developer server :5277",
                    when (s.headunitServer5277Open) {
                        true -> "Listening"
                        false -> "Not listening — Android Auto → Developer settings → Start head unit server."
                        null -> "Not probed (session live)."
                    }))
            }
            add(Check(shizuku == ShizukuAssist.State.READY, "Shizuku", shizuku.label))
        }
    }

    fun report(ctx: Context, s: AaServerStatus): String = buildString {
        appendLine("OpenCfMoto connection diagnostics")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Method: ${AaConnectionMethod.get(ctx).label}")
        appendLine("Auto-connect: ${AppSettings.autoConnect(ctx)}, auto-recovery: ${AppSettings.autoRecovery(ctx)}, BT auto-detect: ${BikeBluetooth.autoDetectEnabled(ctx)}")
        appendLine()
        checks(ctx, s).forEach {
            val mark = when (it.ok) { true -> "[ OK ]"; false -> "[FAIL]"; null -> "[ -- ]" }
            appendLine("$mark ${it.title}: ${it.detail}")
        }
        appendLine()
        appendLine("--- recent log ---")
        append(LogBus.tail(4000))
    }
}

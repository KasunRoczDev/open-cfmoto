// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of OpenCfMoto. Free software under the GNU AGPL v3 or later; see LICENSE and NOTICE.
package dev.zanderp.opencfmoto.connect

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.zanderp.opencfmoto.BikeMemory

/** Automatic motorcycle Bluetooth detection (name heuristics + the saved bike's name). */
object BikeBluetooth {
    private const val PREFS = "opencfmoto_bike"
    private const val KEY_AUTO_DETECT = "bt_auto_detect_bike"
    private val NAME_HINTS = listOf(
        "CFMOTO", "CFDL", "Bike", "Moto", "VOGE", "QJ", "Zontes", "Benelli", "Morini", "Alltrhike", "Kove",
    )

    fun autoDetectEnabled(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_DETECT, true)

    fun setAutoDetect(ctx: Context, on: Boolean) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_DETECT, on).apply()
    }

    private fun hasConnectPerm(ctx: Context) =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** True if [device] looks like the rider's motorcycle. Safe without BLUETOOTH_CONNECT (returns false). */
    fun looksLikeBike(ctx: Context, device: BluetoothDevice): Boolean {
        if (!hasConnectPerm(ctx)) return false
        val name = try { device.name } catch (_: SecurityException) { null } ?: return false
        val saved = BikeMemory.lastBikeName(ctx)
        if (!saved.isNullOrBlank() && (name.contains(saved, true) || saved.contains(name, true))) return true
        return NAME_HINTS.any { name.contains(it, ignoreCase = true) }
    }

    /** Bonded devices that look like a bike: "name (MAC)". For diagnostics. */
    fun bondedBikes(ctx: Context): List<String> {
        if (!hasConnectPerm(ctx)) return emptyList()
        return try {
            val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            adapter?.bondedDevices.orEmpty().filter { looksLikeBike(ctx, it) }.map { "${it.name} (${it.address})" }
        } catch (_: SecurityException) { emptyList() }
    }
}

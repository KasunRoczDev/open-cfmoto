// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Alexandru <https://alexandru.rocks> and the OpenCfMoto contributors.
// Part of OpenCfMoto. Free software under the GNU AGPL v3 or later; see LICENSE and NOTICE.
package dev.zanderp.opencfmoto

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.os.Build
import androidx.core.app.NotificationCompat
import dev.zanderp.opencfmoto.connect.BikeBluetooth

/**
 * Optional: when a chosen bonded device ACL-connects (helmet remote, watch, …),
 * open [MainActivity] and start Connect with the saved bike QR.
 */
class BtConnectTrigger : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        val device = bluetoothDeviceFrom(intent) ?: return
        val mac = try {
            device.address
        } catch (_: SecurityException) {
            return
        } ?: return
        val want = AppSettings.btTriggerMac(context)
        if (want != null) {
            if (!mac.equals(want, ignoreCase = true)) return
        } else {
            // No trigger device chosen: recognise the motorcycle's own Bluetooth automatically.
            if (!BikeBluetooth.autoDetectEnabled(context) || !BikeBluetooth.looksLikeBike(context, device)) return
            LogBus.log("→ BT auto-detect: bike Bluetooth $mac")
        }
        if (AndroidAutoService.isRunning) return
        if (BikeMemory.lastQr(context) == null) {
            LogBus.log("→ BT trigger $mac ignored — no saved bike")
            return
        }
        LogBus.log("→ BT trigger: $mac connected — starting Connect")
        val launch = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_BT_TRIGGER, true)
        }
        // Android 10+ silently drops background activity starts unless we hold the overlay permission
        // (or Shizuku granted it). Fall back to a one-tap notification so the connect never just vanishes.
        val canStart = Build.VERSION.SDK_INT < 29 || android.provider.Settings.canDrawOverlays(context)
        if (canStart) {
            try {
                context.startActivity(launch)
                return
            } catch (e: Exception) {
                LogBus.log("BT trigger launch failed: $e")
            }
        }
        notifyTapToConnect(context, launch)
    }

    private fun notifyTapToConnect(context: Context, launch: Intent) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Bike detected", NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val pi = PendingIntent.getActivity(
            context, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Bike detected")
            .setContentText("Tap to connect Android Auto to the dash")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try { nm.notify(NOTIF_ID, n) } catch (_: SecurityException) {}
        LogBus.log("→ BT trigger: background launch not allowed — posted tap-to-connect notification")
    }

    private companion object {
        const val CHANNEL = "opencfmoto_bike_detected"
        const val NOTIF_ID = 77
    }

}

/** The device an ACL broadcast is about (shared with [BikeBtRideReceiver]). */
internal fun bluetoothDeviceFrom(intent: Intent): BluetoothDevice? =
    if (Build.VERSION.SDK_INT >= 33) {
        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
    } else {
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
    }

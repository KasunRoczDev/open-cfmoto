// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of OpenCfMoto. Free software under the GNU AGPL v3 or later; see LICENSE and NOTICE.
package dev.zanderp.opencfmoto.connect

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.zanderp.opencfmoto.AaVideoBridge
import dev.zanderp.opencfmoto.AndroidAutoService
import dev.zanderp.opencfmoto.aa.AaReceiver
import java.net.InetSocketAddress
import java.net.Socket

/** Snapshot of everything that decides whether Android Auto can reach our receiver. */
data class AaServerStatus(
    val gearheadInstalled: Boolean,
    val gearheadVersion: String?,
    /** null = could not tell. False on AA 17.4+, where the wireless receiver ships disabled. */
    val wirelessReceiverEnabled: Boolean?,
    /** null = not probed (a session is live; probing could disturb it). */
    val headunitServer5277Open: Boolean?,
    val receiverServiceRunning: Boolean,
    val sessionLive: Boolean,
    val decoding: Boolean,
) {
    companion object {
        private const val RECEIVER_CLASS =
            "com.google.android.apps.auto.wireless.setup.receiver.WirelessStartupReceiver"

        /** Blocking (opens a short socket) — call off the main thread. */
        fun probe(ctx: Context): AaServerStatus {
            val pm = ctx.packageManager
            val info = try { pm.getPackageInfo(ShizukuAssist.GEARHEAD, 0) } catch (_: Exception) { null }
            val code = info?.let {
                if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
            }
            val live = AaVideoBridge.aaSessionLive || AaVideoBridge.aaDecoding
            val enabled = if (info == null) null else try {
                val s = pm.getComponentEnabledSetting(ComponentName(ShizukuAssist.GEARHEAD, RECEIVER_CLASS))
                // DEFAULT defers to the manifest, which we cannot read for another package reliably.
                when (s) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
                    else -> null
                }
            } catch (_: Exception) { null }
            return AaServerStatus(
                gearheadInstalled = info != null,
                gearheadVersion = info?.let { "${it.versionName} ($code)" },
                wirelessReceiverEnabled = enabled,
                headunitServer5277Open = if (live) null else portOpen(AaReceiver.HEADUNIT_SERVER_PORT),
                receiverServiceRunning = AndroidAutoService.isRunning,
                sessionLive = AaVideoBridge.aaSessionLive,
                decoding = AaVideoBridge.aaDecoding,
            )
        }

        private fun portOpen(port: Int): Boolean = try {
            Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 300); true }
        } catch (_: Exception) { false }
    }
}

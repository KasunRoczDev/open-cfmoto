// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of OpenCfMoto. Free software under the GNU AGPL v3 or later; see LICENSE and NOTICE.
package dev.zanderp.opencfmoto.connect

import android.content.Context

/**
 * How the phone gets Google Android Auto to project into our loopback receiver.
 *
 * The receiver itself (AaReceiver, :5288) is always the same native AAP head unit; these differ in
 * how Android Auto is told to connect to it.
 */
enum class AaConnectionMethod(
    val id: String,
    val label: String,
    val description: String,
    /** Fire the gearhead wireless-startup pokes (Activity → Receiver → START_WIRELESS_PROJECTION). */
    val pokesGearhead: Boolean,
    /** Dial out to Android Auto's developer head-unit server on 127.0.0.1:5277. */
    val dialsHeadunitServer: Boolean,
    /** Run Shizuku preparation (enable gearhead components, background exemptions) first. */
    val usesShizuku: Boolean,
) {
    AUTO(
        "auto", "Automatic (recommended)",
        "Native wireless handshake first, 5277 dial-out as backup, Shizuku preparation when it is ready.",
        pokesGearhead = true, dialsHeadunitServer = true, usesShizuku = true,
    ),
    NATIVE_WIRELESS(
        "native", "Native wireless AAP",
        "Only the wireless handshake. Never touches Android Auto's developer server on port 5277.",
        pokesGearhead = true, dialsHeadunitServer = false, usesShizuku = false,
    ),
    SHIZUKU(
        "shizuku", "Shizuku-assisted (experimental)",
        "Uses Shizuku to enable Android Auto's disabled wireless components before the handshake.",
        pokesGearhead = true, dialsHeadunitServer = false, usesShizuku = true,
    ),
    HEADUNIT_SERVER(
        "hu5277", "Developer server :5277 (manual)",
        "No handshake. Needs Android Auto → Developer settings → Start head unit server.",
        pokesGearhead = false, dialsHeadunitServer = true, usesShizuku = false,
    ),
    ;

    companion object {
        private const val PREFS = "opencfmoto_bike"
        private const val KEY = "aa_connection_method"

        fun fromId(id: String?): AaConnectionMethod = entries.firstOrNull { it.id == id } ?: AUTO

        fun get(ctx: Context): AaConnectionMethod =
            fromId(ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

        fun set(ctx: Context, m: AaConnectionMethod) {
            ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, m.id).apply()
        }
    }
}

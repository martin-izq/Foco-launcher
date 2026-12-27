package com.martin.foco.util

import android.app.NotificationManager
import android.content.Context

private fun nm(context: Context) =
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

/**
 * Whether we can toggle Do Not Disturb. Needs "Do Not Disturb access", which the user grants in
 * system settings (Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) — no root, no adb.
 */
fun canControlDnd(context: Context): Boolean = nm(context).isNotificationPolicyAccessGranted

/**
 * Follows the focus with Do Not Disturb (priority-only). Acts once when a focus starts and once when
 * it ends, however often it's called, and only undoes what it did itself: a DND the user already had
 * on is never touched, and one they turn off mid-focus stays off. No-op without policy access.
 */
@Synchronized
fun setDnd(context: Context, enabled: Boolean) {
    val manager = nm(context)
    if (!manager.isNotificationPolicyAccessGranted) return
    val prefs = context.getSharedPreferences("dnd", Context.MODE_PRIVATE)
    if (prefs.getBoolean("in_focus", false) == enabled) return
    val ours = if (enabled) manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
        else prefs.getBoolean("ours", false)
    prefs.edit().putBoolean("in_focus", enabled).putBoolean("ours", ours && enabled).apply()
    if (!ours) return
    runCatching {
        manager.setInterruptionFilter(
            if (enabled) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
        )
    }
}

package com.kyrope.ahr.reminders

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kyrope.ahr.HarnessApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Fires reminders, handles Snooze and Done, and sets every alarm again after a reboot or clock change. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? HarnessApp ?: return
        val reminders = app.container.reminders
        val id = intent.getStringExtra(EXTRA_ID)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(BROADCAST_TIMEOUT_MS) {
                    when (intent.action) {
                        ACTION_FIRE -> id?.let { reminders.fire(it) }
                        ACTION_SNOOZE -> id?.let { reminders.snooze(it) }
                        ACTION_DONE -> id?.let { reminders.done(it) }
                        Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
                        Intent.ACTION_TIMEZONE_CHANGED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
                        -> reminders.rescheduleAll()
                    }
                }
            } catch (e: Exception) {
                Log.w("ReminderReceiver", "Reminder broadcast failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "com.kyrope.ahr.reminders.FIRE"
        const val ACTION_SNOOZE = "com.kyrope.ahr.reminders.SNOOZE"
        const val ACTION_DONE = "com.kyrope.ahr.reminders.DONE"
        const val EXTRA_ID = "reminder_id"
        private const val BROADCAST_TIMEOUT_MS = 9_000L
    }
}

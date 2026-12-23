package com.kyrope.ahr.automation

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

/** A notification pause preserves the occurrence for an explicit resume. */
class AutomationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(AutomationWorker.KEY_TASK_ID) ?: return
        val app = context.applicationContext as? HarnessApp ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(9_000L) { app.container.automation.pause(taskId) }
            } catch (e: Exception) {
                Log.w("AutomationActionReceiver", "Automation pause broadcast failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}

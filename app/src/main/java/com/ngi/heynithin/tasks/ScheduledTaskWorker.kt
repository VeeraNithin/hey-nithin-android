package com.ngi.heynithin.tasks

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ngi.heynithin.HeyNithinApp
import com.ngi.heynithin.R
import com.ngi.heynithin.ai.BrainEngine
import com.ngi.heynithin.memory.SettingsAndMemoryStore

class ScheduledTaskWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_TASK_TITLE = "task_title"
        const val KEY_TASK_PROMPT = "task_prompt"
    }

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val title = inputData.getString(KEY_TASK_TITLE) ?: "Scheduled Task"
        val prompt = inputData.getString(KEY_TASK_PROMPT) ?: title

        val store = SettingsAndMemoryStore(applicationContext)
        val brain = BrainEngine(store)

        val decision = brain.decide(
            userGoal = "Execute scheduled autonomous task: $prompt. Provide a concise actionable update.",
            screenSnapshot = "Background scheduled task run (no foreground screen)."
        )

        val resultText = decision.speak.ifBlank { "Completed scheduled check for: $title" }

        val updated = store.getTasks().map {
            if (it.id == taskId) it.copy(lastRunResult = resultText) else it
        }
        store.saveTasks(updated)

        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = NotificationCompat.Builder(applicationContext, HeyNithinApp.CHANNEL_TASKS)
            .setSmallIcon(R.drawable.ic_ngi_notif)
            .setContentTitle("Hey Nithin · $title")
            .setContentText(resultText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(resultText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        nm.notify(taskId.hashCode(), notif)
        return Result.success()
    }
}

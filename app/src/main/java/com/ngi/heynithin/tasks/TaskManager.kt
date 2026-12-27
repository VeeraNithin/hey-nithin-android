package com.ngi.heynithin.tasks

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.ngi.heynithin.memory.SettingsAndMemoryStore
import com.ngi.heynithin.model.AgentTask
import java.util.UUID
import java.util.concurrent.TimeUnit

class TaskManager(private val context: Context) {

    private val store = SettingsAndMemoryStore(context)
    private val workManager = WorkManager.getInstance(context)

    fun listTasks(): List<AgentTask> = store.getTasks()

    fun addTask(title: String, prompt: String = "", intervalHours: Long = 0L): AgentTask {
        val task = AgentTask(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            prompt = prompt.trim().ifEmpty { title.trim() },
            isScheduledRoutine = intervalHours > 0L,
            intervalHours = intervalHours
        )
        val tasks = store.getTasks()
        tasks.add(0, task)
        store.saveTasks(tasks)

        if (intervalHours > 0L) {
            scheduleRecurringTask(task)
        }
        return task
    }

    fun toggleComplete(taskId: String) {
        val tasks = store.getTasks().map {
            if (it.id == taskId) it.copy(isCompleted = !it.isCompleted) else it
        }
        store.saveTasks(tasks)
    }

    fun completeByTitle(query: String): Boolean {
        val lower = query.lowercase()
        var matched = false
        val tasks = store.getTasks().map {
            if (!it.isCompleted && it.title.lowercase().contains(lower)) {
                matched = true
                it.copy(isCompleted = true)
            } else it
        }
        if (matched) store.saveTasks(tasks)
        return matched
    }

    fun deleteTask(taskId: String) {
        workManager.cancelUniqueWork("hey_nithin_task_$taskId")
        val tasks = store.getTasks().filterNot { it.id == taskId }
        store.saveTasks(tasks)
    }

    fun runTaskNow(task: AgentTask) {
        val data = Data.Builder()
            .putString(ScheduledTaskWorker.KEY_TASK_ID, task.id)
            .putString(ScheduledTaskWorker.KEY_TASK_TITLE, task.title)
            .putString(ScheduledTaskWorker.KEY_TASK_PROMPT, task.prompt)
            .build()

        val req = OneTimeWorkRequestBuilder<ScheduledTaskWorker>()
            .setInputData(data)
            .build()
        workManager.enqueue(req)
    }

    private fun scheduleRecurringTask(task: AgentTask) {
        val safeHours = task.intervalHours.coerceAtLeast(1L)
        val data = Data.Builder()
            .putString(ScheduledTaskWorker.KEY_TASK_ID, task.id)
            .putString(ScheduledTaskWorker.KEY_TASK_TITLE, task.title)
            .putString(ScheduledTaskWorker.KEY_TASK_PROMPT, task.prompt)
            .build()

        val req = PeriodicWorkRequestBuilder<ScheduledTaskWorker>(safeHours, TimeUnit.HOURS)
            .setInputData(data)
            .build()

        workManager.enqueueUniquePeriodicWork(
            "hey_nithin_task_${task.id}",
            ExistingPeriodicWorkPolicy.UPDATE,
            req
        )
    }
}

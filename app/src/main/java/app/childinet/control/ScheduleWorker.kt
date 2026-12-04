package app.childinet.control

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.childinet.ChildInetApp
import java.util.concurrent.TimeUnit

/**
 * Повтор шага таймера (выключить или включить), если роутер был недоступен
 * (например, телефон ушёл из дома). Ждёт Wi‑Fi и пробует снова.
 */
class ScheduleWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_ID) ?: return Result.success()
        val controller = (applicationContext as ChildInetApp).graph.controller
        return if (controller.onAlarm(id, fromWorker = true)) Result.success() else Result.retry()
    }

    companion object {
        private const val KEY_ID = "profile_id"

        private fun workName(id: String) = "schedule-$id"

        fun enqueue(context: Context, id: String) {
            val request = OneTimeWorkRequestBuilder<ScheduleWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .setInputData(workDataOf(KEY_ID to id))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(workName(id), ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context, id: String) {
            WorkManager.getInstance(context).cancelUniqueWork(workName(id))
        }
    }
}

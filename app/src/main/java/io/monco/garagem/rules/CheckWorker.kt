package io.monco.garagem.rules

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import io.monco.garagem.data.Store
import java.util.concurrent.TimeUnit

/** Revisão diária: tarefas por data (lavagem, IUC, IPO…) avisam mesmo sem conduzir. */
class CheckWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        Store.init(applicationContext)
        Notifier.check(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<CheckWorker>(1, TimeUnit.DAYS).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("revisao-diaria", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

package com.trademaster.demo

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import java.util.concurrent.ConcurrentHashMap

object IranStockPaperScheduler {
    private const val PERIODIC_ID = 4310
    private const val INITIAL_ID = 4311
    private const val PREFS = "iran_stock_paper_autopilot_v1"

    fun isScheduled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("background_enabled", false)

    fun schedule(context: Context): Boolean {
        return try {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return false
            val component = ComponentName(context, IranStockPaperJobService::class.java)
            val periodic = scheduler.schedule(
                JobInfo.Builder(PERIODIC_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .setPeriodic(15 * 60 * 1000L)
                    .build()
            )
            if (periodic != JobScheduler.RESULT_SUCCESS) return false
            val initial = scheduler.schedule(
                JobInfo.Builder(INITIAL_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setOverrideDeadline(2 * 60 * 1000L)
                    .build()
            )
            if (initial != JobScheduler.RESULT_SUCCESS) {
                scheduler.cancel(PERIODIC_ID)
                return false
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("background_enabled", true).commit()
        } catch (_: Exception) {
            false
        }
    }

    fun cancel(context: Context) {
        try {
            context.getSystemService(JobScheduler::class.java)?.let {
                it.cancel(PERIODIC_ID)
                it.cancel(INITIAL_ID)
            }
        } finally {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("background_enabled", false).commit()
        }
    }
}

class IranStockPaperJobService : JobService() {
    private val active = ConcurrentHashMap.newKeySet<Int>()

    override fun onStartJob(params: JobParameters): Boolean {
        val id = params.jobId
        active.add(id)
        IranStockPaperAutopilot.runCycle(this) { _, _ ->
            if (active.remove(id)) jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        active.remove(params.jobId)
        IranStockPaperAutopilot.cancelCurrentCycle()
        return true
    }
}

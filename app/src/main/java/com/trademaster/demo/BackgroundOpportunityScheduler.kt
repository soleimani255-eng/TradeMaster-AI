package com.trademaster.demo

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context

object BackgroundOpportunityScheduler {
    private const val PERIODIC_ID = 4210
    private const val INITIAL_ID = 4211
    private const val INTERVAL_MS = 15 * 60 * 1000L

    fun isScheduled(context: Context): Boolean =
        context.getSystemService(JobScheduler::class.java).allPendingJobs.any { it.id == PERIODIC_ID }

    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        val component = ComponentName(context, BackgroundOpportunityJobService::class.java)
        scheduler.schedule(
            JobInfo.Builder(PERIODIC_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .setPeriodic(INTERVAL_MS)
                .build()
        )
        scheduler.schedule(
            JobInfo.Builder(INITIAL_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setOverrideDeadline(5 * 60 * 1000L)
                .build()
        )
    }

    fun cancel(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        scheduler.cancel(PERIODIC_ID)
        scheduler.cancel(INITIAL_ID)
    }
}

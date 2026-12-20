package com.trademaster.demo

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.widget.Toast

object BackgroundOpportunityScheduler {
    private const val PERIODIC_ID = 4210
    private const val INITIAL_ID = 4211
    private const val INTERVAL_MS = 15 * 60 * 1000L

    fun isScheduled(context: Context): Boolean = try {
        context.getSystemService(JobScheduler::class.java)
            ?.allPendingJobs
            ?.any { it.id == PERIODIC_ID } ?: false
    } catch (_: Exception) {
        false
    }

    fun schedule(context: Context) {
        try {
            val scheduler = context.getSystemService(JobScheduler::class.java)
                ?: throw IllegalStateException("سرویس زمان‌بندی اندروید در دسترس نیست.")
            val component = ComponentName(context, BackgroundOpportunityJobService::class.java)

            val periodicResult = scheduler.schedule(
                JobInfo.Builder(PERIODIC_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .setPeriodic(INTERVAL_MS)
                    .build()
            )
            if (periodicResult != 1) {
                throw IllegalStateException("اندروید نتوانست پایش دوره‌ای را ثبت کند.")
            }

            val initialResult = scheduler.schedule(
                JobInfo.Builder(INITIAL_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setOverrideDeadline(5 * 60 * 1000L)
                    .build()
            )
            if (initialResult != 1) {
                scheduler.cancel(PERIODIC_ID)
                throw IllegalStateException("اندروید نتوانست بررسی اولیه را ثبت کند.")
            }

            Toast.makeText(context, "پایش پس‌زمینه با موفقیت فعال شد.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: e.javaClass.simpleName
            Toast.makeText(context, "فعال‌سازی انجام نشد: $reason", Toast.LENGTH_LONG).show()
        }
    }

    fun cancel(context: Context) {
        try {
            val scheduler = context.getSystemService(JobScheduler::class.java)
                ?: return
            scheduler.cancel(PERIODIC_ID)
            scheduler.cancel(INITIAL_ID)
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "توقف پایش انجام نشد: ${e.localizedMessage ?: e.javaClass.simpleName}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

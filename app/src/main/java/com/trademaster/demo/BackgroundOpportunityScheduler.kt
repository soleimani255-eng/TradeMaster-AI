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
    private const val PREFS_NAME = "background_opportunity_monitor"
    private const val ENABLED_KEY = "monitor_enabled"

    fun isScheduled(context: Context): Boolean {
        // JobScheduler may temporarily omit a job from allPendingJobs while it is running.
        // Keep the user's enabled state in persistent app preferences instead.
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(ENABLED_KEY, false)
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
            if (periodicResult != JobScheduler.RESULT_SUCCESS) {
                throw IllegalStateException("اندروید نتوانست پایش دوره‌ای را ثبت کند.")
            }

            val initialResult = scheduler.schedule(
                JobInfo.Builder(INITIAL_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setOverrideDeadline(5 * 60 * 1000L)
                    .build()
            )
            if (initialResult != JobScheduler.RESULT_SUCCESS) {
                scheduler.cancel(PERIODIC_ID)
                throw IllegalStateException("اندروید نتوانست بررسی اولیه را ثبت کند.")
            }

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(ENABLED_KEY, true).apply()

            Toast.makeText(context, "پایش پس‌زمینه با موفقیت فعال شد.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(ENABLED_KEY, false).apply()
            val reason = e.localizedMessage ?: e.javaClass.simpleName
            Toast.makeText(context, "فعال‌سازی انجام نشد: $reason", Toast.LENGTH_LONG).show()
        }
    }

    fun cancel(context: Context) {
        try {
            val scheduler = context.getSystemService(JobScheduler::class.java)
                ?: throw IllegalStateException("سرویس زمان‌بندی اندروید در دسترس نیست.")
            scheduler.cancel(PERIODIC_ID)
            scheduler.cancel(INITIAL_ID)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(ENABLED_KEY, false).apply()
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "توقف پایش انجام نشد: ${e.localizedMessage ?: e.javaClass.simpleName}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

package com.rohan.calmports.days

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlin.concurrent.thread

/** Saves the day a few times a day even if Calm ports isn't opened. Only scheduled while saving is on. */
class DaySaver : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "day-saver") {
            runCatching { DayKeeper.save(applicationContext) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val ID = 4101
        private const val EVERY_MS = 6 * 3_600_000L

        private fun scheduler(ctx: Context) = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler

        /** Leaves one that is already waiting alone, so opening the app doesn't keep pushing it back. */
        fun schedule(ctx: Context) {
            runCatching {
                val jobs = scheduler(ctx) ?: return
                if (jobs.getPendingJob(ID) != null) return
                jobs.schedule(JobInfo.Builder(ID, ComponentName(ctx, DaySaver::class.java)).setPeriodic(EVERY_MS).build())
            }
        }

        fun cancel(ctx: Context) { runCatching { scheduler(ctx)?.cancel(ID) } }
    }
}

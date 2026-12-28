package com.rohan.calmports.read

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.rohan.calmports.sync.KulaSync
import com.rohan.calmports.vault.Vault
import java.time.LocalDate
import kotlin.concurrent.thread

/** Reads saved links in the background: just after one is saved, and every few hours for older ones that would not open. */
class LinkJob : JobService() {
    @Volatile private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "read-links") {
            val vault = Vault(applicationContext)
            runCatching {
                if (vault.hasVault() && !stopped &&
                    LinkTitles(applicationContext, vault).fill(vault.savedLinks(), LocalDate.now().toString())
                ) KulaSync.onArrived?.invoke()
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean { stopped = true; return true }

    companion object {
        private const val EVERY = 4103
        private const val NOW = 4104

        private fun add(ctx: Context, id: Int, set: JobInfo.Builder.() -> Unit) {
            runCatching {
                val jobs = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                if (jobs.getPendingJob(id) != null) return
                jobs.schedule(JobInfo.Builder(id, ComponentName(ctx, LinkJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).apply(set).build())
            }
        }

        fun start(ctx: Context) = add(ctx.applicationContext, EVERY) { setPeriodic(3 * 60 * 60_000L) }

        /** A moment's wait, so several links shared together are read in one go. */
        fun soon(ctx: Context) = add(ctx.applicationContext, NOW) { setMinimumLatency(2_000); setOverrideDeadline(60_000) }
    }
}

package com.moremta.app.capture

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

/**
 * JobScheduler persisten (setPersisted=true) yang tetap aktif pasca restart HP
 * untuk memastikan StandbyForegroundService & Cloudflare Relay selalu hidup.
 */
class KeepAliveJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        val appCtx = applicationContext
        Log.i(TAG, "KeepAliveJobService memeriksa status standby...")
        if (!HostSessionManager.isStandbyRunning()) {
            if (Settings.canDrawOverlays(appCtx)) {
                runCatching {
                    appCtx.startActivity(
                        Intent(appCtx, WakeActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                            )
                        },
                    )
                }
            } else {
                StandbyForegroundService.ensureRunning(appCtx, includeMediaTypes = false)
                HostSessionManager.ensureStandbyListening(appCtx)
            }
        } else {
            HostSessionManager.verifyStandbyServerAlive(appCtx)
        }
        jobFinished(params, false)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = true

    companion object {
        private const val TAG = "MoremtaKeepAliveJob"
        private const val JOB_ID = 47802

        fun schedule(context: Context) {
            runCatching {
                val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
                if (scheduler.getPendingJob(JOB_ID) != null) return
                val info = JobInfo.Builder(JOB_ID, ComponentName(context, KeepAliveJobService::class.java))
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build()
                scheduler.schedule(info)
            }
        }
    }
}

package app.stepring.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.stepring.StepRingApp
import app.stepring.check.CountingPath
import app.stepring.check.PhoneCheck
import app.stepring.steps.StepCounterService
import app.stepring.widget.StepWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Runs every 15 minutes: copies daily totals out of the step source into the
 * app's own database, keeps the Recording API subscription alive, and trims
 * old raw sensor readings. No always-on service needed.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as StepRingApp
        val settings = app.settings.current()
        if (!settings.welcomeDone) return Result.success()

        val path = PhoneCheck.run(applicationContext).path
        if (path == CountingPath.RECORDING_API) app.repository.recordingApi.subscribe()

        app.repository.syncRecent(path, settings)
        app.repository.pruneReadings()
        StepWidgets.updateAll(applicationContext)
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "sync_periodic"
        private const val NOW = "sync_now"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
            // UPDATE, not KEEP: installs that already scheduled the 30-minute job pick up the new interval.
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun runOnce(context: Context) {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<SyncWorker>().build())
        }
    }
}

/** After a reboot or an app update: restart the last-resort service if that's the path in use. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as StepRingApp
                val settings = app.settings.current()
                if (settings.welcomeDone && PhoneCheck.run(context).path == CountingPath.OWN_SERVICE) {
                    StepCounterService.start(context)
                }
                SyncWorker.schedule(context)
            } finally {
                pending.finish()
            }
        }
    }
}

package app.stepring

import android.app.Application
import app.stepring.data.SettingsStore
import app.stepring.data.StepDatabase
import app.stepring.steps.StepRepository
import app.stepring.work.SyncWorker

class StepRingApp : Application() {
    val database by lazy { StepDatabase.get(this) }
    val settings by lazy { SettingsStore(this) }
    val repository by lazy { StepRepository(this, database.dao()) }

    override fun onCreate() {
        super.onCreate()
        SyncWorker.schedule(this)
    }
}

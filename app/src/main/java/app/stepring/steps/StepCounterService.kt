package app.stepring.steps

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.stepring.MainActivity
import app.stepring.R
import app.stepring.StepRingApp
import app.stepring.data.SensorReading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.text.NumberFormat
import java.time.LocalDate

/**
 * Only used on phones with neither Health Connect phone steps nor the
 * Recording API. Listens to the step counter sensor all day and saves a
 * reading about once a minute while you walk. Android requires the
 * permanent notification for this.
 */
class StepCounterService : Service(), SensorEventListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var latest: Long? = null
    @Volatile private var lastWritten: Long? = null
    private var lastShown: Long = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(null),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0,
            )
        } catch (e: Exception) {
            // Usually: physical activity permission not granted yet.
            Log.w(TAG, "Could not start foreground", e)
            stopSelf()
            return
        }
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (sensor == null) {
            stopSelf()
            return
        }
        // Let the hardware batch events for up to a minute to save battery.
        sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL, 60_000_000)

        scope.launch {
            while (isActive) {
                delay(60_000)
                writeIfChanged()
                refreshNotification()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onSensorChanged(event: SensorEvent) {
        latest = event.values[0].toLong()
        if (lastWritten == null) scope.launch { writeIfChanged(); refreshNotification() }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private suspend fun writeIfChanged() {
        val value = latest ?: return
        if (value == lastWritten) return
        val now = System.currentTimeMillis()
        val dao = (application as StepRingApp).database.dao()
        dao.insertReading(SensorReading(time = now, value = value, bootTime = now - SystemClock.elapsedRealtime()))
        lastWritten = value
    }

    private suspend fun refreshNotification() {
        val repo = (application as StepRingApp).repository
        val steps = repo.ownService.let { src ->
            val zone = java.time.ZoneId.systemDefault()
            src.steps(LocalDate.now().atStartOfDay(zone).toInstant(), java.time.Instant.now())
        }
        if (steps == lastShown) return
        lastShown = steps
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(steps))
    }

    private fun buildNotification(steps: Long?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = steps?.let { "Today: ${NumberFormat.getIntegerInstance().format(it)} steps" }
            ?: getString(R.string.counter_notification)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        (getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(this)
        runBlocking { runCatching { writeIfChanged() } }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "StepCounterService"
        private const val CHANNEL_ID = "step_counting"
        private const val NOTIFICATION_ID = 1

        private fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID, context.getString(R.string.counter_channel), NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        /** Safe to call often; Android ignores a start for a running service. */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, StepCounterService::class.java))
            } catch (e: Exception) {
                // Android 12+ refuses foreground starts from the background.
                Log.w(TAG, "Could not start step service", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, StepCounterService::class.java))
        }
    }
}

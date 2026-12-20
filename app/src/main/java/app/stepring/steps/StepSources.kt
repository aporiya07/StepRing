package app.stepring.steps

import android.content.Context
import android.os.Build
import android.os.OutcomeReceiver
import android.os.ext.SdkExtensions
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.stepring.check.PhoneCheck
import app.stepring.data.SensorReading
import app.stepring.data.StepDao
import com.google.android.gms.fitness.FitnessLocal
import com.google.android.gms.fitness.data.LocalDataType
import com.google.android.gms.fitness.request.LocalDataReadRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.abs

private const val TAG = "StepSources"

/**
 * A place the phone's own measured steps can be read from.
 * Sources only ever read. Nothing in this app writes a step count.
 */
interface StepSource {
    /** Steps the phone felt between [from] and [to], or null if they can't be read right now. */
    suspend fun steps(from: Instant, to: Instant): Long?

    /** How many days back this source can still answer for. */
    val historyDays: Int
}

/**
 * Health Connect's on-device steps (Android 14+, SDK extension 20+).
 * Reads only this phone's own data origin, so steps written by other apps
 * or typed in by hand are never counted.
 */
class HealthConnectSource(private val context: Context) : StepSource {

    override val historyDays = 30

    private val client by lazy { HealthConnectClient.getOrCreate(context) }
    private var cachedOrigins: Set<DataOrigin>? = null

    suspend fun hasReadPermission(): Boolean = runCatching {
        client.permissionController.getGrantedPermissions().contains(READ_STEPS)
    }.getOrDefault(false)

    suspend fun hasBackgroundPermission(): Boolean = runCatching {
        client.permissionController.getGrantedPermissions().contains(READ_IN_BACKGROUND)
    }.getOrDefault(false)

    override suspend fun steps(from: Instant, to: Instant): Long? = try {
        val response = client.aggregate(
            AggregateRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(from, to),
                dataOriginFilter = phoneOrigins(),
            )
        )
        response[StepsRecord.COUNT_TOTAL] ?: 0L
    } catch (e: Exception) {
        // SecurityException when permission is missing or when reading from the
        // background without the background-read permission.
        Log.w(TAG, "Health Connect read failed", e)
        null
    }

    /**
     * "android" covers phone steps recorded before June 2026. After that, each
     * device has its own synthetic package name, read from the framework.
     * Never hardcoded.
     */
    private suspend fun phoneOrigins(): Set<DataOrigin> {
        cachedOrigins?.let { return it }
        val origins = mutableSetOf(DataOrigin("android"))
        currentDevicePackageName(context)?.let { origins += DataOrigin(it) }
        return origins.also { cachedOrigins = it }
    }

    companion object {
        val READ_STEPS = HealthPermission.getReadPermission(StepsRecord::class)
        val READ_IN_BACKGROUND: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

        /**
         * HealthConnectManager.getCurrentDeviceDataSource() needs SDK extension 22.
         * Called by reflection so the project builds with any compileSdk; returns
         * null on phones without it, which then fall back to "android" only.
         */
        suspend fun currentDevicePackageName(context: Context): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
            val ext = runCatching { SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) }.getOrDefault(0)
            if (ext < 22) return null
            return try {
                val manager = context.getSystemService("healthconnect") ?: return null
                val method = manager.javaClass.getMethod(
                    "getCurrentDeviceDataSource", Executor::class.java, OutcomeReceiver::class.java
                )
                withTimeoutOrNull(5_000) {
                    suspendCancellableCoroutine<String?> { cont ->
                        val receiver = object : OutcomeReceiver<Any, Throwable> {
                            override fun onResult(result: Any) {
                                val name = runCatching {
                                    val origin = result.javaClass.getMethod("getDeviceDataOrigin").invoke(result)
                                    origin?.javaClass?.getMethod("getPackageName")?.invoke(origin) as? String
                                }.getOrNull()
                                if (cont.isActive) cont.resume(name)
                            }

                            override fun onError(error: Throwable) {
                                Log.w(TAG, "getCurrentDeviceDataSource failed", error)
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                        method.invoke(manager, context.mainExecutor, receiver)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Device data source unavailable", t)
                null
            }
        }
    }
}

/**
 * Google Play services' Recording API: step deltas recorded on the phone,
 * no Google account. Keeps only 10 days, so the sync job copies totals out.
 */
class RecordingApiSource(private val context: Context) : StepSource {

    override val historyDays = 10

    private val client by lazy { FitnessLocal.getLocalRecordingClient(context) }

    /** Needs the physical activity permission; returns false without it. */
    suspend fun subscribe(): Boolean {
        if (!PhoneCheck.hasActivityPermission(context)) return false
        return try {
            client.subscribe(LocalDataType.TYPE_STEP_COUNT_DELTA).await()
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Recording API subscribe: permission revoked", e)
            false
        } catch (e: Exception) {
            Log.w(TAG, "Recording API subscribe failed", e)
            false
        }
    }

    override suspend fun steps(from: Instant, to: Instant): Long? = try {
        val request = LocalDataReadRequest.Builder()
            .aggregate(LocalDataType.TYPE_STEP_COUNT_DELTA)
            .bucketByTime(1, TimeUnit.DAYS)
            .setTimeRange(from.epochSecond, to.epochSecond, TimeUnit.SECONDS)
            .build()
        val response = client.readData(request).await()
        val dataSets = response.buckets.flatMap { it.dataSets }.ifEmpty { response.dataSets }
        var total = 0L
        for (set in dataSets) for (point in set.dataPoints) {
            // The step-delta type has a single integer field: the steps.
            for (field in point.dataType.fields) total += point.getValue(field).asInt()
        }
        total
    } catch (e: Exception) {
        Log.w(TAG, "Recording API read failed", e)
        null
    }
}

/**
 * Last resort: the app's own foreground service stores raw TYPE_STEP_COUNTER
 * readings ("steps since last reboot"). The total is the sum of increases;
 * a reboot starts a new segment instead of being subtracted.
 */
class OwnServiceSource(private val dao: StepDao) : StepSource {

    override val historyDays = 3

    override suspend fun steps(from: Instant, to: Instant): Long =
        stepsFromReadings(dao.readingsForWindow(from.toEpochMilli(), to.toEpochMilli()), from.toEpochMilli())

    companion object {
        /** Boot times measured a few seconds apart are the same boot. */
        private const val BOOT_TOLERANCE_MS = 10_000L

        fun stepsFromReadings(readings: List<SensorReading>, fromMillis: Long): Long {
            var total = 0L
            for (i in 1 until readings.size) {
                val prev = readings[i - 1]
                val cur = readings[i]
                if (cur.time < fromMillis) continue
                val rebooted = abs(cur.bootTime - prev.bootTime) > BOOT_TOLERANCE_MS || cur.value < prev.value
                total += if (rebooted) cur.value else cur.value - prev.value
            }
            return total
        }
    }
}

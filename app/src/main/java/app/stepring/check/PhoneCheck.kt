package app.stepring.check

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.PowerManager
import android.os.ext.SdkExtensions
import androidx.core.content.ContextCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.fitness.LocalRecordingClient
import java.util.Locale

/** How the app counts steps on this phone, best first. */
enum class CountingPath(val label: String) {
    HEALTH_CONNECT("Health Connect"),
    RECORDING_API("Google Play services (Recording API)"),
    OWN_SERVICE("this app's own step service"),
    NONE("nothing: this phone has no step sensor"),
}

enum class HcStatus { AVAILABLE, UPDATE_REQUIRED, UNAVAILABLE }

/** The result of checking what this phone can do. Re-run on every launch. */
data class PhoneInfo(
    val androidRelease: String,
    val sdkInt: Int,
    val extensionLevel: Int?,
    val healthConnect: HcStatus,
    val backgroundReadsAvailable: Boolean,
    val hasStepSensor: Boolean,
    val playServicesOk: Boolean,
    val manufacturer: String,
    val model: String,
    val ignoringBatteryOptimisations: Boolean,
    val notificationsAllowed: Boolean,
    val activityAllowed: Boolean,
    val regionImperial: Boolean,
) {
    /** Android 14 (API 34) with SDK extension 20+: Health Connect records phone steps itself. */
    val hcPhoneStepsSupported: Boolean
        get() = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && (extensionLevel ?: 0) >= 20

    val path: CountingPath
        get() = when {
            !hasStepSensor -> CountingPath.NONE
            hcPhoneStepsSupported && healthConnect == HcStatus.AVAILABLE -> CountingPath.HEALTH_CONNECT
            playServicesOk -> CountingPath.RECORDING_API
            else -> CountingPath.OWN_SERVICE
        }

    /** Something the user must do before the best path can work, or null. */
    val actionNeeded: String?
        get() = when {
            hcPhoneStepsSupported && healthConnect == HcStatus.UPDATE_REQUIRED ->
                "Health Connect needs an update before it can count your steps."
            else -> null
        }

    fun plainSummary(): String {
        val sensor = if (hasStepSensor) "has a step sensor" else "has no step sensor"
        val head = "Your phone runs Android $androidRelease and $sensor."
        return when (path) {
            CountingPath.NONE -> "$head It can't count steps, so this app can't work here."
            CountingPath.OWN_SERVICE ->
                "$head Steps will be counted by this app itself, which needs a small notification that stays on while it counts."
            else -> "$head Steps will be counted by ${path.label}."
        }
    }

    /** Some makers stop background work aggressively. */
    val makerBatteryTip: String?
        get() {
            val m = manufacturer.lowercase(Locale.ROOT)
            val known = listOf("xiaomi", "redmi", "poco", "huawei", "honor", "oppo", "vivo", "realme", "oneplus", "samsung", "asus", "meizu", "tecno", "infinix")
            val hit = known.firstOrNull { m.contains(it) } ?: return null
            val slug = when (hit) {
                "redmi", "poco" -> "xiaomi"
                else -> hit
            }
            return "${manufacturer.replaceFirstChar { it.uppercase() }} phones can stop apps in the background. " +
                "Set Step Ring's battery use to \"Unrestricted\" (or turn off battery optimisation for it). " +
                "Step-by-step guide: dontkillmyapp.com/$slug"
        }
}

object PhoneCheck {
    const val HC_PROVIDER = "com.google.android.apps.healthdata"

    fun run(context: Context): PhoneInfo {
        val sdk = Build.VERSION.SDK_INT
        val ext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) }.getOrNull()
        } else null

        val hcStatus = when (runCatching { HealthConnectClient.getSdkStatus(context, HC_PROVIDER) }.getOrDefault(HealthConnectClient.SDK_UNAVAILABLE)) {
            HealthConnectClient.SDK_AVAILABLE -> HcStatus.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HcStatus.UPDATE_REQUIRED
            else -> HcStatus.UNAVAILABLE
        }

        val bgReads = if (hcStatus == HcStatus.AVAILABLE) {
            runCatching {
                HealthConnectClient.getOrCreate(context).features.getFeatureStatus(
                    HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND
                ) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
            }.getOrDefault(false)
        } else false

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val hasSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

        val playOk = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(
                context, LocalRecordingClient.LOCAL_RECORDING_CLIENT_MIN_VERSION_CODE
            ) == ConnectionResult.SUCCESS
        }.getOrDefault(false)

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager

        val country = Locale.getDefault().country.uppercase(Locale.ROOT)

        return PhoneInfo(
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = sdk,
            extensionLevel = ext,
            healthConnect = hcStatus,
            backgroundReadsAvailable = bgReads,
            hasStepSensor = hasSensor,
            playServicesOk = playOk,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            ignoringBatteryOptimisations = pm.isIgnoringBatteryOptimizations(context.packageName),
            notificationsAllowed = hasNotificationPermission(context),
            activityAllowed = hasActivityPermission(context),
            regionImperial = country in setOf("US", "LR", "MM"),
        )
    }

    fun hasActivityPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
        } else true

    fun hasNotificationPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
}

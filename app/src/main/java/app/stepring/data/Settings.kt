package app.stepring.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * Everything the user sets. Only the inputs to the distance and calorie
 * calculations, the goal and the units. Never a step count.
 * All values are stored in metric; the UI converts for display.
 */
data class UserSettings(
    val welcomeDone: Boolean = false,
    val goal: Int = DEFAULT_GOAL,
    val heightCm: Float? = null,
    val weightKg: Float? = null,
    val strideCm: Float? = null,
    val imperial: Boolean = false,
    /** Permissions the user has already been asked for, so we never nag on every launch. */
    val askedActivity: Boolean = false,
    val askedHealthConnect: Boolean = false,
    val askedNotifications: Boolean = false,
    /** The counting path chosen at the last phone check. */
    val lastPath: String? = null,
) {
    /** Stride in metres: measured stride, else height x 0.415, else the 0.75 m average. */
    val strideMetres: Double
        get() = when {
            strideCm != null -> strideCm / 100.0
            heightCm != null -> heightCm * STRIDE_FROM_HEIGHT / 100.0
            else -> AVERAGE_STRIDE_M
        }

    val strideIsEstimate: Boolean get() = strideCm == null

    fun distanceMetres(steps: Long): Double = steps * strideMetres

    /** Distance in km x weight in kg x 0.5. Null when weight is not set. */
    fun caloriesKcal(steps: Long): Double? =
        weightKg?.let { distanceMetres(steps) / 1000.0 * it * KCAL_PER_KG_KM }

    companion object {
        const val DEFAULT_GOAL = 8_000
        const val STRIDE_FROM_HEIGHT = 0.415
        const val AVERAGE_STRIDE_M = 0.75
        const val KCAL_PER_KG_KM = 0.5

        val HEIGHT_RANGE = 100f..250f
        val WEIGHT_RANGE = 25f..250f
        val STRIDE_RANGE = 30f..120f
        val GOAL_RANGE = 1_000..50_000
    }
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val welcomeDone = booleanPreferencesKey("welcome_done")
        val goal = intPreferencesKey("goal")
        val height = floatPreferencesKey("height_cm")
        val weight = floatPreferencesKey("weight_kg")
        val stride = floatPreferencesKey("stride_cm")
        val imperial = booleanPreferencesKey("imperial")
        val askedActivity = booleanPreferencesKey("asked_activity")
        val askedHc = booleanPreferencesKey("asked_hc")
        val askedNotif = booleanPreferencesKey("asked_notifications")
        val lastPath = stringPreferencesKey("last_path")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { p ->
        UserSettings(
            welcomeDone = p[Keys.welcomeDone] ?: false,
            goal = p[Keys.goal] ?: UserSettings.DEFAULT_GOAL,
            heightCm = p[Keys.height],
            weightKg = p[Keys.weight],
            strideCm = p[Keys.stride],
            imperial = p[Keys.imperial] ?: false,
            askedActivity = p[Keys.askedActivity] ?: false,
            askedHealthConnect = p[Keys.askedHc] ?: false,
            askedNotifications = p[Keys.askedNotif] ?: false,
            lastPath = p[Keys.lastPath],
        )
    }

    suspend fun current(): UserSettings = settings.first()

    suspend fun saveProfile(
        heightCm: Float?,
        weightKg: Float?,
        strideCm: Float?,
        imperial: Boolean,
        goal: Int,
    ) {
        context.dataStore.edit { p ->
            p.putOrRemove(Keys.height, heightCm)
            p.putOrRemove(Keys.weight, weightKg)
            p.putOrRemove(Keys.stride, strideCm)
            p[Keys.imperial] = imperial
            p[Keys.goal] = goal.coerceIn(UserSettings.GOAL_RANGE)
        }
    }

    suspend fun setWelcomeDone() = context.dataStore.edit { it[Keys.welcomeDone] = true }

    suspend fun markAsked(activity: Boolean = false, healthConnect: Boolean = false, notifications: Boolean = false) {
        context.dataStore.edit { p ->
            if (activity) p[Keys.askedActivity] = true
            if (healthConnect) p[Keys.askedHc] = true
            if (notifications) p[Keys.askedNotif] = true
        }
    }

    suspend fun setLastPath(path: String) = context.dataStore.edit { it[Keys.lastPath] = path }

    private fun androidx.datastore.preferences.core.MutablePreferences.putOrRemove(
        key: Preferences.Key<Float>,
        value: Float?,
    ) {
        if (value == null) remove(key) else this[key] = value
    }
}

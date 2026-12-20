package app.stepring.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * One row per day. Kept forever, so history outlives Health Connect's
 * read window and the Recording API's 10 days.
 * There is no edit screen for this table and no code path that writes a
 * step count typed by the user: rows are only written from a step source.
 */
@Entity(tableName = "daily_totals")
data class DailyTotal(
    @PrimaryKey val date: String, // ISO yyyy-MM-dd, local time
    val steps: Long,
    val distanceM: Double,
    val caloriesKcal: Double?,
    val source: String,
    val updatedAt: Long,
)

/**
 * Raw TYPE_STEP_COUNTER readings, written only by the app's own foreground
 * service (the last-resort path). bootTime lets us spot a reboot even when
 * the counter has already climbed past its old value.
 */
@Entity(tableName = "sensor_readings")
data class SensorReading(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val value: Long,
    val bootTime: Long,
)

@Dao
interface StepDao {
    @Upsert
    suspend fun upsertDaily(total: DailyTotal)

    @Query("SELECT * FROM daily_totals WHERE date = :date")
    suspend fun daily(date: String): DailyTotal?

    @Query("SELECT * FROM daily_totals WHERE date = :date")
    fun dailyFlow(date: String): Flow<DailyTotal?>

    @Query("SELECT MIN(date) FROM daily_totals")
    suspend fun earliestDate(): String?

    @Insert
    suspend fun insertReading(reading: SensorReading)

    /** Readings in [from, to), plus the last one before `from` so the first delta is known. */
    @Query(
        """
        SELECT * FROM sensor_readings
        WHERE time >= (SELECT IFNULL(MAX(time), 0) FROM sensor_readings WHERE time < :from)
          AND time < :to
        ORDER BY time
        """
    )
    suspend fun readingsForWindow(from: Long, to: Long): List<SensorReading>

    @Query("SELECT * FROM sensor_readings ORDER BY time DESC LIMIT 1")
    suspend fun lastReading(): SensorReading?

    @Query("DELETE FROM sensor_readings WHERE time < :before")
    suspend fun deleteReadingsBefore(before: Long)
}

@Database(entities = [DailyTotal::class, SensorReading::class], version = 1, exportSchema = true)
abstract class StepDatabase : RoomDatabase() {
    abstract fun dao(): StepDao

    companion object {
        @Volatile private var instance: StepDatabase? = null

        fun get(context: Context): StepDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    StepDatabase::class.java,
                    "steps.db",
                ).build().also { instance = it }
            }
    }
}

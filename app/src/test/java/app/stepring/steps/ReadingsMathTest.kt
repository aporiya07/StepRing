package app.stepring.steps

import app.stepring.data.SensorReading
import org.junit.Assert.assertEquals
import org.junit.Test

/** The reboot rule from the plan: a drop starts a new segment, never a negative total. */
class ReadingsMathTest {

    private fun r(time: Long, value: Long, boot: Long = 0) = SensorReading(time = time, value = value, bootTime = boot)

    @Test fun sumsIncreases() {
        val readings = listOf(r(0, 1000), r(10, 1200), r(20, 1500))
        assertEquals(500, OwnServiceSource.stepsFromReadings(readings, 0))
    }

    @Test fun dropInCounterIsAReboot() {
        // 1500 before the reboot, then the counter restarts and reaches 300.
        val readings = listOf(r(0, 1000), r(10, 1500), r(20, 120, boot = 15), r(30, 300, boot = 15))
        assertEquals(500 + 120 + 180, OwnServiceSource.stepsFromReadings(readings, 0))
    }

    @Test fun rebootSpottedByBootTimeEvenWhenCounterIsHigher() {
        val readings = listOf(r(0, 100), r(10, 150), r(100_000, 400, boot = 60_000))
        assertEquals(50 + 400, OwnServiceSource.stepsFromReadings(readings, 0))
    }

    @Test fun readingBeforeWindowOnlyAnchorsTheFirstDelta() {
        // Midnight at t=50: the reading at 40 is yesterday's, only the increase after it counts today.
        val readings = listOf(r(40, 5000), r(60, 5100), r(70, 5150))
        assertEquals(150, OwnServiceSource.stepsFromReadings(readings, 50))
    }
}

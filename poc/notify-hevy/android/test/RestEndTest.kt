package io.github.davidcoalmagro.hevybandremote.bandlink

import org.junit.Assert.assertEquals
import org.junit.Test

// Made-up times only. Not part of the public CI (see COMPILAR.md).
class RestEndTest {
    private var now = 0L
    private var ends = 0
    private val rest = RestEnd({ now }) { ends++ }

    private fun rest(at: Long, seconds: Int) {
        now = at
        rest.onScreen(seconds, hasSet = true)
    }

    private fun set(at: Long) {
        now = at
        rest.onScreen(null, hasSet = true)
    }

    private fun nothing(at: Long) {
        now = at
        rest.onScreen(null, hasSet = false)
    }

    @Test
    fun aRestThatRunsOutCallsOnce() {
        rest(0, 60)
        rest(59_000, 1)
        set(60_100)
        set(60_200)
        assertEquals(1, ends)
    }

    @Test
    fun aSkippedRestAndASetWithNoRestDoNotCall() {
        set(0)
        rest(1_000, 60)
        set(20_000)
        assertEquals(0, ends)
    }

    @Test
    fun theSameSecondsShownAgainDoNotMoveTheEndAndAnAdjustmentDoes() {
        rest(0, 60)
        rest(10_000, 60) // the screen changed for another reason
        set(60_000)
        assertEquals(1, ends)

        rest(100_000, 60)
        rest(110_000, 65) // +15 s
        set(160_000) // skipped
        assertEquals(1, ends)
    }

    @Test
    fun aShortGapInTheNotificationIsForgivenButAFinishedWorkoutIsNot() {
        rest(0, 10)
        nothing(10_000)
        set(10_500)
        assertEquals(1, ends)

        rest(20_000, 10)
        nothing(25_000) // the workout ended during the rest
        set(90_000)
        assertEquals(1, ends)
    }
}

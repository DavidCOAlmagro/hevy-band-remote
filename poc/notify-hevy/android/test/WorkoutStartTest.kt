package io.github.davidcoalmagro.hevybandremote.bandlink

import org.junit.Assert.assertEquals
import org.junit.Test

// Made-up times only. Not part of the public CI (see COMPILAR.md).
class WorkoutStartTest {
    private var now = 0L
    private var starts = 0
    private val start = WorkoutStart({ now }) { starts++ }

    private fun workout(at: Long, present: Boolean) {
        now = at
        start.onWorkout(present)
    }

    @Test
    fun aNewWorkoutCallsOnceWhenTheBandIsReached() {
        workout(0, false)
        workout(60_000, true)
        assertEquals(0, starts)
        start.onStatus(ChannelStatus.CONNECTING)
        start.onStatus(ChannelStatus.CONNECTED)
        assertEquals(1, starts)
        workout(70_000, true)
        start.onStatus(ChannelStatus.WAITING) // the link is cut and comes back
        start.onStatus(ChannelStatus.CONNECTED)
        assertEquals(1, starts)
    }

    @Test
    fun aWorkoutThatFollowsAnotherAtOnceCallsAlthoughTheLinkIsStillOpen() {
        start.onStatus(ChannelStatus.CONNECTED)
        workout(60_000, false)
        workout(61_100, true) // the shortest gap seen on 2026-12-28
        workout(90_000, false)
        workout(93_000, true)
        assertEquals(2, starts)
    }

    @Test
    fun aRestartOfTheAppInTheMiddleOfAWorkoutDoesNotCall() {
        start.onStatus(ChannelStatus.CONNECTED)
        workout(0, false) // the app has just started and has not read Hevy yet
        workout(1_500, true)
        workout(20_000, true)
        assertEquals(0, starts)
    }

    @Test
    fun aWorkoutThatEndsBeforeTheBandIsReachedIsForgotten() {
        workout(0, false)
        workout(60_000, true)
        workout(65_000, false)
        start.onStatus(ChannelStatus.CONNECTED)
        assertEquals(0, starts)
    }
}

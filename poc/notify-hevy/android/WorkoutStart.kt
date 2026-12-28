package io.github.davidcoalmagro.hevybandremote.bandlink

/**
 * Calls [onStart] once per workout, as soon as the band is reached. Not when the link comes back, and
 * not when Android restarts this app in the middle of a workout: it would cover what the band shows.
 */
class WorkoutStart(private val nowMs: () -> Long, private val onStart: () -> Unit) {
    private val createdAt = nowMs()
    private var gone = false
    private var connected = false
    private var waiting = false

    /** Whether Hevy shows a workout. */
    fun onWorkout(present: Boolean) {
        if (!present) {
            gone = true
            waiting = false
            return
        }
        if (!gone) return
        gone = false
        waiting = nowMs() - createdAt >= START_MS
        callIfReady()
    }

    fun onStatus(status: ChannelStatus?) {
        connected = status == ChannelStatus.CONNECTED
        callIfReady()
    }

    private fun callIfReady() {
        if (!waiting || !connected) return
        waiting = false
        onStart()
    }

    private companion object {
        /** When this app starts it needs a moment to read Hevy: a workout found then was already open. */
        const val START_MS = 5_000L
    }
}

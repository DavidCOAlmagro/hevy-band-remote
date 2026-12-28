package io.github.davidcoalmagro.hevybandremote.bandlink

/**
 * Calls [onEnd] once when a rest of Hevy runs out by itself. Not when it is skipped, and not when the
 * workout ends. Call it from the main thread with every change of the Hevy screen.
 */
class RestEnd(private val nowMs: () -> Long, private val onEnd: () -> Unit) {
    private var shownSeconds: Int? = null
    private var endsAt = 0L

    /** [remainingSeconds] is null when there is no rest; [hasSet] is false when Hevy shows no workout. */
    fun onScreen(remainingSeconds: Int?, hasSet: Boolean) {
        if (remainingSeconds != null) {
            if (remainingSeconds != shownSeconds) endsAt = nowMs() + remainingSeconds * 1_000L
            shownSeconds = remainingSeconds
            return
        }
        // Hevy may take its notification away for a moment: what comes next decides.
        if (!hasSet || shownSeconds == null) return
        shownSeconds = null
        if (nowMs() - endsAt in -EARLY_MS..LATE_MS) onEnd()
    }

    private companion object {
        /** Hevy shows whole seconds. A rest skipped in its last two seconds also counts as finished. */
        const val EARLY_MS = 2_000L
        const val LATE_MS = 5_000L
    }
}

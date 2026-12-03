package io.github.davidcoalmagro.hevybandremote.core

import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.State
import java.math.BigInteger

/**
 * What the phone reads in Hevy right now, already parsed. A value Hevy does not show is null.
 * In `NONE` and `UNKNOWN_FORMAT` every other field is ignored.
 */
data class WorkoutObservation(
    val phase: Phase,
    val exercise: String? = null,
    val set: Int? = null,
    val sets: Int? = null,
    val weight: String? = null,
    val reps: String? = null,
    val durationMs: Long? = null,
    val restRemainingMs: Long? = null,
    val restTotalMs: Long? = null,
) {
    /** The band only sees actions that Hevy publishes in this phase (protocol rule 9). */
    val actions: Set<ProtocolAction>
        get() = when (phase) {
            Phase.SET -> setOf(ProtocolAction.COMPLETE_SET)
            Phase.REST -> setOf(ProtocolAction.SKIP_REST, ProtocolAction.REST_PLUS, ProtocolAction.REST_MINUS)
            Phase.NONE, Phase.UNKNOWN_FORMAT -> emptySet()
        }

    companion object {
        val NONE = WorkoutObservation(Phase.NONE)
        val UNKNOWN = WorkoutObservation(Phase.UNKNOWN_FORMAT)
    }
}

/**
 * Keeps the revision number and builds the full state for the band (protocol rules 1 and 7).
 * `rev` goes up only when the exercise, the set, the phase or the available actions change.
 * Seconds going by never raise it. Call it from one thread; the clock must be monotonic.
 */
class WorkoutTracker(private val nowMs: () -> Long) {
    enum class Change {
        /** Nothing worth sending. */
        NONE,

        /** Same revision, but the band should get a fresh state (weight, reps, or the rest timer jumped). */
        DETAILS,

        /** New revision: old commands are now stale. */
        CONTEXT,
    }

    private var current = WorkoutObservation.NONE
    private var restEndsAtMs: Long? = null
    var revision: BigInteger = BigInteger.ONE
        private set

    @Synchronized
    fun observe(observation: WorkoutObservation): Change {
        val next = normalize(observation)
        val endsAt = next.restRemainingMs?.let { nowMs() + it }
        val context = next.phase != current.phase || next.exercise != current.exercise ||
            next.set != current.set || next.sets != current.sets
        val before = restEndsAtMs
        val timerMoved = (endsAt == null) != (before == null) ||
            (endsAt != null && before != null && kotlin.math.abs(endsAt - before) > TIMER_JUMP_MS)
        val details = next.weight != current.weight || next.reps != current.reps ||
            next.durationMs != current.durationMs || next.restTotalMs != current.restTotalMs || timerMoved
        val change = when {
            context -> Change.CONTEXT
            details -> Change.DETAILS
            else -> Change.NONE
        }
        if (change != Change.NONE) restEndsAtMs = endsAt
        // A countdown that only ticks along keeps its first projection, so small drifts never add up.
        if (change == Change.CONTEXT) revision += BigInteger.ONE
        current = next
        return change
    }

    /** A new session starts again at revision 1. What Hevy shows right now is kept. */
    @Synchronized
    fun newSession() {
        revision = BigInteger.ONE
    }

    /** Forget everything, including what Hevy shows. */
    @Synchronized
    fun reset() {
        revision = BigInteger.ONE
        current = WorkoutObservation.NONE
        restEndsAtMs = null
    }

    /** Full state with the rest time left at this moment, not when it was read. */
    @Synchronized
    fun snapshot(sid: String, id: String): State {
        val observation = current
        val left = restEndsAtMs?.let { (it - nowMs()).coerceAtLeast(0) }
        return State(
            id = id,
            sid = sid,
            rev = revision,
            phase = observation.phase,
            actions = observation.actions,
            exercise = observation.exercise,
            set = observation.set?.toBigInteger(),
            sets = observation.sets?.toBigInteger(),
            weight = observation.weight,
            reps = observation.reps,
            durationMs = observation.durationMs?.toBigInteger(),
            rest = if (observation.phase == Phase.REST && left != null) {
                Rest(left.toBigInteger(), observation.restTotalMs?.toBigInteger())
            } else {
                null
            },
        )
    }

    private fun normalize(observation: WorkoutObservation): WorkoutObservation {
        if (observation.phase == Phase.NONE || observation.phase == Phase.UNKNOWN_FORMAT) {
            return WorkoutObservation(observation.phase)
        }
        val resting = observation.phase == Phase.REST
        return WorkoutObservation(
            phase = observation.phase,
            exercise = observation.exercise?.let { clip(it, MAX_EXERCISE) },
            set = observation.set?.takeIf { it >= 1 },
            sets = observation.sets?.takeIf { it >= 1 },
            weight = observation.weight?.let { clip(it, MAX_VALUE) },
            reps = observation.reps?.let { clip(it, MAX_VALUE) },
            durationMs = observation.durationMs?.takeIf { it >= 0 },
            restRemainingMs = observation.restRemainingMs?.takeIf { resting && it >= 0 },
            restTotalMs = observation.restTotalMs?.takeIf { resting && it >= 0 },
        )
    }

    /** Cuts by code points so the protocol limits (60 and 16 characters) hold with emoji too. */
    private fun clip(text: String, max: Int): String {
        if (text.codePointCount(0, text.length) <= max) return text
        return text.substring(0, text.offsetByCodePoints(0, max - 1)) + "…"
    }

    private companion object {
        const val MAX_EXERCISE = 60
        const val MAX_VALUE = 16
        const val TIMER_JUMP_MS = 2_000L
    }
}

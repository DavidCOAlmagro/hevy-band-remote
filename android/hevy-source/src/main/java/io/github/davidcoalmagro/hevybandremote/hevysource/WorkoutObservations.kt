package io.github.davidcoalmagro.hevybandremote.hevysource

import io.github.davidcoalmagro.hevybandremote.core.Phase
import io.github.davidcoalmagro.hevybandremote.core.ProtocolAction
import io.github.davidcoalmagro.hevybandremote.core.WorkoutObservation

private val WEIGHT_AND_REPS = Regex("(?: - |\\()([0-9]+(?:[.][0-9]+)?) kg x ([0-9]+) reps")
private val ONLY_REPS = Regex("(?: - |\\()([0-9]+) reps\\)?$")
private val ONLY_TIME = Regex(" - ([0-9]{2}):([0-5][0-9])$")

/** Planned values shown in a set line, such as `77 kg x 13 reps`. Missing ones are null. */
internal data class SetValues(val weight: String?, val reps: String?, val durationMs: Long?)

/** Reads the formats seen in Hevy 3.2.8 in Spanish. Anything else gives no values, never a guess. */
internal fun parseSetValues(description: String): SetValues {
    WEIGHT_AND_REPS.find(description)?.let { return SetValues("${it.groupValues[1]} kg", it.groupValues[2], null) }
    ONLY_REPS.find(description)?.let { return SetValues(null, it.groupValues[1], null) }
    ONLY_TIME.find(description)?.let {
        val seconds = it.groupValues[1].toLong() * 60 + it.groupValues[2].toLong()
        return SetValues(null, null, seconds * 1_000)
    }
    return SetValues(null, null, null)
}

/** What the band should see for this screen of the executor. */
internal fun ManualActionScreen.toObservation(): WorkoutObservation {
    val target = target ?: return if (unknownFormat) WorkoutObservation.UNKNOWN else WorkoutObservation.NONE
    val values = parseSetValues(target.setDescription)
    return WorkoutObservation(
        phase = if (target.resting) Phase.REST else Phase.SET,
        exercise = target.exercise,
        set = target.setNumber,
        sets = target.setTotal,
        weight = values.weight,
        reps = values.reps,
        durationMs = values.durationMs,
        restRemainingMs = if (target.resting) remainingSeconds?.let { it * 1_000L } else null,
    )
}

internal fun ProtocolAction.toManualAction(): ManualHevyAction = when (this) {
    ProtocolAction.COMPLETE_SET -> ManualHevyAction.COMPLETE_SET
    ProtocolAction.SKIP_REST -> ManualHevyAction.SKIP_REST
    ProtocolAction.REST_PLUS -> ManualHevyAction.ADD_REST
    ProtocolAction.REST_MINUS -> ManualHevyAction.SUBTRACT_REST
}

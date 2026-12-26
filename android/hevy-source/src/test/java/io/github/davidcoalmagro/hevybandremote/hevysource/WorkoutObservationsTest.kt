package io.github.davidcoalmagro.hevybandremote.hevysource

import io.github.davidcoalmagro.hevybandremote.core.Phase
import io.github.davidcoalmagro.hevybandremote.core.ProtocolAction
import io.github.davidcoalmagro.hevybandremote.core.WorkoutObservation
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutObservationsTest {
    @Test
    fun readsTheValuesOfEachObservedSetFormat() {
        assertEquals(SetValues("77 kg", "13", null), parseSetValues("Serie 2/8 - 77 kg x 13 reps"))
        assertEquals(SetValues("77 kg", "13", null), parseSetValues("Siguiente: Serie 3 de 8 (77 kg x 13 reps)"))
        // Seen on the phone on 2026-12-02.
        assertEquals(SetValues("22.5 kg", "7", null), parseSetValues("Serie 5/5 - 22.5 kg x 7 reps"))
        assertEquals(SetValues("22.5 kg", "7", null), parseSetValues("Siguiente: Serie 5 de 5 (22.5 kg x 7 reps)"))
        assertEquals(SetValues(null, "5", null), parseSetValues("Siguiente: Serie 3 de 3 (5 reps)"))
        assertEquals(SetValues(null, "17", null), parseSetValues("Serie 4/9 - 17 reps"))
        assertEquals(SetValues(null, null, 37_000), parseSetValues("Serie 1/7 - 00:37"))
        assertEquals(SetValues(null, null, 150_000), parseSetValues("Serie 1/7 - 02:30"))
    }

    @Test
    fun anythingElseGivesNoValuesInsteadOfAGuess() {
        for (text in listOf("", "Serie 1/7", "Serie 1/7 - 77 lb x 13 reps", "Serie 1/7 - 00:99", "No hay valores")) {
            assertEquals(text, SetValues(null, null, null), parseSetValues(text))
        }
    }

    @Test
    fun theScreenBecomesTheObservationTheBandShould() {
        val rest = checkNotNull(fixtureWorkout("weighted-rest"))
        val resting = ManualActionScreen(rest.target, true, emptyList(), remainingSeconds = 154).toObservation()
        assertEquals(Phase.REST, resting.phase)
        assertEquals(154_000L, resting.restRemainingMs)
        assertEquals("77 kg", resting.weight)
        assertEquals(setOf(ProtocolAction.SKIP_REST, ProtocolAction.REST_PLUS, ProtocolAction.REST_MINUS), resting.actions)

        val set = checkNotNull(fixtureWorkout("weighted-set"))
        val inSet = ManualActionScreen(set.target, true, emptyList(), remainingSeconds = 99).toObservation()
        assertEquals(Phase.SET, inSet.phase)
        assertEquals(null, inSet.restRemainingMs)

        assertEquals(WorkoutObservation.NONE, ManualActionScreen(null, false, emptyList()).toObservation())
        assertEquals(
            WorkoutObservation.UNKNOWN,
            ManualActionScreen(null, false, emptyList(), unknownFormat = true).toObservation(),
        )
    }

    @Test
    fun everyProtocolActionMapsToItsHevyAction() {
        assertEquals(ManualHevyAction.COMPLETE_SET, ProtocolAction.COMPLETE_SET.toManualAction())
        assertEquals(ManualHevyAction.SKIP_REST, ProtocolAction.SKIP_REST.toManualAction())
        assertEquals(ManualHevyAction.ADD_REST, ProtocolAction.REST_PLUS.toManualAction())
        assertEquals(ManualHevyAction.SUBTRACT_REST, ProtocolAction.REST_MINUS.toManualAction())
    }
}

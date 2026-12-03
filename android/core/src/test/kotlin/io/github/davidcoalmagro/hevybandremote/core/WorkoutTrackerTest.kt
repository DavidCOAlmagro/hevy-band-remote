package io.github.davidcoalmagro.hevybandremote.core

import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Command
import io.github.davidcoalmagro.hevybandremote.core.WorkoutTracker.Change
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutTrackerTest {
    private var now = 1_000L
    private val tracker = WorkoutTracker { now }

    private fun set(n: Int, weight: String? = "77 kg", reps: String? = "13", exercise: String = "Press banca") =
        WorkoutObservation(Phase.SET, exercise, n, 8, weight, reps)

    private fun rest(n: Int, remainingMs: Long, totalMs: Long? = 150_000) =
        WorkoutObservation(Phase.REST, "Press banca", n, 8, "77 kg", "13", restRemainingMs = remainingMs, restTotalMs = totalMs)

    private fun rev() = tracker.revision.toInt()

    @Test
    fun revGoesUpOnlyWhenExerciseSetPhaseOrActionsChange() {
        assertEquals(Change.CONTEXT, tracker.observe(set(1)))
        assertEquals(2, rev())
        assertEquals(Change.NONE, tracker.observe(set(1)))
        assertEquals(Change.CONTEXT, tracker.observe(rest(2, 90_000)))
        assertEquals(3, rev())
        assertEquals(Change.CONTEXT, tracker.observe(set(2)))
        assertEquals(Change.CONTEXT, tracker.observe(set(2, exercise = "Remo")))
        assertEquals(Change.CONTEXT, tracker.observe(WorkoutObservation.UNKNOWN))
        assertEquals(Change.CONTEXT, tracker.observe(WorkoutObservation.NONE))
        assertEquals(Change.NONE, tracker.observe(WorkoutObservation.NONE))
        assertEquals(7, rev())
    }

    @Test
    fun secondsGoingByNeverRaiseRevOrAskForANewState() {
        tracker.observe(rest(2, 90_000))
        val start = rev()
        repeat(80) {
            now += 1_000
            assertEquals(Change.NONE, tracker.observe(rest(2, 90_000 - (it + 1) * 1_000L)))
        }
        assertEquals(start, rev())
    }

    @Test
    fun fifteenSecondAdjustmentKeepsRevButAsksForAFreshState() {
        tracker.observe(rest(2, 90_000))
        val start = rev()
        now += 10_000
        // After +15 s Hevy shows 95 s left instead of 80 s.
        assertEquals(Change.DETAILS, tracker.observe(rest(2, 95_000)))
        assertEquals(start, rev())
        assertEquals(95_000L, tracker.snapshot("0a1b2c3d", "p-9").rest?.remainingMs?.toLong())
        now += 5_000
        assertEquals(90_000L, tracker.snapshot("0a1b2c3d", "p-10").rest?.remainingMs?.toLong())
    }

    @Test
    fun weightOrRepsChangedInTheAppKeepRevButRefreshTheState() {
        tracker.observe(set(3))
        val start = rev()
        assertEquals(Change.DETAILS, tracker.observe(set(3, weight = "80 kg")))
        assertEquals(Change.DETAILS, tracker.observe(set(3, weight = "80 kg", reps = "10")))
        assertEquals(start, rev())
        val state = tracker.snapshot("0a1b2c3d", "p-2")
        assertEquals("80 kg", state.weight)
        assertEquals("10", state.reps)
    }

    @Test
    fun twoConsecutiveSetsWithTheSameValuesGetDifferentSetsAndRevisions() {
        tracker.observe(set(2))
        val first = tracker.snapshot("0a1b2c3d", "p-1")
        tracker.observe(rest(3, 120_000))
        tracker.observe(set(3))
        val second = tracker.snapshot("0a1b2c3d", "p-2")
        assertEquals(first.weight, second.weight)
        assertEquals(first.reps, second.reps)
        assertNotEquals(first.rev, second.rev)
        assertNotEquals(first.set, second.set)
    }

    @Test
    fun snapshotMatchesTheProtocolRules() {
        tracker.observe(rest(3, 120_000))
        val state = tracker.snapshot("0a1b2c3d", "p-4")
        assertEquals(Phase.REST, state.phase)
        assertEquals(setOf(ProtocolAction.SKIP_REST, ProtocolAction.REST_PLUS, ProtocolAction.REST_MINUS), state.actions)
        assertEquals(BigInteger.valueOf(120_000), state.rest?.remainingMs)
        tracker.observe(set(3))
        val inSet = tracker.snapshot("0a1b2c3d", "p-5")
        assertEquals(setOf(ProtocolAction.COMPLETE_SET), inSet.actions)
        assertNull(inSet.rest)
        for (state in listOf(state, inSet)) {
            val bytes = ProtocolCodec.encode(state)
            assertTrue(bytes.size <= ProtocolCodec.MAX_BYTES)
            assertEquals(DecodeResult.Valid(state), ProtocolCodec.decode(bytes))
        }
    }

    @Test
    fun noWorkoutAndUnknownFormatAnnounceNoActionsAndNoDetails() {
        for (phase in listOf(WorkoutObservation.NONE, WorkoutObservation.UNKNOWN)) {
            tracker.observe(set(2))
            tracker.observe(phase.copy(exercise = "No debería salir", set = 4, restRemainingMs = 5_000))
            val state = tracker.snapshot("0a1b2c3d", "p-3")
            assertEquals(phase.phase, state.phase)
            assertTrue(state.actions.isEmpty())
            assertNull(state.exercise)
            assertNull(state.set)
            assertNull(state.rest)
        }
    }

    @Test
    fun longTextsAreClippedByCodePointsToTheProtocolLimits() {
        tracker.observe(set(1, weight = "1234567890123456789 kg", reps = "😀".repeat(40), exercise = "é".repeat(100)))
        val state = tracker.snapshot("0a1b2c3d", "p-6")
        assertEquals(60, state.exercise!!.codePointCount(0, state.exercise!!.length))
        assertEquals(16, state.weight!!.codePointCount(0, state.weight!!.length))
        assertEquals(16, state.reps!!.codePointCount(0, state.reps!!.length))
        assertTrue(ProtocolCodec.decode(ProtocolCodec.encode(state)) is DecodeResult.Valid)
    }

    @Test
    fun invalidNumbersAreDroppedInsteadOfBreakingTheState() {
        tracker.observe(WorkoutObservation(Phase.SET, "A", set = 0, sets = -3, durationMs = -5))
        val state = tracker.snapshot("0a1b2c3d", "p-7")
        assertNull(state.set)
        assertNull(state.sets)
        assertNull(state.durationMs)
        assertTrue(ProtocolCodec.decode(ProtocolCodec.encode(state)) is DecodeResult.Valid)
    }

    @Test
    fun resetStartsANewSessionAtRevisionOne() {
        tracker.observe(set(5))
        tracker.reset()
        assertEquals(1, rev())
        assertEquals(Phase.NONE, tracker.snapshot("0a1b2c3d", "p-8").phase)
    }

    // --- Criterios de aceptación de #37 con el CommandGate real y un reloj de prueba ---

    private val session = "0a1b2c3d"
    private var phoneIds = 0
    private fun newGate(): CommandGate = CommandGate(tracker.snapshot(session, "p-0"), { now }) { "p-${++phoneIds}" }

    @Test
    fun fiftyDuplicatesAndFiftyDoubleTapsExecuteExactlyOncePerSet() {
        tracker.observe(set(1))
        val gate = newGate()
        var executed = 0
        var nextId = 0
        repeat(50) { round ->
            val rev = tracker.revision
            fun command() = Command("w-${++nextId}", session, rev, ProtocolAction.COMPLETE_SET)
            val tap = command()
            val first = gate.receive(tap)
            if (first.dispatch != null) executed++
            // Duplicate of the same message, then a second tap (different id) while it is in flight.
            if (gate.receive(tap).dispatch != null) executed++
            if (gate.receive(command()).dispatch != null) executed++
            if (gate.receive(tap).dispatch != null) executed++
            now += 400
            val accepted = first.ack
            assertEquals(AckStatus.CONFIRMED, gate.confirmed(accepted)?.status)
            // Hevy goes to rest and then to the next set.
            tracker.observe(rest(round + 2, 60_000))
            gate.updateState(tracker.snapshot(session, "p-s"))
            // A tap on the old screen after the change is stale, never executed.
            val late = gate.receive(command())
            assertEquals(AckReason.STALE, late.ack.reason)
            tracker.observe(set(round + 2))
            gate.updateState(tracker.snapshot(session, "p-s"))
        }
        assertEquals(50, executed)
    }

    @Test
    fun noCommandIsAcceptedWhileTheFormatIsUnknownOrThereIsNoWorkout() {
        for (observation in listOf(WorkoutObservation.UNKNOWN, WorkoutObservation.NONE)) {
            tracker.observe(observation)
            val gate = newGate()
            val result = gate.receive(Command("w-5", session, tracker.revision, ProtocolAction.COMPLETE_SET))
            assertNull(result.dispatch)
            assertEquals(AckStatus.REJECTED, result.ack.status)
            assertTrue(result.ack.reason == AckReason.UNKNOWN_FORMAT || result.ack.reason == AckReason.NO_WORKOUT)
        }
    }

    @Test
    fun aCommandWithoutTheExpectedChangeEndsUnconfirmedAfterThreeSeconds() {
        tracker.observe(set(2))
        val gate = newGate()
        val accepted = checkNotNull(gate.receive(Command("w-1", session, tracker.revision, ProtocolAction.COMPLETE_SET)).dispatch)
        now += 3_000
        // Hevy still shows the same set (for example an identical-looking one): never "done".
        assertEquals(Change.NONE, tracker.observe(set(2)))
        val final = checkNotNull(gate.expire())
        assertEquals(AckStatus.UNCONFIRMED, final.status)
        assertEquals(accepted.id, final.ref)
    }
}

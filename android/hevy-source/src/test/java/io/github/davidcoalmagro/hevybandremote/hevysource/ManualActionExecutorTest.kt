package io.github.davidcoalmagro.hevybandremote.hevysource

import android.app.PendingIntent
import android.content.Intent
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ManualActionExecutorTest {
    private val set = checkNotNull(fixtureWorkout("weighted-set"))
    private val rest = checkNotNull(fixtureWorkout("weighted-rest"))

    @Test
    fun neverSendsWithoutACurrentWorkoutAtPreparationOrConfirmation() {
        val rig = Rig(null)
        assertNull(rig.executor.prepare(ManualHevyAction.COMPLETE_SET))
        rig.update(set)
        val confirmation = rig.prepare(ManualHevyAction.COMPLETE_SET)
        rig.current = null
        rig.executor.confirm(confirmation, delayed = false)
        assertEquals(ManualActionStatus.STALE, rig.result.status)
        assertTrue(rig.sends.isEmpty())
    }

    @Test
    fun rejectsChangesOfSetExercisePhaseOrNotificationBeforeSending() {
        val changes = listOf(
            set.copy(target = set.target.copy(setDescription = "Serie 3/8 - 77 kg x 13 reps", setNumber = 3)),
            set.copy(target = set.target.copy(exercise = "Ejercicio ficticio D")),
            rest,
            set.copy(key = "replacement"),
            null,
        )
        for (changed in changes) {
            val rig = Rig(set)
            rig.confirm(ManualHevyAction.COMPLETE_SET, delayed = true)
            // Only the fresh read at dispatch can see this change.
            rig.current = changed?.let { CurrentWorkout(it) { action -> rig.sends.add(action) } }
            rig.advanceBy(10_000)
            assertEquals(ManualActionStatus.STALE, rig.result.status)
            assertTrue(rig.sends.isEmpty())
        }
    }

    @Test
    fun rejectsAnIdenticalNotificationRepublishedAfterRemoval() {
        val rig = Rig(set)
        val confirmation = rig.prepare(ManualHevyAction.COMPLETE_SET)
        rig.update(null)
        rig.update(set)
        rig.executor.confirm(confirmation, delayed = false)
        assertEquals(ManualActionStatus.STALE, rig.result.status)

        rig.confirm(ManualHevyAction.COMPLETE_SET, delayed = true)
        rig.update(null)
        rig.update(set)
        rig.advanceBy(10_000)
        assertEquals(ManualActionStatus.STALE, rig.result.status)
        assertTrue(rig.sends.isEmpty())
    }

    @Test
    fun deduplicatesFiftyImmediateDoubleTapsAndFiftyDelayedDoubleTaps() {
        for (delayed in listOf(false, true)) {
            repeat(50) {
                val rig = Rig(set)
                val confirmation = rig.prepare(ManualHevyAction.COMPLETE_SET)
                repeat(2) { rig.executor.confirm(confirmation, delayed) }
                assertNull(rig.executor.prepare(ManualHevyAction.COMPLETE_SET))
                rig.advanceBy(10_000)
                assertEquals(listOf(ManualHevyAction.COMPLETE_SET), rig.sends)
                assertNull(rig.executor.prepare(ManualHevyAction.COMPLETE_SET))
            }
        }
    }

    @Test
    fun countdownTicksKeepConfirmationValidAndOnlyTheFreshDelayedIntentSends() {
        val rig = Rig(rest)
        val application = RuntimeEnvironment.getApplication()
        val obsolete = broadcast("obsolete")
        val latest = broadcast("latest")
        rig.current = CurrentWorkout(rest) { obsolete.send() }
        rig.confirm(ManualHevyAction.ADD_REST, delayed = true)
        rig.advanceBy(9_999)
        assertEquals(ManualActionStatus.SCHEDULED, rig.result.status)
        val tick = rest.copy(remainingSeconds = 144, postedAtMillis = 9_999)
        rig.update(tick)
        rig.current = CurrentWorkout(tick) { action ->
            assertEquals(ManualHevyAction.ADD_REST, action)
            latest.send()
        }
        rig.advanceBy(1)
        assertEquals(ManualActionStatus.SENT, rig.result.status)
        assertEquals(listOf("latest"), shadowOf(application).broadcastIntents.map { it.action })
        assertEquals(Instant.EPOCH.plusSeconds(10), rig.result.at)
    }

    @Test
    fun invalidatesRestConfirmationsWhenTheTimerJumpsOutsideNaturalTicks() {
        val beforeConfirm = Rig(rest)
        val confirmation = beforeConfirm.prepare(ManualHevyAction.SKIP_REST)
        beforeConfirm.advanceBy(50)
        beforeConfirm.update(rest.copy(remainingSeconds = 169))
        beforeConfirm.executor.confirm(confirmation, delayed = false)
        assertEquals(ManualActionStatus.STALE, beforeConfirm.result.status)
        assertTrue(beforeConfirm.sends.isEmpty())

        val beforeSend = Rig(rest)
        beforeSend.confirm(ManualHevyAction.SKIP_REST, delayed = true)
        // A fresh active read is the first observation of this external adjustment.
        beforeSend.current = CurrentWorkout(rest.copy(remainingSeconds = 130)) { action ->
            beforeSend.sends.add(action)
        }
        beforeSend.advanceBy(10_000)
        assertEquals(ManualActionStatus.STALE, beforeSend.result.status)
        assertTrue(beforeSend.sends.isEmpty())
    }

    @Test
    fun rejectsAnOverdueDelayedCallbackAfterTheSchedulerStalls() {
        val rig = Rig(set)
        rig.confirm(ManualHevyAction.COMPLETE_SET, delayed = true)
        rig.sleepFor(20_000)
        rig.advanceBy(10_000)
        assertEquals(ManualActionStatus.STALE, rig.result.status)
        assertTrue(rig.sends.isEmpty())
    }

    @Test
    fun rejectsAPublicationThatMayConcealAnUnobservedTransition() {
        val immediate = Rig(set)
        val confirmation = immediate.prepare(ManualHevyAction.COMPLETE_SET)
        immediate.current = CurrentWorkout(set.copy(postedAtMillis = 1)) { action -> immediate.sends.add(action) }
        immediate.executor.confirm(confirmation, delayed = false)
        assertEquals(ManualActionStatus.STALE, immediate.result.status)
        assertTrue(immediate.sends.isEmpty())

        val delayed = Rig(set)
        delayed.confirm(ManualHevyAction.COMPLETE_SET, delayed = true)
        delayed.current = CurrentWorkout(set.copy(postedAtMillis = 9_999)) { action -> delayed.sends.add(action) }
        delayed.advanceBy(10_000)
        assertEquals(ManualActionStatus.STALE, delayed.result.status)
        assertTrue(delayed.sends.isEmpty())
    }

    @Test
    fun rejectsAnExpiredRestWhenTheNotificationStopsUpdating() {
        val rig = Rig(rest.copy(remainingSeconds = 3))
        rig.confirm(ManualHevyAction.SKIP_REST, delayed = true)
        rig.advanceBy(10_000)
        assertEquals(ManualActionStatus.STALE, rig.result.status)
        assertTrue(rig.sends.isEmpty())
        assertNull(rig.executor.prepare(ManualHevyAction.SKIP_REST))
    }

    @Test
    fun surfacesCanceledIntentAndDoesNotRepeatIt() {
        val rig = Rig(set)
        val canceled = broadcast("canceled")
        canceled.cancel()
        var attempts = 0
        rig.current = CurrentWorkout(set) {
            attempts++
            canceled.send()
        }
        val confirmation = rig.prepare(ManualHevyAction.COMPLETE_SET)
        rig.executor.confirm(confirmation, delayed = false)
        rig.executor.confirm(confirmation, delayed = false)
        assertEquals(ManualActionStatus.CANCELED, rig.result.status)
        assertFalse(rig.screen.canConfirm)
        assertEquals(1, attempts)
        assertTrue(shadowOf(RuntimeEnvironment.getApplication()).broadcastIntents.isEmpty())
    }

    @Test
    fun reportsCompatibleChangeAndElapsedTimeAfterCompletingOrSkipping() {
        val nextSet = set.copy(target = set.target.copy(setNumber = 3, setDescription = "Serie 3/8 - 77 kg x 13 reps"))
        val transitions = listOf(
            Triple(ManualHevyAction.COMPLETE_SET, set, rest),
            Triple(ManualHevyAction.SKIP_REST, rest, nextSet),
        )
        for ((action, before, after) in transitions) {
            val rig = Rig(before)
            rig.confirm(action, delayed = false)
            assertEquals(ManualActionStatus.SENT, rig.result.status)
            rig.advanceBy(400)
            rig.update(after)
            assertEquals(ManualActionStatus.OBSERVED, rig.result.status)
            assertEquals(400L, rig.result.observedAfterMillis)
            assertEquals(Instant.EPOCH, rig.result.at)
            rig.advanceBy(3_000)
            assertEquals(ManualActionStatus.OBSERVED, rig.result.status)
        }
    }

    @Test
    fun distinguishesNaturalTicksFromDirectionalRestChangesAndTimesOut() {
        for ((action, jump) in listOf(ManualHevyAction.SUBTRACT_REST to -15, ManualHevyAction.ADD_REST to 15)) {
            val rig = Rig(rest)
            rig.confirm(action, delayed = false)
            rig.advanceBy(1_000)
            rig.update(rest.copy(remainingSeconds = 153))
            assertEquals(ManualActionStatus.SENT, rig.result.status)
            rig.advanceBy(10)
            rig.update(rest.copy(remainingSeconds = 153 + jump))
            assertEquals(ManualActionStatus.OBSERVED, rig.result.status)
            assertEquals(1_010L, rig.result.observedAfterMillis)
        }
        val rig = Rig(rest)
        rig.confirm(ManualHevyAction.SUBTRACT_REST, delayed = false)
        rig.advanceBy(2_000)
        rig.update(rest.copy(remainingSeconds = 152))
        rig.advanceBy(1_000)
        assertEquals(ManualActionStatus.UNCONFIRMED, rig.result.status)
        assertEquals(listOf(ManualHevyAction.SUBTRACT_REST), rig.sends)
    }

    @Test
    fun doesNotTreatAnOlderQueuedPublicationAsAResultOfTheSend() {
        val nextSet = set.copy(target = set.target.copy(setNumber = 3, setDescription = "Serie 3/8 - 77 kg x 13 reps"))
        val rig = Rig(set.copy(postedAtMillis = 50))
        rig.advanceBy(100)
        rig.confirm(ManualHevyAction.COMPLETE_SET, delayed = false)
        rig.advanceBy(100)
        rig.update(nextSet, postedAtMillis = 50)
        rig.update(nextSet, postedAtMillis = 80)
        assertEquals(ManualActionStatus.SENT, rig.result.status)
        rig.advanceBy(2_900)
        assertEquals(ManualActionStatus.UNCONFIRMED, rig.result.status)
    }

    @Test
    fun olderCallbacksCannotRearmCompletionOnTheSamePublication() {
        val live = set.copy(postedAtMillis = 50)
        val rig = Rig(live)
        rig.advanceBy(100)
        rig.confirm(ManualHevyAction.COMPLETE_SET, delayed = false)
        rig.advanceBy(3_000)
        assertEquals(ManualActionStatus.UNCONFIRMED, rig.result.status)

        rig.executor.observeUpdate(20, null)
        rig.executor.observeUpdate(40, rest.copy(postedAtMillis = 40))
        rig.executor.observeRemoval(live.key, 40)
        rig.executor.observeUpdate(live.postedAtMillis, live)
        assertNull(rig.executor.prepare(ManualHevyAction.COMPLETE_SET))
        assertEquals(listOf(ManualHevyAction.COMPLETE_SET), rig.sends)
    }

    @Test
    fun aSentSetOrRestThatHevyRepublishesIsNotSentAgain() {
        for ((shown, action) in listOf(set to ManualHevyAction.COMPLETE_SET, rest to ManualHevyAction.SKIP_REST)) {
            val rig = Rig(shown)
            rig.confirm(action, delayed = false)
            rig.advanceBy(300)
            rig.update(null)
            rig.advanceBy(300)
            // Same set again, with other weight: Hevy may still be working on the first send.
            rig.update(shown.copy(target = shown.target.copy(setDescription = "edited")))
            rig.advanceBy(9_000)
            assertNull(rig.executor.prepare(action))
            assertFalse(rig.screen.canConfirm)
            rig.advanceBy(1_000)
            assertTrue(rig.screen.canConfirm)
            assertEquals(listOf(action), rig.sends)
        }
    }

    @Test
    fun aSetThatComesBackAfterAnotherOneCanBeSentAtOnce() {
        val rig = Rig(set)
        rig.confirm(ManualHevyAction.COMPLETE_SET, delayed = false)
        rig.advanceBy(1_000)
        rig.update(rest)
        rig.advanceBy(1_000)
        rig.update(set) // unmarked in Hevy
        rig.confirm(ManualHevyAction.COMPLETE_SET, delayed = false)
        assertEquals(2, rig.sends.size)
    }

    private fun broadcast(action: String): PendingIntent = PendingIntent.getBroadcast(
        RuntimeEnvironment.getApplication(),
        0,
        Intent(action),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private class Rig(initial: WorkoutReading?) {
        private data class Job(val dueAt: Long, val run: () -> Unit)

        private var uptime = 0L
        private var suspended = 0L
        private val jobs = mutableListOf<Job>()
        val sends = mutableListOf<ManualHevyAction>()
        var current = initial?.let { CurrentWorkout(it) { action -> sends.add(action) } }
        lateinit var screen: ManualActionScreen
        val result get() = screen.results.first()
        val executor = ManualActionExecutor(
            readCurrent = { current },
            monotonicMillis = { uptime + suspended },
            wallTime = { Instant.EPOCH.plusMillis(uptime + suspended) },
            schedule = { delay, run -> jobs.add(Job(uptime + delay, run)) },
        ).also { it.subscribe { state -> screen = state } }

        fun prepare(action: ManualHevyAction) = checkNotNull(executor.prepare(action))

        fun confirm(action: ManualHevyAction, delayed: Boolean) = executor.confirm(prepare(action), delayed)

        fun update(reading: WorkoutReading?, postedAtMillis: Long = uptime + suspended) {
            val posted = reading?.copy(postedAtMillis = postedAtMillis)
            current = posted?.let { CurrentWorkout(it) { action -> sends.add(action) } }
            if (posted == null) executor.observe(null) else executor.observeUpdate(postedAtMillis, posted)
        }

        fun sleepFor(millis: Long) {
            suspended += millis
        }

        fun advanceBy(millis: Long) {
            val deadline = uptime + millis
            while (true) {
                val job = jobs.minByOrNull { it.dueAt } ?: break
                if (job.dueAt > deadline) break
                jobs.remove(job)
                uptime = job.dueAt
                job.run()
            }
            uptime = deadline
        }
    }
}

package io.github.davidcoalmagro.hevybandremote.hevysource

import io.github.davidcoalmagro.hevybandremote.core.AckReason
import io.github.davidcoalmagro.hevybandremote.core.AckStatus
import io.github.davidcoalmagro.hevybandremote.core.DecodeResult
import io.github.davidcoalmagro.hevybandremote.core.Phase
import io.github.davidcoalmagro.hevybandremote.core.ProtocolAction
import io.github.davidcoalmagro.hevybandremote.core.ProtocolCodec
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Ack
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Command
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.State
import io.github.davidcoalmagro.hevybandremote.hevysource.ChannelTiming.Event
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Same three checks as PoC 5, with the notification reads faked. No real Hevy data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HevyPhoneCoordinatorTest {
    private val set = checkNotNull(fixtureWorkout("weighted-set"))
    private val rest = checkNotNull(fixtureWorkout("weighted-rest"))

    @Test
    fun showsTheCurrentExerciseAndSetToTheBand() {
        val rig = Rig(set)
        val state = rig.start()
        assertEquals(Phase.SET, state.phase)
        assertEquals(set.target.exercise, state.exercise)
        assertEquals(set.target.setNumber.toBigInteger(), state.set)
        assertEquals(set.target.setTotal.toBigInteger(), state.sets)
        assertEquals(setOf(ProtocolAction.COMPLETE_SET), state.actions)
    }

    @Test
    fun completesExactlyOneSetAndConfirmsOnlyAfterTheChangeIsObserved() {
        val rig = Rig(set)
        val state = rig.start()
        val command = state.command("w-3")

        rig.transmit(command)
        val accepted = rig.replies().single() as Ack
        assertEquals(AckStatus.ACCEPTED, accepted.status)
        // Sent to Hevy once, and the transport ack alone is not a confirmation.
        assertEquals(listOf(ManualHevyAction.COMPLETE_SET), rig.sends)
        rig.advanceBy(400)
        assertTrue(rig.replies().isEmpty())

        rig.update(rest)
        val replies = rig.replies()
        val final = replies.filterIsInstance<Ack>().single()
        assertEquals(AckStatus.CONFIRMED, final.status)
        assertEquals(command.id, final.ref)
        assertEquals(Phase.REST, replies.filterIsInstance<State>().single().phase)
        assertEquals(1, rig.sends.size)
        assertEquals(
            listOf(Event.RECEIVED, Event.ACCEPTED, Event.DISPATCHED, Event.OBSERVED, Event.FINAL),
            rig.timings.map { it.event },
        )
        assertEquals(400L, rig.timings.last().atMs - rig.timings[2].atMs)
    }

    @Test
    fun doubleTapAndReplayExecuteOnlyOnce() {
        val rig = Rig(set)
        val state = rig.start()
        rig.transmit(state.command("w-3"))
        rig.transmit(state.command("w-4"))
        val replies = rig.replies().filterIsInstance<Ack>()
        assertEquals(AckStatus.ACCEPTED, replies[0].status)
        assertEquals(AckReason.BUSY, replies[1].reason)

        rig.update(rest)
        rig.replies()
        rig.transmit(state.command("w-3"))
        assertEquals(AckStatus.CONFIRMED, (rig.replies().single() as Ack).status)
        assertEquals(1, rig.sends.size)
    }

    @Test
    fun rejectsTheOldScreenAfterHevyChangesTheSet() {
        val rig = Rig(set)
        val state = rig.start()
        val next = set.copy(target = set.target.copy(setNumber = 3, setDescription = "Serie 3/8 - 77 kg x 13 reps"))
        rig.update(next)
        val fresh = rig.replies().single() as State
        assertNotEquals(state.rev, fresh.rev)
        assertEquals(3.toBigInteger(), fresh.set)

        rig.transmit(state.command("w-3"))
        val replies = rig.replies()
        val ack = replies.filterIsInstance<Ack>().single()
        assertEquals(AckStatus.REJECTED, ack.status)
        assertEquals(AckReason.STALE, ack.reason)
        assertTrue(replies.any { it is State })
        assertTrue(rig.sends.isEmpty())
    }

    @Test
    fun aTapForTheOldSetNeverCompletesTheNextOneEvenIfItsNoticeIsStillOnTheWay() {
        val rig = Rig(setReading(2))
        val state = rig.start()
        rig.changeUnseen(setReading(3))
        rig.transmit(state.command("w-3"))
        val ack = rig.replies().filterIsInstance<Ack>().single()
        assertEquals(AckStatus.REJECTED, ack.status)
        assertEquals(AckReason.STALE, ack.reason)
        assertEquals(0, rig.sendAttempts)
    }

    @Test
    fun aSetThatChangesRightAfterTheTapIsAcceptedIsNotCompletedEither() {
        val rig = Rig(setReading(2))
        val state = rig.start()
        rig.onSend = { if (it is Ack && it.status == AckStatus.ACCEPTED) rig.changeUnseen(setReading(3)) }
        rig.transmit(state.command("w-3"))
        assertEquals(0, rig.sendAttempts)
        assertEquals(AckStatus.FAILED, rig.replies().filterIsInstance<Ack>().last().status)
    }

    @Test
    fun aWithdrawnActionIsRejectedAsUnavailableAndNothingIsSent() {
        val rig = Rig(set)
        val state = rig.start()
        rig.current = null
        val command = state.command("w-3")
        rig.transmit(command)
        val replies = rig.replies()
        val acks = replies.filterIsInstance<Ack>()
        assertEquals(listOf(AckStatus.REJECTED), acks.map { it.status })
        assertEquals(AckReason.UNAVAILABLE, acks.single().reason)
        // The band also learns that nothing can be done now.
        assertEquals(Phase.NONE, replies.filterIsInstance<State>().last().phase)
        // The same message again gets the same answer and is never sent to Hevy.
        rig.transmit(command)
        assertEquals(AckReason.UNAVAILABLE, rig.replies().filterIsInstance<Ack>().single().reason)
        assertTrue(rig.sends.isEmpty())
        assertEquals(0, rig.sendAttempts)
    }

    @Test
    fun reportsAFailedSendAndDoesNotRepeatIt() {
        val rig = Rig(set, failSend = true)
        val state = rig.start()
        rig.transmit(state.command("w-3"))
        assertEquals(AckStatus.FAILED, rig.replies().filterIsInstance<Ack>().last().status)
        rig.transmit(state.command("w-4"))
        assertEquals(1, rig.sendAttempts)
    }

    @Test
    fun anActionAfterWhichHevyCannotBeReadIsUnconfirmedAndNotAnError() {
        val rig = Rig(set)
        val state = rig.start()
        rig.transmit(state.command("w-3"))
        rig.update(null)
        assertEquals(1, rig.sends.size)
        assertEquals(AckStatus.UNCONFIRMED, rig.replies().filterIsInstance<Ack>().last().status)
    }

    @Test
    fun reportsUnconfirmedWhenHevyShowsNoChangeInThreeSeconds() {
        val rig = Rig(set)
        val state = rig.start()
        rig.transmit(state.command("w-3"))
        rig.replies()
        rig.advanceBy(3_000)
        assertEquals(AckStatus.UNCONFIRMED, (rig.replies().single() as Ack).status)
        assertEquals(1, rig.sends.size)
    }

    @Test
    fun announcesNoActionsWhenHevyHasNoWorkoutAndRejectsCommands() {
        val rig = Rig(set)
        val state = rig.start()
        rig.update(null)
        val none = rig.replies().single() as State
        assertEquals(Phase.NONE, none.phase)
        assertTrue(none.actions.isEmpty())
        rig.transmit(state.command("w-3"))
        assertEquals(AckReason.STALE, rig.replies().filterIsInstance<Ack>().single().reason)
        assertTrue(rig.sends.isEmpty())
    }

    private fun State.command(id: String, action: ProtocolAction = ProtocolAction.COMPLETE_SET) =
        Command(id, sid, rev, action)

    private fun setReading(n: Int, total: Int = 60) = set.copy(
        target = set.target.copy(setNumber = n, setTotal = total, setDescription = "Serie $n/$total - 77 kg x 13 reps"),
    )

    private fun restReading(next: Int, seconds: Int = 154, total: Int = 60) = rest.copy(
        target = rest.target.copy(
            setNumber = next,
            setTotal = total,
            setDescription = "Siguiente: Serie $next de $total (77 kg x 13 reps)",
        ),
        remainingSeconds = seconds,
    )

    @Test
    fun theStateCarriesWeightRepsAndTheRestCountdown() {
        val inSet = Rig(set).start()
        assertEquals("77 kg", inSet.weight)
        assertEquals("13", inSet.reps)
        assertEquals(null, inSet.rest)

        val resting = Rig(rest).start()
        assertEquals(Phase.REST, resting.phase)
        assertEquals(
            setOf(ProtocolAction.SKIP_REST, ProtocolAction.REST_PLUS, ProtocolAction.REST_MINUS),
            resting.actions,
        )
        assertEquals(3.toBigInteger(), resting.set)
        assertEquals("77 kg", resting.weight)
        assertEquals(154_000.toBigInteger(), resting.rest?.remainingMs)
    }

    @Test
    fun skipRestRunsOnceAndConfirmsWhenHevyLeavesTheRest() {
        val rig = Rig(rest)
        val state = rig.start()
        rig.transmit(state.command("w-3", ProtocolAction.SKIP_REST))
        assertEquals(AckStatus.ACCEPTED, (rig.replies().single() as Ack).status)
        assertEquals(listOf(ManualHevyAction.SKIP_REST), rig.sends)
        rig.advanceBy(300)
        rig.update(setReading(3, 8))
        val replies = rig.replies()
        assertEquals(AckStatus.CONFIRMED, replies.filterIsInstance<Ack>().single().status)
        assertEquals(Phase.SET, replies.filterIsInstance<State>().single().phase)
        assertEquals(1, rig.sends.size)
    }

    @Test
    fun restAdjustmentsConfirmOnlyWhenTheTimerMovesByFifteenSeconds() {
        for ((action, hevyAction, seconds) in listOf(
            Triple(ProtocolAction.REST_PLUS, ManualHevyAction.ADD_REST, 169),
            Triple(ProtocolAction.REST_MINUS, ManualHevyAction.SUBTRACT_REST, 139),
        )) {
            val rig = Rig(rest)
            val state = rig.start()
            rig.transmit(state.command("w-3", action))
            assertEquals(AckStatus.ACCEPTED, (rig.replies().single() as Ack).status)
            rig.advanceBy(1_000)
            rig.update(restReading(3, seconds, total = 8))
            val replies = rig.replies()
            assertEquals(AckStatus.CONFIRMED, replies.filterIsInstance<Ack>().single().status)
            // Same revision, but a fresh state with the corrected countdown.
            val fresh = replies.filterIsInstance<State>().single()
            assertEquals(state.rev, fresh.rev)
            assertEquals(seconds * 1_000L, fresh.rest?.remainingMs?.toLong())
            assertEquals(listOf(hevyAction), rig.sends)
        }
    }

    @Test
    fun anAdjustmentWithoutTheExpectedChangeIsUnconfirmedAndNeverRepeated() {
        val rig = Rig(rest)
        val state = rig.start()
        rig.transmit(state.command("w-3", ProtocolAction.REST_PLUS))
        rig.replies()
        rig.advanceBy(3_000)
        assertEquals(AckStatus.UNCONFIRMED, (rig.replies().filterIsInstance<Ack>().single()).status)
        assertEquals(1, rig.sendAttempts)
    }

    @Test
    fun anActionOfTheOtherPhaseIsRejectedBeforeReachingHevy() {
        val resting = Rig(rest)
        val restState = resting.start()
        resting.transmit(restState.command("w-3", ProtocolAction.COMPLETE_SET))
        assertEquals(AckReason.UNAVAILABLE, (resting.replies().single() as Ack).reason)
        val inSet = Rig(set)
        val setState = inSet.start()
        inSet.transmit(setState.command("w-3", ProtocolAction.SKIP_REST))
        assertEquals(AckReason.UNAVAILABLE, (inSet.replies().single() as Ack).reason)
        assertEquals(0, resting.sendAttempts + inSet.sendAttempts)
    }

    @Test
    fun anUnreadableHevyNotificationIsAnnouncedAsUnknownFormat() {
        val rig = Rig(set)
        rig.start()
        rig.hevyPresent = true
        rig.update(null)
        val unknown = rig.replies().filterIsInstance<State>().single()
        assertEquals(Phase.UNKNOWN_FORMAT, unknown.phase)
        assertTrue(unknown.actions.isEmpty())
        rig.transmit(unknown.command("w-3"))
        assertEquals(AckReason.UNKNOWN_FORMAT, (rig.replies().single() as Ack).reason)
        assertEquals(0, rig.sendAttempts)
    }

    @Test
    fun fiftyDoubleTapsAndFiftyReplaysSendExactlyFiftyCompletions() {
        val rig = Rig(setReading(1))
        var state = rig.start()
        var id = 2
        repeat(50) { round ->
            val tap = state.command("w-${++id}")
            rig.transmit(tap) // the tap
            rig.transmit(tap) // the same message arriving twice
            rig.transmit(state.command("w-${++id}")) // a second tap while the first is in flight
            val acks = rig.replies().filterIsInstance<Ack>()
            assertEquals(AckStatus.ACCEPTED, acks[0].status)
            assertTrue(acks.drop(2).all { it.reason == AckReason.BUSY })
            assertEquals(round + 1, rig.sends.size)
            rig.advanceBy(300)
            rig.update(restReading(round + 2))
            assertEquals(AckStatus.CONFIRMED, rig.replies().filterIsInstance<Ack>().last().status)
            rig.advanceBy(2_000)
            rig.update(setReading(round + 2))
            state = rig.replies().filterIsInstance<State>().last()
        }
        assertEquals(50, rig.sends.size)
        assertEquals(50, rig.sendAttempts)
    }

    private class Rig(initial: WorkoutReading?, private val failSend: Boolean = false) {
        private data class Job(val dueAt: Long, val run: () -> Unit)

        private var uptime = 0L
        private val jobs = mutableListOf<Job>()
        private val channel = mutableListOf<ByteArray>()
        val sends = mutableListOf<ManualHevyAction>()
        var sendAttempts = 0
        var hevyPresent = false
        var onSend: (ProtocolMessage) -> Unit = {}
        val timings = mutableListOf<ChannelTiming>()
        var current: CurrentWorkout? = initial?.let(::currentOf)

        private fun currentOf(reading: WorkoutReading) = CurrentWorkout(reading) { action ->
            sendAttempts++
            if (failSend) throw SecurityException("synthetic")
            sends.add(action)
        }

        private val executor = ManualActionExecutor(
            readCurrent = { current },
            monotonicMillis = { uptime },
            wallTime = { Instant.EPOCH.plusMillis(uptime) },
            schedule = { delay, run -> jobs.add(Job(uptime + delay, run)) },
            hevyPresent = { hevyPresent },
        )
        private val coordinator = HevyPhoneCoordinator(
            executor = executor,
            nowMs = { uptime },
            send = {
                channel += it
                onSend((ProtocolCodec.decode(it) as DecodeResult.Valid).message)
            },
            record = { timings += it },
        ).also { it.start() }

        fun start(): State {
            coordinator.receive("""{"v":1,"t":"hello","id":"w-1"}""".toByteArray())
            val welcome = replies().single() as ProtocolMessage.Welcome
            transmit(ProtocolMessage.GetState("w-2", welcome.sid))
            return replies().single() as State
        }

        fun transmit(message: ProtocolMessage) = coordinator.receive(ProtocolCodec.encode(message))

        fun replies(): List<ProtocolMessage> = channel.map {
            (ProtocolCodec.decode(it) as DecodeResult.Valid).message
        }.also { channel.clear() }

        /** Hevy already shows this, but Android has not told the app yet. */
        fun changeUnseen(reading: WorkoutReading) {
            current = currentOf(reading.copy(postedAtMillis = uptime + 1))
        }

        fun update(reading: WorkoutReading?) {
            val posted = reading?.copy(postedAtMillis = uptime + 1)
            current = posted?.let(::currentOf)
            if (posted == null) executor.observe(null) else executor.observeUpdate(posted.postedAtMillis, posted)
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
            coordinator.expire()
        }
    }
}

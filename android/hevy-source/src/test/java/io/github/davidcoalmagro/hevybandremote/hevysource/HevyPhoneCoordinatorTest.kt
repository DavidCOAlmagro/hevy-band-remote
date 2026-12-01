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
    fun failsWithoutSendingWhenTheNotificationIsNoLongerReadable() {
        val rig = Rig(set)
        val state = rig.start()
        rig.current = null
        rig.transmit(state.command("w-3"))
        val acks = rig.replies().filterIsInstance<Ack>()
        assertEquals(AckStatus.ACCEPTED, acks.first().status)
        assertEquals(AckStatus.FAILED, acks.last().status)
        assertTrue(rig.sends.isEmpty())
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

    private fun State.command(id: String) = Command(id, sid, rev, ProtocolAction.COMPLETE_SET)

    private class Rig(initial: WorkoutReading?, private val failSend: Boolean = false) {
        private data class Job(val dueAt: Long, val run: () -> Unit)

        private var uptime = 0L
        private val jobs = mutableListOf<Job>()
        private val channel = mutableListOf<ByteArray>()
        val sends = mutableListOf<ManualHevyAction>()
        var sendAttempts = 0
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
        )
        private val coordinator = HevyPhoneCoordinator(
            executor = executor,
            nowMs = { uptime },
            send = { channel += it },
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

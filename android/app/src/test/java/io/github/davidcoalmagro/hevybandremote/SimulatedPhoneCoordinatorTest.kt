package io.github.davidcoalmagro.hevybandremote

import io.github.davidcoalmagro.hevybandremote.SimulatedTiming.Event
import io.github.davidcoalmagro.hevybandremote.core.AckReason
import io.github.davidcoalmagro.hevybandremote.core.AckStatus
import io.github.davidcoalmagro.hevybandremote.core.DecodeResult
import io.github.davidcoalmagro.hevybandremote.core.Phase
import io.github.davidcoalmagro.hevybandremote.core.ProtocolAction
import io.github.davidcoalmagro.hevybandremote.core.ProtocolCodec
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Ack
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Command
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.GetState
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Ping
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.State
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Welcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulatedPhoneCoordinatorTest {
    @Test
    fun opensANewSessionAndReturnsTheFullCurrentSyntheticState() {
        val fixture = Fixture()
        val first = fixture.start()
        assertEquals("Flexión sintética", first.exercise)
        assertEquals(1.toBigInteger(), first.set)
        assertEquals(3.toBigInteger(), first.sets)
        assertEquals(setOf(ProtocolAction.COMPLETE_SET), first.actions)

        fixture.coordinator.observe(fixture.initial.copy(set = 2))
        assertTrue(fixture.replies().single() is State)
        val second = fixture.start()
        assertNotEquals(first.sid, second.sid)
        assertEquals(first.exercise, second.exercise)
        assertEquals(2.toBigInteger(), second.set)
        fixture.transmit(Ping("w-9", second.sid))
        val pong = fixture.replies().single() as ProtocolMessage.Pong
        assertEquals(second.sid, pong.sid)
        assertEquals("w-9", pong.ref)
    }

    @Test
    fun acceptsBeforeDispatchAndCorrelatesExactObservationWithoutRepeating() {
        val fixture = Fixture()
        val state = fixture.start()
        val command = state.command("w-3")

        fixture.transmit(command)
        val accepted = fixture.replies().single() as Ack
        assertEquals(AckStatus.ACCEPTED, accepted.status)
        assertEquals(command.id, accepted.ref)
        assertEquals(listOf("ack:ACCEPTED", "dispatch"), fixture.order)
        val dispatch = fixture.dispatches.single()
        assertEquals(state.sid, dispatch.sid)
        assertEquals(command.id, dispatch.commandId)
        assertEquals(fixture.initial, dispatch.set)

        fixture.now = 125
        fixture.transmit(command)
        assertEquals(accepted, fixture.replies().single())
        assertEquals(1, fixture.dispatches.size)

        fixture.now = 175
        fixture.coordinator.observe(dispatch.expectedObservation, dispatch)
        val confirmed = fixture.replies()
        assertEquals(AckStatus.CONFIRMED, (confirmed[0] as Ack).status)
        assertEquals(command.id, (confirmed[0] as Ack).ref)
        assertEquals(2.toBigInteger(), (confirmed[1] as State).set)
        assertEquals(state.rev + 1.toBigInteger(), (confirmed[1] as State).rev)
        fixture.transmit(command)
        assertEquals(confirmed[0], fixture.replies().single())
        assertEquals(1, fixture.dispatches.size)
        assertEquals(
            listOf(
                SimulatedTiming(command.id, Event.RECEIVED, 100),
                SimulatedTiming(command.id, Event.ACCEPTED, 100, AckStatus.ACCEPTED),
                SimulatedTiming(command.id, Event.DISPATCHED, 100),
                SimulatedTiming(command.id, Event.RECEIVED, 125),
                SimulatedTiming(command.id, Event.OBSERVED, 175),
                SimulatedTiming(command.id, Event.FINAL, 175, AckStatus.CONFIRMED),
                SimulatedTiming(command.id, Event.RECEIVED, 175),
            ),
            fixture.timings,
        )
    }

    @Test
    fun rejectsOldRevisionAndPreviousSessionWithoutDispatching() {
        val fixture = Fixture()
        val first = fixture.start()
        fixture.coordinator.observe(fixture.initial.copy(set = 2))
        fixture.replies()
        fixture.transmit(first.command("w-6"))
        assertStale(fixture.replies(), first.sid)

        val second = fixture.start()
        fixture.transmit(first.command("w-7"))
        assertStale(fixture.replies(), second.sid)
        assertTrue(fixture.dispatches.isEmpty())

        fixture.transmit(second.command("w-7"))
        assertEquals(AckStatus.ACCEPTED, (fixture.replies().single() as Ack).status)
        assertEquals(1, fixture.dispatches.size)
    }

    @Test
    fun doesNotConfirmAnUnrelatedObservationOrAcceptAnotherCommandInFlight() {
        val fixture = Fixture()
        val state = fixture.start()
        val command = state.command("w-3")
        fixture.transmit(command)
        fixture.replies()
        fixture.transmit(state.command("w-4"))
        val busy = fixture.replies().single() as Ack
        assertEquals(AckStatus.REJECTED, busy.status)
        assertEquals(AckReason.BUSY, busy.reason)

        val dispatch = fixture.dispatches.single()
        fixture.coordinator.observe(dispatch.expectedObservation)
        assertTrue(fixture.replies().single() is State)
        fixture.coordinator.observe(dispatch.expectedObservation, dispatch)
        assertTrue(fixture.replies().isEmpty())

        fixture.now = 3100
        fixture.coordinator.expire()
        val final = fixture.replies().single() as Ack
        assertEquals(AckStatus.UNCONFIRMED, final.status)
        assertEquals(command.id, final.ref)
        fixture.transmit(command)
        assertEquals(final, fixture.replies().single())
        assertEquals(1, fixture.dispatches.size)
    }

    @Test
    fun lateObservationUpdatesTheSnapshotButCannotConfirm() {
        val fixture = Fixture()
        fixture.transmit(fixture.start().command("w-3"))
        fixture.replies()
        val dispatch = fixture.dispatches.single()
        fixture.now = 3100
        fixture.coordinator.observe(dispatch.expectedObservation, dispatch)
        val received = fixture.replies()
        assertEquals(AckStatus.UNCONFIRMED, (received[0] as Ack).status)
        assertEquals(2.toBigInteger(), (received[1] as State).set)
    }

    @Test
    fun completingTheLastSyntheticSetRequiresAnEndObservation() {
        val initial = SyntheticSet("Serie final", 3, 3)
        val fixture = Fixture(initial)
        fixture.transmit(fixture.start().command("w-3"))
        fixture.replies()
        val dispatch = fixture.dispatches.single()
        assertEquals(null, dispatch.expectedObservation)
        fixture.coordinator.observe(null, dispatch)
        val result = fixture.replies()
        assertEquals(AckStatus.CONFIRMED, (result[0] as Ack).status)
        assertEquals(Phase.NONE, (result[1] as State).phase)
        assertTrue((result[1] as State).actions.isEmpty())
    }

    @Test
    fun rejectsOtherActionsAndInvalidWireAndReportsExecutorFailure() {
        val fixture = Fixture(failDispatch = true)
        val state = fixture.start()
        fixture.transmit(state.command("w-3").copy(action = ProtocolAction.SKIP_REST))
        val unavailable = fixture.replies().single() as Ack
        assertEquals(AckReason.UNAVAILABLE, unavailable.reason)
        fixture.coordinator.receive("""{"v":1,"t":"cmd","id":"w-4"}""".toByteArray())
        fixture.transmit(state.command("p-4"))
        assertTrue(fixture.replies().isEmpty())
        assertTrue(fixture.dispatches.isEmpty())

        fixture.coordinator.receive("""{"v":2,"t":"future","id":"w-5"}""".toByteArray())
        val error = fixture.replies().single() as ProtocolMessage.Error
        assertEquals(AckReason.VERSION, error.reason)
        assertEquals("w-5", error.ref)
        fixture.transmit(state.command("w-6"))
        assertEquals(listOf(AckStatus.ACCEPTED, AckStatus.FAILED), fixture.replies().map { (it as Ack).status })
        assertEquals(1, fixture.dispatches.size)
    }

    private fun assertStale(messages: List<ProtocolMessage>, sid: String) {
        assertEquals(2, messages.size)
        val (ack, state) = messages
        assertEquals(AckStatus.REJECTED, (ack as Ack).status)
        assertEquals(AckReason.STALE, ack.reason)
        assertEquals(sid, (state as State).sid)
        assertEquals(2.toBigInteger(), state.set)
    }

    private fun State.command(id: String) = Command(id, sid, rev, ProtocolAction.COMPLETE_SET)

    private class Fixture(
        val initial: SyntheticSet = SyntheticSet("Flexión sintética", 1, 3),
        failDispatch: Boolean = false,
    ) {
        var now = 100L
        val dispatches = mutableListOf<SyntheticDispatch>()
        val timings = mutableListOf<SimulatedTiming>()
        val order = mutableListOf<String>()
        private val channel = mutableListOf<ByteArray>()
        val coordinator = SimulatedPhoneCoordinator(
            initialSet = initial,
            nowMs = { now },
            send = { bytes ->
                channel += bytes
                val message = decoded(bytes)
                if (message is Ack) order += "ack:${message.status}"
            },
            dispatch = { request ->
                order += "dispatch"
                dispatches += request
                if (failDispatch) error("Synthetic dispatch failure")
            },
            record = { timings += it },
        )

        fun start(): State {
            coordinator.receive("""{"v":1,"t":"hello","id":"w-1"}""".toByteArray())
            val welcome = replies().single() as Welcome
            assertEquals("w-1", welcome.ref)
            transmit(GetState("w-2", welcome.sid))
            return replies().single() as State
        }

        fun transmit(message: ProtocolMessage) = coordinator.receive(ProtocolCodec.encode(message))

        fun replies(): List<ProtocolMessage> = channel.map(::decoded).also { channel.clear() }

        private fun decoded(bytes: ByteArray) = (ProtocolCodec.decode(bytes) as DecodeResult.Valid).message
    }
}

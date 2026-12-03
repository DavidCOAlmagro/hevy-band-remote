package io.github.davidcoalmagro.hevybandremote.core

import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Command
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.State
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CommandGateTest {
    private val session = "0a1b2c3d"
    private val snapshot = State(
        id = "p-1", sid = session, rev = BigInteger.ONE, phase = Phase.SET,
        actions = setOf(ProtocolAction.COMPLETE_SET),
    )
    private var now = 100L
    private var lastPhoneId = 1
    private val gate = CommandGate(snapshot, { now }, { "p-${++lastPhoneId}" })

    private fun command(n: Int) = Command("w-$n", session, BigInteger.ONE, ProtocolAction.COMPLETE_SET)

    @Test
    fun anActionTheExecutorCannotDoIsRejectedAsUnavailableAndRemembered() {
        var asked = 0
        val rejected = gate.receive(command(7), isAvailable = { asked++; false })
        assertNull(rejected.dispatch)
        assertEquals(AckStatus.REJECTED, rejected.ack.status)
        assertEquals(AckReason.UNAVAILABLE, rejected.ack.reason)
        // The same message again is answered from memory and the executor is not asked again.
        val replay = gate.receive(command(7), isAvailable = { asked++; true })
        assertNull(replay.dispatch)
        assertEquals(AckReason.UNAVAILABLE, replay.ack.reason)
        assertEquals(1, asked)
        // A new message once the executor can do it goes through, and only once.
        assertEquals(command(8), gate.receive(command(8), isAvailable = { true }).dispatch)
    }

    @Test
    fun theExecutorIsNotAskedWhenTheCommandIsAlreadyRejectedForAnotherReason() {
        val stale = Command("w-9", session, BigInteger.TEN, ProtocolAction.COMPLETE_SET)
        gate.receive(stale, isAvailable = { error("must not be asked for a stale command") })
        gate.receive(command(10), locked = true, isAvailable = { error("must not be asked while locked") })
    }

    @Test
    fun duplicateAtEveryStageDispatchesOnlyOnce() {
        val command = command(1)
        val dispatched = mutableListOf<Command>()
        fun deliver(): CommandGate.Decision = gate.receive(command).also {
            it.dispatch?.let(dispatched::add)
        }
        val accepted = deliver().ack
        assertEquals(AckStatus.ACCEPTED, accepted.status)
        assertEquals(command.id, accepted.ref)
        assertEquals(session, accepted.sid)
        assertSame(accepted, deliver().ack)
        now += 2999
        assertNull(gate.expire())
        val confirmed = gate.confirmed(accepted)!!
        assertEquals(AckStatus.CONFIRMED, confirmed.status)
        assertNotEquals(accepted.id, confirmed.id)
        gate.updateState(snapshot.copy(rev = BigInteger.TWO))
        assertSame(confirmed, deliver().ack)
        assertNull(gate.failed(accepted))
        assertEquals(listOf(command), dispatched)
    }

    @Test
    fun staleReturnsFreshCurrentSnapshotAndForeignIdCannotPoisonHistory() {
        val oldRevision = command(1).copy(rev = BigInteger.ZERO)
        val first = gate.receive(oldRevision)
        assertEquals(AckReason.STALE, first.ack.reason)
        assertNull(first.dispatch)
        val refreshed = requireNotNull(first.state)
        assertEquals(snapshot, refreshed.copy(id = snapshot.id))
        assertNotEquals(first.ack.id, refreshed.id)
        val retry = gate.receive(oldRevision)
        assertSame(first.ack, retry.ack)
        assertNotEquals(refreshed.id, retry.state!!.id)

        val foreign = gate.receive(command(2).copy(sid = "deadbeef"))
        assertEquals(session, foreign.ack.sid)
        assertEquals(AckReason.STALE, foreign.ack.reason)
        assertEquals(command(2), gate.receive(command(2)).dispatch)
        assertEquals(AckReason.STALE, gate.receive(command(2).copy(sid = "deadbeef")).ack.reason)
    }

    @Test
    fun pendingCommandSurvivesCachePressureAndBusyRejectionsAreReplayed() {
        val active = gate.receive(command(1)).ack
        for (n in 2..80) {
            val rejected = gate.receive(command(n))
            assertEquals(AckReason.BUSY, rejected.ack.reason)
            assertNull(rejected.dispatch)
        }
        val recent = gate.receive(command(80)).ack
        assertSame(active, gate.receive(command(1)).ack)
        val failed = gate.failed(active)!!
        assertEquals(AckStatus.FAILED, failed.status)
        assertSame(failed, gate.receive(command(1)).ack)
        assertSame(recent, gate.receive(command(80)).ack)
    }

    @Test
    fun sixtyFourRememberedIdsUseAccessOrder() {
        val first = gate.receive(command(1), locked = true).ack
        for (n in 2..64) gate.receive(command(n), locked = true)
        assertSame(first, gate.receive(command(1)).ack)
        gate.receive(command(65), locked = true)
        assertSame(first, gate.receive(command(1)).ack)
        assertEquals(command(2), gate.receive(command(2)).dispatch)
    }

    @Test
    fun sameIdInNewSessionRejectsOldCompletion() {
        val old = gate.receive(command(1)).ack
        gate.updateState(snapshot.copy(sid = "12345678", rev = BigInteger.ZERO))
        val next = command(1).copy(sid = "12345678", rev = BigInteger.ZERO)
        val new = gate.receive(next)
        assertEquals(next, new.dispatch)
        assertNull(gate.confirmed(old))
        assertEquals(AckStatus.CONFIRMED, gate.confirmed(new.ack)!!.status)
    }

    @Test
    fun threeSecondDeadlineWinsOverLateConfirmationAndIsEmittedOnce() {
        val accepted = gate.receive(command(1)).ack
        now += 3000
        val timeout = gate.confirmed(accepted)!!
        assertEquals(AckStatus.UNCONFIRMED, timeout.status)
        assertNull(gate.expire())
        assertSame(timeout, gate.receive(command(1)).ack)
        assertNull(gate.confirmed(accepted))
    }

    @Test
    fun incomingMessageCanExposePreviousTimeoutWithoutDuplicatingIt() {
        gate.receive(command(1))
        now += 3000
        val next = gate.receive(command(2))
        val expired = requireNotNull(next.expiredAck)
        assertEquals(AckStatus.UNCONFIRMED, expired.status)
        assertEquals("w-1", expired.ref)
        assertEquals(command(2), next.dispatch)
        now += 3000
        val repeated = gate.receive(command(2))
        assertEquals(AckStatus.UNCONFIRMED, repeated.ack.status)
        assertNull(repeated.expiredAck)
        assertNull(repeated.dispatch)
    }

    @Test
    fun explicitTimeoutAllowsANewCommand() {
        gate.receive(command(1))
        now += 3000
        assertEquals(AckStatus.UNCONFIRMED, gate.expire()!!.status)
        assertEquals(command(2), gate.receive(command(2)).dispatch)
    }

    @Test
    fun rejectedActionsReflectPhaseAndCurrentAvailability() {
        val actions = ProtocolAction.entries.toSet()
        var n = 0
        fun check(phase: Phase, action: ProtocolAction, available: Set<ProtocolAction>, reason: AckReason?) {
            val rev = snapshot.rev + (++n).toBigInteger()
            gate.updateState(snapshot.copy(rev = rev, phase = phase, actions = available))
            val incoming = command(n).copy(rev = rev, action = action)
            val result = gate.receive(incoming)
            assertEquals(reason, result.ack.reason)
            if (reason == null) {
                assertEquals(incoming, result.dispatch)
                gate.confirmed(result.ack)
            } else {
                assertEquals(AckStatus.REJECTED, result.ack.status)
                assertNull(result.dispatch)
            }
        }
        check(Phase.NONE, ProtocolAction.COMPLETE_SET, actions, AckReason.NO_WORKOUT)
        check(Phase.UNKNOWN_FORMAT, ProtocolAction.COMPLETE_SET, actions, AckReason.UNKNOWN_FORMAT)
        check(Phase.SET, ProtocolAction.COMPLETE_SET, emptySet(), AckReason.UNAVAILABLE)
        check(Phase.SET, ProtocolAction.SKIP_REST, actions, AckReason.UNAVAILABLE)
        check(Phase.REST, ProtocolAction.COMPLETE_SET, actions, AckReason.UNAVAILABLE)
        for (action in listOf(ProtocolAction.SKIP_REST, ProtocolAction.REST_PLUS, ProtocolAction.REST_MINUS)) {
            check(Phase.REST, action, actions, null)
        }
        val locked = gate.receive(command(90).copy(rev = snapshot.rev + n.toBigInteger()), locked = true)
        assertEquals(AckReason.LOCKED, locked.ack.reason)
    }

    @Test
    fun countdownTicksCanKeepTheSameRevision() {
        val rest = snapshot.copy(
            phase = Phase.REST, actions = setOf(ProtocolAction.SKIP_REST),
            rest = Rest(5000.toBigInteger()), rev = BigInteger.TWO,
        )
        gate.updateState(rest)
        gate.updateState(rest.copy(rest = Rest(4000.toBigInteger())))
        val skip = command(1).copy(rev = rest.rev, action = ProtocolAction.SKIP_REST)
        assertEquals(skip, gate.receive(skip).dispatch)
    }

    @Test(expected = IllegalArgumentException::class)
    fun seriesChangeRequiresANewRevision() {
        gate.updateState(snapshot.copy(set = BigInteger.TWO))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRevisionRollbackWithinSession() {
        gate.updateState(snapshot.copy(rev = BigInteger.ZERO))
    }
}

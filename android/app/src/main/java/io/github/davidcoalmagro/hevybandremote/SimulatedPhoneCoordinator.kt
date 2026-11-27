package io.github.davidcoalmagro.hevybandremote

import io.github.davidcoalmagro.hevybandremote.core.AckReason
import io.github.davidcoalmagro.hevybandremote.core.AckStatus
import io.github.davidcoalmagro.hevybandremote.core.CommandGate
import io.github.davidcoalmagro.hevybandremote.core.DecodeResult
import io.github.davidcoalmagro.hevybandremote.core.Phase
import io.github.davidcoalmagro.hevybandremote.core.ProtocolAction
import io.github.davidcoalmagro.hevybandremote.core.ProtocolCodec
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Ack
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Command
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.State
import java.math.BigInteger

data class SyntheticSet(val exercise: String, val set: Int, val sets: Int) {
    init {
        require(exercise.isNotBlank() && exercise.codePointCount(0, exercise.length) <= 60)
        require(set in 1..sets)
    }
}

data class SyntheticDispatch(
    val commandId: String,
    val sid: String,
    val set: SyntheticSet,
    val expectedObservation: SyntheticSet?,
)

data class SimulatedTiming(
    val commandId: String,
    val event: Event,
    val atMs: Long,
    val status: AckStatus? = null,
) {
    enum class Event { RECEIVED, ACCEPTED, DISPATCHED, OBSERVED, FINAL }
}

/** Runs on a single caller's event loop, with a synthetic source and an in-memory channel. */
class SimulatedPhoneCoordinator(
    initialSet: SyntheticSet,
    private val nowMs: () -> Long,
    private val send: (ByteArray) -> Unit,
    private val dispatch: (SyntheticDispatch) -> Unit,
    private val record: (SimulatedTiming) -> Unit = {},
) {
    private class Session(val sid: String, val gate: CommandGate)
    private data class Pending(val request: SyntheticDispatch, val accepted: Ack)

    private var set: SyntheticSet? = initialSet
    private var revision = BigInteger.ONE
    private var sessionSequence = 0L
    private var messageSequence = 0
    private var session: Session? = null
    private var pending: Pending? = null

    fun receive(payload: ByteArray) {
        when (val decoded = ProtocolCodec.decode(payload)) {
            DecodeResult.Invalid -> Unit
            is DecodeResult.UnsupportedVersion -> {
                if (decoded.id.startsWith("w-")) {
                    sendMessage(ProtocolMessage.Error(nextPhoneId(), AckReason.VERSION, ref = decoded.id))
                }
            }
            is DecodeResult.Valid -> receiveMessage(decoded.message)
        }
    }

    /** A null observation represents the end of the synthetic workout. */
    fun observe(set: SyntheticSet?, dispatch: SyntheticDispatch? = null) {
        val tracked = pending?.takeIf { it.request === dispatch }
        val confirms = tracked != null && this.set == tracked.request.set &&
            set == tracked.request.expectedObservation
        val changed = this.set != set
        val active = session
        tracked?.let { timing(it.request.commandId, SimulatedTiming.Event.OBSERVED) }
        if (changed) {
            this.set = set
            revision += BigInteger.ONE
            active?.gate?.updateState(snapshot(active.sid))
        }
        if (active != null && tracked != null && confirms) {
            active.gate.confirmed(tracked.accepted)?.let(::finish)
        } else {
            expire()
        }
        if (changed && active != null && session === active) sendState(active)
    }

    /** Call from the synthetic clock to deliver timeouts without waiting for more traffic. */
    fun expire() {
        session?.gate?.expire()?.let(::finish)
    }

    private fun receiveMessage(message: ProtocolMessage) {
        if (!message.id.startsWith("w-") || message.ref?.startsWith("w-") == true) return
        if (message is ProtocolMessage.Hello) {
            openSession(message.id)
            return
        }
        val active = session ?: return
        when (message) {
            is Command -> receiveCommand(active, message)
            is ProtocolMessage.GetState -> {
                expire()
                if (session === active && matchesSession(active, message.sid)) sendState(active)
            }
            is ProtocolMessage.Ping -> {
                expire()
                if (session === active && matchesSession(active, message.sid)) {
                    sendMessage(ProtocolMessage.Pong(nextPhoneId(), message.id, active.sid))
                }
            }
            else -> Unit
        }
    }

    private fun openSession(ref: String) {
        val sid = (++sessionSequence).toString(16).padStart(8, '0')
        messageSequence = 0
        revision = BigInteger.ONE
        pending = null
        session = Session(sid, CommandGate(snapshot(sid), nowMs, ::nextPhoneId))
        sendMessage(ProtocolMessage.Welcome(nextPhoneId(), sid, ref))
    }

    private fun receiveCommand(active: Session, command: Command) {
        timing(command.id, SimulatedTiming.Event.RECEIVED)
        val decision = active.gate.receive(command)
        decision.expiredAck?.let(::finish)
        if (session !== active) return
        if (decision.dispatch == null) {
            if (decision.ack.status == AckStatus.UNCONFIRMED && pending?.accepted?.ref == command.id) {
                finish(decision.ack)
            } else {
                sendMessage(decision.ack)
                if (decision.ack.status == AckStatus.REJECTED) {
                    timing(command.id, SimulatedTiming.Event.FINAL, decision.ack.status)
                }
            }
            if (session === active) decision.state?.let(::sendMessage)
            return
        }

        val current = checkNotNull(set)
        val expected = if (current.set < current.sets) current.copy(set = current.set + 1) else null
        val candidate = Pending(SyntheticDispatch(command.id, active.sid, current, expected), decision.ack)
        pending = candidate
        sendMessage(decision.ack)
        timing(command.id, SimulatedTiming.Event.ACCEPTED, decision.ack.status)
        if (pending !== candidate) return
        timing(command.id, SimulatedTiming.Event.DISPATCHED)
        try {
            dispatch(candidate.request)
        } catch (_: RuntimeException) {
            active.gate.failed(candidate.accepted)?.let(::finish)
        }
    }

    private fun finish(ack: Ack) {
        if (pending?.accepted?.ref == ack.ref && pending?.accepted?.sid == ack.sid) pending = null
        sendMessage(ack)
        timing(ack.ref, SimulatedTiming.Event.FINAL, ack.status)
    }

    private fun matchesSession(active: Session, sid: String?) = sid == null || sid == active.sid

    private fun sendState(active: Session) = sendMessage(snapshot(active.sid, nextPhoneId()))

    private fun snapshot(sid: String, id: String = "p-0"): State {
        val current = set
        return State(
            id = id,
            sid = sid,
            rev = revision,
            phase = if (current == null) Phase.NONE else Phase.SET,
            actions = if (current == null) emptySet() else setOf(ProtocolAction.COMPLETE_SET),
            exercise = current?.exercise,
            set = current?.set?.toBigInteger(),
            sets = current?.sets?.toBigInteger(),
        )
    }

    private fun sendMessage(message: ProtocolMessage) = send(ProtocolCodec.encode(message))

    private fun timing(commandId: String, event: SimulatedTiming.Event, status: AckStatus? = null) {
        record(SimulatedTiming(commandId, event, nowMs(), status))
    }

    private fun nextPhoneId() = "p-${++messageSequence}"
}

package io.github.davidcoalmagro.hevybandremote.hevysource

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

/** One timing mark per command, in the clock passed as nowMs (monotonic). Kept in memory by the caller. */
data class ChannelTiming(
    val commandId: String,
    val event: Event,
    val atMs: Long,
    val status: AckStatus? = null,
) {
    enum class Event { RECEIVED, ACCEPTED, DISPATCHED, OBSERVED, FINAL }
}

/**
 * Phone side of protocol v1 for the real Hevy workout. It reads the state from the
 * [ManualActionExecutor] and runs "complete set" through it, so the executor keeps its own
 * checks (stale screen, one send per revision, observation of the change).
 *
 * The final CONFIRMED ack is only sent when the executor sees the next set in the Hevy
 * notification, never because the transport delivered something.
 *
 * Call everything from the main thread, the same one the executor uses. Transport callbacks
 * that arrive on another thread must be posted to it first.
 */
class HevyPhoneCoordinator(
    private val executor: ManualActionExecutor,
    private val nowMs: () -> Long,
    private val send: (ByteArray) -> Unit,
    private val record: (ChannelTiming) -> Unit = {},
) {
    private class Session(val sid: String, val gate: CommandGate)
    private data class Pending(val accepted: Ack, val baseline: ManualActionResult?)
    private data class View(val exercise: String, val set: Int, val sets: Int, val resting: Boolean)

    private var view: View? = null
    private var revision = BigInteger.ONE
    private var sessionSequence = 0L
    private var messageSequence = 0
    private var session: Session? = null
    private var pending: Pending? = null
    private var newestResult: ManualActionResult? = null
    private val observer: (ManualActionScreen) -> Unit = ::onScreen

    fun start() = executor.subscribe(observer)

    fun stop() = executor.unsubscribe(observer)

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

    /** Deliver the three-second timeout even if no more traffic arrives. */
    fun expire() {
        session?.gate?.expire()?.let(::finish)
    }

    private fun onScreen(screen: ManualActionScreen) {
        val target = screen.target
        val next = target?.let { View(it.exercise, it.setNumber, it.setTotal, it.resting) }
        val changed = next != view
        val active = session
        if (changed) {
            view = next
            revision += BigInteger.ONE
            active?.gate?.updateState(snapshot(active.sid))
        }

        val request = pending
        val result = screen.results.firstOrNull()
        newestResult = result
        if (active != null && request != null && result != null && result !== request.baseline) {
            when (result.status) {
                ManualActionStatus.SCHEDULED, ManualActionStatus.SENT -> Unit
                ManualActionStatus.OBSERVED -> {
                    timing(request.accepted.ref, ChannelTiming.Event.OBSERVED)
                    active.gate.confirmed(request.accepted)?.let(::finish)
                }
                // The executor timed out without seeing the change. Use the gate's own timeout
                // ack when it is due, otherwise report a failure instead of leaving it open.
                ManualActionStatus.UNCONFIRMED ->
                    (active.gate.expire() ?: active.gate.failed(request.accepted))?.let(::finish)
                ManualActionStatus.STALE, ManualActionStatus.CANCELED, ManualActionStatus.ERROR ->
                    active.gate.failed(request.accepted)?.let(::finish)
            }
        }
        if (changed && active != null && session === active) sendState(active)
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
        timing(command.id, ChannelTiming.Event.RECEIVED)
        val decision = active.gate.receive(command)
        decision.expiredAck?.let(::finish)
        if (session !== active) return
        val accepted = decision.ack
        if (decision.dispatch == null) {
            if (accepted.status == AckStatus.UNCONFIRMED && pending?.accepted?.ref == command.id) {
                finish(accepted)
            } else {
                sendMessage(accepted)
                if (accepted.status == AckStatus.REJECTED) {
                    timing(command.id, ChannelTiming.Event.FINAL, accepted.status)
                }
            }
            if (session === active) decision.state?.let(::sendMessage)
            return
        }

        // The gate only accepts complete_set during a set, so this is the single action sent.
        val confirmation = executor.prepare(ManualHevyAction.COMPLETE_SET)
        val request = Pending(accepted, newestResult)
        sendMessage(accepted)
        timing(command.id, ChannelTiming.Event.ACCEPTED, accepted.status)
        if (session !== active) return
        if (confirmation == null) {
            active.gate.failed(accepted)?.let(::finish)
            return
        }
        pending = request
        timing(command.id, ChannelTiming.Event.DISPATCHED)
        try {
            executor.confirm(confirmation, delayed = false)
        } catch (_: RuntimeException) {
            active.gate.failed(accepted)?.let(::finish)
            return
        }
        // confirm() publishes a new result when it sends or rejects. No new result means
        // nothing was sent, so do not leave the ack open.
        if (pending === request && newestResult === request.baseline) {
            active.gate.failed(accepted)?.let(::finish)
        }
    }

    private fun finish(ack: Ack) {
        if (pending?.accepted?.ref == ack.ref && pending?.accepted?.sid == ack.sid) pending = null
        sendMessage(ack)
        timing(ack.ref, ChannelTiming.Event.FINAL, ack.status)
    }

    private fun matchesSession(active: Session, sid: String?) = sid == null || sid == active.sid

    private fun sendState(active: Session) = sendMessage(snapshot(active.sid, nextPhoneId()))

    // In rest phase no action is announced and the countdown is left out: this proof of
    // concept only completes sets.
    private fun snapshot(sid: String, id: String = "p-0"): State {
        val current = view
        return State(
            id = id,
            sid = sid,
            rev = revision,
            phase = when {
                current == null -> Phase.NONE
                current.resting -> Phase.REST
                else -> Phase.SET
            },
            actions = if (current != null && !current.resting) setOf(ProtocolAction.COMPLETE_SET) else emptySet(),
            exercise = current?.exercise,
            set = current?.set?.toBigInteger(),
            sets = current?.sets?.toBigInteger(),
        )
    }

    private fun sendMessage(message: ProtocolMessage) = send(ProtocolCodec.encode(message))

    private fun timing(commandId: String, event: ChannelTiming.Event, status: AckStatus? = null) {
        record(ChannelTiming(commandId, event, nowMs(), status))
    }

    private fun nextPhoneId() = "p-${++messageSequence}"
}

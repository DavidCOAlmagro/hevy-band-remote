package io.github.davidcoalmagro.hevybandremote.hevysource

import io.github.davidcoalmagro.hevybandremote.core.AckReason
import io.github.davidcoalmagro.hevybandremote.core.AckStatus
import io.github.davidcoalmagro.hevybandremote.core.CommandGate
import io.github.davidcoalmagro.hevybandremote.core.DecodeResult
import io.github.davidcoalmagro.hevybandremote.core.ProtocolCodec
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Ack
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Command
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.State
import io.github.davidcoalmagro.hevybandremote.core.WorkoutTracker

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
 * [ManualActionExecutor] and runs the four allowed actions through it (complete set, skip rest,
 * rest +15 s and -15 s), so the executor keeps its own checks (stale screen, one send per
 * revision, observation of the change). `rev` and the state sent come from [WorkoutTracker].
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

    private val tracker = WorkoutTracker(nowMs)
    // Starts at the clock, so a restarted app never repeats the session the band just had: the band
    // ignores a welcome with the same sid.
    private var sessionSequence = nowMs()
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

    /** Sends the current state again, for example after a cut in which changes were lost. */
    fun resend() {
        session?.let(::sendState)
    }

    /** Deliver the three-second timeout even if no more traffic arrives. */
    fun expire() {
        session?.gate?.expire()?.let(::finish)
    }

    private fun onScreen(screen: ManualActionScreen) {
        val change = tracker.observe(screen.toObservation())
        val active = session
        if (change != WorkoutTracker.Change.NONE) active?.gate?.updateState(snapshot(active.sid))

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
                // Sent, but the change was not seen: after 3 s, or at once if the notification went away or
                // cannot be read, as after the last set. It is not an error: Hevy may have done it.
                ManualActionStatus.UNCONFIRMED ->
                    active.gate.unconfirmed(request.accepted)?.let(::finish)
                ManualActionStatus.STALE, ManualActionStatus.CANCELED, ManualActionStatus.ERROR ->
                    active.gate.failed(request.accepted)?.let(::finish)
            }
        }
        if (change != WorkoutTracker.Change.NONE && active != null && session === active) sendState(active)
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
        val sid = (++sessionSequence and 0xffffffffL).toString(16).padStart(8, '0')
        messageSequence = 0
        tracker.newSession()
        pending = null
        session = Session(sid, CommandGate(snapshot(sid), nowMs, ::nextPhoneId))
        sendMessage(ProtocolMessage.Welcome(nextPhoneId(), sid, ref))
    }

    private fun receiveCommand(active: Session, command: Command) {
        timing(command.id, ChannelTiming.Event.RECEIVED)
        val decision = active.gate.receive(command, isAvailable = { executor.canPrepare(it.toManualAction()) })
        decision.expiredAck?.let(::finish)
        if (session !== active) return
        val accepted = decision.ack
        val dispatch = decision.dispatch
        if (dispatch == null) {
            if (accepted.status == AckStatus.UNCONFIRMED && pending?.accepted?.ref == command.id) {
                finish(accepted)
            } else {
                sendMessage(accepted)
                if (accepted.status == AckStatus.REJECTED) {
                    timing(command.id, ChannelTiming.Event.FINAL, accepted.status)
                }
            }
            // A stale or rejected command gets a fresh state, with the rest time left right now.
            if (session === active && decision.state != null) sendState(active)
            return
        }

        // The gate checked the phase and asked the executor, so this is the single action sent.
        val confirmation = executor.prepare(dispatch.action.toManualAction())
        val request = Pending(accepted, newestResult)
        sendMessage(accepted)
        timing(command.id, ChannelTiming.Event.ACCEPTED, accepted.status)
        if (session !== active) return
        // prepare() read Hevy once more: never act on a set that the band has not shown.
        if (confirmation == null || snapshot(active.sid).rev != command.rev) {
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

    private fun snapshot(sid: String, id: String = "p-0"): State = tracker.snapshot(sid, id)

    private fun sendMessage(message: ProtocolMessage) = send(ProtocolCodec.encode(message))

    private fun timing(commandId: String, event: ChannelTiming.Event, status: AckStatus? = null) {
        record(ChannelTiming(commandId, event, nowMs(), status))
    }

    private fun nextPhoneId() = "p-${++messageSequence}"
}

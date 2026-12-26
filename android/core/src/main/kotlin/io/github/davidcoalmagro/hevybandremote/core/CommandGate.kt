package io.github.davidcoalmagro.hevybandremote.core

import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Ack
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.Command
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage.State

/**
 * Phone-side command admission. The caller supplies the current workout snapshot, a monotonic
 * clock in milliseconds, and the same phone message ID generator used by the rest of the link.
 */
class CommandGate(
    initialState: State,
    private val nowMs: () -> Long,
    private val nextPhoneId: () -> String,
) {
    /** Send expiredAck first if present. Only dispatch when this result supplies a command. */
    data class Decision(
        val ack: Ack,
        val state: State? = null,
        val dispatch: Command? = null,
        val expiredAck: Ack? = null,
    )

    private data class Pending(val accepted: Ack, val startedMs: Long)

    private var current = initialState.copy(actions = initialState.actions.toSet())
    private var pending: Pending? = null
    // The in-flight ID is pinned separately until its final ACK.
    private val history = LinkedHashMap<String, Ack>(64, 0.75f, true)

    @Synchronized
    fun updateState(state: State) {
        if (state.sid != current.sid) {
            history.clear()
            pending = null
        } else {
            require(state.rev >= current.rev) { "Revision moved backwards within the session" }
            if (state.rev == current.rev) {
                require(state.exercise == current.exercise && state.set == current.set &&
                    state.sets == current.sets && state.phase == current.phase &&
                    state.actions == current.actions) { "Workout context changed without a new revision" }
            }
        }
        current = state.copy(actions = state.actions.toSet())
    }

    @Synchronized
    fun receive(
        command: Command,
        locked: Boolean = false,
        // Last check, asked only when everything else passes: can the executor still do this action?
        isAvailable: (ProtocolAction) -> Boolean = { true },
    ): Decision {
        val now = nowMs()
        val expired = expireAt(now)
        if (command.sid != current.sid) {
            // A previous session may reuse an ID belonging to the current one.
            return reply(ack(command.id, AckStatus.REJECTED, AckReason.STALE), expired)
        }
        val previous = pending?.accepted?.takeIf { it.ref == command.id } ?: history[command.id]
        if (previous != null) return reply(previous, expired)

        val reason = when {
            command.rev != current.rev -> AckReason.STALE
            pending != null -> AckReason.BUSY
            locked -> AckReason.LOCKED
            current.phase == Phase.NONE -> AckReason.NO_WORKOUT
            current.phase == Phase.UNKNOWN_FORMAT -> AckReason.UNKNOWN_FORMAT
            command.action !in current.actions -> AckReason.UNAVAILABLE
            current.phase == Phase.SET && command.action != ProtocolAction.COMPLETE_SET -> AckReason.UNAVAILABLE
            current.phase == Phase.REST && command.action == ProtocolAction.COMPLETE_SET -> AckReason.UNAVAILABLE
            !isAvailable(command.action) -> AckReason.UNAVAILABLE
            // isAvailable reads Hevy again and may have found the next set, so `current` can be newer now.
            command.rev != current.rev -> AckReason.STALE
            else -> null
        }
        if (reason != null) {
            val rejected = ack(command.id, AckStatus.REJECTED, reason)
            remember(rejected)
            return reply(rejected, expired)
        }

        val accepted = ack(command.id, AckStatus.ACCEPTED)
        pending = Pending(accepted, now)
        trimHistory()
        return Decision(accepted, dispatch = command, expiredAck = expired)
    }

    /** Call only after observing the expected workout change. Pass the original accepted ACK. */
    @Synchronized
    fun confirmed(accepted: Ack): Ack? = complete(accepted, AckStatus.CONFIRMED)

    /** It was sent, but the expected change can no longer be seen (for example, Hevy took its notification away). */
    @Synchronized
    fun unconfirmed(accepted: Ack): Ack? = complete(accepted, AckStatus.UNCONFIRMED)

    /** Report an executor failure for the original dispatch. */
    @Synchronized
    fun failed(accepted: Ack): Ack? = complete(accepted, AckStatus.FAILED)

    /** Call at the three-second deadline even if no further messages arrive. */
    @Synchronized
    fun expire(): Ack? = expireAt(nowMs())

    private fun complete(accepted: Ack, status: AckStatus): Ack? {
        val active = pending ?: return null
        if (active.accepted !== accepted) return null
        return expireAt(nowMs()) ?: finish(active, status)
    }

    private fun expireAt(now: Long): Ack? {
        val active = pending ?: return null
        if (now - active.startedMs < 3_000L) return null
        return finish(active, AckStatus.UNCONFIRMED)
    }

    private fun finish(active: Pending, status: AckStatus): Ack {
        val final = ack(active.accepted.ref, status)
        pending = null
        remember(final)
        return final
    }

    private fun ack(ref: String, status: AckStatus, reason: AckReason? = null) =
        Ack(id = nextPhoneId(), sid = current.sid, ref = ref, status = status, reason = reason)

    private fun reply(ack: Ack, expired: Ack?): Decision {
        val snapshot = if (ack.reason == AckReason.STALE) current.copy(id = nextPhoneId()) else null
        return Decision(ack, snapshot, expiredAck = expired?.takeUnless { it === ack })
    }

    private fun remember(ack: Ack) {
        history[ack.ref] = ack
        trimHistory()
    }

    private fun trimHistory() {
        val capacity = if (pending == null) 64 else 63
        if (history.size > capacity) history.remove(history.keys.first())
    }
}

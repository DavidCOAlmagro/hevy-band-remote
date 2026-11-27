package io.github.davidcoalmagro.hevybandremote.core

import java.math.BigInteger

sealed interface ProtocolMessage {
    val id: String
    val sid: String? get() = null
    val ref: String? get() = null
    val reason: AckReason? get() = null

    data class Hello(
        override val id: String,
        override val sid: String? = null,
        override val ref: String? = null,
        override val reason: AckReason? = null,
    ) : ProtocolMessage

    data class Welcome(
        override val id: String,
        override val sid: String,
        override val ref: String,
        override val reason: AckReason? = null,
    ) : ProtocolMessage

    data class GetState(
        override val id: String,
        override val sid: String? = null,
        override val ref: String? = null,
        override val reason: AckReason? = null,
    ) : ProtocolMessage

    data class State(
        override val id: String,
        override val sid: String,
        val rev: BigInteger,
        val phase: Phase,
        val actions: Set<ProtocolAction>,
        val exercise: String? = null,
        val set: BigInteger? = null,
        val sets: BigInteger? = null,
        val weight: String? = null,
        val reps: String? = null,
        val durationMs: BigInteger? = null,
        val rest: Rest? = null,
        override val ref: String? = null,
        override val reason: AckReason? = null,
    ) : ProtocolMessage

    data class Command(
        override val id: String,
        override val sid: String,
        val rev: BigInteger,
        val action: ProtocolAction,
        override val ref: String? = null,
        override val reason: AckReason? = null,
    ) : ProtocolMessage

    data class Ack(
        override val id: String,
        override val sid: String,
        override val ref: String,
        val status: AckStatus,
        override val reason: AckReason? = null,
    ) : ProtocolMessage

    data class Ping(
        override val id: String,
        override val sid: String? = null,
        override val ref: String? = null,
        override val reason: AckReason? = null,
    ) : ProtocolMessage

    data class Pong(
        override val id: String,
        override val ref: String,
        override val sid: String? = null,
        override val reason: AckReason? = null,
    ) : ProtocolMessage

    data class Error(
        override val id: String,
        override val reason: AckReason,
        override val sid: String? = null,
        override val ref: String? = null,
    ) : ProtocolMessage
}

data class Rest(val remainingMs: BigInteger, val totalMs: BigInteger? = null)

enum class Phase { NONE, SET, REST, UNKNOWN_FORMAT }

enum class ProtocolAction { COMPLETE_SET, SKIP_REST, REST_PLUS, REST_MINUS }

enum class AckStatus { ACCEPTED, CONFIRMED, UNCONFIRMED, REJECTED, FAILED }

enum class AckReason { STALE, BUSY, UNAVAILABLE, LOCKED, UNKNOWN_FORMAT, NO_WORKOUT, VERSION }

sealed interface DecodeResult {
    data class Valid(val message: ProtocolMessage) : DecodeResult
    data class UnsupportedVersion(val id: String, val version: BigInteger) : DecodeResult
    data object Invalid : DecodeResult
}

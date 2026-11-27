package io.github.davidcoalmagro.hevybandremote.core

import java.math.BigDecimal
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object ProtocolCodec {
    const val MAX_BYTES = 1024
    private const val MAX_EXPANDED_INTEGER_DIGITS = 4096
    private val idPattern = Regex("[wp]-[0-9]{1,9}")
    private val sidPattern = Regex("[0-9a-f]{8}")
    private val numberPattern = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")

    fun decode(bytes: ByteArray): DecodeResult {
        if (bytes.size > MAX_BYTES) return DecodeResult.Invalid
        return try {
            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            requireValidControls(text)
            val json = Json.parseToJsonElement(text).validatedObject()
            val version = integer(json.getValue("v"))
            val id = json.text("id").also { require(idPattern.matches(it)) }
            val type = json.text("t")
            if (version == BigInteger.ONE) {
                DecodeResult.Valid(decodeMessage(type, id, json))
            } else {
                DecodeResult.UnsupportedVersion(id, version)
            }
        } catch (_: IllegalArgumentException) {
            DecodeResult.Invalid
        } catch (_: NoSuchElementException) {
            DecodeResult.Invalid
        } catch (_: CharacterCodingException) {
            DecodeResult.Invalid
        }
    }

    fun encode(message: ProtocolMessage): ByteArray {
        val json = buildJsonObject {
            put("v", 1)
            put("id", message.id)
            message.sid?.let { put("sid", it) }
            message.ref?.let { put("ref", it) }
            message.reason?.let { put("reason", it.wireName()) }
            when (message) {
                is ProtocolMessage.Hello -> put("t", "hello")
                is ProtocolMessage.Welcome -> put("t", "welcome")
                is ProtocolMessage.GetState -> put("t", "get_state")
                is ProtocolMessage.State -> {
                    put("t", "state")
                    put("rev", number(message.rev))
                    put("phase", message.phase.wireName())
                    put("actions", JsonArray(message.actions.map { JsonPrimitive(it.wireName()) }))
                    message.exercise?.let { put("exercise", it) }
                    message.set?.let { put("set", number(it)) }
                    message.sets?.let { put("sets", number(it)) }
                    message.weight?.let { put("weight", it) }
                    message.reps?.let { put("reps", it) }
                    message.durationMs?.let { put("durationMs", number(it)) }
                    message.rest?.let { rest ->
                        put("rest", buildJsonObject {
                            put("remainingMs", number(rest.remainingMs))
                            rest.totalMs?.let { put("totalMs", number(it)) }
                        })
                    }
                }
                is ProtocolMessage.Command -> {
                    put("t", "cmd")
                    put("rev", number(message.rev))
                    put("action", message.action.wireName())
                }
                is ProtocolMessage.Ack -> {
                    put("t", "ack")
                    put("status", message.status.wireName())
                }
                is ProtocolMessage.Ping -> put("t", "ping")
                is ProtocolMessage.Pong -> put("t", "pong")
                is ProtocolMessage.Error -> put("t", "error")
            }
        }
        val bytes = try {
            val buffer = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(json.toString()))
            ByteArray(buffer.remaining()).also { buffer.get(it) }
        } catch (invalid: CharacterCodingException) {
            throw IllegalArgumentException("Message contains invalid Unicode", invalid)
        }
        require(decode(bytes) is DecodeResult.Valid) { "Message does not meet protocol v1" }
        return bytes
    }

    private fun decodeMessage(type: String, id: String, json: JsonObject): ProtocolMessage {
        val sid = json["sid"]?.let { text(it).also { value -> require(sidPattern.matches(value)) } }
        val ref = json["ref"]?.let { text(it).also { value -> require(idPattern.matches(value)) } }
        val reason = json["reason"]?.let { enumValue<AckReason>(it) }
        return when (type) {
            "hello" -> ProtocolMessage.Hello(id, sid, ref, reason)
            "welcome" -> ProtocolMessage.Welcome(id, requireNotNull(sid), requireNotNull(ref), reason)
            "get_state" -> ProtocolMessage.GetState(id, sid, ref, reason)
            "state" -> {
                val actions = (json["actions"] as? JsonArray)
                    ?.map { enumValue<ProtocolAction>(it) } ?: throw IllegalArgumentException()
                require(actions.size == actions.toSet().size)
                ProtocolMessage.State(
                    id = id,
                    sid = requireNotNull(sid),
                    rev = integer(json.getValue("rev"), BigInteger.ZERO),
                    phase = enumValue(json.getValue("phase")),
                    actions = actions.toSet(),
                    exercise = json.optionalText("exercise", 60),
                    set = json.optionalInteger("set", BigInteger.ONE),
                    sets = json.optionalInteger("sets", BigInteger.ONE),
                    weight = json.optionalText("weight", 16),
                    reps = json.optionalText("reps", 16),
                    durationMs = json.optionalInteger("durationMs", BigInteger.ZERO),
                    rest = json.optional("rest")?.let {
                        val rest = it as? JsonObject ?: throw IllegalArgumentException()
                        Rest(
                            remainingMs = integer(rest.getValue("remainingMs"), BigInteger.ZERO),
                            totalMs = rest.optionalInteger("totalMs", BigInteger.ZERO),
                        )
                    },
                    ref = ref,
                    reason = reason,
                )
            }
            "cmd" -> ProtocolMessage.Command(
                id, requireNotNull(sid), integer(json.getValue("rev"), BigInteger.ZERO),
                enumValue(json.getValue("action")), ref, reason,
            )
            "ack" -> {
                val status = enumValue<AckStatus>(json.getValue("status"))
                require(status != AckStatus.REJECTED || reason != null)
                ProtocolMessage.Ack(id, requireNotNull(sid), requireNotNull(ref), status, reason)
            }
            "ping" -> ProtocolMessage.Ping(id, sid, ref, reason)
            "pong" -> ProtocolMessage.Pong(id, requireNotNull(ref), sid, reason)
            "error" -> ProtocolMessage.Error(id, requireNotNull(reason), sid, ref)
            else -> throw IllegalArgumentException()
        }
    }

    private fun requireValidControls(text: String) {
        // The JSON AST parser accepts raw controls inside strings, which JSON forbids.
        var quoted = false
        var escaped = false
        for (character in text) {
            if (character < ' ') {
                require(!quoted && character in "\t\r\n")
            }
            when {
                escaped -> escaped = false
                character == '"' -> quoted = !quoted
                quoted && character == '\\' -> escaped = true
            }
        }
    }

    private fun JsonElement.validatedObject(): JsonObject {
        require(this is JsonObject)
        validateJson(this)
        return this
    }

    private fun validateJson(element: JsonElement) {
        when (element) {
            is JsonObject -> element.values.forEach(::validateJson)
            is JsonArray -> element.forEach(::validateJson)
            is JsonPrimitive -> {
                require(element.isString || element == JsonNull ||
                    element.content == "true" || element.content == "false" ||
                    numberPattern.matches(element.content))
            }
        }
    }

    private fun integer(element: JsonElement, minimum: BigInteger? = null): BigInteger {
        require(element is JsonPrimitive && !element.isString)
        val number = element.content.toBigDecimalOrNull() ?: throw IllegalArgumentException()
        if (number.signum() == 0) {
            require(minimum == null || minimum <= BigInteger.ZERO)
            return BigInteger.ZERO
        }
        // A short exponent token can otherwise expand into an unbounded BigInteger.
        require(number.precision().toLong() - number.scale() <= MAX_EXPANDED_INTEGER_DIGITS)
        val exact = number.stripTrailingZeros()
        require(exact.scale() <= 0)
        val value = exact.toBigIntegerExact()
        require(minimum == null || value >= minimum)
        return value
    }

    private fun number(value: BigInteger): JsonPrimitive {
        val plain = value.toString()
        val compact = BigDecimal(value).stripTrailingZeros()
        return if (compact.toString().length < plain.length) JsonPrimitive(compact) else JsonPrimitive(value)
    }

    private fun JsonObject.optional(key: String) = this[key]?.takeUnless { it == JsonNull }

    private fun JsonObject.optionalInteger(key: String, minimum: BigInteger) =
        optional(key)?.let { integer(it, minimum) }

    private fun JsonObject.optionalText(key: String, maxLength: Int) =
        optional(key)?.let { text(it).also { value -> require(value.codePointCount(0, value.length) <= maxLength) } }

    private fun JsonObject.text(key: String): String = text(getValue(key))

    private fun text(element: JsonElement): String {
        require(element is JsonPrimitive && element.isString)
        return element.content
    }

    private inline fun <reified T : Enum<T>> enumValue(element: JsonElement): T {
        val value = text(element)
        return enumValues<T>().firstOrNull { it.wireName() == value } ?: throw IllegalArgumentException()
    }

    private fun Enum<*>.wireName() = name.lowercase()
}

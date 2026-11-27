package io.github.davidcoalmagro.hevybandremote.core

import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class ProtocolCodecTest {
    private val sid = "0a1b2c3d"
    private val rev = BigInteger.valueOf(41)

    @Test
    fun decodesAllProtocolFixturesAndRoundTripsValidMessages() {
        val anchor = checkNotNull(javaClass.getResource("/ok-hello.json"))
        val fixtureDir = Path.of(anchor.toURI()).parent
        Files.newDirectoryStream(fixtureDir, "*.json").use { files ->
            val fixtures = files.sorted()
            assertFalse(fixtures.isEmpty())
            fixtures.forEach { fixture ->
                val name = fixture.fileName.toString()
                val result = ProtocolCodec.decode(Files.readAllBytes(fixture))
                if (name.startsWith("ok-")) {
                    val message = (result as DecodeResult.Valid).message
                    assertEquals(name, result, ProtocolCodec.decode(ProtocolCodec.encode(message)))
                } else {
                    assertEquals(name, DecodeResult.Invalid, result)
                }
            }
        }
    }

    @Test
    fun roundTripsMessagesAndRecognizedOptionalFieldsMissingFromFixtures() {
        val messages = listOf(
            ProtocolMessage.Hello("w-1", sid, "p-2", AckReason.UNAVAILABLE),
            ProtocolMessage.GetState("w-2"),
            ProtocolMessage.Ping("w-3", sid),
            ProtocolMessage.Pong("p-1", "w-3", sid),
            ProtocolMessage.Error("p-2", AckReason.VERSION, sid, "w-3"),
            ProtocolMessage.Command("w-4", sid, rev, ProtocolAction.COMPLETE_SET, "p-3", AckReason.BUSY),
            ProtocolMessage.State(
                "p-3", sid, rev, Phase.REST, setOf(ProtocolAction.REST_PLUS),
                "Flexión", BigInteger.TWO, BigInteger.valueOf(5), "60 kg", "8",
                BigInteger.valueOf(90000), Rest(BigInteger.valueOf(80000), BigInteger.valueOf(90000)),
            ),
        )
        messages.forEach { message ->
            assertEquals(DecodeResult.Valid(message), ProtocolCodec.decode(ProtocolCodec.encode(message)))
        }
    }

    @Test
    fun ignoresUnknownFieldsAndCountsBytesOfWholeInput() {
        val skeleton = """{"v":1,"t":"hello","id":"w-9","future":{"array":[true,false,null,2.5,"á"],"padding":""}}"""
        val baseSize = skeleton.toByteArray().size
        for (size in 1023..1025) {
            val json = skeleton.replace("\"\"","\""+ "x".repeat(size - baseSize) + "\"")
            assertEquals(size, json.toByteArray().size)
            assertEquals(
                if (size <= 1024) DecodeResult.Valid(ProtocolMessage.Hello("w-9")) else DecodeResult.Invalid,
                decode(json),
            )
        }
        val message = (decode(skeleton) as DecodeResult.Valid).message
        assertFalse(ProtocolCodec.encode(message).decodeToString().contains("future"))
    }

    @Test
    fun validatesVersionWithoutInterpretingFutureMessageType() {
        assertEquals(
            DecodeResult.UnsupportedVersion("w-7", BigInteger.TWO),
            decode("""{"v":2,"t":"future_type","id":"w-7","sid":17,"action":"future_action"}"""),
        )
        assertEquals(
            DecodeResult.Valid(ProtocolMessage.Hello("w-7")),
            decode("""{"v":1.0,"t":"hello","id":"w-7"}"""),
        )
        for (version in listOf("null", "\"1\"", "1.5", "true", "1e999999999")) {
            assertEquals(DecodeResult.Invalid, decode("""{"v":$version,"t":"hello","id":"w-7"}"""))
        }
        assertEquals(DecodeResult.Invalid, decode("""{"v":2,"t":"future_type","id":"bad"}"""))
        assertEquals(DecodeResult.Invalid, decode("""{"v":2,"id":"w-7"}"""))
    }

    @Test
    fun preservesIntegersBeyondJvmPrimitivesAndBoundsExponentExpansion() {
        val expected = BigInteger("12345678901234567890123456789000000")
        val command = DecodeResult.Valid(
            ProtocolMessage.Command("w-3", sid, expected, ProtocolAction.COMPLETE_SET),
        )
        assertEquals(command, decode(commandJson("12345678901234567890123456789e6")))
        assertEquals(command, ProtocolCodec.decode(ProtocolCodec.encode(command.message)))
        assertEquals(
            DecodeResult.Valid(ProtocolMessage.Command("w-3", sid, rev, ProtocolAction.COMPLETE_SET)),
            decode(commandJson("4.1e1")),
        )
        for (value in listOf("1e999999999", "-1", "41.2", "\"41\"", "true", "041", "null")) {
            assertEquals(value, DecodeResult.Invalid, decode(commandJson(value)))
        }
    }

    @Test
    fun rejectsInvalidFieldsAndWirePayloads() {
        val invalid = listOf(
            "null",
            "[]",
            """{"t":"hello","id":"w-1"}""",
            """{"v":1,"t":"other","id":"w-1"}""",
            """{"v":1,"t":42,"id":"w-1"}""",
            """{"v":1,"t":"hello","id":"w-1234567890"}""",
            """{"v":1,"t":"hello","id":"w-1","sid":"0A1B2C3D"}""",
            """{"v":1,"t":"hello","id":"w-1","ref":"q-7"}""",
            """{"v":1,"t":"hello","id":"w-1","reason":null}""",
            """{"v":1,"t":"hello","id":"w-1","future":nonsense}""",
            """{"v":1,"t":"hello","id":"w-1","future":{"inner":0x0}}""",
            """{"v":1,"t":"welcome","id":"p-1","sid":"$sid"}""",
            """{"v":1,"t":"pong","id":"p-1"}""",
            """{"v":1,"t":"error","id":"p-1","reason":"made_up"}""",
            stateJson(""""actions":["skip_rest","skip_rest"]"""),
            stateJson(""""actions":["launch"]"""),
            stateJson(""""actions":null"""),
            stateJson(""""actions":[],"rest":{"totalMs":4}"""),
            stateJson(""""actions":[],"rest":42"""),
            stateJson(""""actions":[],"rest":{"remainingMs":-1}"""),
            stateJson(""""actions":[],"set":0"""),
            stateJson(""""actions":[],"reps":8"""),
            stateJson(""""actions":[],"exercise":"${"😀".repeat(61)}""""),
        )
        invalid.forEach { json -> assertEquals(json, DecodeResult.Invalid, decode(json)) }
        val utf8 = """{"v":1,"t":"hello","id":"w-1","future":"""".toByteArray() +
            byteArrayOf(0xc3.toByte(), 0x28) + "\"}".toByteArray()
        assertEquals(DecodeResult.Invalid, ProtocolCodec.decode(utf8))
        assertEquals(
            DecodeResult.Valid(
                ProtocolMessage.State("p-4", sid, rev, Phase.REST, emptySet(), exercise = "😀".repeat(60)),
            ),
            decode(stateJson(""""actions":[],"exercise":"${"😀".repeat(60)}"""")),
        )
    }

    @Test
    fun rejectsRawControlsInStringsAndAllowsEscapedControlsAndJsonWhitespace() {
        val json = """{"v":1,"t":"hello","id":"w-1","future":"quote\"CONTROL"}"""
        for (control in listOf('\u0000', '\t', '\r', '\n')) {
            assertEquals(DecodeResult.Invalid, decode(json.replace("CONTROL", control.toString())))
        }
        assertEquals(
            DecodeResult.Valid(ProtocolMessage.Hello("w-1")),
            decode("\t\r\n" + json.replace("CONTROL", """\u0000\n""") + "\r\n"),
        )
    }

    @Test
    fun refusesToEncodeInvalidModelAndOversizedPayload() {
        val state = ProtocolMessage.State("p-4", sid, rev, Phase.SET, emptySet())
        val invalid = listOf(
            ProtocolMessage.Hello("q-1"),
            ProtocolMessage.Ack("p-4", sid, "w-4", AckStatus.REJECTED),
            state.copy(exercise = "x".repeat(61)),
            state.copy(set = BigInteger.ZERO),
            state.copy(rest = Rest(BigInteger.ONE, -BigInteger.ONE)),
            state.copy(
                exercise = "\u0000".repeat(60),
                weight = "\u0000".repeat(16),
                reps = "\u0000".repeat(16),
                rev = BigInteger("9".repeat(600)),
            ),
            state.copy(exercise = "\uD800"),
        )
        invalid.forEach { message ->
            assertThrows(IllegalArgumentException::class.java) { ProtocolCodec.encode(message) }
        }
    }

    private fun decode(json: String) = ProtocolCodec.decode(json.toByteArray())

    private fun commandJson(revision: String) =
        """{"v":1,"t":"cmd","id":"w-3","sid":"$sid","rev":$revision,"action":"complete_set"}"""

    private fun stateJson(fields: String) =
        """{"v":1,"t":"state","id":"p-4","sid":"$sid","rev":41,"phase":"rest",$fields}"""
}

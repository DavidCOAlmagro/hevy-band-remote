package io.github.davidcoalmagro.hevybandremote.bandlink

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Runs with a fake transport: no band, no Notify AAR. Not part of the public CI (see COMPILAR.md).
class NotifyBandLinkTest {
    /** Answers at once, and keeps the callbacks so the test can fire them later. */
    private class FakeTransport : NotifyTransport {
        var nodes: List<String>? = listOf("band-1")
        var failReceiver = false
        var onBytes: ((ByteArray) -> Unit)? = null
        val sent = mutableListOf<Pair<String, ByteArray>>()
        val removed = mutableListOf<String>()

        override fun connectedNodeIds(onResult: (List<String>?) -> Unit) = onResult(nodes)

        override fun addReceiver(nodeId: String, onBytes: (ByteArray) -> Unit, onReady: () -> Unit, onError: () -> Unit) {
            this.onBytes = onBytes
            if (failReceiver) onError() else onReady()
        }

        override fun removeReceiver(nodeId: String) {
            removed += nodeId
        }

        override fun send(nodeId: String, bytes: ByteArray) {
            sent += nodeId to bytes
        }
    }

    private class Recorder : BandLink.Listener {
        val states = mutableListOf<LinkState>()
        val messages = mutableListOf<ByteArray>()

        override fun onState(state: LinkState) {
            states += state
        }

        override fun onMessage(payload: ByteArray) {
            messages += payload
        }
    }

    private val envelope = """{"str":"{\"v\":1}"}""".toByteArray(Charsets.UTF_8)
    private val inner = """{"v":1}""".toByteArray(Charsets.UTF_8)

    private fun link(transport: FakeTransport) = NotifyBandLink(transport) { block -> block() }

    @Test
    fun oneBandConnects() {
        val rec = Recorder()
        link(FakeTransport()).open(rec)
        assertEquals(listOf(LinkState.CONNECTED), rec.states)
    }

    @Test
    fun noBandOrTwoBandsDisconnect() {
        val none = Recorder()
        link(FakeTransport().apply { nodes = null }).open(none)
        assertEquals(listOf(LinkState.DISCONNECTED), none.states)

        val two = Recorder()
        link(FakeTransport().apply { nodes = listOf("a", "b") }).open(two)
        assertEquals(listOf(LinkState.DISCONNECTED), two.states)
    }

    @Test
    fun failedReceiverDisconnects() {
        val rec = Recorder()
        link(FakeTransport().apply { failReceiver = true }).open(rec)
        assertEquals(listOf(LinkState.DISCONNECTED), rec.states)
    }

    @Test
    fun unwrapsNotifyEnvelopeAndIgnoresOtherBytes() {
        val transport = FakeTransport()
        val rec = Recorder()
        link(transport).open(rec)
        transport.onBytes!!(envelope)
        transport.onBytes!!("no es un sobre".toByteArray(Charsets.UTF_8))
        assertEquals(1, rec.messages.size)
        assertArrayEquals(inner, rec.messages[0])
    }

    @Test
    fun sendNeedsAnOpenLinkAndForwardsBytes() {
        val transport = FakeTransport()
        val adapter = link(transport)
        assertFalse(adapter.send(inner))
        adapter.open(Recorder())
        assertTrue(adapter.send(inner))
        assertEquals("band-1", transport.sent.single().first)
        assertArrayEquals(inner, transport.sent.single().second)
    }

    @Test
    fun closeRemovesReceiverAndDropsLateMessages() {
        val transport = FakeTransport()
        val rec = Recorder()
        val adapter = link(transport)
        adapter.open(rec)
        adapter.close()
        transport.onBytes!!(envelope)
        assertEquals(listOf("band-1"), transport.removed)
        assertTrue(rec.messages.isEmpty())
        assertFalse(adapter.send(inner))
    }
}

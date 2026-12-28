package io.github.davidcoalmagro.hevybandremote.bandlink

import android.app.Application
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Runs with a fake transport: no band, no Notify AAR. Not part of the public CI (see COMPILAR.md).
// Robolectric only gives it the real org.json.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NotifyBandLinkTest {
    /** Answers at once, and keeps the callbacks so the test can fire them later. */
    private class FakeTransport : NotifyTransport {
        override var onServiceLost: () -> Unit = {}
        var nodes: List<String>? = listOf("band-1")
        var failReceiver = false
        var failSend = false
        var throwOnReceiver = false
        var throwOnRemove = false
        var answersNodes = true
        var answersReceiver = true
        var resets = 0
        var onBytes: ((ByteArray) -> Unit)? = null
        val sent = mutableListOf<Pair<String, ByteArray>>()
        val removed = mutableListOf<String>()

        override fun connectedNodeIds(onResult: (List<String>?) -> Unit) {
            if (answersNodes) onResult(nodes)
        }

        override fun addReceiver(nodeId: String, onBytes: (ByteArray) -> Unit, onReady: () -> Unit, onError: () -> Unit) {
            this.onBytes = onBytes
            if (throwOnReceiver) throw IllegalStateException("no service")
            if (!answersReceiver) return
            if (failReceiver) onError() else onReady()
        }

        // The stuck client works again only after this, as seen when Play updated Notify.
        override fun reset() {
            resets++
            answersNodes = true
            answersReceiver = true
        }

        override fun removeReceiver(nodeId: String) {
            if (throwOnRemove) throw IllegalStateException("no service")
            removed += nodeId
        }

        override fun send(nodeId: String, bytes: ByteArray) {
            if (failSend) throw IllegalStateException("no service")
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

    /** The next wake-up. The link keeps one at most. */
    private var timer: (() -> Unit)? = null

    private fun link(transport: FakeTransport) = NotifyBandLink(transport, { block -> block() }) { _, run ->
        timer = run
        Cancelable { timer = null }
    }

    private fun FakeTransport.wakes() = sent.count { String(it.second, Charsets.UTF_8) == NotifyBandLink.WAKE }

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

        val other = Recorder()
        link(FakeTransport().apply { throwOnReceiver = true }).open(other)
        assertEquals(listOf(LinkState.DISCONNECTED), other.states)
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
        assertEquals("band-1", transport.sent.last().first)
        assertArrayEquals(inner, transport.sent.last().second)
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
        assertEquals(null, timer)
    }

    @Test
    fun thePhoneSpeaksFirstAndKeepsCallingOnlyWhileTheBandIsSilent() {
        val transport = FakeTransport()
        link(transport).open(Recorder())
        assertEquals(1, transport.wakes())
        timer!!()
        assertEquals(2, transport.wakes())

        transport.onBytes!!(envelope)
        repeat(3) { timer!!() }
        assertEquals(2, transport.wakes())
        timer!!()
        assertEquals(3, transport.wakes())
    }

    @Test
    fun aBandThatIsGoneOrACallThatFailsIsReportedAsLost() {
        val gone = FakeTransport()
        val rec = Recorder()
        link(gone).open(rec)
        gone.nodes = null // the query failed: nobody knows, so the link stays
        timer!!()
        assertEquals(listOf(LinkState.CONNECTED), rec.states)
        gone.nodes = emptyList()
        timer!!()
        assertEquals(listOf(LinkState.CONNECTED, LinkState.DISCONNECTED), rec.states)

        val mute = FakeTransport()
        val third = Recorder()
        link(mute).open(third)
        mute.nodes = null
        repeat(3) { timer!!() }
        assertEquals(listOf(LinkState.CONNECTED, LinkState.DISCONNECTED), third.states)

        val broken = FakeTransport()
        val other = Recorder()
        link(broken).open(other)
        broken.failSend = true
        timer!!()
        assertEquals(listOf(LinkState.CONNECTED, LinkState.DISCONNECTED), other.states)
    }

    @Test
    fun ifNotifyStopsTheLinkIsReportedAsLost() {
        val transport = FakeTransport()
        val rec = Recorder()
        val adapter = link(transport)
        adapter.open(rec)
        transport.onServiceLost()
        assertEquals(listOf(LinkState.CONNECTED, LinkState.DISCONNECTED), rec.states)
        assertEquals(1, transport.resets)
        adapter.close()
        assertEquals("the receiver died with Notify", emptyList<String>(), transport.removed)
        transport.onServiceLost() // with no workout too: the next one must find a clean client
        assertEquals(2, transport.resets)
        assertEquals(2, rec.states.size)
    }

    @Test
    fun aClientThatNeverAnswersIsResetOnCloseAndTheNextOpenConnects() {
        listOf<(FakeTransport) -> Unit>({ it.answersNodes = false }, { it.answersReceiver = false }).forEach { mute ->
            val transport = FakeTransport().also(mute)
            val adapter = link(transport)
            val first = Recorder()
            adapter.open(first)
            assertTrue(first.states.isEmpty())
            adapter.close() // the controller does it after 20 s without an answer
            assertEquals(1, transport.resets)

            val second = Recorder()
            adapter.open(second)
            assertEquals(listOf(LinkState.CONNECTED), second.states)
            adapter.close()
            assertEquals(1, transport.resets)
        }
    }

    @Test
    fun aStuckClientIsResetEvenIfRemovingTheReceiverFails() {
        val transport = FakeTransport().apply { answersReceiver = false; throwOnRemove = true }
        val adapter = link(transport)
        adapter.open(Recorder())
        assertThrows(IllegalStateException::class.java) { adapter.close() } // ChannelController ignores it
        assertEquals(1, transport.resets)
    }

    @Test
    fun anAnswerOfAnyKindDoesNotReset() {
        val answers = listOf<(FakeTransport) -> Unit>({}, { it.nodes = null }, { it.nodes = emptyList() }, { it.failReceiver = true })
        answers.forEach { set ->
            val transport = FakeTransport().also(set)
            val adapter = link(transport)
            adapter.open(Recorder())
            adapter.close()
            adapter.close()
            assertEquals(0, transport.resets)
        }
    }
}

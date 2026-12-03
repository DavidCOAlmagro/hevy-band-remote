package io.github.davidcoalmagro.hevybandremote.bandlink

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelControllerTest {
    /** A clock the test moves by hand. No real waiting anywhere. */
    private class FakeTimers {
        class Job(val dueAt: Long, val run: () -> Unit) : Cancelable {
            var cancelled = false
            override fun cancel() {
                cancelled = true
            }
        }

        var now = 0L
        val jobs = mutableListOf<Job>()
        var scheduled = 0

        fun schedule(delay: Long, run: () -> Unit): Cancelable {
            scheduled++
            return Job(now + delay, run).also { jobs += it }
        }

        val pending get() = jobs.count { !it.cancelled }

        fun advance(ms: Long) {
            val deadline = now + ms
            while (true) {
                val next = jobs.filter { !it.cancelled }.minByOrNull { it.dueAt } ?: break
                if (next.dueAt > deadline) break
                jobs.remove(next)
                now = next.dueAt
                next.run()
            }
            now = deadline
        }
    }

    private val timers = FakeTimers()
    private val link = SimulatedBandLink()
    private val received = mutableListOf<ByteArray>()
    private val statuses = mutableListOf<ChannelStatus>()
    private val controller = ChannelController(link, timers::schedule, { received += it }, { statuses += it })

    @Test
    fun doesNothingWhileThereIsNoWorkout() {
        assertEquals(ChannelStatus.IDLE, controller.status)
        timers.advance(10 * 60_000)
        assertEquals(0, link.opens)
        assertEquals(0, timers.scheduled)
        assertFalse(controller.send(byteArrayOf(1)))
        // Stopping something that never started also leaves nothing behind.
        controller.stop()
        assertEquals(0, link.closes)
        assertEquals(0, timers.scheduled)
    }

    @Test
    fun opensWhenTheWorkoutStartsAndClosesWithoutLeavingTimersWhenItEnds() {
        controller.start()
        assertEquals(ChannelStatus.CONNECTED, controller.status)
        assertEquals(1, link.opens)
        assertEquals(0, timers.pending)
        controller.stop()
        assertEquals(ChannelStatus.IDLE, controller.status)
        assertFalse(link.isOpen)
        assertEquals(0, timers.pending)
        // Late events from the old link change nothing and start nothing.
        link.drop()
        link.receive(byteArrayOf(9))
        timers.advance(60_000)
        assertEquals(1, link.opens)
        assertTrue(received.isEmpty())
    }

    @Test
    fun twentyCutsGiveTwentyReconnections() {
        controller.start()
        repeat(20) { cut ->
            link.drop()
            assertEquals(ChannelStatus.WAITING, controller.status)
            timers.advance(1_000) // first wait after a successful connection
            assertEquals(ChannelStatus.CONNECTED, controller.status)
            assertEquals(cut + 2, link.opens)
        }
        assertEquals(21, link.opens)
        assertEquals(0, timers.pending)
    }

    @Test
    fun waitsLongerAfterEachFailureAndStartsOverOnceConnected() {
        link.refuseOpen = true
        controller.start()
        val opensAtEachRetry = mutableListOf<Long>()
        var before = link.opens
        // The waits are 1, 2, 4, 8 and then 10 s (the cap).
        for (expected in listOf(1_000L, 2_000L, 4_000L, 8_000L, 10_000L, 10_000L)) {
            timers.advance(expected - 1)
            assertEquals("before $expected ms", before, link.opens)
            timers.advance(1)
            assertEquals("after $expected ms", before + 1, link.opens)
            before = link.opens
            opensAtEachRetry += timers.now
        }
        assertEquals(ChannelStatus.WAITING, controller.status)
        link.refuseOpen = false
        timers.advance(10_000)
        assertEquals(ChannelStatus.CONNECTED, controller.status)
        // A new cut starts again from the shortest wait.
        link.drop()
        timers.advance(1_000)
        assertEquals(ChannelStatus.CONNECTED, controller.status)
    }

    @Test
    fun aLinkThatNeverAnswersIsRetriedAfterTheTimeout() {
        link.connectOnOpen = false
        controller.start()
        assertEquals(ChannelStatus.CONNECTING, controller.status)
        timers.advance(19_999)
        assertEquals(1, link.opens)
        timers.advance(1)
        assertEquals(ChannelStatus.WAITING, controller.status)
        timers.advance(1_000)
        assertEquals(2, link.opens)
        link.connect()
        assertEquals(ChannelStatus.CONNECTED, controller.status)
        assertEquals(0, timers.pending)
    }

    @Test
    fun messagesArriveOnlyFromTheCurrentLinkAndSendsNeedAConnection() {
        link.connectOnOpen = false
        controller.start()
        assertFalse(controller.send(byteArrayOf(1)))
        link.connect()
        link.receive(byteArrayOf(5, 6))
        assertArrayEquals(byteArrayOf(5, 6), received.single())
        assertTrue(controller.send(byteArrayOf(7)))
        assertArrayEquals(byteArrayOf(7), link.sent.single())
    }

    @Test
    fun aTransportThatThrowsWhenSendingOrClosingDoesNotBreakTheController() {
        val bad = object : BandLink {
            var listener: BandLink.Listener? = null
            override fun open(listener: BandLink.Listener) {
                this.listener = listener
                listener.onState(LinkState.CONNECTED)
            }

            override fun close() = throw IllegalStateException("close failed")

            override fun send(payload: ByteArray): Boolean = throw IllegalStateException("send failed")
        }
        val strong = ChannelController(bad, timers::schedule, {})
        strong.start()
        assertFalse(strong.send(byteArrayOf(1)))
        bad.listener?.onState(LinkState.DISCONNECTED)
        assertEquals(ChannelStatus.WAITING, strong.status)
        timers.advance(1_000)
        assertEquals(ChannelStatus.CONNECTED, strong.status)
        strong.stop()
        assertEquals(ChannelStatus.IDLE, strong.status)
        assertEquals(0, timers.pending)
    }

    @Test
    fun reportsEveryStatusChangeOnce() {
        controller.start()
        link.drop()
        timers.advance(1_000)
        controller.stop()
        assertEquals(
            listOf(
                ChannelStatus.CONNECTING, ChannelStatus.CONNECTED, ChannelStatus.WAITING,
                ChannelStatus.CONNECTING, ChannelStatus.CONNECTED, ChannelStatus.IDLE,
            ),
            statuses,
        )
    }

    @Test
    fun startingTwiceDoesNotOpenTwice() {
        controller.start()
        controller.start()
        assertEquals(1, link.opens)
    }

    @Test
    fun backoffNeverOverflowsOrExceedsItsCap() {
        val backoff = Backoff()
        assertEquals(1_000, backoff.delayMs(0))
        assertEquals(10_000, backoff.delayMs(4))
        assertEquals(10_000, backoff.delayMs(1_000_000))
        assertEquals(1_000, backoff.delayMs(-5))
    }
}

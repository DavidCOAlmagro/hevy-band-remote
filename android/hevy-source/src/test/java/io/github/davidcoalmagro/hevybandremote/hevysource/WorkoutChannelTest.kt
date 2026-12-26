package io.github.davidcoalmagro.hevybandremote.hevysource

import io.github.davidcoalmagro.hevybandremote.bandlink.Cancelable
import io.github.davidcoalmagro.hevybandremote.bandlink.ChannelStatus
import io.github.davidcoalmagro.hevybandremote.bandlink.SimulatedBandLink
import io.github.davidcoalmagro.hevybandremote.core.DecodeResult
import io.github.davidcoalmagro.hevybandremote.core.ProtocolMessage
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The channel follows the workout: opens with it, closes after it, and survives cuts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WorkoutChannelTest {
    private val set = checkNotNull(fixtureWorkout("weighted-set"))

    private class Job(val dueAt: Long, val run: () -> Unit) : Cancelable {
        var cancelled = false
        override fun cancel() {
            cancelled = true
        }
    }

    private var uptime = 0L
    private val jobs = mutableListOf<Job>()
    private var scheduledForChannel = 0
    private var current: CurrentWorkout? = null
    private val link = SimulatedBandLink()
    private val executor = ManualActionExecutor(
        readCurrent = { current },
        monotonicMillis = { uptime },
        wallTime = { Instant.EPOCH.plusMillis(uptime) },
        schedule = { delay, run -> jobs.add(Job(uptime + delay, run)) },
    )
    private val channel = WorkoutChannel(
        link, executor, { uptime },
        { delay, run -> scheduledForChannel++; Job(uptime + delay, run).also { jobs.add(it) } },
    )

    private fun pending() = jobs.count { !it.cancelled }

    private fun advance(ms: Long) {
        val deadline = uptime + ms
        while (true) {
            val next = jobs.filter { !it.cancelled }.minByOrNull { it.dueAt } ?: break
            if (next.dueAt > deadline) break
            jobs.remove(next)
            uptime = next.dueAt
            next.run()
        }
        uptime = deadline
    }

    private fun showWorkout() {
        val reading = set.copy(postedAtMillis = uptime + 1)
        current = CurrentWorkout(reading) { }
        executor.observeUpdate(reading.postedAtMillis, reading)
    }

    private fun hideWorkout() {
        current = null
        executor.observe(null)
    }

    private fun decoded() = link.sent.map { (ProtocolCodecHolder.decode(it) as DecodeResult.Valid).message }

    @Test
    fun withNoWorkoutItDoesNoWork() {
        channel.attach()
        advance(10 * 60_000)
        assertEquals(ChannelStatus.IDLE, channel.status)
        assertEquals(0, link.opens)
        assertEquals(0, scheduledForChannel)
    }

    @Test
    fun opensWithTheWorkoutAndAnswersTheBand() {
        channel.attach()
        showWorkout()
        assertEquals(ChannelStatus.CONNECTED, channel.status)
        link.receive("""{"v":1,"t":"hello","id":"w-1"}""".toByteArray())
        val welcome = decoded().single() as ProtocolMessage.Welcome
        assertEquals("w-1", welcome.ref)
    }

    @Test
    fun closesOnlyAfterTheGraceTimeOnceTheWorkoutIsGone() {
        channel.attach()
        showWorkout()
        hideWorkout()
        advance(29_999)
        assertTrue(link.isOpen)
        advance(1)
        assertEquals(ChannelStatus.IDLE, channel.status)
        assertTrue(!link.isOpen)
        assertEquals(0, pending())
    }

    @Test
    fun aFlickerOfTheNotificationDoesNotCutTheLink() {
        channel.attach()
        showWorkout()
        hideWorkout()
        advance(10_000)
        showWorkout()
        advance(60_000)
        assertEquals(ChannelStatus.CONNECTED, channel.status)
        assertEquals(1, link.opens)
        assertEquals(0, link.closes)
    }

    @Test
    fun twentyCutsDuringAWorkoutGiveTwentyReconnectionsAndNewSessions() {
        channel.attach()
        showWorkout()
        link.receive("""{"v":1,"t":"hello","id":"w-1"}""".toByteArray())
        val sessions = mutableSetOf((decoded().last() as ProtocolMessage.Welcome).sid)
        repeat(20) { cut ->
            link.drop()
            advance(1_000)
            assertEquals(ChannelStatus.CONNECTED, channel.status)
            assertEquals(cut + 2, link.opens)
            link.receive("""{"v":1,"t":"hello","id":"w-${cut + 2}"}""".toByteArray())
            sessions += (decoded().last() as ProtocolMessage.Welcome).sid
        }
        assertEquals(21, sessions.size)
    }

    @Test
    fun aChangeLostDuringACutIsSentAgainWhenTheLinkReturns() {
        channel.attach()
        showWorkout()
        link.receive("""{"v":1,"t":"hello","id":"w-1"}""".toByteArray())
        link.drop()
        val before = link.sent.size
        advance(1_000)
        assertTrue(decoded().drop(before).any { it is ProtocolMessage.State })
    }

    @Test
    fun detachStopsEverythingAndIsRepeatable() {
        channel.attach()
        channel.attach()
        showWorkout()
        hideWorkout()
        channel.detach()
        channel.detach()
        assertEquals(ChannelStatus.IDLE, channel.status)
        assertEquals(0, pending())
        showWorkout()
        assertEquals(ChannelStatus.IDLE, channel.status)
        assertNotEquals(0, link.closes)
    }
}

private object ProtocolCodecHolder {
    fun decode(bytes: ByteArray) = io.github.davidcoalmagro.hevybandremote.core.ProtocolCodec.decode(bytes)
}

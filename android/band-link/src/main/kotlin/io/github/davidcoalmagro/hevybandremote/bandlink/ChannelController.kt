package io.github.davidcoalmagro.hevybandremote.bandlink

fun interface Cancelable {
    fun cancel()
}

enum class ChannelStatus {
    /** No workout: nothing is open and nothing is scheduled. */
    IDLE,

    /** Waiting for the band to answer. */
    CONNECTING,

    CONNECTED,

    /** The link dropped or failed. A new attempt is scheduled. */
    WAITING,
}

/** Waits 1 s, 2 s, 4 s, 8 s and then 10 s between attempts, so a band back in range is found quickly. */
class Backoff(private val initialMs: Long = 1_000, private val maxMs: Long = 10_000) {
    fun delayMs(attempt: Int): Long = minOf(maxMs, initialMs shl attempt.coerceIn(0, 20))
}

/**
 * Keeps one link alive only while a workout lasts. [start] opens it; if it drops, fails to open or
 * never answers, it tries again with a growing wait. [stop] closes it and leaves no timer behind.
 * Call everything from the main thread.
 */
class ChannelController(
    private val link: BandLink,
    private val schedule: (delayMs: Long, run: () -> Unit) -> Cancelable,
    private val onPayload: (ByteArray) -> Unit,
    private val onStatus: (ChannelStatus) -> Unit = {},
    private val backoff: Backoff = Backoff(),
    private val connectTimeoutMs: Long = 20_000,
) {
    var status = ChannelStatus.IDLE
        private set

    private var attempt = 0
    private var generation = 0
    private var retry: Cancelable? = null
    private var timeout: Cancelable? = null

    fun start() {
        if (status == ChannelStatus.IDLE) connect()
    }

    fun stop() {
        generation++
        cancelTimers()
        attempt = 0
        if (status == ChannelStatus.IDLE) return
        closeQuietly()
        change(ChannelStatus.IDLE)
    }

    /** False when the band is not connected or the transport refused the payload. */
    fun send(payload: ByteArray): Boolean = status == ChannelStatus.CONNECTED &&
        try {
            link.send(payload)
        } catch (_: RuntimeException) {
            false
        }

    private fun connect() {
        val mine = ++generation
        change(ChannelStatus.CONNECTING)
        val listener = object : BandLink.Listener {
            override fun onState(state: LinkState) {
                if (mine == generation) handle(state)
            }

            override fun onMessage(payload: ByteArray) {
                if (mine == generation) onPayload(payload)
            }
        }
        try {
            link.open(listener)
        } catch (_: RuntimeException) {
            if (mine == generation) fail()
            return
        }
        if (mine == generation && status == ChannelStatus.CONNECTING) {
            timeout = schedule(connectTimeoutMs) { if (mine == generation && status == ChannelStatus.CONNECTING) fail() }
        }
    }

    private fun handle(state: LinkState) {
        when (state) {
            LinkState.CONNECTED -> {
                timeout?.cancel()
                timeout = null
                attempt = 0
                change(ChannelStatus.CONNECTED)
            }
            LinkState.DISCONNECTED -> fail()
        }
    }

    private fun fail() {
        generation++ // anything the old link still says is ignored
        cancelTimers()
        closeQuietly()
        change(ChannelStatus.WAITING)
        retry = schedule(backoff.delayMs(attempt++)) {
            retry = null
            if (status == ChannelStatus.WAITING) connect()
        }
    }

    private fun closeQuietly() {
        try {
            link.close()
        } catch (_: RuntimeException) {
            // Closing must never stop the retry.
        }
    }

    private fun cancelTimers() {
        retry?.cancel()
        retry = null
        timeout?.cancel()
        timeout = null
    }

    private fun change(next: ChannelStatus) {
        if (status == next) return
        status = next
        onStatus(next)
    }
}

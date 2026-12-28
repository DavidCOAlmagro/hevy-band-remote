package io.github.davidcoalmagro.hevybandremote.bandlink

import org.json.JSONException
import org.json.JSONObject

// Private adapter (ADR-0002): needs the Notify AAR through WearableTransport.kt, so it is NOT
// built by the repository or CI. Copy it into the private app next to WearableTransport.kt.

/** The few Wearable calls the link needs. [WearableTransport] is the real one; tests use a fake. */
interface NotifyTransport {
    /** Called when Notify itself stops. The receiver is lost and has to be added again. */
    var onServiceLost: () -> Unit

    /** Calls [onResult] with the ids of the connected bands, or null if the query failed. */
    fun connectedNodeIds(onResult: (List<String>?) -> Unit)

    /** Starts receiving from [nodeId]. Exactly one of [onReady] or [onError] is called. */
    fun addReceiver(
        nodeId: String,
        onBytes: (ByteArray) -> Unit,
        onReady: () -> Unit,
        onError: () -> Unit,
    )

    fun removeReceiver(nodeId: String)

    fun send(nodeId: String, bytes: ByteArray)

    /** Forgets the connection with Notify and everything queued in it. The next call starts a new one. */
    fun reset()
}

/**
 * Implements [BandLink] over Notify. It only moves the protocol JSON; the rules live in
 * [ChannelController]. Exactly one band must be connected, as in NotifyBridge.kt.
 *
 * The band cannot send (error 1006) until the phone has sent something to the open page, as seen
 * in the physical test of 2026-12-02. So while the band is silent this link sends [WAKE] every
 * [WAKE_EVERY_MS]; wearable/src/common/workout-screen.js answers it with a new hello.
 */
class NotifyBandLink(
    private val transport: NotifyTransport,
    /** Runs a block on the main thread. In the app: `{ block -> handler.post { block() } }`. */
    private val onMain: (() -> Unit) -> Unit,
    private val schedule: (delayMs: Long, run: () -> Unit) -> Cancelable,
) : BandLink {
    @Volatile private var listener: BandLink.Listener? = null // onServiceLost may read it from another thread
    private var nodeId: String? = null
    private var wake: Cancelable? = null
    private var silentTurns = 0
    private var failedQueries = 0

    /** True from [open] until Notify says anything, good or bad. A stuck client never does. */
    private var unanswered = false

    init {
        transport.onServiceLost = {
            val lost = listener
            onMain {
                transport.reset()
                if (lost != null && lost === listener) {
                    nodeId = null // the receiver died with Notify: removing it would only wake the client again
                    lost.onState(LinkState.DISCONNECTED)
                }
            }
        }
    }

    override fun open(listener: BandLink.Listener) {
        this.listener = listener
        unanswered = true
        transport.connectedNodeIds { ids ->
            onMain {
                if (this.listener !== listener) return@onMain // closed or reopened meanwhile
                val id = ids?.singleOrNull()
                if (id == null) {
                    unanswered = false
                    listener.onState(LinkState.DISCONNECTED)
                    return@onMain
                }
                nodeId = id
                try {
                    transport.addReceiver(
                        id,
                        onBytes = { bytes -> onMain { deliver(listener, bytes) } },
                        onReady = {
                            onMain {
                                if (this.listener === listener) {
                                    unanswered = false
                                    silentTurns = SILENT_TURNS
                                    failedQueries = 0
                                    listener.onState(LinkState.CONNECTED)
                                    wakeWhileSilent(id, listener)
                                }
                            }
                        },
                        onError = {
                            onMain {
                                if (this.listener === listener) {
                                    unanswered = false
                                    listener.onState(LinkState.DISCONNECTED)
                                }
                            }
                        },
                    )
                } catch (_: RuntimeException) {
                    listener.onState(LinkState.DISCONNECTED) // this runs later than open(), so nobody else catches it
                }
            }
        }
    }

    override fun close() {
        val id = nodeId
        listener = null
        nodeId = null
        wake?.cancel()
        wake = null
        try {
            id?.let { transport.removeReceiver(it) }
        } finally {
            if (unanswered) transport.reset()
            unanswered = false
        }
    }

    override fun send(payload: ByteArray): Boolean {
        val id = nodeId ?: return false
        // shortcut: a failed send is only noticed as a missing ACK (5 s in the band) or by the check of wakeWhileSilent. Upgrade if the physical test shows slow recovery.
        transport.send(id, payload)
        return true
    }

    // shortcut: it also runs while the band page is closed, one tiny message each time. Slow it down if #45 shows it costs battery.
    // While the band is silent it also looks whether it is still there: Notify does not tell when the
    // Bluetooth link is cut, and the app would go on saying that the band is connected.
    private fun wakeWhileSilent(id: String, target: BandLink.Listener) {
        if (listener !== target) return
        wake = schedule(WAKE_EVERY_MS) { wakeWhileSilent(id, target) }
        if (++silentTurns < SILENT_TURNS) return
        try {
            transport.connectedNodeIds { ids -> onMain { if (listener === target) call(id, ids, target) } }
        } catch (_: RuntimeException) {
            target.onState(LinkState.DISCONNECTED)
        }
    }

    /** [ids] is null if the query failed. Once says nothing about the band; several times in a row, Notify is not well. */
    private fun call(id: String, ids: List<String>?, target: BandLink.Listener) {
        failedQueries = if (ids == null) failedQueries + 1 else 0
        val present = if (ids == null) failedQueries < MAX_FAILED_QUERIES else id in ids
        val sent = try {
            if (present) transport.send(id, WAKE.toByteArray(Charsets.UTF_8))
            present
        } catch (_: RuntimeException) {
            false
        }
        if (!sent) target.onState(LinkState.DISCONNECTED)
    }

    private fun deliver(target: BandLink.Listener, bytes: ByteArray) {
        if (listener !== target) return
        silentTurns = 0
        unwrap(bytes)?.let { target.onMessage(it) }
    }

    /** Notify wraps the band's text as {"str": "<json>"}. Returns the inner bytes, or null if it is not that. */
    private fun unwrap(bytes: ByteArray): ByteArray? = try {
        (JSONObject(String(bytes, Charsets.UTF_8)).get("str") as? String)?.toByteArray(Charsets.UTF_8)
    } catch (_: JSONException) {
        null
    }

    companion object {
        const val WAKE = "hevy-notify-probe-v1"
        const val WAKE_EVERY_MS = 5_000L

        /** An open page pings every 15 s, so 20 s without a word means that it is closed or waiting. */
        private const val SILENT_TURNS = 4
        private const val MAX_FAILED_QUERIES = 3
    }
}

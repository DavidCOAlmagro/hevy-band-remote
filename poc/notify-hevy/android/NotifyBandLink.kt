package io.github.davidcoalmagro.hevybandremote.bandlink

import org.json.JSONException
import org.json.JSONObject

// Private adapter (ADR-0002): needs the Notify AAR through WearableTransport.kt, so it is NOT
// built by the repository or CI. Copy it into the private app next to WearableTransport.kt.

/** The few Wearable calls the link needs. [WearableTransport] is the real one; tests use a fake. */
interface NotifyTransport {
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
}

/**
 * Implements [BandLink] over Notify. It only moves the protocol JSON; the rules live in
 * [ChannelController]. Exactly one band must be connected, as in NotifyBridge.kt.
 */
class NotifyBandLink(
    private val transport: NotifyTransport,
    /** Runs a block on the main thread. In the app: `{ block -> handler.post { block() } }`. */
    private val onMain: (() -> Unit) -> Unit,
) : BandLink {
    private var listener: BandLink.Listener? = null
    private var nodeId: String? = null

    override fun open(listener: BandLink.Listener) {
        this.listener = listener
        transport.connectedNodeIds { ids ->
            onMain {
                if (this.listener !== listener) return@onMain // closed or reopened meanwhile
                val id = ids?.singleOrNull()
                if (id == null) {
                    listener.onState(LinkState.DISCONNECTED)
                    return@onMain
                }
                nodeId = id
                transport.addReceiver(
                    id,
                    onBytes = { bytes -> onMain { deliver(listener, bytes) } },
                    onReady = { onMain { if (this.listener === listener) listener.onState(LinkState.CONNECTED) } },
                    onError = { onMain { if (this.listener === listener) listener.onState(LinkState.DISCONNECTED) } },
                )
            }
        }
    }

    override fun close() {
        val id = nodeId
        listener = null
        nodeId = null
        id?.let { transport.removeReceiver(it) }
    }

    override fun send(payload: ByteArray): Boolean {
        val id = nodeId ?: return false
        // shortcut: a failed send is only noticed as a missing ACK (5 s in the protocol client). Upgrade if the physical test shows slow recovery.
        transport.send(id, payload)
        return true
    }

    private fun deliver(target: BandLink.Listener, bytes: ByteArray) {
        if (listener !== target) return
        unwrap(bytes)?.let { target.onMessage(it) }
    }

    /** Notify wraps the band's text as {"str": "<json>"}. Returns the inner bytes, or null if it is not that. */
    private fun unwrap(bytes: ByteArray): ByteArray? = try {
        (JSONObject(String(bytes, Charsets.UTF_8)).get("str") as? String)?.toByteArray(Charsets.UTF_8)
    } catch (_: JSONException) {
        null
    }
}

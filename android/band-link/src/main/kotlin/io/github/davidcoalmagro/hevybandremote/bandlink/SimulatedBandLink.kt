package io.github.davidcoalmagro.hevybandremote.bandlink

/** A link with no band, for tests and development. Nothing leaves the process. */
class SimulatedBandLink(
    /** Report CONNECTED as soon as [open] is called. */
    var connectOnOpen: Boolean = true,
) : BandLink {
    private var listener: BandLink.Listener? = null

    /** While true, [open] throws as if the transport were not ready. */
    var refuseOpen = false
    var opens = 0
        private set
    var closes = 0
        private set
    val sent = mutableListOf<ByteArray>()
    val isOpen get() = listener != null

    override fun open(listener: BandLink.Listener) {
        opens++
        if (refuseOpen) throw IllegalStateException("transport not available")
        this.listener = listener
        if (connectOnOpen) listener.onState(LinkState.CONNECTED)
    }

    override fun close() {
        closes++
        listener = null
    }

    override fun send(payload: ByteArray): Boolean {
        if (listener == null) return false
        sent += payload
        return true
    }

    /** The band becomes reachable. */
    fun connect() = listener?.onState(LinkState.CONNECTED)

    /** The band goes out of reach. */
    fun drop() = listener?.onState(LinkState.DISCONNECTED)

    /** The band sends something. */
    fun receive(payload: ByteArray) = listener?.onMessage(payload)
}

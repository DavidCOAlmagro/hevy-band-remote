package io.github.davidcoalmagro.hevybandremote.bandlink

enum class LinkState { DISCONNECTED, CONNECTED }

/**
 * The only thing the app knows about the way it talks to the band. It moves bytes and reports
 * whether the band is reachable. It does not read or interpret messages.
 *
 * Every call and every callback happens on the main thread. An implementation that gets events
 * on another thread must post them to the main thread first.
 */
interface BandLink {
    interface Listener {
        fun onState(state: LinkState)

        fun onMessage(payload: ByteArray)
    }

    /**
     * Registers the listener and starts connecting. It may throw if the transport is not available
     * yet; the [ChannelController] then waits and calls it again. It reports [LinkState.CONNECTED]
     * when the band can be reached and [LinkState.DISCONNECTED] when it can no longer be.
     */
    fun open(listener: Listener)

    /** Stops listening and releases everything [open] took. Calling it twice is harmless. */
    fun close()

    /** True only if the payload was handed to the transport. Never blocks. */
    fun send(payload: ByteArray): Boolean
}

package io.github.davidcoalmagro.hevybandremote.hevysource

import io.github.davidcoalmagro.hevybandremote.bandlink.BandLink
import io.github.davidcoalmagro.hevybandremote.bandlink.Cancelable
import io.github.davidcoalmagro.hevybandremote.bandlink.ChannelController
import io.github.davidcoalmagro.hevybandremote.bandlink.ChannelStatus

/**
 * Joins the Hevy side and the band link, and ties the link to the workout: it opens when Hevy
 * shows a workout notification and closes [graceMs] after the notification is gone, so a short
 * flicker does not cut the Bluetooth link. With no workout it does no work at all.
 * Call everything from the main thread.
 */
class WorkoutChannel(
    private val link: BandLink,
    private val executor: ManualActionExecutor,
    private val nowMs: () -> Long,
    private val schedule: (delayMs: Long, run: () -> Unit) -> Cancelable,
    private val onStatus: (ChannelStatus) -> Unit = {},
    private val graceMs: Long = 30_000,
) {
    private lateinit var controller: ChannelController
    private val coordinator = HevyPhoneCoordinator(executor, nowMs, send = { controller.send(it) })
    private var pendingStop: Cancelable? = null
    private var attached = false
    private val observer: (ManualActionScreen) -> Unit = ::onScreen

    init {
        controller = ChannelController(link, schedule, coordinator::receive, { status ->
            onStatus(status)
            if (status == ChannelStatus.CONNECTED) coordinator.resend()
        })
    }

    val status: ChannelStatus get() = controller.status

    fun attach() {
        if (attached) return
        attached = true
        coordinator.start()
        executor.subscribe(observer)
    }

    fun detach() {
        if (!attached) return
        attached = false
        executor.unsubscribe(observer)
        coordinator.stop()
        pendingStop?.cancel()
        pendingStop = null
        controller.stop()
    }

    private fun onScreen(screen: ManualActionScreen) {
        if (screen.target != null || screen.unknownFormat) {
            pendingStop?.cancel()
            pendingStop = null
            controller.start()
        } else if (pendingStop == null && controller.status != ChannelStatus.IDLE) {
            pendingStop = schedule(graceMs) {
                pendingStop = null
                controller.stop()
            }
        }
    }
}

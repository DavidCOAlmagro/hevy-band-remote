package io.github.davidcoalmagro.hevybandremote

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.davidcoalmagro.hevybandremote.bandlink.BandLink
import io.github.davidcoalmagro.hevybandremote.bandlink.Cancelable
import io.github.davidcoalmagro.hevybandremote.bandlink.ChannelStatus
import io.github.davidcoalmagro.hevybandremote.hevysource.HevyNotificationListenerService
import io.github.davidcoalmagro.hevybandremote.hevysource.WorkoutChannel

/**
 * Holds the band channel for the whole process. It only wires things together: the rules live in
 * `band-link` and `hevy-source`.
 *
 * This repository has no real [BandLink]: the Xiaomi adapter needs a library that cannot be
 * published (ADR-0002). A build that has one sets [linkFactory] before [HevyRemoteApplication]
 * starts, for example from its own subclass of the application. Without it the app only shows
 * that there is no channel.
 */
object BandChannel {
    var linkFactory: (() -> BandLink)? = null

    /** Null when this build has no link at all. */
    var status: ChannelStatus? = null
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val observers = mutableSetOf<(ChannelStatus?) -> Unit>()
    private var channel: WorkoutChannel? = null

    fun start() {
        if (channel != null) return
        val link = linkFactory?.invoke() ?: return
        channel = WorkoutChannel(
            link = link,
            executor = HevyNotificationListenerService.manualActions,
            nowMs = SystemClock::elapsedRealtime,
            schedule = { delay, run ->
                val job = Runnable(run)
                handler.postDelayed(job, delay)
                Cancelable { handler.removeCallbacks(job) }
            },
            onStatus = ::publish,
        ).also {
            publish(it.status)
            it.attach()
        }
    }

    /** Calls [observer] now and on every change. Returns what to call to stop. */
    fun observe(observer: (ChannelStatus?) -> Unit): () -> Unit {
        observers += observer
        observer(status)
        return { observers -= observer }
    }

    private fun publish(next: ChannelStatus) {
        status = next
        observers.toList().forEach { it(next) }
    }
}

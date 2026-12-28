package io.github.davidcoalmagro.hevybandremote

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.github.davidcoalmagro.hevybandremote.bandlink.Cancelable
import io.github.davidcoalmagro.hevybandremote.bandlink.NotifyBandLink
import io.github.davidcoalmagro.hevybandremote.bandlink.RestEnd
import io.github.davidcoalmagro.hevybandremote.bandlink.WearableTransport
import io.github.davidcoalmagro.hevybandremote.bandlink.WorkoutStart
import io.github.davidcoalmagro.hevybandremote.hevysource.HevyNotificationListenerService

// Private build only. The manifest of the private copy points android:name here, so the link is
// set BEFORE the super call starts BandChannel. The public app keeps HevyRemoteApplication.
class PrivateHevyApplication : HevyRemoteApplication() {
    override fun onCreate() {
        val main = Handler(Looper.getMainLooper())
        val transport = WearableTransport(this)
        BandChannel.linkFactory = {
            NotifyBandLink(
                transport,
                onMain = { block -> main.post { block() } },
                schedule = { delay, run ->
                    val job = Runnable(run)
                    main.postDelayed(job, delay)
                    Cancelable { main.removeCallbacks(job) }
                },
            )
        }
        super.onCreate()
        // It comes from the phone, because the band stops its own app when the screen goes off (#48).
        val rest = RestEnd(SystemClock::elapsedRealtime) { transport.notice("Hevy Remote", "Descanso terminado") }
        // The app is far down in the menu of the band, so each workout opens it.
        val start = WorkoutStart(SystemClock::elapsedRealtime, transport::openBandApp)
        BandChannel.observe {
            Log.i("HevyRemote", "band: $it")
            start.onStatus(it)
        }
        var workout: Boolean? = null
        HevyNotificationListenerService.manualActions.subscribe {
            rest.onScreen(it.remainingSeconds, it.target != null)
            val present = it.target != null || it.unknownFormat
            if (present != workout) Log.i("HevyRemote", "workout: $present")
            workout = present
            start.onWorkout(present)
        }
    }
}

package io.github.davidcoalmagro.hevybandremote

import android.os.Handler
import android.os.Looper
import io.github.davidcoalmagro.hevybandremote.bandlink.Cancelable
import io.github.davidcoalmagro.hevybandremote.bandlink.NotifyBandLink
import io.github.davidcoalmagro.hevybandremote.bandlink.WearableTransport

// Private build only. The manifest of the private copy points android:name here, so the link is
// set BEFORE the super call starts BandChannel. The public app keeps HevyRemoteApplication.
class PrivateHevyApplication : HevyRemoteApplication() {
    override fun onCreate() {
        val main = Handler(Looper.getMainLooper())
        BandChannel.linkFactory = {
            NotifyBandLink(
                WearableTransport(this),
                onMain = { block -> main.post { block() } },
                schedule = { delay, run ->
                    val job = Runnable(run)
                    main.postDelayed(job, delay)
                    Cancelable { main.removeCallbacks(job) }
                },
            )
        }
        super.onCreate()
    }
}

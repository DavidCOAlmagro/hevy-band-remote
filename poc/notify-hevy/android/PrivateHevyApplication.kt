package io.github.davidcoalmagro.hevybandremote

import android.os.Handler
import android.os.Looper
import io.github.davidcoalmagro.hevybandremote.bandlink.NotifyBandLink
import io.github.davidcoalmagro.hevybandremote.bandlink.WearableTransport

// Private build only. The manifest of the private copy points android:name here, so the link is
// set BEFORE the super call starts BandChannel. The public app keeps HevyRemoteApplication.
class PrivateHevyApplication : HevyRemoteApplication() {
    override fun onCreate() {
        val main = Handler(Looper.getMainLooper())
        BandChannel.linkFactory = { NotifyBandLink(WearableTransport(this)) { block -> main.post { block() } } }
        super.onCreate()
    }
}

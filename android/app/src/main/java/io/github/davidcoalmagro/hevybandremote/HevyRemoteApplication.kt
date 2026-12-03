package io.github.davidcoalmagro.hevybandremote

import android.app.Application

/** Starts the band channel with the process. With no workout it opens nothing and does no work. */
open class HevyRemoteApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        BandChannel.start()
    }
}

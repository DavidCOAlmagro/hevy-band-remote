package io.github.davidcoalmagro.hevybandremote

import java.io.IOException
import java.io.OutputStream

internal fun writeCaptureJson(json: String, openDestination: () -> OutputStream?) {
    val stream = openDestination() ?: throw IOException("Could not open export destination")
    stream.bufferedWriter(Charsets.UTF_8).use { it.write(json) }
}

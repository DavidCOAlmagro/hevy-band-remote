package io.github.davidcoalmagro.hevybandremote

import org.junit.Assert.assertArrayEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CaptureExportTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun writesTheCapturedJsonUnchangedAsUtf8() {
        val capturedJson =
            """[{"event":"published","observedAt":"2026-01-01T10:00:00Z","extras":{"text":"Sesión sintética"}}]"""
        val file = folder.root.resolve("captures.json")

        writeCaptureJson(capturedJson) { file.outputStream() }

        assertArrayEquals(capturedJson.toByteArray(Charsets.UTF_8), file.readBytes())
    }
}

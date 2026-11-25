package io.github.davidcoalmagro.hevybandremote.hevysource

import android.app.Notification
import java.time.Instant
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationCaptureTest {
    @Test
    fun otherPackagesNeverReadNotificationOrExtras() {
        val capture = NotificationCapture()
        var notificationReads = 0
        var extrasReads = 0

        for (packageName in listOf("com.hevy.x", "com.hevyy", "")) {
            for (removed in listOf(false, true)) {
                withHevyNotification(packageName) {
                    notificationReads++
                    capture.record("synthetic-key", removed) {
                        extrasReads++
                        NotificationSnapshot(flags = 0)
                    }
                }
            }
        }

        assertEquals(0, notificationReads)
        assertEquals(0, extrasReads)
        assertEquals(0, JSONArray(capture.snapshotJson()).length())
    }

    @Test
    fun dumpsHevyGroupNotificationAsValidJson() {
        val capture = NotificationCapture()
        withHevyNotification("com.hevy") {
            capture.record("synthetic-group-key", removed = false) {
                NotificationSnapshot(flags = Notification.FLAG_GROUP_SUMMARY)
            }
        }

        val event = JSONArray(capture.snapshotJson()).getJSONObject(0)
        assertEquals(Notification.FLAG_GROUP_SUMMARY, event.getInt("flags"))
        assertEquals("published", event.getString("event"))
        assertTrue(event.has("extras") && event.isNull("extras"))
    }

    @Test
    fun discardsForeignGroupNotificationBeforeReadingNotificationOrExtras() {
        val capture = NotificationCapture()
        var notificationReads = 0
        var extrasReads = 0

        withHevyNotification("com.hevy.x") {
            notificationReads++
            capture.record("synthetic-foreign-group-key", removed = false) {
                extrasReads++
                NotificationSnapshot(flags = Notification.FLAG_GROUP_SUMMARY)
            }
        }

        assertEquals(0, notificationReads)
        assertEquals(0, extrasReads)
        assertEquals(0, JSONArray(capture.snapshotJson()).length())
    }

    @Test
    fun capturesPublicationChangeRemovalAndRepublicationWithTheirTimes() {
        val start = Instant.parse("2026-01-01T10:00:00Z")
        var nextSecond = 0L
        val capture = NotificationCapture { start.plusSeconds(nextSecond++) }

        listOf(false, false, true, false).forEachIndexed { index, removed ->
            withHevyNotification("com.hevy") {
                capture.record("synthetic-key", removed) { NotificationSnapshot(flags = index) }
            }
        }

        val events = JSONArray(capture.snapshotJson())
        assertEquals(4, events.length())
        listOf("published", "changed", "removed", "published").forEachIndexed { index, event ->
            assertEquals(event, events.getJSONObject(index).getString("event"))
            assertEquals("2026-01-01T10:00:0${index}Z", events.getJSONObject(index).getString("observedAt"))
            assertEquals(index, events.getJSONObject(index).getInt("flags"))
        }
        val removal = events.getJSONObject(2)
        assertTrue(removal.has("extras") && removal.isNull("extras"))
        assertTrue(removal.has("actions") && removal.isNull("actions"))
        assertFalse(capture.snapshotJson().contains("synthetic-key"))
    }

    @Test
    fun dumpParsesWithTypedExtrasAndExplicitlyMissingFields() {
        val capture = NotificationCapture()
        val title = "Synthetic \"title\"\nsecond line"
        val unsupported = Any()

        capture.record("synthetic-key", false) {
            NotificationSnapshot(
                channelId = "synthetic-channel",
                flags = 2,
                template = "synthetic-template",
                whenMillis = 1234,
                showChronometer = true,
                countDown = false,
                extras = linkedMapOf(
                    "text" to title,
                    "number" to 12,
                    "items" to arrayOf(true, null),
                    "opaque" to unsupported,
                    "nonFinite" to Double.NaN,
                ),
                actions = listOf(
                    CapturedAction(title, true, "broadcast"),
                    CapturedAction(null, false, "unknown"),
                    CapturedAction("Unavailable", false, null),
                ),
            )
        }

        val event = JSONArray(capture.snapshotJson()).getJSONObject(0)
        assertEquals("synthetic-channel", event.getString("channelId"))
        assertTrue(event.has("category") && event.isNull("category"))
        assertEquals(2, event.getInt("flags"))
        assertEquals("synthetic-template", event.getString("template"))
        val chronometer = event.getJSONObject("chronometer")
        assertEquals(1234L, chronometer.getLong("whenMillis"))
        assertTrue(chronometer.getBoolean("showChronometer"))
        assertFalse(chronometer.getBoolean("countDown"))

        val extras = event.getJSONObject("extras").getJSONObject("value")
        val text = extras.getJSONObject("text")
        assertEquals("java.lang.String", text.getString("type"))
        assertEquals(title, text.getString("value"))
        val number = extras.getJSONObject("number")
        assertEquals("java.lang.Integer", number.getString("type"))
        assertEquals(12, number.getInt("value"))
        val items = extras.getJSONObject("items").getJSONArray("value")
        assertTrue(items.getJSONObject(0).getBoolean("value"))
        assertTrue(items.getJSONObject(1).isNull("value"))
        val opaque = extras.getJSONObject("opaque")
        assertEquals("java.lang.Object", opaque.getString("type"))
        assertEquals("unsupported", opaque.getString("status"))
        assertFalse(opaque.has("value"))
        assertEquals("nonFinite", extras.getJSONObject("nonFinite").getString("status"))

        val actions = event.getJSONArray("actions")
        assertEquals(title, actions.getJSONObject(0).getString("title"))
        assertTrue(actions.getJSONObject(0).getBoolean("isAuthenticationRequired"))
        assertEquals("broadcast", actions.getJSONObject(0).getString("pendingIntentType"))
        assertEquals("unknown", actions.getJSONObject(1).getString("pendingIntentType"))
        assertTrue(actions.getJSONObject(2).isNull("pendingIntentType"))
    }

    @Test
    fun evictsOldEventsWithoutLosingTrackOfActiveNotifications() {
        val capture = NotificationCapture()
        repeat(33) { index ->
            capture.record("synthetic-$index", false) { NotificationSnapshot(flags = index) }
        }
        capture.record("synthetic-0", false) { NotificationSnapshot(flags = 0) }

        val events = JSONArray(capture.snapshotJson())
        assertEquals(32, events.length())
        assertEquals(2, events.getJSONObject(0).getInt("flags"))
        assertEquals("changed", events.getJSONObject(31).getString("event"))
    }

    @Test
    fun clearEmptiesTheBufferWhileContinuingToTrackActiveNotifications() {
        val capture = NotificationCapture()
        capture.record("synthetic-active", false) { NotificationSnapshot(flags = 1) }
        capture.record("synthetic-other", false) { NotificationSnapshot(flags = 2) }
        assertEquals(2, JSONArray(capture.snapshotJson()).length())

        capture.clearCaptures()

        assertEquals("[]", capture.snapshotJson())
        capture.record("synthetic-active", false) { NotificationSnapshot(flags = 3) }
        val events = JSONArray(capture.snapshotJson())
        assertEquals(1, events.length())
        assertEquals("changed", events.getJSONObject(0).getString("event"))
    }

    @Test
    fun boundsLargeExtrasAndMarksTruncation() {
        val capture = NotificationCapture()
        capture.record("synthetic-key", false) {
            NotificationSnapshot(
                flags = 0,
                extras = linkedMapOf("text" to "x".repeat(2_000), "array" to IntArray(1_000)),
            )
        }

        val extras = JSONArray(capture.snapshotJson()).getJSONObject(0)
            .getJSONObject("extras").getJSONObject("value")
        val text = extras.getJSONObject("text")
        assertEquals("truncated", text.getString("status"))
        assertEquals(1024, text.getString("value").length)
        val array = extras.getJSONObject("array")
        assertEquals("truncated", array.getString("status"))
        assertEquals(253, array.getJSONArray("value").length())
    }

    @Test
    fun representsMissingExtrasAsJsonNull() {
        val capture = NotificationCapture()
        capture.record("synthetic-key", removed = false) { NotificationSnapshot(flags = 0, extras = null) }

        val event = JSONArray(capture.snapshotJson()).getJSONObject(0)
        assertTrue(event.has("extras"))
        assertTrue(event.isNull("extras"))
    }

    @Test
    fun truncatesExtrasAtTheNodeLimitWithoutThrowing() {
        val capture = NotificationCapture()
        val hugeExtras = (0 until 400).associate { "key-$it" to it }
        capture.record("synthetic-key", removed = false) {
            NotificationSnapshot(flags = 0, extras = hugeExtras)
        }

        val extras = JSONArray(capture.snapshotJson()).getJSONObject(0)
            .getJSONObject("extras")
        assertEquals("truncated", extras.getString("status"))
        assertEquals(255, extras.getJSONObject("value").length())
    }
}

package io.github.davidcoalmagro.hevybandremote.hevysource

import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

internal inline fun withHevyNotification(packageName: String, capture: () -> Unit) {
    if (packageName != HEVY_PACKAGE) return
    capture()
}

internal class NotificationCapture(private val now: () -> Instant = Instant::now) {
    private val activeKeys = mutableSetOf<String>()
    private val events = ArrayDeque<JSONObject>()

    @Synchronized
    fun record(key: String, removed: Boolean, read: () -> NotificationSnapshot): NotificationSnapshot {
        val observedAt = now()
        val snapshot = read()
        val event = when {
            removed -> {
                activeKeys.remove(key)
                "removed"
            }
            activeKeys.add(key) -> "published"
            else -> "changed"
        }
        if (events.size == 32) events.removeFirst()
        events.addLast(snapshot.toJson().put("event", event).put("observedAt", observedAt.toString()))
        return snapshot
    }

    @Synchronized
    fun snapshotJson(): String = JSONArray(events).toString()

    @Synchronized
    fun clearCaptures() {
        events.clear()
    }

    @Synchronized
    fun resetActiveNotifications() {
        activeKeys.clear()
    }
}

internal data class NotificationSnapshot(
    val channelId: String? = null,
    val category: String? = null,
    val flags: Int,
    val template: String? = null,
    val whenMillis: Long? = null,
    val showChronometer: Boolean? = null,
    val countDown: Boolean? = null,
    val extras: Any? = null,
    val actions: List<CapturedAction?>? = null,
    val remoteViews: JSONObject? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("channelId", channelId ?: JSONObject.NULL)
        .put("category", category ?: JSONObject.NULL)
        .put("flags", flags)
        .put("template", template?.take(MAX_TEXT_LENGTH) ?: JSONObject.NULL)
        .put(
            "chronometer",
            JSONObject()
                .put("whenMillis", whenMillis ?: JSONObject.NULL)
                .put("showChronometer", showChronometer ?: JSONObject.NULL)
                .put("countDown", countDown ?: JSONObject.NULL),
        )
        .put("extras", extras?.let { ExtrasJson().encode(it) } ?: JSONObject.NULL)
        .put("actions", actions?.let { JSONArray(it.map { action -> action?.toJson() }) } ?: JSONObject.NULL)
        .put("remoteViews", remoteViews ?: JSONObject.NULL)
}

internal data class CapturedAction(
    val title: CharSequence?,
    val isAuthenticationRequired: Boolean,
    val pendingIntentType: String?,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("title", title?.take(MAX_TEXT_LENGTH)?.toString() ?: JSONObject.NULL)
        .put("isAuthenticationRequired", isAuthenticationRequired)
        .put("pendingIntentType", pendingIntentType ?: JSONObject.NULL)
}

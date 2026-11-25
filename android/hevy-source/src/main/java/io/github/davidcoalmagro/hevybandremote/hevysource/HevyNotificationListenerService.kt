package io.github.davidcoalmagro.hevybandremote.hevysource

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class HevyNotificationListenerService : NotificationListenerService() {
    companion object {
        private val capture = NotificationCapture()

        fun snapshotJson(): String = capture.snapshotJson()

        fun clearCaptures() = capture.clearCaptures()
    }

    // Android delivers listener callbacks on the main thread on all supported SDKs.
    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        withHevyNotification(sbn.packageName) {
            capture.record(sbn.key, removed = false) { sbn.notification.toSnapshot(this) }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap, reason: Int) {
        withHevyNotification(sbn.packageName) {
            capture.record(sbn.key, removed = true) { sbn.notification.toSnapshot(this) }
        }
    }

    override fun onListenerDisconnected() {
        capture.resetActiveNotifications()
    }

    override fun onDestroy() {
        capture.resetActiveNotifications()
        super.onDestroy()
    }
}

internal fun Notification.toSnapshot(context: Context): NotificationSnapshot {
    val payload = extras
    return NotificationSnapshot(
        channelId = channelId,
        category = category,
        flags = flags,
        template = payload?.readExtra(Notification.EXTRA_TEMPLATE) as? String,
        whenMillis = this.`when`,
        showChronometer = payload?.readExtra(Notification.EXTRA_SHOW_CHRONOMETER) as? Boolean,
        countDown = payload?.readExtra(Notification.EXTRA_CHRONOMETER_COUNT_DOWN) as? Boolean,
        extras = payload,
        actions = actions?.map { action ->
            action?.let {
                CapturedAction(it.title, it.isAuthenticationRequired, it.actionIntent?.publicType())
            }
        },
        remoteViews = captureRemoteViews(context),
    )
}

private fun PendingIntent.publicType(): String = when {
    isActivity -> "activity"
    isBroadcast -> "broadcast"
    isForegroundService -> "foregroundService"
    isService -> "service"
    else -> "unknown"
}

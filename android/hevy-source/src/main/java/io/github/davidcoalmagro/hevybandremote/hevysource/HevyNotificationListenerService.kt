package io.github.davidcoalmagro.hevybandremote.hevysource

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.time.Instant

class HevyNotificationListenerService : NotificationListenerService() {
    companion object {
        private val capture = NotificationCapture()
        private var connected: HevyNotificationListenerService? = null
        private val handler = Handler(Looper.getMainLooper())
        val manualActions = ManualActionExecutor(
            readCurrent = { connected?.readCurrentWorkout() },
            monotonicMillis = SystemClock::elapsedRealtime,
            wallTime = Instant::now,
            schedule = { delay, run -> handler.postDelayed({ run() }, delay) },
            hevyPresent = { connected?.hasHevyWorkoutNotification() == true },
        )

        fun snapshotJson(): String = capture.snapshotJson()

        fun clearCaptures() = capture.clearCaptures()
    }

    // Android delivers listener callbacks on the main thread on all supported SDKs.
    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        withHevyNotification(sbn.packageName) {
            val snapshot = capture.record(sbn.key, removed = false) { sbn.notification.toSnapshot(this) }
            if (connected !== this) return
            if (sbn.isHevyWorkout() && manualActions.isTracking(sbn.key)) {
                val reading = sbn.verifiedActions()?.let {
                    readWorkout(sbn.key, snapshot.actions, snapshot.remoteViews?.optJSONObject("bigContentView"), sbn.postTime)
                }
                manualActions.observeUpdate(sbn.postTime, reading)
            } else if (sbn.isHevyWorkout() || manualActions.isTracking(sbn.key)) {
                manualActions.refresh()
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap, reason: Int) {
        withHevyNotification(sbn.packageName) {
            if (connected === this) manualActions.observeRemoval(sbn.key, sbn.postTime)
            capture.record(sbn.key, removed = true) { sbn.notification.toSnapshot(this) }
            if (connected === this && sbn.isHevyWorkout()) manualActions.refresh()
        }
    }

    override fun onListenerConnected() {
        connected = this
        manualActions.refresh()
    }

    override fun onListenerDisconnected() {
        resetNotifications()
    }

    override fun onDestroy() {
        resetNotifications()
        super.onDestroy()
    }

    private fun resetNotifications() {
        capture.resetActiveNotifications()
        if (connected !== this) return
        connected = null
        manualActions.observe(null)
    }

    private fun hasHevyWorkoutNotification(): Boolean = try {
        activeNotifications?.any { it.isHevyWorkout() } == true
    } catch (_: RuntimeException) {
        false
    }

    private fun readCurrentWorkout(): CurrentWorkout? = try {
        activeNotifications?.let { readActiveWorkout(it, this) }
    } catch (_: RuntimeException) {
        null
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
        actions = capturedActions(),
        remoteViews = captureRemoteViews(context),
    )
}

internal fun Notification.capturedActions(): List<CapturedAction?>? = actions?.map { action ->
    action?.let { CapturedAction(it.title, it.isAuthenticationRequired, it.actionIntent?.publicType()) }
}

private fun PendingIntent.publicType(): String = when {
    isActivity -> "activity"
    isBroadcast -> "broadcast"
    isForegroundService -> "foregroundService"
    isService -> "service"
    else -> "unknown"
}

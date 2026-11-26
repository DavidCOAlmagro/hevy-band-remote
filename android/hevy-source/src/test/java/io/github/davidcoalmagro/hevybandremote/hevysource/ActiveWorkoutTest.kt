package io.github.davidcoalmagro.hevybandremote.hevysource

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Process
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@Suppress("DEPRECATION") // Build the public Notification shape received by the listener.
class ActiveWorkoutTest {
    private val application get() = RuntimeEnvironment.getApplication()

    @Test
    fun materializesOnlyTheCurrentVerifiedHevyAction() {
        val intent = pendingIntent(HEVY_PACKAGE)
        val workout = workoutNotification(intent)
        val unrelated = workoutNotification(intent, packageName = "test.other")
        val alarm = workoutNotification(intent, channel = "timer_alarm_channel_id")
        val current = checkNotNull(readActiveWorkout(arrayOf(unrelated, alarm, workout), application))

        assertEquals(setOf(ManualHevyAction.COMPLETE_SET), current.reading.target.actions)
        current.send(ManualHevyAction.COMPLETE_SET)
        assertEquals(listOf("test.COMPLETE"), shadowOf(application).broadcastIntents.map { it.action })
    }

    @Test
    fun rejectsAmbiguousNotificationsAndIntentsFromAnotherCreator() {
        val valid = pendingIntent(HEVY_PACKAGE)
        val foreign = pendingIntent("test.other")
        assertNull(
            readActiveWorkout(arrayOf(workoutNotification(valid), workoutNotification(valid, id = 2)), application),
        )
        assertNull(readActiveWorkout(arrayOf(workoutNotification(foreign)), application))
        assertNull(readActiveWorkout(arrayOf(workoutNotification(valid, packageName = "test.other")), application))
        assertNull(readActiveWorkout(arrayOf(workoutNotification(valid, category = "alarm")), application))
    }

    @Test
    fun rejectsDifferentActionsThatReuseOnePendingIntent() {
        val intent = pendingIntent(HEVY_PACKAGE)
        val workout = workoutNotification(intent)
        workout.notification.actions = listOf("Omitir", "-15s", "+15s")
            .map { Notification.Action.Builder(null, it, intent).build() }
            .toTypedArray()

        assertNull(workout.verifiedActions())
    }

    private fun pendingIntent(creator: String): PendingIntent =
        PendingIntent.getBroadcast(
            application,
            creator.hashCode(),
            Intent("test.COMPLETE"),
            PendingIntent.FLAG_IMMUTABLE,
        ).also { intent ->
            shadowOf(intent).setCreatorPackage(creator)
            shadowOf(intent).setCreatorUid(Process.myUid())
        }

    private fun workoutNotification(
        intent: PendingIntent,
        id: Int = 1,
        packageName: String = HEVY_PACKAGE,
        channel: String = "FOREGROUND_SERVICE_NOTIFICATION_CHANNEL_ID",
        category: String = Notification.CATEGORY_WORKOUT,
    ): StatusBarNotification {
        val target = checkNotNull(fixtureWorkout("weighted-set")).target
        val expanded = object : RemoteViews(application.packageName, android.R.layout.simple_list_item_1) {
            override fun apply(context: Context, parent: ViewGroup): View = FrameLayout(context).apply {
                addView(workoutText(context, "exercise_title", target.exercise))
                addView(workoutText(context, "set_info_text", target.setDescription))
            }
        }
        val notification = Notification.Builder(application, channel)
            .setCategory(category)
            .setCustomBigContentView(expanded)
            .addAction(Notification.Action.Builder(null, "Completar serie", intent).build())
            .build()
        return StatusBarNotification(
            packageName, packageName, id, null, Process.myUid(), 0, 0, notification, Process.myUserHandle(), 0,
        )
    }

    private fun workoutText(context: Context, field: String, content: String): TextView {
        val base = context.resources
        val namedResources = object : Resources(base.assets, base.displayMetrics, base.configuration) {
            override fun getResourceEntryName(resid: Int): String = "ongoing_notification_expanded_$field"
        }
        return object : TextView(context) {
            override fun getResources(): Resources = namedResources
        }.apply {
            id = View.generateViewId()
            text = content
        }
    }
}

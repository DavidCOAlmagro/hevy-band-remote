package io.github.davidcoalmagro.hevybandremote.hevysource

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Process
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import org.json.JSONObject

internal const val HEVY_PACKAGE = "com.hevy"
private const val WORKOUT_CHANNEL = "FOREGROUND_SERVICE_NOTIFICATION_CHANNEL_ID"
private const val EXPANDED_PREFIX = "ongoing_notification_expanded_"
private const val WEIGHTED = "[0-9]+(?:[.][0-9]+)? kg x [0-9]+ reps"
private val ACTIVE_SET = Regex("Serie ([1-9][0-9]*)/([1-9][0-9]*) - (?:$WEIGHTED|[0-9]{2}:[0-5][0-9]|[0-9]+ reps)")
private val NEXT_SET = Regex("Siguiente: Serie ([1-9][0-9]*) de ([1-9][0-9]*) \\((?:$WEIGHTED|[0-9]+ reps)\\)")
private val REST_TIMER = Regex("Descanso ([0-9]+):([0-5][0-9])")

enum class ManualHevyAction(internal val notificationTitle: String) {
    COMPLETE_SET("Completar serie"),
    SKIP_REST("Omitir"),
    SUBTRACT_REST("-15s"),
    ADD_REST("+15s"),
}

private val SET_ACTIONS = setOf(ManualHevyAction.COMPLETE_SET)
private val REST_ACTIONS = setOf(ManualHevyAction.SKIP_REST, ManualHevyAction.SUBTRACT_REST, ManualHevyAction.ADD_REST)
private val SET_TITLES = SET_ACTIONS.map { it.notificationTitle }.toSet()
private val REST_TITLES = REST_ACTIONS.map { it.notificationTitle }.toSet()

@ConsistentCopyVisibility
data class ManualWorkoutTarget internal constructor(
    val exercise: String,
    val setDescription: String,
    internal val setNumber: Int,
    internal val setTotal: Int,
    internal val resting: Boolean,
) {
    val actions: Set<ManualHevyAction> get() = if (resting) REST_ACTIONS else SET_ACTIONS
}

internal data class WorkoutReading(
    val key: String,
    val target: ManualWorkoutTarget,
    val remainingSeconds: Int?,
    val postedAtMillis: Long,
)

// Only the current-notification read returns a send operation. Observations and confirmations
// contain no PendingIntent and cannot be used to dispatch one.
internal data class CurrentWorkout(
    val reading: WorkoutReading,
    val send: (ManualHevyAction) -> Unit,
)

internal fun StatusBarNotification.isHevyWorkout(): Boolean =
    packageName == HEVY_PACKAGE &&
        notification.channelId == WORKOUT_CHANNEL &&
        notification.category == Notification.CATEGORY_WORKOUT

internal fun readActiveWorkout(
    notifications: Array<StatusBarNotification>,
    context: Context,
): CurrentWorkout? {
    val workout = notifications.filter { it.isHevyWorkout() }.singleOrNull() ?: return null
    val notification = workout.notification
    val actions = workout.verifiedActions() ?: return null
    val reading = readWorkout(
        workout.key,
        notification.capturedActions(),
        notification.captureExpandedView(context),
        workout.postTime,
    ) ?: return null
    val intents = actions.associate { it.title.toString() to it.actionIntent }
    return CurrentWorkout(reading) { action -> intents.getValue(action.notificationTitle).send() }
}

internal fun StatusBarNotification.verifiedActions(): Array<Notification.Action>? {
    if (user != Process.myUserHandle()) return null
    val actions = notification.actions ?: return null
    val intents = mutableSetOf<PendingIntent>()
    for (action in actions) {
        val intent = action?.actionIntent ?: return null
        val creatorUid = intent.creatorUid
        if (intent.creatorPackage != HEVY_PACKAGE || creatorUid < 0 ||
            UserHandle.getUserHandleForUid(creatorUid) != user || !intents.add(intent)
        ) return null
    }
    return actions
}

internal fun readWorkout(
    key: String,
    actions: List<CapturedAction?>?,
    expanded: JSONObject?,
    postedAtMillis: Long,
): WorkoutReading? {
    if (actions.isNullOrEmpty() || expanded == null || expanded.optBoolean("truncated", true)) return null
    val titles = mutableSetOf<String>()
    for (action in actions) {
        val title = action?.title?.toString() ?: return null
        if (action.isAuthenticationRequired || action.pendingIntentType != "broadcast" || !titles.add(title)) return null
    }
    val resting = when (titles) {
        SET_TITLES -> false
        REST_TITLES -> true
        else -> return null
    }

    val view = WorkoutView()
    if (!view.read(expanded.optJSONObject("root") ?: return null)) return null
    if (view.timerSections != if (resting) 1 else 0) return null
    val exercise = view.texts["exercise_title"]?.takeIf { it.isNotBlank() } ?: return null
    val description = view.texts["set_info_text"] ?: return null
    val match = (if (resting) NEXT_SET else ACTIVE_SET).matchEntire(description) ?: return null
    val number = match.groupValues[1].toIntOrNull() ?: return null
    val total = match.groupValues[2].toIntOrNull() ?: return null
    if (number > total) return null

    val remainingSeconds = if (resting) {
        val timer = REST_TIMER.matchEntire(view.texts["rest_timer_text"] ?: return null) ?: return null
        val minutes = timer.groupValues[1].toIntOrNull() ?: return null
        if (minutes >= Int.MAX_VALUE / 60) return null
        (minutes * 60 + timer.groupValues[2].toInt()).takeIf { it > 0 } ?: return null
    } else {
        if ("rest_timer_text" in view.texts) return null
        null
    }
    return WorkoutReading(
        key,
        ManualWorkoutTarget(exercise, description, number, total, resting),
        remainingSeconds,
        postedAtMillis,
    )
}

private class WorkoutView {
    val texts = mutableMapOf<String, String>()
    var timerSections = 0
        private set

    fun read(node: JSONObject, insideTimer: Boolean = false): Boolean {
        if (node.has("diagnostic")) return false
        val visibility = node.optInt("visibility", -1)
        if (visibility != 0) return visibility == 4 || visibility == 8
        val id = node.optString("idName")
        val field = if (id.startsWith(EXPANDED_PREFIX)) id.removePrefix(EXPANDED_PREFIX) else null
        val isTimer = field == "timer_section"
        if (isTimer) timerSections++
        if (field != null && field in WORKOUT_TEXTS) {
            if (field == "rest_timer_text" && !insideTimer) return false
            val text = node.opt("text") as? String ?: return false
            if (text.length >= MAX_TEXT_LENGTH || texts.put(field, text) != null) return false
        }
        val children = node.optJSONArray("children") ?: return !node.has("children")
        return (0 until children.length()).all { index ->
            read(children.optJSONObject(index) ?: return false, insideTimer || isTimer)
        }
    }

    private companion object {
        val WORKOUT_TEXTS = setOf("exercise_title", "set_info_text", "rest_timer_text")
    }
}

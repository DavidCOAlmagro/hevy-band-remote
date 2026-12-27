package io.github.davidcoalmagro.hevybandremote.hevysource

import android.app.PendingIntent
import java.time.Instant
import kotlin.math.abs

enum class ManualActionStatus {
    SCHEDULED,
    SENT,
    OBSERVED,
    UNCONFIRMED,
    STALE,
    CANCELED,
    ERROR,
}

data class ManualActionResult(
    val action: ManualHevyAction,
    val status: ManualActionStatus,
    val at: Instant,
    val observedAfterMillis: Long? = null,
)

data class ManualActionScreen(
    val target: ManualWorkoutTarget?,
    val canConfirm: Boolean,
    val results: List<ManualActionResult>,
    // Rest time left as Hevy last showed it, in seconds. Only while resting.
    val remainingSeconds: Int? = null,
    // Hevy shows a workout notification that this app cannot read (other version or language).
    val unknownFormat: Boolean = false,
)

class ManualActionConfirmation internal constructor(
    val action: ManualHevyAction,
    val target: ManualWorkoutTarget,
    internal val revision: Long,
    internal val id: Long,
)

/** Main-thread state for the manual proof of concept. */
class ManualActionExecutor internal constructor(
    private val readCurrent: () -> CurrentWorkout?,
    private val monotonicMillis: () -> Long,
    private val wallTime: () -> Instant,
    private val schedule: (Long, () -> Unit) -> Unit,
    private val hevyPresent: () -> Boolean = { false },
) {
    private class Request(val action: ManualHevyAction, val revision: Long, val dueAt: Long) {
        var before: WorkoutReading? = null
        var sentAt = 0L
        var sentAtWallMillis = 0L
    }

    private var reading: WorkoutReading? = null
    private var lastTimerChangeAt = 0L
    private var revision = 0L
    private var confirmationId = 0L
    private var sentOnceRevision: Long? = null
    private var sentOncePublication: Long? = null
    private var sentOnceTarget: ManualWorkoutTarget? = null
    private var sentOnceAt = 0L
    private var request: Request? = null
    private var nextConfirmAt = 0L
    private val results = ArrayDeque<ManualActionResult>()
    private val observers = mutableSetOf<(ManualActionScreen) -> Unit>()
    private var lastScreen: ManualActionScreen? = null

    fun subscribe(observer: (ManualActionScreen) -> Unit) {
        refresh()
        observers.add(observer)
        observer(screen())
    }

    fun unsubscribe(observer: (ManualActionScreen) -> Unit) {
        observers.remove(observer)
    }

    /** Re-reads the notification and says whether [action] could be confirmed right now. */
    internal fun canPrepare(action: ManualHevyAction): Boolean {
        refresh()
        val target = reading?.target ?: return false
        return action in target.actions && canConfirm()
    }

    fun prepare(action: ManualHevyAction): ManualActionConfirmation? {
        if (!canPrepare(action)) return null
        val target = reading?.target ?: return null
        return ManualActionConfirmation(action, target, revision, ++confirmationId)
    }

    fun confirm(confirmation: ManualActionConfirmation, delayed: Boolean) {
        if (confirmation.id != confirmationId) return
        confirmationId++
        val current = readCurrent()?.reading
        val knownPublication = knowsPublication(current)
        updateReading(current)
        if (confirmation.revision != revision || !knownPublication || restExpired()) {
            if (request == null) record(confirmation.action, ManualActionStatus.STALE)
            return
        }
        if (!canConfirm()) return
        val delay = if (delayed) DELAY_MILLIS else 0L
        val confirmed = Request(confirmation.action, revision, monotonicMillis() + delay)
        request = confirmed
        record(confirmed.action, ManualActionStatus.SCHEDULED)
        if (delayed) {
            schedule(delay) { dispatch(confirmed) }
        } else {
            dispatch(confirmed)
        }
    }

    internal fun isTracking(key: String): Boolean = reading?.key == key

    internal fun observeUpdate(postedAtMillis: Long, current: WorkoutReading?) {
        val lastSeen = reading?.postedAtMillis ?: Long.MIN_VALUE
        val lastSend = request?.takeIf { it.before != null }?.sentAtWallMillis ?: Long.MIN_VALUE
        if (postedAtMillis <= maxOf(lastSeen, lastSend)) return
        observe(current)
    }

    internal fun observeRemoval(key: String, postedAtMillis: Long) {
        val current = reading ?: return
        if (current.key == key && current.postedAtMillis <= postedAtMillis) observe(null)
    }

    internal fun refresh() {
        val current = readCurrent()?.reading
        val active = request
        if (active != null && active.before == null && !knowsPublication(current)) {
            updateReading(current)
            finish(ManualActionStatus.STALE, at = wallTime())
        } else {
            observe(current)
        }
    }

    internal fun observe(current: WorkoutReading?) {
        updateReading(current)
        val active = request
        if (active != null) {
            val before = active.before
            if (before == null && active.revision != revision) {
                finish(ManualActionStatus.STALE, at = wallTime())
            } else if (before != null) {
                val elapsed = monotonicMillis() - active.sentAt
                if (current == null || current.key != before.key) {
                    finish(ManualActionStatus.UNCONFIRMED)
                } else if (elapsed <= OBSERVATION_MILLIS && current.postedAtMillis > before.postedAtMillis &&
                    current.postedAtMillis > active.sentAtWallMillis &&
                    showsExpectedChange(active.action, before, current, elapsed)
                ) {
                    finish(ManualActionStatus.OBSERVED, elapsed)
                }
            }
        }
        publish()
    }

    private fun updateReading(current: WorkoutReading?) {
        val previous = reading
        val differentTarget = previous?.key != current?.key || previous?.target != current?.target
        val oldSeconds = previous?.remainingSeconds
        val newSeconds = current?.remainingSeconds
        val timerChanged = oldSeconds != newSeconds
        val now = monotonicMillis()
        val timerJumped = if (oldSeconds != null && newSeconds != null && timerChanged) {
            val elapsed = (now - lastTimerChangeAt) / 1_000
            newSeconds > oldSeconds || abs(oldSeconds - newSeconds.toLong() - elapsed) > TIMER_DRIFT_SECONDS
        } else {
            false
        }
        if (differentTarget || timerJumped) revision++
        if (differentTarget || timerChanged) lastTimerChangeAt = now
        if (current != null && !isSentTarget(current.target)) sentOnceTarget = null
        reading = current
    }

    private fun dispatch(confirmed: Request) {
        if (request !== confirmed) return
        val current = readCurrent()
        val knownPublication = knowsPublication(current?.reading)
        updateReading(current?.reading)
        if (current == null || !knownPublication || confirmed.revision != revision ||
            confirmed.action !in current.reading.target.actions ||
            restExpired() || monotonicMillis() - confirmed.dueAt > OBSERVATION_MILLIS
        ) {
            finish(ManualActionStatus.STALE, at = wallTime())
            return
        }

        val attemptedAt = monotonicMillis()
        val attemptedAtWall = wallTime()
        nextConfirmAt = attemptedAt + DOUBLE_TAP_MILLIS
        schedule(DOUBLE_TAP_MILLIS, ::publish)
        try {
            current.send(confirmed.action)
        } catch (_: PendingIntent.CanceledException) {
            finish(ManualActionStatus.CANCELED, at = attemptedAtWall)
            return
        } catch (_: RuntimeException) {
            finish(ManualActionStatus.ERROR, at = attemptedAtWall)
            return
        }
        if (confirmed.action == ManualHevyAction.COMPLETE_SET || confirmed.action == ManualHevyAction.SKIP_REST) {
            sentOnceRevision = confirmed.revision
            sentOncePublication = current.reading.postedAtMillis
            sentOnceTarget = current.reading.target
            sentOnceAt = attemptedAt
            schedule(REPUBLISHED_MILLIS, ::publish)
        }
        confirmed.before = current.reading
        confirmed.sentAt = attemptedAt
        confirmed.sentAtWallMillis = attemptedAtWall.toEpochMilli()
        replaceResult(ManualActionStatus.SENT, attemptedAtWall)
        schedule(OBSERVATION_MILLIS) {
            if (request === confirmed) finish(ManualActionStatus.UNCONFIRMED)
        }
    }

    // A newer live publication may conceal an intervening phase or session transition
    // if its listener callbacks are still queued. Wait for a new manual confirmation.
    private fun knowsPublication(current: WorkoutReading?): Boolean =
        current != null && current.key == reading?.key && current.postedAtMillis == reading?.postedAtMillis

    private fun canConfirm(): Boolean =
        reading != null && request == null && sentOnceRevision != revision && sentOncePublication != reading?.postedAtMillis &&
            !justSent() && !restExpired() && monotonicMillis() >= nextConfirmAt

    // Hevy may take its notification away and show the same set again before it applies the send.
    // That is a new revision and a new publication, but sending again could complete two sets.
    private fun justSent(): Boolean =
        sentOnceTarget != null && monotonicMillis() - sentOnceAt < REPUBLISHED_MILLIS

    private fun isSentTarget(target: ManualWorkoutTarget): Boolean =
        sentOnceTarget?.let { it.resting == target.resting && it.isSameSet(target) } == true

    private fun restExpired(): Boolean {
        val remaining = reading?.remainingSeconds ?: return false
        return monotonicMillis() - lastTimerChangeAt >= remaining * 1_000L
    }

    private fun record(action: ManualHevyAction, status: ManualActionStatus) {
        if (results.size == 8) results.removeLast()
        results.addFirst(ManualActionResult(action, status, wallTime()))
        publish()
    }

    private fun finish(
        status: ManualActionStatus,
        observedAfterMillis: Long? = null,
        at: Instant = results.first().at,
    ) {
        request = null
        replaceResult(status, at, observedAfterMillis)
    }

    private fun replaceResult(
        status: ManualActionStatus,
        at: Instant = results.first().at,
        observedAfterMillis: Long? = null,
    ) {
        results.addFirst(results.removeFirst().copy(status = status, at = at, observedAfterMillis = observedAfterMillis))
        publish()
    }

    private fun publish() {
        val state = screen()
        if (lastScreen == state) return
        lastScreen = state
        observers.toList().forEach { it(state) }
    }

    private fun screen() = ManualActionScreen(
        reading?.target,
        canConfirm(),
        results.toList(),
        reading?.remainingSeconds,
        reading == null && hevyPresent(),
    )

    private companion object {
        const val DELAY_MILLIS = 10_000L
        const val DOUBLE_TAP_MILLIS = 1_500L
        const val OBSERVATION_MILLIS = 3_000L
        const val REPUBLISHED_MILLIS = 10_000L
    }
}

private const val TIMER_DRIFT_SECONDS = 2L

private fun ManualWorkoutTarget.isSameSet(other: ManualWorkoutTarget): Boolean =
    exercise == other.exercise && setNumber == other.setNumber && setTotal == other.setTotal

private fun showsExpectedChange(
    action: ManualHevyAction,
    before: WorkoutReading,
    current: WorkoutReading,
    elapsedMillis: Long,
): Boolean {
    val previousTarget = before.target
    val target = current.target
    val sameExercise = target.exercise == previousTarget.exercise
    val sameSet = target.isSameSet(previousTarget)
    val elapsedSeconds = elapsedMillis / 1_000
    return when (action) {
        ManualHevyAction.COMPLETE_SET ->
            !sameExercise || (target.setTotal == previousTarget.setTotal &&
                target.setNumber.toLong() == previousTarget.setNumber.toLong() + 1)
        ManualHevyAction.SKIP_REST ->
            sameSet && !target.resting && (before.remainingSeconds ?: 0) > elapsedSeconds + 1
        ManualHevyAction.SUBTRACT_REST, ManualHevyAction.ADD_REST -> {
            if (target != previousTarget || before.remainingSeconds == null || current.remainingSeconds == null) return false
            val expected = if (action == ManualHevyAction.ADD_REST) 15 else -15
            val adjustment = current.remainingSeconds - before.remainingSeconds.toLong() + elapsedSeconds
            abs(adjustment - expected) <= TIMER_DRIFT_SECONDS
        }
    }
}

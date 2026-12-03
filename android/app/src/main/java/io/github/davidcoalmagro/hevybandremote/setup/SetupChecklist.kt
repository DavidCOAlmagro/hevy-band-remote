package io.github.davidcoalmagro.hevybandremote.setup

import io.github.davidcoalmagro.hevybandremote.bandlink.ChannelStatus

enum class SetupStep { NOTIFICATION_ACCESS, HEVY, MI_FITNESS, BAND, BAND_APP, WORKOUT }

enum class StepState {
    OK,
    MISSING,

    /** Nothing to do now: it will happen with the workout. */
    STANDBY,
    CONNECTING,
    PROBLEM,

    /** This build cannot do it. */
    UNAVAILABLE,

    /** The phone cannot check it. */
    UNKNOWN,
}

enum class SetupAction {
    OPEN_NOTIFICATION_ACCESS,
    INSTALL_HEVY,
    OPEN_HEVY,
    INSTALL_MI_FITNESS,
    OPEN_BLUETOOTH,

    /** No button: the text already says what to do. */
    NONE,
}

enum class WorkoutSignal { NONE, ACTIVE, UNKNOWN_FORMAT }

/** Everything the screen needs to know, so it can be tried with made-up values. */
data class SetupInputs(
    val notificationAccess: Boolean,
    val hevyInstalled: Boolean,
    val miFitnessInstalled: Boolean,
    /** Null when this build has no band link at all. */
    val channel: ChannelStatus?,
    val workout: WorkoutSignal,
)

data class SetupItem(val step: SetupStep, val state: StepState, val action: SetupAction)

object SetupChecklist {
    /** Every state a step can show. Each one has a text and an action. */
    val states: Map<SetupStep, List<StepState>> = mapOf(
        SetupStep.NOTIFICATION_ACCESS to listOf(StepState.OK, StepState.MISSING),
        SetupStep.HEVY to listOf(StepState.OK, StepState.MISSING),
        SetupStep.MI_FITNESS to listOf(StepState.OK, StepState.MISSING),
        SetupStep.BAND to listOf(
            StepState.OK, StepState.CONNECTING, StepState.STANDBY, StepState.PROBLEM, StepState.UNAVAILABLE,
        ),
        SetupStep.BAND_APP to listOf(StepState.UNKNOWN),
        SetupStep.WORKOUT to listOf(StepState.OK, StepState.STANDBY, StepState.PROBLEM),
    )

    fun evaluate(inputs: SetupInputs): List<SetupItem> = listOf(
        item(SetupStep.NOTIFICATION_ACCESS, if (inputs.notificationAccess) StepState.OK else StepState.MISSING),
        item(SetupStep.HEVY, if (inputs.hevyInstalled) StepState.OK else StepState.MISSING),
        item(SetupStep.MI_FITNESS, if (inputs.miFitnessInstalled) StepState.OK else StepState.MISSING),
        item(
            SetupStep.BAND,
            when (inputs.channel) {
                null -> StepState.UNAVAILABLE
                ChannelStatus.IDLE -> StepState.STANDBY
                ChannelStatus.CONNECTING -> StepState.CONNECTING
                ChannelStatus.CONNECTED -> StepState.OK
                ChannelStatus.WAITING -> StepState.PROBLEM
            },
        ),
        item(SetupStep.BAND_APP, StepState.UNKNOWN),
        item(
            SetupStep.WORKOUT,
            when (inputs.workout) {
                WorkoutSignal.NONE -> StepState.STANDBY
                WorkoutSignal.ACTIVE -> StepState.OK
                WorkoutSignal.UNKNOWN_FORMAT -> StepState.PROBLEM
            },
        ),
    )

    /** Something the user must fix. Waiting for a workout is not a problem. */
    fun needsAttention(items: List<SetupItem>): Boolean =
        items.any { it.state == StepState.MISSING || it.state == StepState.PROBLEM || it.state == StepState.UNAVAILABLE }

    fun actionFor(step: SetupStep, state: StepState): SetupAction = when (step) {
        SetupStep.NOTIFICATION_ACCESS -> if (state == StepState.MISSING) SetupAction.OPEN_NOTIFICATION_ACCESS else SetupAction.NONE
        SetupStep.HEVY -> if (state == StepState.MISSING) SetupAction.INSTALL_HEVY else SetupAction.OPEN_HEVY
        SetupStep.MI_FITNESS -> if (state == StepState.MISSING) SetupAction.INSTALL_MI_FITNESS else SetupAction.NONE
        SetupStep.BAND -> if (state == StepState.PROBLEM) SetupAction.OPEN_BLUETOOTH else SetupAction.NONE
        SetupStep.BAND_APP -> SetupAction.NONE
        SetupStep.WORKOUT -> if (state == StepState.OK) SetupAction.NONE else SetupAction.OPEN_HEVY
    }

    private fun item(step: SetupStep, state: StepState) = SetupItem(step, state, actionFor(step, state))
}

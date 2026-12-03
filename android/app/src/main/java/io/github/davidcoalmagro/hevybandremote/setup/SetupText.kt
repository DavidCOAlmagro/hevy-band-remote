package io.github.davidcoalmagro.hevybandremote.setup

import io.github.davidcoalmagro.hevybandremote.R

/** Texts for each step, state and action. The tests check that none is missing. */
object SetupText {
    fun title(step: SetupStep): Int = when (step) {
        SetupStep.NOTIFICATION_ACCESS -> R.string.setup_step_notification_access
        SetupStep.HEVY -> R.string.setup_step_hevy
        SetupStep.MI_FITNESS -> R.string.setup_step_mi_fitness
        SetupStep.BAND -> R.string.setup_step_band
        SetupStep.BAND_APP -> R.string.setup_step_band_app
        SetupStep.WORKOUT -> R.string.setup_step_workout
    }

    fun message(step: SetupStep, state: StepState): Int? = when (step to state) {
        SetupStep.NOTIFICATION_ACCESS to StepState.OK -> R.string.setup_notification_access_ok
        SetupStep.NOTIFICATION_ACCESS to StepState.MISSING -> R.string.setup_notification_access_missing
        SetupStep.HEVY to StepState.OK -> R.string.setup_hevy_ok
        SetupStep.HEVY to StepState.MISSING -> R.string.setup_hevy_missing
        SetupStep.MI_FITNESS to StepState.OK -> R.string.setup_mi_fitness_ok
        SetupStep.MI_FITNESS to StepState.MISSING -> R.string.setup_mi_fitness_missing
        SetupStep.BAND to StepState.OK -> R.string.setup_band_ok
        SetupStep.BAND to StepState.CONNECTING -> R.string.setup_band_connecting
        SetupStep.BAND to StepState.STANDBY -> R.string.setup_band_standby
        SetupStep.BAND to StepState.PROBLEM -> R.string.setup_band_problem
        SetupStep.BAND to StepState.UNAVAILABLE -> R.string.setup_band_unavailable
        SetupStep.BAND_APP to StepState.UNKNOWN -> R.string.setup_band_app_unknown
        SetupStep.WORKOUT to StepState.OK -> R.string.setup_workout_ok
        SetupStep.WORKOUT to StepState.STANDBY -> R.string.setup_workout_standby
        SetupStep.WORKOUT to StepState.PROBLEM -> R.string.setup_workout_problem
        else -> null
    }

    fun action(action: SetupAction): Int? = when (action) {
        SetupAction.OPEN_NOTIFICATION_ACCESS -> R.string.setup_action_open_notification_access
        SetupAction.INSTALL_HEVY -> R.string.setup_action_install_hevy
        SetupAction.OPEN_HEVY -> R.string.setup_action_open_hevy
        SetupAction.INSTALL_MI_FITNESS -> R.string.setup_action_install_mi_fitness
        SetupAction.OPEN_BLUETOOTH -> R.string.setup_action_open_bluetooth
        SetupAction.NONE -> null
    }
}

package io.github.davidcoalmagro.hevybandremote.setup

import io.github.davidcoalmagro.hevybandremote.bandlink.ChannelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SetupChecklistTest {
    private val ready = SetupInputs(
        notificationAccess = true, hevyInstalled = true, miFitnessInstalled = true,
        channel = ChannelStatus.CONNECTED, workout = WorkoutSignal.ACTIVE,
    )

    private fun states(inputs: SetupInputs) = SetupChecklist.evaluate(inputs).associate { it.step to it.state }

    @Test
    fun everyStateTheScreenCanShowHasATextAndAnAction() {
        val context = RuntimeEnvironment.getApplication()
        for ((step, possible) in SetupChecklist.states) {
            assertTrue(context.getString(SetupText.title(step)).isNotBlank())
            for (state in possible) {
                val message = checkNotNull(SetupText.message(step, state)) { "$step/$state" }
                assertTrue("$step/$state", context.getString(message).isNotBlank())
                // The action is a button with a label, or NONE when the text already says what to do.
                val action = SetupChecklist.actionFor(step, state)
                SetupText.action(action)?.let { assertTrue(context.getString(it).isNotBlank()) }
                if (state == StepState.MISSING || state == StepState.PROBLEM) {
                    // A broken state always has a button that leads to the fix.
                    assertTrue("$step/$state", action != SetupAction.NONE)
                }
            }
        }
    }

    @Test
    fun noInputCombinationProducesAStateWithoutText() {
        val channels = listOf<ChannelStatus?>(null) + ChannelStatus.entries
        for (access in listOf(true, false)) for (hevy in listOf(true, false)) for (mi in listOf(true, false)) {
            for (channel in channels) for (workout in WorkoutSignal.entries) {
                val items = SetupChecklist.evaluate(SetupInputs(access, hevy, mi, channel, workout))
                assertEquals(SetupStep.entries, items.map { it.step })
                for (item in items) {
                    assertTrue("${item.step}/${item.state}", item.state in SetupChecklist.states.getValue(item.step))
                    assertNotNull(SetupText.message(item.step, item.state))
                    assertEquals(SetupChecklist.actionFor(item.step, item.state), item.action)
                }
            }
        }
    }

    @Test
    fun everythingInPlaceNeedsNoAttention() {
        assertFalse(SetupChecklist.needsAttention(SetupChecklist.evaluate(ready)))
        // Waiting for the workout to start is not a problem either.
        val waiting = ready.copy(channel = ChannelStatus.IDLE, workout = WorkoutSignal.NONE)
        assertFalse(SetupChecklist.needsAttention(SetupChecklist.evaluate(waiting)))
    }

    @Test
    fun eachMissingPieceIsReportedWithItsOwnFix() {
        val access = SetupChecklist.evaluate(ready.copy(notificationAccess = false))
        assertEquals(SetupAction.OPEN_NOTIFICATION_ACCESS, access.first { it.step == SetupStep.NOTIFICATION_ACCESS }.action)
        val hevy = SetupChecklist.evaluate(ready.copy(hevyInstalled = false))
        assertEquals(SetupAction.INSTALL_HEVY, hevy.first { it.step == SetupStep.HEVY }.action)
        val mi = SetupChecklist.evaluate(ready.copy(miFitnessInstalled = false))
        assertEquals(SetupAction.INSTALL_MI_FITNESS, mi.first { it.step == SetupStep.MI_FITNESS }.action)
        for (inputs in listOf(ready.copy(notificationAccess = false), ready.copy(hevyInstalled = false), ready.copy(miFitnessInstalled = false))) {
            assertTrue(SetupChecklist.needsAttention(SetupChecklist.evaluate(inputs)))
        }
    }

    @Test
    fun theBandAndTheWorkoutFollowTheirSignals() {
        assertEquals(StepState.UNAVAILABLE, states(ready.copy(channel = null))[SetupStep.BAND])
        assertEquals(StepState.STANDBY, states(ready.copy(channel = ChannelStatus.IDLE))[SetupStep.BAND])
        assertEquals(StepState.CONNECTING, states(ready.copy(channel = ChannelStatus.CONNECTING))[SetupStep.BAND])
        assertEquals(StepState.OK, states(ready)[SetupStep.BAND])
        val retrying = SetupChecklist.evaluate(ready.copy(channel = ChannelStatus.WAITING)).first { it.step == SetupStep.BAND }
        assertEquals(StepState.PROBLEM, retrying.state)
        assertEquals(SetupAction.OPEN_BLUETOOTH, retrying.action)

        assertEquals(StepState.STANDBY, states(ready.copy(workout = WorkoutSignal.NONE))[SetupStep.WORKOUT])
        val unknown = SetupChecklist.evaluate(ready.copy(workout = WorkoutSignal.UNKNOWN_FORMAT)).first { it.step == SetupStep.WORKOUT }
        assertEquals(StepState.PROBLEM, unknown.state)
        assertTrue(SetupChecklist.needsAttention(listOf(unknown)))
    }

    @Test
    fun aBuildWithoutBandLinkSaysSoInsteadOfPretending() {
        val items = SetupChecklist.evaluate(ready.copy(channel = null))
        assertEquals(StepState.UNAVAILABLE, items.first { it.step == SetupStep.BAND }.state)
        assertTrue(SetupChecklist.needsAttention(items))
    }
}

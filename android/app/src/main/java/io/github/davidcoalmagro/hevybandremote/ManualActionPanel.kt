package io.github.davidcoalmagro.hevybandremote

import android.app.Activity
import android.app.AlertDialog
import android.text.format.DateFormat
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import io.github.davidcoalmagro.hevybandremote.hevysource.HevyNotificationListenerService
import io.github.davidcoalmagro.hevybandremote.hevysource.ManualActionScreen
import io.github.davidcoalmagro.hevybandremote.hevysource.ManualActionStatus
import io.github.davidcoalmagro.hevybandremote.hevysource.ManualHevyAction
import java.util.Date

internal class ManualActionPanel(private val activity: Activity) {
    private val executor = HevyNotificationListenerService.manualActions
    private val targetInfo = activity.findViewById<TextView>(R.id.manual_target)
    private val delay = activity.findViewById<CheckBox>(R.id.manual_delay)
    private val result = activity.findViewById<TextView>(R.id.manual_result)
    private val buttons = mapOf(
        ManualHevyAction.COMPLETE_SET to activity.findViewById<Button>(R.id.complete_set),
        ManualHevyAction.SKIP_REST to activity.findViewById<Button>(R.id.skip_rest),
        ManualHevyAction.SUBTRACT_REST to activity.findViewById<Button>(R.id.subtract_rest),
        ManualHevyAction.ADD_REST to activity.findViewById<Button>(R.id.add_rest),
    )
    private val observer: (ManualActionScreen) -> Unit = ::render
    private var dialog: AlertDialog? = null

    init {
        buttons.forEach { (action, button) -> button.setOnClickListener { prepare(action) } }
    }

    fun start() = executor.subscribe(observer)

    fun stop() {
        dialog?.dismiss()
        executor.unsubscribe(observer)
    }

    private fun prepare(action: ManualHevyAction) {
        if (dialog != null) return
        val confirmation = executor.prepare(action) ?: return
        val delayed = delay.isChecked
        val target = confirmation.target
        val message = activity.getString(
            if (delayed) R.string.manual_confirm_delayed else R.string.manual_confirm_now,
            target.exercise,
            target.setDescription,
        )
        dialog = AlertDialog.Builder(activity)
            .setTitle(action.label())
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.manual_confirm) { _, _ -> executor.confirm(confirmation, delayed) }
            .create()
            .also { current ->
                current.setOnDismissListener { dialog = null }
                current.show()
            }
    }

    private fun render(screen: ManualActionScreen) {
        val target = screen.target
        targetInfo.text = if (target == null) {
            activity.getString(R.string.manual_unavailable)
        } else {
            activity.getString(R.string.manual_current, target.exercise, target.setDescription)
        }
        buttons.forEach { (action, button) ->
            button.isEnabled = screen.canConfirm && target != null && action in target.actions
        }
        delay.isEnabled = screen.canConfirm

        val dateFormat = DateFormat.getDateFormat(activity)
        val timeFormat = DateFormat.getTimeFormat(activity)
        result.text = screen.results.joinToString("\n\n") { attempt ->
            val at = Date.from(attempt.at)
            val status = when (attempt.status) {
                ManualActionStatus.SCHEDULED -> activity.getString(R.string.manual_scheduled)
                ManualActionStatus.SENT -> activity.getString(R.string.manual_sent)
                ManualActionStatus.OBSERVED ->
                    activity.getString(R.string.manual_observed, attempt.observedAfterMillis)
                ManualActionStatus.UNCONFIRMED -> activity.getString(R.string.manual_unconfirmed)
                ManualActionStatus.STALE -> activity.getString(R.string.manual_stale)
                ManualActionStatus.CANCELED -> activity.getString(R.string.manual_canceled)
                ManualActionStatus.ERROR -> activity.getString(R.string.manual_error)
            }
            activity.getString(
                R.string.manual_result_row,
                dateFormat.format(at),
                timeFormat.format(at),
                activity.getString(attempt.action.label()),
                status,
            )
        }
    }
}

private fun ManualHevyAction.label(): Int = when (this) {
    ManualHevyAction.COMPLETE_SET -> R.string.manual_complete_set
    ManualHevyAction.SKIP_REST -> R.string.manual_skip_rest
    ManualHevyAction.SUBTRACT_REST -> R.string.manual_subtract_rest
    ManualHevyAction.ADD_REST -> R.string.manual_add_rest
}

package io.github.davidcoalmagro.hevybandremote

import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import io.github.davidcoalmagro.hevybandremote.bandlink.ChannelStatus
import io.github.davidcoalmagro.hevybandremote.hevysource.HevyNotificationListenerService
import io.github.davidcoalmagro.hevybandremote.hevysource.ManualActionScreen
import io.github.davidcoalmagro.hevybandremote.setup.SetupAction
import io.github.davidcoalmagro.hevybandremote.setup.SetupChecklist
import io.github.davidcoalmagro.hevybandremote.setup.SetupInputs
import io.github.davidcoalmagro.hevybandremote.setup.SetupItem
import io.github.davidcoalmagro.hevybandremote.setup.SetupText
import io.github.davidcoalmagro.hevybandremote.setup.StepState
import io.github.davidcoalmagro.hevybandremote.setup.WorkoutSignal

/** Says what is missing for the app to work and links to the setting that fixes it. No logic here. */
class StatusActivity : Activity() {
    private lateinit var headline: TextView
    private lateinit var rows: LinearLayout
    private var channel: ChannelStatus? = null
    private var workout = WorkoutSignal.NONE
    private var stopObserving: (() -> Unit)? = null
    private val executor get() = HevyNotificationListenerService.manualActions
    private val screenObserver: (ManualActionScreen) -> Unit = { screen ->
        workout = when {
            screen.target != null -> WorkoutSignal.ACTIVE
            screen.unknownFormat -> WorkoutSignal.UNKNOWN_FORMAT
            else -> WorkoutSignal.NONE
        }
        render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (16 * resources.displayMetrics.density).toInt()
        headline = TextView(this).apply {
            textSize = 20f
            setPadding(0, 0, 0, padding)
        }
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val captureButton = Button(this).apply {
            setText(R.string.setup_open_capture)
            setOnClickListener { startActivity(Intent(this@StatusActivity, CaptureActivity::class.java)) }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            addView(headline)
            addView(rows)
            addView(captureButton)
        }
        val screen = ScrollView(this).apply {
            addView(content)
            setOnApplyWindowInsetsListener { view, insets ->
                val safeArea = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(safeArea.left, safeArea.top, safeArea.right, safeArea.bottom)
                insets
            }
        }
        title = getString(R.string.setup_title)
        setContentView(screen)
    }

    override fun onStart() {
        super.onStart()
        stopObserving = BandChannel.observe {
            channel = it
            render()
        }
        executor.subscribe(screenObserver)
    }

    override fun onStop() {
        executor.unsubscribe(screenObserver)
        stopObserving?.invoke()
        stopObserving = null
        super.onStop()
    }

    // Permissions and installed apps change outside the app, so look again when coming back.
    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val listener = ComponentName(this, HevyNotificationListenerService::class.java)
        val items = SetupChecklist.evaluate(
            SetupInputs(
                notificationAccess = getSystemService(NotificationManager::class.java)
                    ?.isNotificationListenerAccessGranted(listener) == true,
                hevyInstalled = installed(HEVY),
                miFitnessInstalled = installed(*MI_FITNESS),
                channel = channel,
                workout = workout,
            ),
        )
        headline.setText(if (SetupChecklist.needsAttention(items)) R.string.setup_attention else R.string.setup_ready)
        rows.removeAllViews()
        items.forEach { rows.addView(row(it)) }
    }

    private fun row(item: SetupItem): LinearLayout {
        val gap = (12 * resources.displayMetrics.density).toInt()
        val title = TextView(this).apply {
            text = "${symbol(item.state)} ${getString(SetupText.title(item.step))}"
            textSize = 17f
        }
        val message = TextView(this).apply {
            SetupText.message(item.step, item.state)?.let(::setText)
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, gap)
            addView(title)
            addView(message)
            SetupText.action(item.action)?.let { label ->
                addView(Button(this@StatusActivity).apply {
                    setText(label)
                    setOnClickListener { run(item.action) }
                })
            }
        }
    }

    // The symbol repeats the state in text, so it never depends on colour alone.
    private fun symbol(state: StepState) = when (state) {
        StepState.OK -> "✓"
        StepState.MISSING, StepState.PROBLEM -> "!"
        StepState.STANDBY, StepState.CONNECTING -> "…"
        StepState.UNAVAILABLE -> "–"
        StepState.UNKNOWN -> "?"
    }

    private fun run(action: SetupAction) {
        val intent = when (action) {
            SetupAction.OPEN_NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            SetupAction.INSTALL_HEVY -> store(HEVY)
            SetupAction.OPEN_HEVY -> packageManager.getLaunchIntentForPackage(HEVY)
            SetupAction.INSTALL_MI_FITNESS -> store(MI_FITNESS.first())
            SetupAction.OPEN_BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            SetupAction.NONE -> return
        }
        try {
            startActivity(intent ?: throw ActivityNotFoundException())
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.setup_action_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun store(packageName: String) = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))

    private fun installed(vararg packages: String) = packages.any {
        try {
            packageManager.getPackageInfo(it, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private companion object {
        const val HEVY = "com.hevy"

        // Mi Fitness global and the Chinese edition (docs/research/FINDINGS.md).
        val MI_FITNESS = arrayOf("com.xiaomi.wearable", "com.mi.health")
    }
}

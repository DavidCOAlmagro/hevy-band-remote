package io.github.davidcoalmagro.hevybandremote

import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.WindowInsets
import android.widget.Button
import android.widget.ImageView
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
        val next = when {
            screen.target != null -> WorkoutSignal.ACTIVE
            screen.unknownFormat -> WorkoutSignal.UNKNOWN_FORMAT
            else -> WorkoutSignal.NONE
        }
        // A rest publishes every second: drawing again would take the button away from under the finger.
        if (next != workout) {
            workout = next
            render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = dp(16)
        headline = TextView(this).apply {
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(padding, padding, padding, padding)
        }
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val captureButton = button(R.string.setup_open_capture, Color.TRANSPARENT, BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) }
            setOnClickListener { startActivity(Intent(this@StatusActivity, CaptureActivity::class.java)) }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            addView(header())
            addView(headline)
            addView(rows)
            addView(captureButton)
        }
        val screen = ScrollView(this).apply {
            setBackgroundColor(PAGE)
            clipToPadding = false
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
            // A retry goes back to "connecting" for a moment. Keep the advice and its button on screen.
            if (it != ChannelStatus.CONNECTING || channel != ChannelStatus.WAITING) {
                channel = it
                render()
            }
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
                notifyInstalled = installed(NOTIFY) || installed("$NOTIFY.huawei"),
                channel = channel,
                workout = workout,
            ),
        )
        val attention = SetupChecklist.needsAttention(items)
        headline.setText(
            when {
                attention -> R.string.setup_attention
                channel == ChannelStatus.CONNECTING -> R.string.setup_band_connecting
                workout == WorkoutSignal.ACTIVE -> R.string.setup_training
                else -> R.string.setup_ready
            },
        )
        headline.setTextColor(Color.WHITE)
        headline.background = card(if (attention) RED else GREEN)
        rows.removeAllViews()
        items.forEach { rows.addView(row(it)) }
    }

    private fun header(): LinearLayout {
        val name = TextView(this).apply {
            setText(R.string.setup_heading)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(TEXT)
        }
        val subtitle = TextView(this).apply {
            setText(R.string.setup_subtitle)
            textSize = 15f
            setTextColor(TEXT)
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(name)
            addView(subtitle)
        }
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(20))
            addView(ImageView(this@StatusActivity).apply { setImageResource(R.mipmap.ic_launcher) }, dp(48), dp(48))
            addView(texts)
        }
    }

    private fun row(item: SetupItem): LinearLayout {
        val gap = dp(12)
        val badge = TextView(this).apply {
            text = symbol(item.state)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(Color.WHITE)
            background = card(color(item.state))
        }
        val name = TextView(this).apply {
            setText(SetupText.title(item.step))
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(item.state))
            setPadding(dp(10), 0, 0, 0)
        }
        val title = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
            addView(badge, dp(28), dp(28))
            addView(name)
        }
        val message = TextView(this).apply {
            textSize = 15f
            setTextColor(TEXT)
            SetupText.message(item.step, item.state)?.let(::setText)
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), gap, dp(16), gap)
            background = card(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = gap }
            addView(title)
            addView(message)
            SetupText.action(item.action)?.let { label ->
                val urgent = item.state == StepState.MISSING || item.state == StepState.PROBLEM
                addView(button(label, if (urgent) RED else PAGE, if (urgent) Color.WHITE else BLUE).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = gap }
                    setOnClickListener { run(item.action) }
                })
            }
        }
    }

    private fun button(label: Int, fill: Int, ink: Int) = Button(this).apply {
        setText(label)
        isAllCaps = false
        textSize = 16f
        setTextColor(ink)
        stateListAnimator = null
        background = RippleDrawable(ColorStateList.valueOf(ink and 0x33FFFFFF), card(fill), card(Color.WHITE))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun card(fill: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(16).toFloat()
    }

    private fun color(state: StepState) = when (state) {
        StepState.OK -> GREEN
        StepState.MISSING, StepState.PROBLEM, StepState.UNAVAILABLE -> RED
        StepState.STANDBY, StepState.CONNECTING, StepState.UNKNOWN -> BLUE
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
            SetupAction.INSTALL_NOTIFY -> store(NOTIFY)
            SetupAction.OPEN_NOTIFY -> packageManager.getLaunchIntentForPackage(NOTIFY)
            SetupAction.NONE -> return
        }
        try {
            startActivity(intent ?: throw ActivityNotFoundException())
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.setup_action_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun store(packageName: String) = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))

    private fun installed(packageName: String) = try {
        packageManager.getPackageInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private companion object {
        const val HEVY = "com.hevy"

        // Notify for Xiaomi, the bridge to the band (ADR-0002).
        const val NOTIFY = "com.mc.xiaomi1"

        // Each one reads well (at least 4.5:1) on white, and white reads well on green and red.
        val PAGE = Color.rgb(0xEE, 0xF2, 0xF6)
        val TEXT = Color.rgb(0x33, 0x40, 0x4D)
        val GREEN = Color.rgb(0x1B, 0x7A, 0x43)
        val RED = Color.rgb(0xB3, 0x26, 0x1E)
        val BLUE = Color.rgb(0x2B, 0x5F, 0x9E)
    }
}

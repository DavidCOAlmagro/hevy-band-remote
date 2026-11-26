package io.github.davidcoalmagro.hevybandremote

import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import io.github.davidcoalmagro.hevybandremote.hevysource.HevyNotificationListenerService
import java.io.IOException
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import org.json.JSONArray

class CaptureActivity : Activity() {
    private lateinit var permissionStatus: TextView
    private lateinit var captureRows: LinearLayout
    private lateinit var exportButton: Button
    private lateinit var clearButton: Button
    private lateinit var manualActions: ManualActionPanel
    private var exporting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.capture_activity)
        findViewById<View>(R.id.capture_screen).setOnApplyWindowInsetsListener { view, insets ->
            val safeArea = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(safeArea.left, safeArea.top, safeArea.right, safeArea.bottom)
            insets
        }
        permissionStatus = findViewById(R.id.permission_status)
        captureRows = findViewById(R.id.capture_rows)
        exportButton = findViewById(R.id.export_captures)
        clearButton = findViewById(R.id.clear_captures)
        manualActions = ManualActionPanel(this)

        findViewById<Button>(R.id.open_settings).setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                showMessage(R.string.settings_unavailable)
            }
        }
        findViewById<Button>(R.id.refresh_captures).setOnClickListener { refreshScreen() }
        exportButton.setOnClickListener { openExportPicker() }
        clearButton.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.clear_captures)
                .setMessage(R.string.clear_confirmation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.clear_confirm) { _, _ ->
                    HevyNotificationListenerService.clearCaptures()
                    refreshScreen()
                }
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshScreen()
    }

    override fun onStart() {
        super.onStart()
        manualActions.start()
    }

    override fun onStop() {
        manualActions.stop()
        super.onStop()
    }

    private fun refreshScreen() {
        val listener = ComponentName(this, HevyNotificationListenerService::class.java)
        val enabled = getSystemService(NotificationManager::class.java)
            ?.isNotificationListenerAccessGranted(listener) == true
        permissionStatus.setText(
            if (enabled) R.string.notification_access_enabled else R.string.notification_access_disabled,
        )

        val events = JSONArray(HevyNotificationListenerService.snapshotJson())
        val captures = List(events.length()) { index ->
            val event = events.getJSONObject(index)
            Instant.parse(event.getString("observedAt")) to event.getString("event")
        }.sortedByDescending { (time, _) -> time }
        captureRows.removeAllViews()
        if (captures.isEmpty()) {
            captureRows.addView(TextView(this).apply { setText(R.string.no_captures) })
        } else {
            val dateFormat = DateFormat.getDateFormat(this)
            val locale = Locale.getDefault()
            val timeSkeleton = if (DateFormat.is24HourFormat(this)) "Hms" else "hms"
            val timeFormat = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, timeSkeleton), locale)
            captures.forEach { (instant, event) ->
                val timestamp = Date.from(instant)
                val eventLabel = when (event) {
                    "published" -> getString(R.string.capture_published)
                    "changed" -> getString(R.string.capture_changed)
                    "removed" -> getString(R.string.capture_removed)
                    else -> event
                }
                captureRows.addView(TextView(this).apply {
                    text = getString(
                        R.string.capture_row,
                        dateFormat.format(timestamp),
                        timeFormat.format(timestamp),
                        eventLabel,
                    )
                    minHeight = resources.getDimensionPixelSize(R.dimen.capture_row_height)
                    gravity = Gravity.CENTER_VERTICAL
                })
            }
        }
        exportButton.isEnabled = captures.isNotEmpty() && !exporting
        clearButton.isEnabled = captures.isNotEmpty()
    }

    @Suppress("DEPRECATION")
    private fun openExportPicker() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "hevy-captures.json")
        }
        try {
            startActivityForResult(intent, EXPORT_REQUEST)
        } catch (_: ActivityNotFoundException) {
            showMessage(R.string.picker_unavailable)
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != EXPORT_REQUEST || resultCode != RESULT_OK) return
        val destination = data?.data ?: return
        val json = HevyNotificationListenerService.snapshotJson()
        exporting = true
        exportButton.isEnabled = false
        thread(name = "capture-export") {
            val result = try {
                writeCaptureJson(json) { contentResolver.openOutputStream(destination, "wt") }
                R.string.export_complete
            } catch (_: IOException) {
                R.string.export_failed
            } catch (_: SecurityException) {
                R.string.export_failed
            }
            runOnUiThread {
                if (!isDestroyed) {
                    exporting = false
                    refreshScreen()
                    showMessage(result)
                }
            }
        }
    }

    private fun showMessage(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val EXPORT_REQUEST = 1
    }
}

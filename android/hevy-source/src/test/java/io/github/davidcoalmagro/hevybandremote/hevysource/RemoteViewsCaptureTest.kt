package io.github.davidcoalmagro.hevybandremote.hevysource

import android.app.Notification
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@Suppress("DEPRECATION") // Exercise the Notification fields delivered to the listener.
class RemoteViewsCaptureTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun recordsTheTreeAndTextOfEachPresentVariant() {
        val notification = Notification().apply {
            contentView = textViews("Collapsed")
            bigContentView = textViews("Expanded")
            headsUpContentView = textViews("Heads up")
        }

        val variants = captureEvent(notification).getJSONObject("remoteViews")
        for ((field, title) in listOf(
            "contentView" to "Collapsed",
            "bigContentView" to "Expanded",
            "headsUpContentView" to "Heads up",
        )) {
            val children = variants.getJSONObject(field).getJSONObject("root").getJSONArray("children")
            val primary = children.getJSONObject(0)
            assertEquals(TextView::class.java.name, primary.getString("class"))
            assertEquals("text1", primary.getString("idName"))
            assertEquals(title, primary.getString("text"))
            assertEquals("Synthetic description", primary.getString("contentDescription"))
            assertEquals(View.VISIBLE, primary.getInt("visibility"))
            assertFalse(primary.getBoolean("clickable"))
            assertFalse(primary.getBoolean("isChronometer"))

            val secondary = children.getJSONObject(1)
            assertEquals("Synthetic detail", secondary.getString("text"))
            assertEquals(View.INVISIBLE, secondary.getInt("visibility"))
        }
    }

    @Test
    fun recordsAnInflationFailureBetweenValidVariants() {
        val notification = Notification().apply {
            contentView = textViews("Before")
            bigContentView = RemoteViews(context.packageName, 0)
            headsUpContentView = textViews("After")
            flags = Notification.FLAG_ONGOING_EVENT
        }

        val event = captureEvent(notification)
        val variants = event.getJSONObject("remoteViews")
        val failure = variants.getJSONObject("bigContentView").getJSONObject("diagnostic")
        assertEquals("inflationFailed", failure.getString("reason"))
        assertTrue(failure.getString("exceptionType").isNotBlank())
        assertEquals(2, failure.length())
        assertEquals("Before", firstChild(variants, "contentView").getString("text"))
        assertEquals("After", firstChild(variants, "headsUpContentView").getString("text"))
        assertEquals(Notification.FLAG_ONGOING_EVENT, event.getInt("flags"))
        assertEquals("published", event.getString("event"))
    }

    @Test
    fun recordsAReadFailureWithoutLosingSiblingViewsOrExposingItsMessage() {
        val notification = Notification().apply {
            contentView = object : RemoteViews(context.packageName, android.R.layout.simple_list_item_2) {
                override fun apply(context: Context, parent: ViewGroup): View {
                    assertEquals(Looper.getMainLooper(), Looper.myLooper())
                    return FrameLayout(context).apply {
                        addView(object : View(context) {
                            override fun getContentDescription(): CharSequence =
                                throw IllegalStateException("synthetic private exception message")
                        })
                        addView(Chronometer(context).apply {
                            id = View.generateViewId()
                            isClickable = true
                        })
                    }
                }
            }
        }

        val event = captureEvent(notification)
        val variants = event.getJSONObject("remoteViews")
        val children = variants.getJSONObject("contentView").getJSONObject("root").getJSONArray("children")
        val failure = children.getJSONObject(0).getJSONObject("diagnostic")
        assertEquals("viewReadFailed", failure.getString("reason"))
        assertEquals(IllegalStateException::class.java.name, failure.getString("exceptionType"))
        assertFalse(event.toString().contains("synthetic private exception message"))

        val chronometer = children.getJSONObject(1)
        assertTrue(chronometer.isNull("idName"))
        assertTrue(chronometer.getBoolean("clickable"))
        assertTrue(chronometer.getBoolean("isChronometer"))
        assertTrue(variants.has("bigContentView") && variants.isNull("bigContentView"))
        assertTrue(variants.has("headsUpContentView") && variants.isNull("headsUpContentView"))
    }

    private fun textViews(title: String): RemoteViews =
        RemoteViews(context.packageName, android.R.layout.simple_list_item_2).apply {
            setTextViewText(android.R.id.text1, title)
            setTextViewText(android.R.id.text2, "Synthetic detail")
            setContentDescription(android.R.id.text1, "Synthetic description")
            setViewVisibility(android.R.id.text2, View.INVISIBLE)
        }

    private fun captureEvent(notification: Notification): JSONObject {
        val capture = NotificationCapture()
        capture.record("synthetic-key", removed = false) { notification.toSnapshot(context) }
        return JSONArray(capture.snapshotJson()).getJSONObject(0)
    }

    private fun firstChild(variants: JSONObject, field: String): JSONObject =
        variants.getJSONObject(field).getJSONObject("root").getJSONArray("children").getJSONObject(0)
}

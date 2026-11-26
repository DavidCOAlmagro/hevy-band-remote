package io.github.davidcoalmagro.hevybandremote.hevysource

import android.app.Notification
import android.content.Context
import android.content.res.Resources
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_VIEW_NODES = 128
private const val MAX_VIEW_LEVELS = 16

@Suppress("DEPRECATION") // Inspect the optional views supplied with the notification.
internal fun Notification.captureRemoteViews(context: Context): JSONObject = JSONObject()
    .put("contentView", contentView.capture(context))
    .put("bigContentView", bigContentView.capture(context))
    .put("headsUpContentView", headsUpContentView.capture(context))

@Suppress("DEPRECATION") // Inspect the optional expanded view supplied with the notification.
internal fun Notification.captureExpandedView(context: Context): JSONObject? =
    bigContentView.capture(context) as? JSONObject

private fun RemoteViews?.capture(context: Context): Any {
    if (this == null) return JSONObject.NULL
    val root = try {
        checkNotNull(apply(context, FrameLayout(context)))
    } catch (failure: RuntimeException) {
        return JSONObject().putDiagnostic("inflationFailed", failure)
    }
    return ViewTreeJson().encode(root)
}

private class ViewTreeJson {
    private var nodesLeft = MAX_VIEW_NODES
    private var truncated = false

    fun encode(root: View): JSONObject = JSONObject()
        .put("root", readNode(level = 1) { root })
        .put("truncated", truncated)

    private fun readNode(level: Int, readView: () -> View?): JSONObject {
        nodesLeft--
        val node = JSONObject()
        val view = try {
            checkNotNull(readView())
        } catch (failure: RuntimeException) {
            return node.putDiagnostic("viewReadFailed", failure)
        }

        try {
            node.put("class", view.javaClass.name)
                .put("idName", view.resourceIdName() ?: JSONObject.NULL)
                .put("text", (view as? TextView)?.text?.take(MAX_TEXT_LENGTH)?.toString() ?: JSONObject.NULL)
                .put("contentDescription", view.contentDescription?.take(MAX_TEXT_LENGTH)?.toString() ?: JSONObject.NULL)
                .put("visibility", view.visibility)
                .put("clickable", view.isClickable)
                .put("isChronometer", view is Chronometer)
        } catch (failure: RuntimeException) {
            node.putDiagnostic("viewReadFailed", failure)
        }

        if (view is ViewGroup) {
            try {
                node.put("children", readChildren(view, level))
            } catch (failure: RuntimeException) {
                node.putDiagnostic("viewReadFailed", failure)
            }
        }
        return node
    }

    private fun readChildren(group: ViewGroup, level: Int): JSONArray {
        val children = JSONArray()
        for (index in 0 until group.childCount) {
            if (level == MAX_VIEW_LEVELS || nodesLeft == 0) {
                truncated = true
                break
            }
            children.put(readNode(level + 1) { group.getChildAt(index) })
        }
        return children
    }
}

private fun View.resourceIdName(): String? {
    if (id == View.NO_ID) return null
    return try {
        resources.getResourceEntryName(id)
    } catch (_: Resources.NotFoundException) {
        null
    }
}

private fun JSONObject.putDiagnostic(reason: String, failure: RuntimeException): JSONObject =
    put("diagnostic", JSONObject().put("reason", reason).put("exceptionType", failure.javaClass.name))

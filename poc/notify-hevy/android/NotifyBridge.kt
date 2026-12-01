package io.github.davidcoalmagro.hevybandremote.hevysource

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.xiaomi.xms.wearable.Wearable
import com.xiaomi.xms.wearable.message.OnMessageReceivedListener
import org.json.JSONException
import org.json.JSONObject

/**
 * Local-only glue between the Notify library and [HevyPhoneCoordinator]. It needs the Notify
 * AAR, which stays out of Git and CI, so this file is NOT built by the repository. The API
 * calls are the ones already used by poc/notify-state/android/MessageFragment.kt.
 *
 * Phone to band: the protocol JSON as UTF-8 bytes. Band to phone: Notify wraps the text in
 * {"str": "<json>"}, so the text is read from that field.
 */
class NotifyBridge(context: Context, private val status: (String) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private val nodes = Wearable.getNodeApi(context.applicationContext)
    private val messages = Wearable.getMessageApi(context.applicationContext)
    private var nodeId: String? = null

    /** Timing marks in memory, for the table of the physical test. Do not write them to Git. */
    val timings = mutableListOf<ChannelTiming>()

    private val coordinator = HevyPhoneCoordinator(
        executor = HevyNotificationListenerService.manualActions,
        nowMs = SystemClock::elapsedRealtime,
        send = ::sendToBand,
        record = { timings += it },
    )

    private val tick = object : Runnable {
        override fun run() {
            coordinator.expire()
            handler.postDelayed(this, 500)
        }
    }

    fun connect() {
        status("Looking for the band")
        nodes.connectedNodes.addOnFailureListener {
            handler.post { status("Could not retrieve connected devices") }
        }.addOnSuccessListener { devices ->
            handler.post {
                val node = devices.singleOrNull()
                if (node == null) {
                    status("Connect one band in Notify and retry")
                    return@post
                }
                nodeId = node.id
                val listener = OnMessageReceivedListener { _, bytes ->
                    // Callbacks may come from another thread. The coordinator runs on the main one.
                    handler.post { receive(bytes) }
                }
                messages.addListener(node.id, listener).addOnFailureListener {
                    handler.post { status("Could not register the receiver") }
                }.addOnSuccessListener {
                    handler.post {
                        coordinator.start()
                        handler.post(tick)
                        status("Receiver ready")
                    }
                }
            }
        }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        coordinator.stop()
        nodeId?.let { messages.removeListener(it) }
        nodeId = null
    }

    private fun receive(bytes: ByteArray) {
        try {
            val text = JSONObject(String(bytes, Charsets.UTF_8)).get("str") as? String ?: return
            coordinator.receive(text.toByteArray(Charsets.UTF_8))
        } catch (_: JSONException) {
            // Not a Notify envelope: ignore it.
        }
    }

    private fun sendToBand(bytes: ByteArray) {
        val node = nodeId ?: return
        messages.sendMessage(node, bytes).addOnFailureListener {
            handler.post { status("Send failed") }
        }
    }
}

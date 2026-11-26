package com.xiaomi.xms.wearable.demo.ui.message

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.xiaomi.xms.wearable.Wearable
import com.xiaomi.xms.wearable.message.OnMessageReceivedListener

class MessageFragment : Fragment() {
    private var removeListener: (() -> Unit)? = null

    override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
        val context = requireContext()
        val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val status = TextView(context)
        val action = Button(context).apply { text = "Connect" }
        panel.addView(action)
        panel.addView(status)
        val nodes = Wearable.getNodeApi(context.applicationContext)
        val messages = Wearable.getMessageApi(context.applicationContext)
        val attempt = EchoAttempt()

        fun update(block: () -> Unit) {
            panel.post { if (view === panel) block() }
        }

        fun retry(reason: String) {
            status.text = reason
            action.isEnabled = true
        }

        action.setOnClickListener {
            action.isEnabled = false
            status.text = "Looking for the band"
            nodes.connectedNodes.addOnFailureListener {
                update { retry("Could not retrieve connected devices") }
            }.addOnSuccessListener { devices ->
                update {
                    val node = devices.singleOrNull()
                    if (node == null) {
                        retry("Connect one band in Notify and retry")
                    } else {
                        val listener = OnMessageReceivedListener { _, bytes ->
                            update {
                                val payload = bytes.toString(Charsets.UTF_8)
                                val reply = if (payload.trimStart().startsWith("{")) {
                                    try {
                                        org.json.JSONObject(payload).optString("str")
                                    } catch (invalid: org.json.JSONException) {
                                        ""
                                    }
                                } else payload
                                attempt.received(reply)
                                status.text = attempt.display()
                            }
                        }
                        removeListener = { messages.removeListener(node.id) }
                        messages.addListener(node.id, listener).addOnFailureListener {
                            update { retry("Could not register the receiver") }
                        }.addOnSuccessListener {
                            update {
                                status.text = attempt.display()
                                action.text = "Send test"
                                action.isEnabled = true
                                action.setOnClickListener {
                                    val token = attempt.start()
                                    status.text = attempt.display()
                                    messages.sendMessage(node.id, token.toByteArray(Charsets.UTF_8))
                                        .addOnSuccessListener {
                                            update { attempt.sent(token, true); status.text = attempt.display() }
                                        }.addOnFailureListener {
                                            update { attempt.sent(token, false); status.text = attempt.display() }
                                        }
                                }
                            }
                        }
                    }
                }
            }
        }
        return panel
    }

    override fun onDestroyView() {
        removeListener?.invoke()
        removeListener = null
        super.onDestroyView()
    }
}

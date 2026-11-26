package com.xiaomi.xms.wearable.demo.ui.message

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
    private val handler = Handler(Looper.getMainLooper())
    private var removeListener: (() -> Unit)? = null
    private var activeBenchmark: EchoBenchmark? = null

    override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
        val context = requireContext()
        val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val status = TextView(context)
        val benchmarkStatus = TextView(context).apply { text = "50 round-trip tests: Ready" }
        val action = Button(context).apply { text = "Connect" }
        val benchmarkAction = Button(context).apply {
            text = "Run 50 tests"
            isEnabled = false
        }
        panel.addView(action)
        panel.addView(status)
        panel.addView(benchmarkAction)
        panel.addView(benchmarkStatus)

        val nodes = Wearable.getNodeApi(context.applicationContext)
        val messages = Wearable.getMessageApi(context.applicationContext)
        val attempt = EchoAttempt()
        var measurement: EchoBenchmark? = null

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
                        val connection = object : EchoBenchmark.Connection {
                            override fun send(token: String, callback: EchoBenchmark.SendCallback) {
                                messages.sendMessage(node.id, token.toByteArray(Charsets.UTF_8))
                                    .addOnSuccessListener { handler.post { callback.complete(true) } }
                                    .addOnFailureListener { handler.post { callback.complete(false) } }
                            }
                        }
                        val clock = object : EchoBenchmark.Clock {
                            override fun nowMillis(): Long = SystemClock.elapsedRealtime()
                        }
                        val scheduler = object : EchoBenchmark.Scheduler {
                            override fun after(delayMillis: Long, task: Runnable): EchoBenchmark.Cancellable {
                                val timeout = Runnable { task.run() }
                                handler.postDelayed(timeout, delayMillis)
                                return object : EchoBenchmark.Cancellable {
                                    override fun cancel() {
                                        handler.removeCallbacks(timeout)
                                    }
                                }
                            }
                        }
                        val benchmark = EchoBenchmark(connection, clock, scheduler,
                            { snapshot ->
                                update {
                                    benchmarkStatus.text = "50 round-trip tests\n${snapshot.display()}"
                                    benchmarkAction.isEnabled = !snapshot.running
                                    action.isEnabled = !snapshot.running
                                }
                            })
                        measurement = benchmark
                        activeBenchmark = benchmark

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
                                measurement?.received(reply)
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
                                benchmarkAction.isEnabled = true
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
                                benchmarkAction.setOnClickListener {
                                    measurement?.start()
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
        activeBenchmark?.cancel()
        activeBenchmark = null
        removeListener?.invoke()
        removeListener = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroyView()
    }
}

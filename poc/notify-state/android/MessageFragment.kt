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
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.xiaomi.xms.wearable.Wearable
import com.xiaomi.xms.wearable.message.OnMessageReceivedListener
import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import kotlin.random.Random

class MessageFragment : Fragment() {
    private val handler = Handler(Looper.getMainLooper())
    private var removeListener: (() -> Unit)? = null

    override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
        val context = requireContext()
        val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val connect = Button(context).apply { text = "Connect" }
        val set = Button(context).apply {
            text = "Send set"
            isEnabled = false
        }
        val rest = Button(context).apply {
            text = "Send rest"
            isEnabled = false
        }
        val probes = listOf(1023, 1024, 1025).associateWith { size ->
            Button(context).apply {
                text = "Send $size bytes"
                isEnabled = false
            }
        }
        val sendButtons = listOf(set, rest) + probes.values
        val link = TextView(context).apply { text = "Open the Notify state demo on the band" }
        val result = TextView(context)
        (listOf(connect, link) + sendButtons + result).forEach { panel.addView(it) }
        val scroll = ScrollView(context).apply { addView(panel) }

        val nodes = Wearable.getNodeApi(context.applicationContext)
        val messages = Wearable.getMessageApi(context.applicationContext)
        var pending: StateEcho? = null
        var timeout: Runnable? = null
        var deadline = 0L
        var sendStatus = ""
        var receiptStatus = ""

        fun update(block: () -> Unit) {
            handler.post { if (view === scroll) block() }
        }

        fun ready(enabled: Boolean) {
            sendButtons.forEach { it.isEnabled = enabled }
        }

        fun showResult() {
            result.text = "$sendStatus\n$receiptStatus"
        }

        fun finish(outcome: String) {
            timeout?.let { handler.removeCallbacks(it) }
            timeout = null
            pending = null
            receiptStatus = outcome
            showResult()
            ready(true)
            connect.isEnabled = true
        }

        fun expire() {
            finish("No exact echo within 5 s\n$receiptStatus")
        }

        fun connectionFailed(reason: String) {
            link.text = reason
            connect.isEnabled = true
        }

        connect.setOnClickListener {
            connect.isEnabled = false
            ready(false)
            removeListener?.invoke()
            removeListener = null
            link.text = "Looking for the band"
            nodes.connectedNodes.addOnFailureListener {
                update { connectionFailed("Could not retrieve connected devices") }
            }.addOnSuccessListener { devices ->
                update {
                    val node = devices.singleOrNull()
                    if (node == null) {
                        connectionFailed("Connect one band in Notify and retry")
                        return@update
                    }

                    fun send(phase: String, probeSize: Int? = null) {
                        val id = nextId()
                        val json = context.assets.open("ok-state-$phase.json")
                            .bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
                        json.put("id", id)
                        val echo = if (probeSize == null) {
                            StateEcho(id, json.toString())
                        } else {
                            json.put("exercise", "${json.getString("exercise")} · probe")
                            StateEcho.sizedProbe(id, json.toString(), probeSize)
                        }
                        pending = echo
                        deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
                        val label = if (probeSize == null) phase else "Probe $probeSize bytes"
                        sendStatus = "$label $id — TX state: ${echo.sentSize()} UTF-8 bytes"
                        receiptStatus = "Waiting for echo (5 s)"
                        showResult()
                        ready(false)
                        connect.isEnabled = false
                        val expiry = Runnable { if (pending === echo) expire() }
                        timeout = expiry
                        handler.postDelayed(expiry, TIMEOUT_MS)
                        messages.sendMessage(node.id, echo.payload()).addOnFailureListener {
                            update { if (pending === echo) finish("Send failed") }
                        }
                    }

                    val listener = OnMessageReceivedListener { _, bytes ->
                        update received@{
                            val echo = pending ?: return@received
                            if (SystemClock.elapsedRealtime() >= deadline) {
                                expire()
                                return@received
                            }
                            try {
                                val envelope = Charsets.UTF_8.newDecoder()
                                    .decode(ByteBuffer.wrap(bytes)).toString()
                                val stateText = JSONObject(envelope).get("str") as? String
                                    ?: throw JSONException("Expected string payload")
                                val id = JSONObject(stateText).getString("id")
                                val sizes = "RX state: ${StateEcho.utf8(stateText).size} UTF-8 bytes" +
                                    "\nRX Notify envelope: ${bytes.size} UTF-8 bytes"
                                when (echo.verify(id, stateText)) {
                                    StateEcho.Result.EXACT -> finish("Exact echo\n$sizes")
                                    StateEcho.Result.ALTERED -> {
                                        receiptStatus = "Altered echo\n$sizes"
                                        showResult()
                                    }
                                    StateEcho.Result.UNRELATED -> Unit
                                }
                            } catch (invalid: JSONException) {
                                receiptStatus = "Invalid echo (RX: ${bytes.size} bytes)"
                                showResult()
                            } catch (invalid: CharacterCodingException) {
                                receiptStatus = "Invalid UTF-8 (RX: ${bytes.size} bytes)"
                                showResult()
                            }
                        }
                    }
                    removeListener = { messages.removeListener(node.id) }
                    messages.addListener(node.id, listener).addOnFailureListener {
                        update { connectionFailed("Could not register the receiver") }
                    }.addOnSuccessListener {
                        update {
                            link.text = "Receiver ready"
                            connect.isEnabled = true
                            ready(true)
                            set.setOnClickListener { send("set") }
                            rest.setOnClickListener { send("rest") }
                            probes.forEach { (size, button) ->
                                button.setOnClickListener { send("set", size) }
                            }
                        }
                    }
                }
            }
        }
        return scroll
    }

    override fun onDestroyView() {
        removeListener?.invoke()
        removeListener = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroyView()
    }

    private companion object {
        const val TIMEOUT_MS = 5000L
        var sequence = Random.nextInt(100_000_000, 500_000_000)

        fun nextId(): String {
            sequence = if (sequence == 999_999_999) 100_000_000 else sequence + 1
            return "p-$sequence"
        }
    }
}

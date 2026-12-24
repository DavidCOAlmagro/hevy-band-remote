package io.github.davidcoalmagro.hevybandremote.bandlink

import android.content.Context
import com.xiaomi.xms.wearable.Wearable
import com.xiaomi.xms.wearable.message.OnMessageReceivedListener
import com.xiaomi.xms.wearable.service.OnServiceConnectionListener

// Private file: the only one that imports the Notify AAR (xms-wearable-lib). Same calls as
// NotifyBridge.kt, which is the PoC 5 entry point.

class WearableTransport(context: Context) : NotifyTransport {
    override var onServiceLost: () -> Unit = {}

    // Nothing is touched until the first workout opens the link, where the errors are caught.
    private val messages by lazy { Wearable.getMessageApi(context.applicationContext) }
    private val nodes by lazy {
        Wearable.getServiceApi(context.applicationContext)
            .registerServiceConnectionListener(object : OnServiceConnectionListener {
                override fun onServiceConnected() = Unit

                override fun onServiceDisconnected() = onServiceLost()
            })
        Wearable.getNodeApi(context.applicationContext)
    }

    override fun connectedNodeIds(onResult: (List<String>?) -> Unit) {
        nodes.connectedNodes
            .addOnFailureListener { onResult(null) }
            .addOnSuccessListener { devices -> onResult(devices.map { it.id }) }
    }

    override fun addReceiver(
        nodeId: String,
        onBytes: (ByteArray) -> Unit,
        onReady: () -> Unit,
        onError: () -> Unit,
    ) {
        // Callbacks may come from another thread; NotifyBandLink moves them to the main one.
        messages.addListener(nodeId, OnMessageReceivedListener { _, bytes -> onBytes(bytes) })
            .addOnFailureListener { onError() }
            .addOnSuccessListener { onReady() }
    }

    override fun removeReceiver(nodeId: String) {
        messages.removeListener(nodeId)
    }

    override fun send(nodeId: String, bytes: ByteArray) {
        messages.sendMessage(nodeId, bytes)
    }
}

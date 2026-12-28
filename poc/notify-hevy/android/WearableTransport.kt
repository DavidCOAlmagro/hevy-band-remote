package io.github.davidcoalmagro.hevybandremote.bandlink

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import com.xiaomi.xms.wearable.Wearable
import com.xiaomi.xms.wearable.auth.Permission
import com.xiaomi.xms.wearable.message.OnMessageReceivedListener
import com.xiaomi.xms.wearable.tasks.Task

// Private file: the only one that imports the Notify AAR (xms-wearable-lib). Same calls as
// NotifyBridge.kt, which is the PoC 5 entry point.

/**
 * It binds to Notify itself, because the binding of the library does not survive an update of Notify
 * (seen on 2026-12-28). Android stops Notify twice: the library binds again after the first stop, the
 * second one kills that attempt, and the library waits for it forever, queueing every call. And if it
 * does connect, Notify may not be ready yet and answers with an exception that closes this app.
 *
 * The one-letter names belong to the AAR whose hash is in COMPILAR.md: check them if it changes.
 * d: waiting for the service, e: queued calls, f: the service, i: its own connection, l: receiver.
 */
class WearableTransport(context: Context) : NotifyTransport {
    override var onServiceLost: () -> Unit = {}

    private val app = context.applicationContext

    // Nothing is touched until the first workout opens the link, where the errors are caught.
    private val nodes by lazy {
        Wearable.getNodeApi(app).also { // creating it binds at once: undo that
            unbind(it.apiClient.i)
            it.apiClient.d = false
        }
    }
    private val messages by lazy { Wearable.getMessageApi(app) }
    private val client get() = nodes.apiClient

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            try {
                client.i.onServiceConnected(name, service)
            } catch (_: RuntimeException) {
                onServiceLost() // Notify has just been updated and is not ready
            }
        }

        override fun onServiceDisconnected(name: ComponentName) = onServiceLost()

        override fun onBindingDied(name: ComponentName) = onServiceLost()

        override fun onNullBinding(name: ComponentName) = onServiceLost()
    }

    override fun connectedNodeIds(onResult: (List<String>?) -> Unit) {
        bind()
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
        bind()
        // Callbacks may come from another thread; NotifyBandLink moves them to the main one.
        messages.addListener(nodeId, OnMessageReceivedListener { _, bytes -> onBytes(bytes) })
            .addOnFailureListener { onError() }
            .addOnSuccessListener { onReady() }
    }

    override fun removeReceiver(nodeId: String) {
        bind()
        messages.removeListener(nodeId)
    }

    override fun send(nodeId: String, bytes: ByteArray) {
        bind()
        messages.sendMessage(nodeId, bytes)
    }

    /** A notification on the band, which makes it vibrate. */
    fun notice(title: String, text: String) = ask("notice", Permission.NOTIFY) { id ->
        Wearable.getNotifyApi(app).sendNotify(id, title, text)
    }

    /** Opens the quick app on the band. It does not turn the screen on. */
    fun openBandApp() = ask("open app", Permission.DEVICE_MANAGER) { id -> nodes.launchWearApp(id, "/pages/live") }

    /** Runs [call] on the only band there is. If Notify has not granted [permission], it is asked for. */
    private fun ask(what: String, permission: Permission, call: (String) -> Task<*>) {
        val refused = { step: String, error: Exception? -> Log.w("HevyRemote", "$what, $step: ${error?.message}"); Unit }
        Log.i("HevyRemote", "$what: asked")
        try {
            bind()
            val auth = Wearable.getAuthApi(app)
            nodes.connectedNodes.addOnFailureListener { refused("band", it) }.addOnSuccessListener { devices ->
                val id = devices.singleOrNull()?.id ?: return@addOnSuccessListener refused("no band", null)
                val run = {
                    call(id).addOnFailureListener { refused("failed", it) }.addOnSuccessListener { Log.i("HevyRemote", "$what: done") }
                    Unit
                }
                auth.checkPermission(id, permission).addOnFailureListener { refused("check", it) }.addOnSuccessListener { granted ->
                    if (granted) {
                        run()
                    } else {
                        auth.requestPermission(id, permission)
                            .addOnFailureListener { refused("permission", it) }
                            .addOnSuccessListener { run() }
                    }
                }
            }
        } catch (error: RuntimeException) {
            refused("Notify", error) // an extra that fails must not close the app
        }
    }

    override fun reset() {
        unbind(connection)
        synchronized(client.e) { client.e.clear() }
        client.f = null
        client.l = null // otherwise a new receiver is rejected: "you have registered"
        client.d = false
    }

    /** Goes before every call: with no service and nobody waiting for it, the library would bind on its own. */
    private fun bind() {
        if (client.f != null || client.d) return
        val service = Intent("com.xiaomi.wearable.XMS_WEARABLE_SERVICE").setPackage("com.mc.xiaomi1")
        client.d = true
        if (!app.bindService(service, connection, Context.BIND_AUTO_CREATE)) {
            reset()
            throw IllegalStateException("Notify is not available")
        }
    }

    private fun unbind(target: ServiceConnection) {
        try {
            app.unbindService(target)
        } catch (_: IllegalArgumentException) {
            // It was not bound.
        }
    }
}

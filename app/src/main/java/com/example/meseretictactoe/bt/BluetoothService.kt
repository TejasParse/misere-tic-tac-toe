package com.example.meseretictactoe.bt

import android.bluetooth.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.IOException
import java.util.UUID

class BluetoothService(private val context: Context) {

    interface Listener {
        fun onLog(msg: String)
        fun onConnected(deviceName: String)
        fun onDisconnected()
        fun onMessageReceived(text: String)
    }

    @Volatile private var listener: Listener? = null
    fun attachListener(l: Listener) {
        listener = l
        Log.i("LISTENER", "Attached listener" + l.toString())
    }
    fun detachListener() {
        listener = null
        Log.i("LISTENER", "Detached!!!")
    }

    private fun notifyLog(msg: String) { main.post { listener?.onLog(msg) } }
    private fun notifyConnected(name: String) { main.post { listener?.onConnected(name) } }
    private fun notifyDisconnected() { main.post { listener?.onDisconnected() } }
    private fun notifyRx(text: String) { main.post { listener?.onMessageReceived(text) } }

    // ==== existing fields (unchanged) ====
    private val APP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val APP_NAME = "BtMini"
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var acceptThread: AcceptThread? = null
    private var connectThread: ConnectThread? = null
    private var connectedThread: ConnectedThread? = null
    val isConnected: Boolean get() = connectedThread != null

    private val main = Handler(Looper.getMainLooper())

    enum class Role { SERVER, CLIENT }

    @Volatile private var role: Role? = null
    val currentRole: Role? get() = role

    fun startServer() {
        if (acceptThread != null) return
        acceptThread = AcceptThread().also { it.start() }
        notifyLog("Server: listening…")
    }

    fun connect(device: BluetoothDevice) {
        stopClient()
        role = Role.CLIENT
        connectThread = ConnectThread(device).also { it.start() }
        notifyLog("Client: connecting to ${device.name ?: device.address}…")
    }

    fun send(text: String): Boolean {
        val t = connectedThread
        Log.i("What is happening?", t.toString())
        if (t == null) {
            notifyLog("Send dropped: no active connection")
            return false
        }
        return try {
            t.write((text + "\n").toByteArray())
            true
        } catch (e: IOException) {
            notifyLog("Send error (write threw): ${e.message}")
            false
        }
    }

    fun stopAll() {
        role = null
        acceptThread?.cancel(); acceptThread = null
        connectThread?.cancel(); connectThread = null
        connectedThread?.cancel(); connectedThread = null
    }

    private fun manageConnection(socket: BluetoothSocket) {
        val deviceName = socket.remoteDevice?.name ?: "Unknown"
        connectedThread?.cancel()
        connectedThread = ConnectedThread(socket).also { it.start() }
        notifyConnected(deviceName)
    }

    private fun stopClient() {
        connectThread?.cancel(); connectThread = null
    }

    private inner class AcceptThread : Thread() {
        private val server: BluetoothServerSocket? = try {
            adapter?.listenUsingRfcommWithServiceRecord(APP_NAME, APP_UUID)
        } catch (e: IOException) { null }

        override fun run() {
            while (true) {
                val socket = try { server?.accept() } catch (_: IOException) { null }
                if (socket != null) {
                    role = Role.SERVER
                    notifyLog("Server: accepted from ${socket.remoteDevice.address}")
                    try { server?.close() } catch (_: IOException) {}
                    manageConnection(socket)
                    break
                }
            }
        }
        fun cancel() { try { server?.close() } catch (_: IOException) {} }
    }

    private inner class ConnectThread(private val device: BluetoothDevice) : Thread() {
        private val client: BluetoothSocket? = try {
            device.createRfcommSocketToServiceRecord(APP_UUID)
        } catch (e: IOException) { null }

        override fun run() {
            adapter?.cancelDiscovery()
            try {
                client?.connect()
                notifyLog("Client: connected")
                client?.let { manageConnection(it) }
            } catch (e: IOException) {
                notifyLog("Client: connect failed: ${e.message}")
                try { client?.close() } catch (_: IOException) {}
            }
        }
        fun cancel() { try { client?.close() } catch (_: IOException) {} }
    }

    private inner class ConnectedThread(private val socket: BluetoothSocket) : Thread() {
        private val inStream = socket.inputStream
        private val outStream = socket.outputStream
        private val buffer = ByteArray(1024)

        override fun run() {
            notifyLog("I/O: read loop started")
            while (true) {
                val bytes = try { inStream.read(buffer) } catch (_: IOException) { -1 }
                if (bytes == -1) break
                val text = buffer.copyOf(bytes).decodeToString().trim()
                if (text.isNotEmpty()) notifyRx(text)
            }
            notifyLog("I/O: read loop ended")
            notifyDisconnected()
        }

        fun write(bytes: ByteArray) {
            try {
                outStream.write(bytes)
                outStream.flush()
                notifyLog("I/O: wrote ${bytes.size} byte(s)")
            } catch (e: IOException) {
                notifyLog("Send error: ${e.message}")
                Log.i("What is happening?", "Failed writing I/O Bytes")
            }

        }

        fun cancel() { try { socket.close() } catch (_: IOException) {} }
    }
}

package com.example.meseretictactoe.bt

import android.bluetooth.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.IOException
import java.util.UUID

class BluetoothService(private val context: Context, private val listener: Listener) {

    interface Listener {
        fun onLog(msg: String)
        fun onConnected(deviceName: String)
        fun onDisconnected()
        fun onMessageReceived(text: String)
    }

    // Standard SPP UUID — same on both devices
    private val APP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val APP_NAME = "BtMini"

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private var acceptThread: AcceptThread? = null
    private var connectThread: ConnectThread? = null
    private var connectedThread: ConnectedThread? = null

    private val main = Handler(Looper.getMainLooper())

    fun startServer() {
        if (acceptThread != null) return
        acceptThread = AcceptThread().also { it.start() }
        log("Server: listening…")
    }

    fun connect(device: BluetoothDevice) {
        stopClient()
        connectThread = ConnectThread(device).also { it.start() }
        log("Client: connecting to ${device.name ?: device.address}…")
    }

    fun send(text: String) {
        connectedThread?.write((text + "\n").toByteArray())
    }

    fun stopAll() {
        acceptThread?.cancel(); acceptThread = null
        connectThread?.cancel(); connectThread = null
        connectedThread?.cancel(); connectedThread = null
    }

    private fun manageConnection(socket: BluetoothSocket) {
        val deviceName = socket.remoteDevice?.name ?: "Unknown"
        connectedThread?.cancel()
        connectedThread = ConnectedThread(socket).also { it.start() }
        main.post { listener.onConnected(deviceName) }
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
                    log("Server: accepted from ${socket.remoteDevice.address}")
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
                log("Client: connected")
                client?.let { manageConnection(it) }
            } catch (e: IOException) {
                log("Client: connect failed: ${e.message}")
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
            while (true) {
                val bytes = try { inStream.read(buffer) } catch (_: IOException) { -1 }
                if (bytes == -1) break
                val text = buffer.copyOf(bytes).decodeToString().trim()
                if (text.isNotEmpty()) main.post { listener.onMessageReceived(text) }
            }
            main.post { listener.onDisconnected() }
        }

        fun write(bytes: ByteArray) {
            try { outStream.write(bytes) } catch (e: IOException) { log("Send error: ${e.message}") }
        }
        fun cancel() { try { socket.close() } catch (_: IOException) {} }
    }

    private fun log(msg: String) = main.post { listener.onLog(msg) }
}

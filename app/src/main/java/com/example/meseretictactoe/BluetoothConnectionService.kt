package com.example.meseretictactoe

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.os.Bundle
import android.os.Handler
import android.util.Log
import com.google.gson.Gson
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class BluetoothConnectionService(private var handler: Handler?) {

    private val TAG = "BluetoothService"
    private val APP_NAME = "MesereTicTacToe"
    // Standard UUID for SPP (Serial Port Profile)
    private val MY_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private var bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var acceptThread: AcceptThread? = null
    private var connectThread: ConnectThread? = null
    private var connectedThread: ConnectedThread? = null
    @Volatile // Ensure visibility across threads
    internal var connectionState = STATE_NONE

    companion object {
        // Constants describing the current connection state
        const val STATE_NONE = 0       // We're doing nothing
        const val STATE_LISTEN = 1     // Now listening for incoming connections (Server mode)
        const val STATE_CONNECTING = 2 // Now initiating an outgoing connection (Client mode)
        const val STATE_CONNECTED = 3  // Now connected to a remote device

        // Constants for Handler message types
        const val MESSAGE_STATE_CHANGE = 1 // Sent when connection state changes
        const val MESSAGE_READ = 2         // Sent when data is received
        const val MESSAGE_WRITE = 3        // Sent when data is successfully written (Optional)
        const val MESSAGE_DEVICE_NAME = 4  // Sent when connection established, contains device name
        const val MESSAGE_TOAST = 5        // Sent to show short messages (e.g., errors)

        // Keys for Handler message Bundle
        const val DEVICE_NAME = "device_name"
        const val TOAST = "toast"
    }

    // --- Public Methods ---

    /**
     * Update the Handler that messages are sent to.
     * @param newHandler The new handler. Can be null.
     */
    @Synchronized
    fun updateHandler(newHandler: Handler?) {
        Log.d(TAG, "Updating handler to: ${newHandler?.javaClass?.simpleName ?: "null"}")
        handler = newHandler
    }

    /**
     * Get the current Handler.
     */
    @Synchronized
    fun getHandler(): Handler? {
        return handler
    }


    /**
     * Start the service in server mode (listening for incoming connections).
     */
    @Synchronized
    fun startServer() {
        Log.d(TAG, "startServer called")
        // Cancel any threads trying to connect or already connected
        cancelConnectThread()
        cancelConnectedThread()

        // Start the listening thread if not already running or if it has finished
        if (acceptThread == null || !acceptThread!!.isAlive) {
            if (acceptThread != null) {
                Log.d(TAG, "startServer: Existing AcceptThread was dead, creating new one.")
            }
            acceptThread = AcceptThread()
            acceptThread?.start() // Start the new thread
            updateState(STATE_LISTEN) // Set state *after* creating thread
        } else {
            Log.d(TAG, "startServer: AcceptThread already running.")
            // If already listening, ensure state is correct
            if (connectionState != STATE_LISTEN) {
                updateState(STATE_LISTEN)
            }
        }
    }

    /**
     * Start an attempt to connect to a specific device (client mode).
     * @param device The BluetoothDevice to connect to.
     */
    @SuppressLint("MissingPermission") // Permissions checked in Lobby
    @Synchronized
    fun connectClient(device: BluetoothDevice) {
        var deviceNameForLog = "Unknown"
        try { deviceNameForLog = device.name ?: "No Name" } catch (e: SecurityException) { deviceNameForLog = "Name Hidden"}
        Log.d(TAG, "connectClient called for device: $deviceNameForLog [${device.address}]")

        // Cancel any thread attempting to make a connection *right now*
        if (connectionState == STATE_CONNECTING && connectThread != null) {
            Log.d(TAG, "connectClient: Cancelling existing ConnectThread.")
            cancelConnectThread()
        }
        // Cancel any thread currently *running* a connection
        if (connectedThread != null) {
            Log.d(TAG, "connectClient: Cancelling existing ConnectedThread.")
            cancelConnectedThread()
        }

        // Start the thread to connect with the given device
        Log.d(TAG, "Creating and starting ConnectThread for ${device.address}.")
        connectThread = ConnectThread(device)
        connectThread?.start()
        updateState(STATE_CONNECTING)
    }

    /**
     * Called by AcceptThread or ConnectThread when a connection is successful.
     * Starts the ConnectedThread to handle data transfer.
     * @param socket The BluetoothSocket on which the connection was made.
     * @param device The BluetoothDevice that has been connected.
     */
    @SuppressLint("MissingPermission") // Permissions checked in Lobby/before call
    @Synchronized
    private fun handleConnectedSocket(socket: BluetoothSocket, device: BluetoothDevice) {
        var deviceNameForLog = "Unknown"
        try { deviceNameForLog = device.name ?: "No Name" } catch (e: SecurityException) { deviceNameForLog = "Name Hidden"}
        Log.i(TAG, "handleConnectedSocket: Connection established with $deviceNameForLog [${device.address}]")

        // Cancel the thread that completed the connection (ConnectThread)
        cancelConnectThread()
        // Cancel any *other* thread currently running a connection (should be null)
        cancelConnectedThread()
        // Cancel the accept thread so we don't listen for more connections
        cancelAcceptThread()

        // Start the thread to manage the connection and perform transmissions
        Log.d(TAG, "handleConnectedSocket: Starting ConnectedThread.")
        connectedThread = ConnectedThread(socket)
        connectedThread?.start() // This will start the read loop

        // Send the name of the connected device back to the UI Activity's Handler
        sendDeviceNameToHandler(device)

        // Update state *after* everything is set up
        updateState(STATE_CONNECTED)
        Log.i(TAG, "handleConnectedSocket: Service state set to CONNECTED.")
    }

    /**
     * Stop all Bluetooth threads (Accept, Connect, Connected).
     */
    @Synchronized
    fun stop() {
        Log.d(TAG, "stop() called")
        cancelConnectThread()
        cancelConnectedThread()
        cancelAcceptThread() // This will close the server socket
        updateState(STATE_NONE)
        Log.d(TAG, "stop(): All threads cancelled, state set to NONE.")
    }

    /**
     * Write data to the ConnectedThread in an unsynchronized manner.
     * @param out The bytes to write.
     */
    fun write(out: ByteArray) {
        val r: ConnectedThread?
        synchronized(this) {
            if (connectionState != STATE_CONNECTED || connectedThread == null) {
                Log.w(TAG,"write: Not connected or ConnectedThread is null. Cannot write.")
                return
            }
            r = connectedThread
        }
        r?.write(out)
    }

    /**
     * Convenience method to send a GameMessage object as JSON.
     * @param message The GameMessage object to send.
     */
    fun sendGameMessage(message: GameMessage) {
        val currentStateSnapshot = connectionState
        if (currentStateSnapshot != STATE_CONNECTED) {
            val isInitialClientMsg = message.metadata.choices.getOrNull(1)?.name?.isNotEmpty() == true &&
                    message.metadata.choices.getOrNull(0)?.name?.isEmpty() == true &&
                    message.gameState.turn == 0

            if (!isInitialClientMsg) {
                Log.w(TAG,"sendGameMessage: Cannot send non-initial message, not connected (State: $currentStateSnapshot).")
                return
            } else {
                Log.d(TAG, "sendGameMessage: Allowing initial client message send attempt (State: $currentStateSnapshot).")
            }
        }

        try {
            val gson = Gson()
            val jsonString = gson.toJson(message)
            Log.d(TAG, "sendGameMessage: Attempting to send JSON (length ${jsonString.length}): $jsonString")
            if (jsonString.isNotEmpty()) {
                write(jsonString.toByteArray(Charsets.UTF_8))
            } else {
                Log.w(TAG, "sendGameMessage: JSON string was empty.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "sendGameMessage: Error converting message to JSON or writing: ${e.message}", e)
            sendToastToHandler("Error sending data")
        }
    }


    // --- Private Helper Methods ---

    @Synchronized
    private fun updateState(newState: Int) {
        val oldState = connectionState
        if (oldState == newState) return
        Log.i(TAG, "updateState() $oldState -> $newState")
        connectionState = newState
        handler?.obtainMessage(MESSAGE_STATE_CHANGE, newState, oldState)?.sendToTarget()
    }

    @SuppressLint("MissingPermission") // Permissions checked before connect/accept
    private fun sendDeviceNameToHandler(device: BluetoothDevice) {
        var deviceName = "Unknown Device"
        try {
            deviceName = device.name ?: "Unknown (No Name)"
            Log.d(TAG, "Sending device name to handler: $deviceName")
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException getting device name: ${e.message}")
            deviceName = "Name Hidden (Permission Error)"
        } catch (e: Exception) {
            Log.e(TAG, "Exception getting device name: ${e.message}", e)
            deviceName = "Name Error"
        } finally {
            val msg = handler?.obtainMessage(MESSAGE_DEVICE_NAME)
            val bundle = Bundle().apply { putString(DEVICE_NAME, deviceName) }
            msg?.data = bundle
            if (msg != null) {
                handler?.sendMessage(msg)
            } else {
                Log.w(TAG, "sendDeviceNameToHandler: Handler is null, cannot send device name.")
            }
        }
    }

    private fun connectionFailed() {
        Log.e(TAG, "connectionFailed()")
        sendToastToHandler("Unable to connect to device")
        updateState(STATE_NONE)
        this.startServer() // Restart listening
    }

    private fun connectionLost() {
        Log.e(TAG, "connectionLost()")
        sendToastToHandler("Device connection was lost")
        updateState(STATE_NONE)
        this.startServer() // Restart listening
    }

    private fun sendToastToHandler(message: String) {
        Log.d(TAG, "Sending toast message: \"$message\"")
        val msg = handler?.obtainMessage(MESSAGE_TOAST)
        val bundle = Bundle().apply { putString(TOAST, message) }
        msg?.data = bundle
        if (msg != null) {
            handler?.sendMessage(msg)
        } else {
            Log.w(TAG, "sendToastToHandler: Handler is null, cannot send toast.")
        }
    }

    // --- Cancel helper methods ---
    @Synchronized
    private fun cancelConnectThread() {
        connectThread?.let { thread ->
            Log.d(TAG, "Cancelling ConnectThread.")
            thread.cancel() // Calls socket close
            connectThread = null
        }
    }
    @Synchronized
    private fun cancelConnectedThread() {
        connectedThread?.let { thread ->
            Log.d(TAG, "Cancelling ConnectedThread.")
            thread.cancel() // Calls socket close
            connectedThread = null
        }
    }
    @Synchronized
    private fun cancelAcceptThread() {
        acceptThread?.let { thread ->
            Log.d(TAG, "Cancelling AcceptThread.")
            thread.cancel() // Calls server socket close
            acceptThread = null
        }
    }

    // --- Inner Thread Classes ---

    /**
     * Thread runs while listening for incoming connections (Server Mode).
     */
    @SuppressLint("MissingPermission") // BLUETOOTH_CONNECT checked before startServer
    private inner class AcceptThread : Thread() {
        private val mmServerSocket: BluetoothServerSocket? by lazy {
            var tmp: BluetoothServerSocket? = null
            try {
                tmp = bluetoothAdapter?.listenUsingRfcommWithServiceRecord(APP_NAME, MY_UUID)
                Log.i(TAG, "AcceptThread: Server socket listenUsingRfcomm started successfully.")
            } catch (e: IOException) {
                Log.e(TAG, "AcceptThread: Socket listen() failed", e)
                sendToastToHandler("Failed to start Bluetooth listener.")
            } catch (se: SecurityException) {
                Log.e(TAG, "AcceptThread: SecurityException on listen(): ${se.message}")
                sendToastToHandler("Permission error starting Bluetooth server.")
            }
            tmp
        }

        override fun run() {
            name = "AcceptThread"
            Log.i(TAG, "AcceptThread: run() started, listening socket: $mmServerSocket")
            var socket: BluetoothSocket? = null
            val serverSocket = mmServerSocket ?: run {
                Log.e(TAG, "AcceptThread: Server socket was null at the start of run(). Exiting.")
                if (connectionState == STATE_LISTEN) updateState(STATE_NONE)
                return
            }

            while (connectionState != STATE_CONNECTED) {
                try {
                    Log.d(TAG, "AcceptThread: Waiting for incoming connection (serverSocket.accept)...")
                    socket = serverSocket.accept()
                    val remoteDeviceAddr = socket?.remoteDevice?.address ?: "Unknown Address"
                    Log.i(TAG, "AcceptThread: Connection accepted! Remote device: $remoteDeviceAddr")

                    if (socket != null) {
                        synchronized(this@BluetoothConnectionService) {
                            Log.d(TAG, "AcceptThread: Handling accepted socket. Current service state: $connectionState")
                            when (connectionState) {
                                STATE_LISTEN, STATE_CONNECTING -> {
                                    Log.d(TAG, "AcceptThread: Connection successful via accept(). Starting ConnectedThread.")
                                    handleConnectedSocket(socket, socket.remoteDevice)
                                }
                                STATE_NONE, STATE_CONNECTED -> {
                                    Log.w(TAG, "AcceptThread: Service state is $connectionState. Closing unwanted accepted socket.")
                                    try { socket.close() } catch (e: IOException) { Log.e(TAG, "Could not close unwanted accepted socket", e) }
                                }
                            }
                        }
                        if (connectionState == STATE_CONNECTED || connectionState == STATE_NONE) {
                            Log.d(TAG, "AcceptThread: Breaking loop after handling socket, state is $connectionState.")
                            break
                        }
                    } else {
                        Log.w(TAG, "AcceptThread: serverSocket.accept() returned null.")
                        break
                    }

                } catch (e: IOException) {
                    Log.d(TAG, "AcceptThread: IOException during accept(): ${e.message}")
                    synchronized(this@BluetoothConnectionService) {
                        if (connectionState == STATE_CONNECTED) {
                            Log.i(TAG, "AcceptThread: accept() failed likely because connection was established by ConnectThread. Exiting loop.")
                        } else if (mmServerSocket == null || this@BluetoothConnectionService.acceptThread == null) {
                            Log.i(TAG, "AcceptThread: accept() failed likely because server socket was intentionally closed. Exiting loop.")
                        } else if (connectionState == STATE_NONE) {
                            Log.i(TAG, "AcceptThread: accept() failed and state is NONE. Exiting loop.")
                        } else if (connectionState == STATE_LISTEN) {
                            Log.e(TAG, "AcceptThread: Socket accept() failed unexpectedly while in LISTEN state.", e)
                            sendToastToHandler("Error accepting connection. Still listening.")
                        } else if (connectionState == STATE_CONNECTING) {
                            Log.w(TAG, "AcceptThread: accept() failed while service is in CONNECTING state. Letting ConnectThread proceed/fail.")
                        } else {
                            Log.w(TAG, "AcceptThread: accept() failed in unexpected state: $connectionState")
                        }
                    }
                    break // Exit loop on ANY IOException
                } catch (e: Exception) {
                    Log.e(TAG, "AcceptThread: Unexpected exception during accept() loop", e)
                    sendToastToHandler("Unexpected error in listener thread.")
                    break
                }
            } // End while loop

            Log.i(TAG, "AcceptThread: Exiting run() method. Final service state: $connectionState")
            cancel() // Call cancel to close the socket and nullify reference
        } // End run()

        fun cancel() {
            Log.d(TAG, "AcceptThread: cancel() called.")
            try {
                mmServerSocket?.close()
                Log.d(TAG, "AcceptThread: Server socket closed successfully.")
            } catch (e: IOException) {
                Log.e(TAG, "AcceptThread: Could not close the server socket on cancel()", e)
            }
            synchronized(this@BluetoothConnectionService) {
                if (this@BluetoothConnectionService.acceptThread === this) {
                    this@BluetoothConnectionService.acceptThread = null
                    Log.d(TAG, "AcceptThread: Outer service reference nullified.")
                }
            }
        }
    } // End AcceptThread


    /**
     * Thread runs while attempting to make an outgoing connection (Client Mode).
     */
    @SuppressLint("MissingPermission") // BLUETOOTH_CONNECT/SCAN checked before connectClient
    private inner class ConnectThread(private val mmDevice: BluetoothDevice) : Thread() {
        private var mmSocket: BluetoothSocket? = null
        private val deviceAddress = mmDevice.address

        init {
            name = "ConnectThread-$deviceAddress"
            var tmpSocket: BluetoothSocket? = null
            var deviceNameForLog = "Unknown"
            try { deviceNameForLog = mmDevice.name ?: "No Name" } catch (e: SecurityException) { deviceNameForLog = "Name Hidden"}

            try {
                Log.d(TAG, "ConnectThread init: Creating RFCOMM socket to service record $MY_UUID for $deviceNameForLog [$deviceAddress]")
                tmpSocket = mmDevice.createRfcommSocketToServiceRecord(MY_UUID)
            } catch (e: IOException) {
                Log.e(TAG, "ConnectThread init: Socket create() failed for $deviceAddress", e)
                sendToastToHandler("Failed to create connection socket.")
            } catch (se: SecurityException) {
                Log.e(TAG, "ConnectThread init: SecurityException on create(): ${se.message}")
                sendToastToHandler("Permission error creating connection.")
            }
            mmSocket = tmpSocket
        }

        override fun run() {
            Log.i(TAG, "ConnectThread: BEGIN run() for $deviceAddress")
            try {
                if (bluetoothAdapter?.isDiscovering == true) {
                    Log.d(TAG, "ConnectThread run: Cancelling discovery.")
                    bluetoothAdapter?.cancelDiscovery()
                }
            } catch (se: SecurityException) {
                Log.e(TAG, "ConnectThread run: SecurityException cancelling discovery: ${se.message}")
            }

            val socket = mmSocket
            if (socket == null) {
                Log.e(TAG, "ConnectThread run: Socket is null, cannot connect. Exiting thread.")
                connectionFailed() // Report failure
                return
            }

            try {
                Log.d(TAG, "ConnectThread run: Attempting socket.connect() to $deviceAddress...")
                socket.connect()
                Log.i(TAG, "ConnectThread run: Socket connect successful!")

                // Connection successful, nullify this thread reference *before* handling socket
                synchronized(this@BluetoothConnectionService) {
                    connectThread = null
                }
                // Start the connected thread
                handleConnectedSocket(socket, mmDevice)

            } catch (e: IOException) {
                Log.e(TAG, "ConnectThread run: Unable to connect socket", e)
                try {
                    socket.close()
                    Log.d(TAG, "ConnectThread run: Socket closed due to connection failure.")
                } catch (e2: IOException) {
                    Log.e(TAG, "ConnectThread run: Unable to close() socket during connection failure", e2)
                }
                connectionFailed() // Report the failure
                return // Exit thread

            } catch (se: SecurityException) {
                Log.e(TAG, "ConnectThread run: SecurityException on connect(): ${se.message}")
                try { socket.close() } catch (e2: Exception) {}
                sendToastToHandler("Permission error during connection.")
                synchronized(this@BluetoothConnectionService) {
                    updateState(STATE_NONE) // Reset state
                    connectThread = null // Nullify reference
                }
                return
            }

            Log.i(TAG, "ConnectThread: END run() for $deviceAddress")
        } // End run()

        fun cancel() {
            Log.d(TAG, "ConnectThread: cancel() called for $deviceAddress")
            try {
                mmSocket?.close()
                Log.d(TAG, "ConnectThread: Client socket closed successfully.")
            } catch (e: IOException) {
                Log.e(TAG, "ConnectThread: Could not close the client socket on cancel()", e)
            }
            synchronized(this@BluetoothConnectionService) {
                if (this@BluetoothConnectionService.connectThread === this) {
                    this@BluetoothConnectionService.connectThread = null
                    Log.d(TAG, "ConnectThread: Outer service reference nullified.")
                }
            }
        }
    } // End ConnectThread


    /**
     * Thread runs during a connection with a remote device.
     */
    private inner class ConnectedThread(private val mmSocket: BluetoothSocket) : Thread() {
        private var mmInStream: InputStream? = null
        private var mmOutStream: OutputStream? = null
        private val remoteDeviceAddress = mmSocket.remoteDevice?.address ?: "Unknown"

        init {
            name = "ConnectedThread-$remoteDeviceAddress"
            Log.d(TAG, "ConnectedThread: Initializing streams for $remoteDeviceAddress.")
            try {
                mmInStream = mmSocket.inputStream
                mmOutStream = mmSocket.outputStream
                Log.d(TAG, "ConnectedThread: Streams obtained successfully.")
            } catch (e: IOException) {
                Log.e(TAG, "ConnectedThread: Temp sockets streams not created", e)
                sendToastToHandler("Failed to get communication streams.")
            }
        }

        // ### FULL UPDATED run() METHOD for ConnectedThread ###
        override fun run() {
            Log.i(TAG, "ConnectedThread: BEGIN run() read loop for $remoteDeviceAddress.")
            val buffer = ByteArray(2048) // Increased buffer size
            var numBytes: Int // Bytes returned from read()

            // Keep listening to the InputStream until an exception occurs
            while (true) { // ### FIX: Loop until break ###
                try {
                    // ### FIX: Removed faulty state check ###
                    // if (connectionState != STATE_CONNECTED) { ... }

                    val stream = mmInStream
                    if (stream == null) {
                        Log.e(TAG, "ConnectedThread: InputStream (mmInStream) is null. Calling connectionLost().")
                        connectionLost() // Treat as lost connection
                        break // Exit loop
                    }

                    // Read from the InputStream - this is blocking
                    Log.v(TAG, "ConnectedThread: Attempting blocking read...")
                    numBytes = stream.read(buffer) // This blocks until data or -1
                    Log.v(TAG, "ConnectedThread: read() returned $numBytes bytes.")

                    if (numBytes > 0) {
                        // We received data
                        val readData = buffer.copyOf(numBytes)
                        val readMsg = String(readData, Charsets.UTF_8)
                        Log.i(TAG,"ConnectedThread: Message received ($numBytes bytes): $readMsg")

                        // Send the obtained message to the UI Activity's Handler
                        handler?.obtainMessage(MESSAGE_READ, numBytes, -1, readMsg)?.sendToTarget()
                            ?: Log.w(TAG, "ConnectedThread: Handler is null, cannot send received message to UI.")

                    } else if (numBytes == -1) {
                        // End of stream indicated by remote device closing connection
                        Log.w(TAG, "ConnectedThread: InputStream read -1 (End of Stream). Calling connectionLost().")
                        connectionLost() // Notify handler
                        break // Exit loop
                    } else {
                        // numBytes was 0
                        Log.w(TAG, "ConnectedThread: Read 0 bytes. Looping again.")
                        try { sleep(50) } catch (ie: InterruptedException) {
                            Log.w(TAG, "ConnectedThread: Sleep interrupted.")
                            Thread.currentThread().interrupt() // Re-interrupt thread
                            connectionLost() // Assume interruption means connection lost
                            break
                        }
                    }
                } catch (e: IOException) {
                    val state = connectionState // Get current state
                    if (state == STATE_CONNECTED) {
                        // If we *thought* we were connected, this is a connection loss.
                        Log.w(TAG, "ConnectedThread: IOException during read (state=CONNECTED): ${e.message}. Calling connectionLost().")
                        connectionLost()
                    } else {
                        // If state is NONE, LISTEN, or CONNECTING, connection was already
                        // intentionally stopped. Just exit thread.
                        Log.i(TAG, "ConnectedThread: IOException during read (state=$state): ${e.message}. Loop exiting.")
                    }
                    break // Exit loop
                } catch (e: Exception) {
                    // Catch any other unexpected errors
                    Log.e(TAG, "ConnectedThread: Unexpected error during read loop", e)
                    connectionLost() // Assume connection is lost
                    break // Exit loop
                }
            } // End while(true) loop

            Log.i(TAG, "ConnectedThread: END run() read loop for $remoteDeviceAddress.")
        } // End run()
        // ### END OF FULL UPDATED run() METHOD ###


        /**
         * Write to the connected OutStream.
         */
        fun write(buffer: ByteArray) {
            val stream = mmOutStream
            if (stream == null) {
                Log.e(TAG, "ConnectedThread write: Output stream is null. Cannot write.")
                return
            }
            try {
                stream.write(buffer)
                Log.d(TAG, "ConnectedThread: Wrote ${buffer.size} bytes successfully.")
                // Optional: Share the sent message back to the UI Activity
                handler?.obtainMessage(MESSAGE_WRITE, buffer.size, -1, buffer)?.sendToTarget()
            } catch (e: IOException) {
                Log.e(TAG, "ConnectedThread: Error occurred when sending data", e)
                connectionLost() // Assume connection is lost if write fails
            } catch (e: Exception) {
                Log.e(TAG, "ConnectedThread: Unexpected exception during write", e)
                connectionLost()
            }
        }

        /** Will close the socket and cause the thread to finish. */
        fun cancel() {
            Log.d(TAG, "ConnectedThread: cancel() called for $remoteDeviceAddress")
            try {
                mmSocket.close() // Close the connection socket
                Log.d(TAG, "ConnectedThread: Socket closed successfully.")
            } catch (e: IOException) {
                Log.e(TAG, "ConnectedThread: Could not close the connect socket on cancel()", e)
            }
            // Nullify reference in outer class
            synchronized(this@BluetoothConnectionService) {
                if (this@BluetoothConnectionService.connectedThread === this) {
                    this@BluetoothConnectionService.connectedThread = null
                    Log.d(TAG, "ConnectedThread: Outer service reference nullified.")
                }
            }
        }
    } // End ConnectedThread

} // End BluetoothConnectionService
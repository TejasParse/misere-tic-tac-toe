package com.example.meseretictactoe

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class BluetoothLobbyActivity : AppCompatActivity() {

    private val TAG = "BluetoothLobby"
    companion object {
        private var bluetoothService: BluetoothConnectionService? = null
        private var isHost: Boolean = false

        fun getBluetoothService(): BluetoothConnectionService? {
            return bluetoothService
        }
    }

    private lateinit var lobbyHandler: Handler
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var connectedDeviceName: String? = null
    private lateinit var statusTextView: TextView
    private lateinit var pairingHelpButton: Button
    private lateinit var refreshButton: ImageButton
    private lateinit var pairedListView: ListView
    private lateinit var pairedDevicesAdapter: ArrayAdapter<String>
    private val pairedDeviceList = mutableListOf<BluetoothDevice>()
    private var isBluetoothSetupDone = false
    private var didLaunchGameActivity = false
    private var isBondStateReceiverRegistered = false
    private val bondStateReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            if (action == BluetoothDevice.ACTION_BOND_STATE_CHANGED) {
                val device: BluetoothDevice? = getParcelableExtraCompat(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                val state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                val prevState = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR)

                var deviceName = "Unknown"
                try { if (hasRequiredPermissions(Manifest.permission.BLUETOOTH_CONNECT)) deviceName = device?.name ?: "No Name" } catch (e: SecurityException) {}

                Log.i(TAG, "BondStateReceiver: Device $deviceName (${device?.address}) state changed $prevState -> $state")

                if ((state == BluetoothDevice.BOND_BONDED && prevState == BluetoothDevice.BOND_BONDING) ||
                    (state == BluetoothDevice.BOND_NONE && prevState == BluetoothDevice.BOND_BONDED)) {
                    Log.i(TAG, "BondStateReceiver: Bond state changed. Refreshing paired list soon.")
                    Handler(Looper.getMainLooper()).postDelayed({ queryPairedDevices() }, 1000)
                }
            }
        }
        private fun <T> getParcelableExtraCompat(intent: Intent?, key: String, clazz: Class<T>): T? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent?.getParcelableExtra(key, clazz)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(key) as? T
            }
        }
    }
    @SuppressLint("HandlerLeak")
    private fun setupHandler() {
        lobbyHandler = object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: android.os.Message) {
                if (isFinishing || isDestroyed) {
                    Log.w(TAG, "Handler received message ${msg.what} but activity finishing/destroyed. Ignoring.")
                    return
                }
                when (msg.what) {
                    BluetoothConnectionService.MESSAGE_STATE_CHANGE -> {
                        val oldState = msg.arg2
                        val newState = msg.arg1
                        Log.i(TAG, "Handler: MESSAGE_STATE_CHANGE: $oldState -> $newState")
                        updateStatusTextBasedOnState()

                        if (newState == BluetoothConnectionService.STATE_NONE) {
                            Log.d(TAG, "Handler: STATE_NONE received.")
                            if (oldState == BluetoothConnectionService.STATE_CONNECTED || oldState == BluetoothConnectionService.STATE_CONNECTING) {
                                Log.i(TAG, "Handler: STATE_NONE after connection attempt/loss. Restarting server.")
                                bluetoothService?.startServer()
                            }
                        } else if (newState == BluetoothConnectionService.STATE_CONNECTED) {
                            Toast.makeText(this@BluetoothLobbyActivity, "Connected!", Toast.LENGTH_SHORT).show()
                            val intent = Intent(this@BluetoothLobbyActivity, BluetoothGameActivity::class.java)
                            intent.putExtra("IS_HOST", isHost)
                            didLaunchGameActivity = true
                            startActivity(intent)
                            finish()
                        }
                    }
                    BluetoothConnectionService.MESSAGE_READ -> { /* Not handled */ }
                    BluetoothConnectionService.MESSAGE_DEVICE_NAME -> {
                        connectedDeviceName = msg.data.getString(BluetoothConnectionService.DEVICE_NAME)
                        Log.i(TAG, "Handler: Connected to device name: $connectedDeviceName")
                        if (bluetoothService?.connectionState == BluetoothConnectionService.STATE_CONNECTED) {
                            if (!isFinishing) runOnUiThread { statusTextView.text = "Connected to $connectedDeviceName" }
                        }
                    }
                    BluetoothConnectionService.MESSAGE_TOAST -> {
                        val toastMsg = msg.data.getString(BluetoothConnectionService.TOAST)
                        if (!isFinishing && !isDestroyed) {
                            Toast.makeText(this@BluetoothLobbyActivity, toastMsg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }
    private val requestEnableBluetooth: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                Log.i(TAG, "Bluetooth enabled by user.")
                handleBluetoothReady()
            } else {
                Log.e(TAG, "Bluetooth not enabled by user.")
                Toast.makeText(this, "Bluetooth is required for multiplayer.", Toast.LENGTH_LONG).show()
                finish()
            }
        }

    private val requestMultiplePermissions: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            var allGranted = true
            permissions.entries.forEach {
                if (!it.value) {
                    allGranted = false
                    Log.e(TAG, "Permission denied: ${it.key}")
                }
            }
            if (allGranted) {
                Log.i(TAG, "All required Bluetooth permissions granted.")
                setupBluetooth()
            } else {
                val deniedPermissions = permissions.filter { !it.value }.keys
                Log.e(TAG, "Required permissions denied: ${deniedPermissions.joinToString()}. Finishing activity.")
                Toast.makeText(this, "Required permissions denied. Cannot use Bluetooth features.", Toast.LENGTH_LONG).show()
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i(TAG, "onCreate: Starting.")
        didLaunchGameActivity = false

        try {
            setContentView(R.layout.activity_bluetooth_lobby)
            Log.d(TAG, "onCreate: ContentView set.")

            setupHandler()

            statusTextView = findViewById(R.id.statusTextView)
            pairingHelpButton = findViewById(R.id.pairingHelpButton)
            refreshButton = findViewById(R.id.refreshButton)
            pairedListView = findViewById(R.id.pairedListView)
            val backButton: ImageButton = findViewById(R.id.backButton)
            Log.d(TAG, "onCreate: All views initialized.")

            pairedDevicesAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
            pairedListView.adapter = pairedDevicesAdapter
            Log.d(TAG, "onCreate: Adapters set up.")

            backButton.setOnClickListener { finish() }
            pairingHelpButton.setOnClickListener { showPairingDialog() }
            refreshButton.setOnClickListener {
                Log.i(TAG, "Refresh button clicked.")
                queryPairedDevices()
                Toast.makeText(this, "Refreshing paired devices...", Toast.LENGTH_SHORT).show()
            }
            pairedListView.setOnItemClickListener { _, _, position, _ ->
                if (position >= 0 && position < pairedDeviceList.size && position < pairedDevicesAdapter.count) {
                    connectToDevice(pairedDeviceList[position])
                } else {
                    Log.e(TAG, "Invalid position ($position) clicked. List size: ${pairedDeviceList.size}, Adapter count: ${pairedDevicesAdapter.count}")
                    Toast.makeText(this, "Error selecting device. Please refresh.", Toast.LENGTH_SHORT).show()
                    queryPairedDevices()
                }
            }
            Log.d(TAG, "onCreate: Listeners set up.")

            checkPermissionsAndSetup()
            Log.d(TAG, "onCreate: Finished.")

        } catch (e: Exception) {
            Log.e(TAG, "CRASH in onCreate: ${e.message}", e)
            Toast.makeText(this, "Error starting Bluetooth lobby: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        Log.i(TAG, "onResume")
        bluetoothService?.updateHandler(lobbyHandler)

        if (!isBondStateReceiverRegistered) {
            val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            try {
                val receiverFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ContextCompat.RECEIVER_NOT_EXPORTED else 0
                ContextCompat.registerReceiver(this, bondStateReceiver, filter, receiverFlags)
                isBondStateReceiverRegistered = true
                Log.i(TAG, "onResume: BondStateReceiver registered.")
            } catch (e: Exception) {
                Log.e(TAG, "onResume: Error registering BondStateReceiver", e)
            }
        }

        if (hasRequiredPermissions(*getRequiredBluetoothPermissions().toTypedArray())) {
            Log.d(TAG, "onResume: Permissions OK.")
            if (isBluetoothSetupDone) {
                Log.d(TAG, "onResume: Bluetooth setup done.")
                if(bluetoothAdapter?.isEnabled == true) {
                    Log.i(TAG, "onResume: Adapter enabled.")
                    queryPairedDevices()
                    val currentState = bluetoothService?.connectionState
                    if (currentState == BluetoothConnectionService.STATE_NONE || currentState == BluetoothConnectionService.STATE_LISTEN) {
                        Log.i(TAG, "onResume: Service state ($currentState) is idle/listening. Ensuring server is started.")
                        isHost = true
                        bluetoothService?.startServer()
                    } else {
                        Log.i(TAG, "onResume: Service state is $currentState. Not starting server.")
                    }
                    updateStatusTextBasedOnState()

                } else if (bluetoothAdapter?.isEnabled == false) {
                    Log.w(TAG, "onResume: Adapter disabled, prompting user.")
                    checkBluetoothEnabled()
                }
            } else {
                Log.w(TAG, "onResume: Bluetooth setup not done, attempting setup.")
                setupBluetooth()
            }
        } else {
            Log.w(TAG,"onResume: Missing permissions. Triggering check...")
            checkPermissionsAndSetup()
        }
    }

    override fun onPause() {
        super.onPause()
        Log.i(TAG, "onPause")
        if (isBondStateReceiverRegistered) {
            try {
                unregisterReceiver(bondStateReceiver)
                isBondStateReceiverRegistered = false
                Log.i(TAG, "onPause: BondStateReceiver unregistered.")
            } catch (e: Exception) {
                Log.e(TAG, "onPause: Error unregistering BondStateReceiver", e)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.i(TAG, "onDestroy: isFinishing=$isFinishing, didLaunchGame=$didLaunchGameActivity")

        lobbyHandler.removeCallbacksAndMessages(null)

        if (isBondStateReceiverRegistered) {
            try { unregisterReceiver(bondStateReceiver); isBondStateReceiverRegistered = false } catch (e: Exception) {Log.w(TAG, "onDestroy: Error unregistering BondStateReceiver", e)}
        }
        if (isFinishing && !didLaunchGameActivity) {
            Log.i(TAG, "onDestroy: Stopping Bluetooth service because lobby is finishing WITHOUT launching game.")
            bluetoothService?.stop()
            bluetoothService = null
        } else if (isFinishing && didLaunchGameActivity) {
            Log.i(TAG,"onDestroy: Finishing, but didLaunchGameActivity is true. Assuming handoff. NOT stopping service.")
            if(bluetoothService?.getHandler() == lobbyHandler) {
                Log.d(TAG, "onDestroy: Clearing service handler before finishing for game activity.")
                bluetoothService?.updateHandler(null)
            }
        } else {
            Log.i(TAG,"onDestroy: Not finishing (e.g., config change?). NOT stopping service.")
        }
    }

    private fun checkPermissionsAndSetup() {
        Log.d(TAG, "checkPermissionsAndSetup: Checking permissions...")
        val requiredPermissions = getRequiredBluetoothPermissions()

        if (requiredPermissions.isNotEmpty()) {
            Log.i(TAG, "checkPermissionsAndSetup: Requesting permissions: ${requiredPermissions.joinToString()}")
            if (!isFinishing) runOnUiThread { statusTextView.text = "Requesting permissions..." }
            requestMultiplePermissions.launch(requiredPermissions.toTypedArray())
        } else {
            Log.i(TAG, "checkPermissionsAndSetup: All permissions already granted.")
            setupBluetooth()
        }
    }

    private fun setupBluetooth() {
        if (isBluetoothSetupDone) { Log.d(TAG, "setupBluetooth: Already done."); return }
        Log.i(TAG, "setupBluetooth: Setting up Bluetooth adapter...")

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager?
        bluetoothAdapter = bluetoothManager?.adapter

        if (bluetoothAdapter == null) {
            Log.e(TAG, "setupBluetooth: BluetoothAdapter is null. Device may not support Bluetooth.");
            Toast.makeText(this, "Bluetooth not supported on this device.", Toast.LENGTH_LONG).show();
            finish();
            return
        }

        Log.i(TAG, "setupBluetooth: Bluetooth adapter obtained successfully.")
        isBluetoothSetupDone = true

        checkBluetoothEnabled()
    }

    private fun checkBluetoothEnabled() {
        val adapter = bluetoothAdapter ?: run { Log.e(TAG, "checkBluetoothEnabled: Adapter is null!"); return }
        if (!adapter.isEnabled) {
            Log.i(TAG, "checkBluetoothEnabled: Bluetooth is not enabled, requesting user enable.")
            if (!isFinishing) runOnUiThread { statusTextView.text = "Please enable Bluetooth..." }
            val enableBtIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || hasRequiredPermissions(Manifest.permission.BLUETOOTH_CONNECT)) {
                try {
                    Log.i(TAG, "checkBluetoothEnabled: Launching ACTION_REQUEST_ENABLE intent.")
                    requestEnableBluetooth.launch(enableBtIntent)
                }
                catch (e: SecurityException) {
                    Log.e(TAG, "checkBluetoothEnabled: SecurityException launching enable intent: ${e.message}")
                    if (!isFinishing) runOnUiThread { statusTextView.text = "Permission error enabling BT." }
                    Toast.makeText(this, "Permission required to enable Bluetooth.", Toast.LENGTH_LONG).show()
                }
            } else {
                Log.e(TAG, "checkBluetoothEnabled: Missing BLUETOOTH_CONNECT permission for ACTION_REQUEST_ENABLE on Android S+.")
                if (!isFinishing) runOnUiThread { statusTextView.text = "Error: Permission needed for BT." }
                Toast.makeText(this, "Permission required to enable Bluetooth.", Toast.LENGTH_LONG).show()
            }
        } else {
            Log.i(TAG, "checkBluetoothEnabled: Bluetooth is already enabled.")
            handleBluetoothReady()
        }
    }

    private fun handleBluetoothReady() {
        Log.i(TAG, "handleBluetoothReady: Bluetooth is ready.")
        if (!isFinishing) runOnUiThread { statusTextView.text = "Bluetooth Ready." } // Initial status

        if (bluetoothService == null) {
            Log.i(TAG, "handleBluetoothReady: Initializing BluetoothConnectionService.")
            bluetoothService = BluetoothConnectionService(lobbyHandler)
        } else {
            Log.i(TAG, "handleBluetoothReady: Updating existing BluetoothConnectionService handler.")
            bluetoothService?.updateHandler(lobbyHandler)
        }

        val currentState = bluetoothService?.connectionState
        if (currentState == BluetoothConnectionService.STATE_NONE) {
            Log.i(TAG, "handleBluetoothReady: Service state is NONE. Starting server...")
            isHost = true
            bluetoothService?.startServer()
        } else {
            Log.i(TAG, "handleBluetoothReady: Service already active (State: $currentState). Not restarting server.")
            updateStatusTextBasedOnState()
        }

        queryPairedDevices()
    }

    private fun updateStatusTextBasedOnState() {
        if (isFinishing || isDestroyed) return
        val serviceState = bluetoothService?.connectionState

        Log.d(TAG, "updateStatusTextBasedOnState: ServiceState=$serviceState")

        runOnUiThread {
            val newStatus = when (serviceState) {
                BluetoothConnectionService.STATE_CONNECTING -> "Connecting..."
                BluetoothConnectionService.STATE_CONNECTED -> "Connected to $connectedDeviceName"
                BluetoothConnectionService.STATE_LISTEN -> "Listening for connections..."
                BluetoothConnectionService.STATE_NONE -> if (bluetoothAdapter?.isEnabled == true) "Not Connected" else "Bluetooth Off"
                else -> if (bluetoothAdapter?.isEnabled == true) "Bluetooth Ready" else "Bluetooth Off" // Default/fallback
            }

            if (statusTextView.text != newStatus) {
                Log.i(TAG, "Updating status text: '${statusTextView.text}' -> '$newStatus'")
                statusTextView.text = newStatus
            } else {
                Log.d(TAG, "Status text already: '$newStatus'")
            }
        }
    }


    @SuppressLint("MissingPermission")
    private fun queryPairedDevices() {
        val adapter = bluetoothAdapter ?: run { Log.e(TAG, "Adapter null in queryPairedDevices"); return }
        if (!hasRequiredPermissions(Manifest.permission.BLUETOOTH_CONNECT)) {
            Log.w(TAG,"Missing BLUETOOTH_CONNECT permission for queryPairedDevices.");
            if (!isFinishing) runOnUiThread { statusTextView.text = "Permission needed for paired devices." }
            return
        }
        Log.i(TAG, "Querying paired devices...")
        runOnUiThread {
            pairedDevicesAdapter.clear()
            pairedDevicesAdapter.add("Refreshing paired list...")
            pairedDevicesAdapter.notifyDataSetChanged()
        }

        var pairedDevices: Set<BluetoothDevice>? = null
        try {
            pairedDevices = adapter.bondedDevices
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException querying bonded devices: ${se.message}")
            if (!isFinishing) {
                runOnUiThread {
                    pairedDevicesAdapter.clear()
                    pairedDevicesAdapter.add("Permission Error")
                    pairedDevicesAdapter.notifyDataSetChanged()
                }
            }
            return
        }

        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            pairedDevicesAdapter.clear()
            pairedDeviceList.clear()
            if (pairedDevices?.isNotEmpty() == true) {
                Log.i(TAG, "Found ${pairedDevices.size} paired devices.")
                pairedDevices.forEach { device ->
                    var deviceName = "Unknown Device"
                    try {
                        if (hasRequiredPermissions(Manifest.permission.BLUETOOTH_CONNECT)) {
                            deviceName = device.name ?: "Unknown (No Name)"
                        } else {
                            deviceName = "Name Hidden (Perm)"
                        }
                    } catch (se: SecurityException) {
                        Log.w(TAG, "SecurityException getting paired device name: ${se.message}")
                        deviceName = "Name Hidden (SecErr)"
                    }
                    val deviceAddress = device.address
                    Log.d(TAG, "Found paired: $deviceName [$deviceAddress]")
                    pairedDeviceList.add(device)
                    pairedDevicesAdapter.add("$deviceName\n$deviceAddress")
                }
            } else {
                Log.i(TAG, "No paired devices found.")
                pairedDevicesAdapter.add("No devices paired yet. Pair in System Settings.")
            }
            pairedDevicesAdapter.notifyDataSetChanged()
        }
    }


    private fun showPairingDialog() {
        Log.d(TAG, "Showing pairing help dialog.")
        if (isFinishing || isDestroyed) return

        AlertDialog.Builder(this)
            .setTitle("Pair Devices Manually")
            .setMessage("To play via Bluetooth, please pair your device with your friend's device using the main Android Bluetooth Settings.\n\nAfter pairing, tap the refresh button (🔄) next to the 'Paired Devices' list to see the new device.")
            .setPositiveButton("Open Settings") { _, _ ->
                // Intent to open system Bluetooth settings
                val intentOpenBluetoothSettings = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                try {
                    Log.i(TAG, "Attempting to open Bluetooth Settings.")
                    startActivity(intentOpenBluetoothSettings)
                } catch (e: Exception) {
                    Log.e(TAG, "Could not open Bluetooth settings", e)
                    Toast.makeText(this, "Could not open Bluetooth settings.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                Log.d(TAG, "Pairing help dialog cancelled.")
                dialog.dismiss()
            }
            .show()
    }

    @SuppressLint("MissingPermission")
    private fun connectToDevice(device: BluetoothDevice) {
        if (!hasRequiredPermissions(Manifest.permission.BLUETOOTH_CONNECT)) {
            Log.w(TAG,"connectToDevice: Missing CONNECT permission.");
            if (!isFinishing) runOnUiThread {statusTextView.text = "Permission needed to connect."}
            Toast.makeText(this, "Connection permission required.", Toast.LENGTH_LONG).show()
            return
        }

        val service = bluetoothService ?: run {
            Log.e(TAG, "connectToDevice: BluetoothService is null.")
            Toast.makeText(this, "Error: Connection service not running.", Toast.LENGTH_SHORT).show()
            return
        }

        var deviceNameStr = "Unknown Device"
        try {
            if (hasRequiredPermissions(Manifest.permission.BLUETOOTH_CONNECT)) {
                deviceNameStr = device.name ?: "Unknown (No Name)"
            } else {
                deviceNameStr = "Name Hidden"
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "connectToDevice: SecurityException getting device name: ${se.message}")
            deviceNameStr = "Name Hidden"
        }

        Log.i(TAG, "connectToDevice: Attempting connection to: $deviceNameStr [${device.address}]")
        runOnUiThread { statusTextView.text = "Connecting to $deviceNameStr..." }


        isHost = false
        service.connectClient(device)
    }

    private fun hasRequiredPermissions(vararg permissions: String): Boolean {
        return permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }
    private fun getRequiredBluetoothPermissions(): List<String> {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!hasRequiredPermissions(Manifest.permission.BLUETOOTH_CONNECT)) permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            if (!hasRequiredPermissions(Manifest.permission.BLUETOOTH)) permissions.add(Manifest.permission.BLUETOOTH)
            if (!hasRequiredPermissions(Manifest.permission.BLUETOOTH_ADMIN)) permissions.add(Manifest.permission.BLUETOOTH_ADMIN)
        }
        if (permissions.isNotEmpty()) {
            Log.i(TAG, "getRequiredBluetoothPermissions: Requesting: ${permissions.joinToString()}")
        }
        return permissions
    }
}


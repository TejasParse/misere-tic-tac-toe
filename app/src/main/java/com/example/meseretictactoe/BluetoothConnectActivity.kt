package com.example.meseretictactoe

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.example.meseretictactoe.bt.BtKeeper
import com.example.meseretictactoe.bt.BluetoothService
import com.example.meseretictactoe.bt.BtDiscoveryReceiver
import org.json.JSONObject

class BluetoothConnectActivity : AppCompatActivity(), BluetoothService.Listener {

    // UI
    private lateinit var btnHost: Button
    private lateinit var btnConnect: Button
    private lateinit var listDevices: ListView
    private lateinit var tvLog: TextView
    private lateinit var btnReset: Button


    // BT
    private lateinit var btService: BluetoothService
    private val discovered = mutableListOf<BluetoothDevice>()
    private lateinit var devicesAdapter: ArrayAdapter<String>
    private var discoveryReceiver: BtDiscoveryReceiver? = null

    private val btAdapter: BluetoothAdapter by lazy {
        (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    // Activity result launchers
    private val enableBt = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* no-op */ }

    private val makeDiscoverable = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* no-op */ }

    // Defines all permissions needed for modern and legacy Android
    private val neededPerms: Array<String> by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // For Android 12 (API 31) and newer
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            // For Android 11 (API 30) and older
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
    }

    private val reqPerms = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* no-op */ }

    private var startDialog: android.app.AlertDialog? = null

    private fun dismissStartDialog() {
        try {
            startDialog?.let { if ( it.isShowing ) it.dismiss() }
        } catch (_: Exception) { /* no-op */ }
        startDialog = null
    }

    // ---------------- lifecycle ----------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_test_bluetooth1)

        // Views
        btnHost = findViewById(R.id.btnHost)
        btnConnect = findViewById(R.id.btnConnect)
        listDevices = findViewById(R.id.listDevices)
        tvLog = findViewById(R.id.tvLog)
        btnReset = findViewById(R.id.btnReset)

        // Service (process-wide singleton)
        btService = BtKeeper.service(this) // persists across screens

        // List
        devicesAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        listDevices.adapter = devicesAdapter

        // Clicks
        btnHost.setOnClickListener {
            // Check permissions and settings *again* in case user denied them onStart
            if (!ensurePermissionsAndSettings()) return@setOnClickListener

            // Optional: make this device discoverable
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
            makeDiscoverable.launch(intent)

            btService.startServer()
            toast("Hosting… waiting for a client")
            appendLog("Server: listening…")
        }

        btnConnect.setOnClickListener {
            // Check permissions and settings *again* in case user denied them onStart
            if (!ensurePermissionsAndSettings()) return@setOnClickListener

            discoverAndShow()
        }

        listDevices.setOnItemClickListener { _, _, position, _ ->
            connectTo(discovered[position])
        }

        btnReset.setOnClickListener {
            // Stop any active listening or connection threads
            btService.stopAll()
            tvLog.text = ""
            stopDiscovery()
            toast("Bluetooth reset — stopped all connections and cleared logs")
            finish()
        }
    }

    override fun onStart() {
        super.onStart()
        // *** THIS IS THE AUTOMATIC PROMPT ***
        // Automatically ask for permissions and to enable Bluetooth/Location when screen starts
        ensurePermissionsAndSettings()

        btService.attachListener(this) // THIS screen owns callbacks while visible
    }

    override fun onStop() {
        super.onStop()
        dismissStartDialog()
//        btService.detachListener()     // avoid stale refs / races
    }

    override fun onDestroy() {
        super.onDestroy()
        dismissStartDialog()
        stopDiscovery()                // don’t tear down the socket here
    }

    // ---------------- helpers ----------------

    /**
     * Checks if device Location (GPS) is enabled.
     * On Android 12+ (S), this is no longer required for Bluetooth scanning.
     */
    private fun isLocationEnabled(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return true
        }
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    /** Shows a toast and opens the device Location settings */
    private fun promptEnableLocation() {
        // Only prompt for location setting on older Android versions
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            toast("Please turn on device Location to discover devices.")
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            startActivity(intent)
        }
    }

    /**
     * This is the main check. It ensures all permissions are granted and all
     * required device settings (BT, Location) are enabled.
     * @return `true` if all is good, `false` if something is missing.
     */
    private fun ensurePermissionsAndSettings(): Boolean {
        // 1. Check for Bluetooth Adapter
        if (!btAdapter.isEnabled) {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            enableBt.launch(intent)
            toast("Please turn on Bluetooth")
            return false // Stop here, will re-check when user returns
        }

        // 2. Check for Location Setting (on older Android)
        if (!isLocationEnabled()) {
            promptEnableLocation()
            return false // Stop here, will re-check when user returns
        }

        // 3. Check for Runtime Permissions
        if (!hasBtPerms()) {
            reqPerms.launch(neededPerms)
            toast("Please grant all permissions")
            return false // Stop here, will re-check when user returns
        }

        return true // All permissions and settings are active!
    }

    @SuppressLint("MissingPermission")
    private fun discoverAndShow() {
        // This check is redundant if we call ensurePermissionsAndSettings() first,
        // but it's good practice as a final safeguard.
        if (!hasBtPerms()) {
            toast("Permissions are required to find devices.")
            reqPerms.launch(neededPerms)
            return
        }
        if (!isLocationEnabled()) {
            promptEnableLocation()
            return
        }

        discovered.clear()
        devicesAdapter.clear()

        // Show paired devices first
        btAdapter.bondedDevices.orEmpty().forEach { d ->
            discovered.add(d)
            devicesAdapter.add("PAIRED: ${d.name} (${d.address})")
        }

        // Listen for new devices
        stopDiscovery()
        discoveryReceiver = BtDiscoveryReceiver(
            onFound = { d ->
                if (d.name != null && discovered.none { it.address == d.address }) { // Only add named devices
                    discovered.add(d)
                    devicesAdapter.add("FOUND: ${d.name} (${d.address})")
                }
            },
            onFinished = { toast("Discovery finished") }
        ).also { registerReceiver(it, BtDiscoveryReceiver.filter()) }

        if (btAdapter.isDiscovering) btAdapter.cancelDiscovery()
        if (btAdapter.startDiscovery()) {
            toast("Scanning for hosts…")
        } else {
            toast("Could not start discovery")
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopDiscovery() {
        try { if (btAdapter.isDiscovering) btAdapter.cancelDiscovery() } catch (_: Exception) {}
        discoveryReceiver?.let { runCatching { unregisterReceiver(it) } }
        discoveryReceiver = null
    }

    @SuppressLint("MissingPermission")
    private fun connectTo(device: BluetoothDevice) {
        if (!ensurePermissionsAndSettings()) return // Final check

        stopDiscovery()                // connecting while discovering is flaky
        btService.connect(device)      // client role set inside service
        appendLog("Client: connecting to ${device.name ?: device.address}…")
    }

    /** Checks if all *runtime permissions* have been granted. */
    private fun hasBtPerms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED &&
                    ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) ==
                    PackageManager.PERMISSION_GRANTED &&
                    ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_ADVERTISE) ==
                    PackageManager.PERMISSION_GRANTED
        } else {
            // For Android 11 (API 30) and below
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    private fun localDeviceName(): String {
        if (!hasBtPerms()) {
            reqPerms.launch(neededPerms)
            return "Missing Perms"
        }

        val name = btAdapter?.name
        return if (name.isNullOrBlank()) "Unknown" else name
    }


    // ---------------- BluetoothService.Listener ----------------

    override fun onLog(msg: String) = appendLog(msg)

    @SuppressLint("MissingPermission")
    override fun onConnected(deviceName: String) {
        appendLog("Connected to $deviceName")

        // Detach listener temporarily to avoid routing messages during dialog
//        btService.detachListener()

        runOnUiThread {
            val builder = android.app.AlertDialog.Builder(this)
            builder.setTitle("Who goes first?")
            builder.setMessage("Choose who will start the game.")

            builder.setPositiveButton("Me") { dialog, _ ->
                launchGameActivity(deviceName, goesFirst = true)
                val payload = JSONObject().apply {
                    put("type", "start_game")
                    put("your_symbol", "O")
                    put("opponent_name", localDeviceName())
                }.toString()
                btService.send(payload)
                dialog.dismiss()
            }

            builder.setNegativeButton("Opponent") { dialog, _ ->
                launchGameActivity(deviceName, goesFirst = false)
                val payload = JSONObject().apply {
                    put("type", "start_game")
                    put("your_symbol", "X")
                    put("opponent_name", localDeviceName())
                }.toString()
                btService.send(payload)
                dialog.dismiss()
            }


            startDialog = builder.create().apply {
                setCanceledOnTouchOutside(false)
                show()
            }
        }
    }

    private fun launchGameActivity(deviceName: String, goesFirst: Boolean) {
        val role = btService.currentRole
        val mySymbol: String
        val opponentSymbol: String

        // Decide symbols based on user choice
        if (goesFirst) {
            mySymbol = "X"
            opponentSymbol = "O"
        } else {
            mySymbol = "O"
            opponentSymbol = "X"
        }

        dismissStartDialog()

        val intent = Intent(this, GameActivityRemote::class.java)
            .putExtra("PLAYER_SYMBOL", mySymbol)
            .putExtra("OPPONENT_NAME", deviceName)
            .putExtra("YOUR_NAME", localDeviceName())
        startActivity(intent)
    }

    override fun onDisconnected() {
        runOnUiThread {
            Toast.makeText(this, "Bluetooth disconnected", Toast.LENGTH_SHORT).show()
            appendLog("Disconnected")
        }
    }

    override fun onMessageReceived(text: String) {
        appendLog("RX: $text") // still visible if someone messages in lobby

        try {
            val json = JSONObject(text)
            val type = json.optString("type")

            if (type == "start_game" ) {

                val your_symbol = json.optString("your_symbol", "X")
                val opponent_name = json.optString("opponent_name", "opponent")

                // Reverse perspective for the receiver
                val goesFirst = if (your_symbol == "X") true else false

                launchGameActivity(opponent_name, goesFirst = goesFirst)
                return
            }
        } catch (_: Exception) {
            // not a JSON payload, ignore or log
        }

    }

    // ---------------- UI utils ----------------

    private fun appendLog(s: String) = runOnUiThread { tvLog.append("• $s\n") }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
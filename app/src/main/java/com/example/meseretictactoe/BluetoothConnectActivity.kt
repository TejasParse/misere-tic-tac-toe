package com.example.meseretictactoe

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.example.meseretictactoe.bt.BtKeeper
import com.example.meseretictactoe.bt.BluetoothService
import com.example.meseretictactoe.bt.BtDiscoveryReceiver

class BluetoothConnectActivity : AppCompatActivity(), BluetoothService.Listener {

    // UI
    private lateinit var btnEnable: Button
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

    private val neededPerms: Array<String> by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private val reqPerms = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* no-op */ }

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
        // Do NOT start server automatically; user taps "Host" to listen

        // List
        devicesAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        listDevices.adapter = devicesAdapter

        // Clicks
//        btnEnable.setOnClickListener { ensureBluetoothOn() }

        btnHost.setOnClickListener {
            ensureBluetoothOn()
            // Optional: make this device discoverable for easier pairing the first time
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
            makeDiscoverable.launch(intent)

            btService.startServer()
            toast("Hosting… waiting for a client")
            appendLog("Server: listening…")
        }

        btnConnect.setOnClickListener {
            ensureBluetoothOn()
            discoverAndShow()
        }

        listDevices.setOnItemClickListener { _, _, position, _ ->
            connectTo(discovered[position])
        }

        btnReset.setOnClickListener {
            // Stop any active listening or connection threads
            btService.stopAll()

            // Clear the log TextView
            tvLog.text = ""

            // Also cancel discovery if it’s still running
            stopDiscovery()

            toast("Bluetooth reset — stopped all connections and cleared logs")
            finish()
        }
    }

    override fun onStart() {
        super.onStart()
        btService.attachListener(this) // THIS screen owns callbacks while visible
    }

    override fun onStop() {
        super.onStop()
//        btService.detachListener()     // avoid stale refs / races
    }

    override fun onDestroy() {
        super.onDestroy()
        stopDiscovery()                // don’t tear down the socket here
    }

    // ---------------- helpers ----------------

    private fun ensureBluetoothOn() {
        if (!btAdapter.isEnabled) {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            enableBt.launch(intent)
        }
        reqPerms.launch(neededPerms)
    }

    @SuppressLint("MissingPermission")
    private fun discoverAndShow() {
        if (!hasBtPerms()) { reqPerms.launch(neededPerms); return }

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
                if (discovered.none { it.address == d.address }) {
                    discovered.add(d)
                    devicesAdapter.add("FOUND: ${d.name ?: "Unknown"} (${d.address})")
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
        if (!hasBtPerms()) { reqPerms.launch(neededPerms); return }
        stopDiscovery()                // connecting while discovering is flaky
        btService.connect(device)      // client role set inside service
        appendLog("Client: connecting to ${device.name ?: device.address}…")
    }

    private fun hasBtPerms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED &&
                    ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) ==
                    PackageManager.PERMISSION_GRANTED
        } else {
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    private fun localDeviceName(): String {
        // On Android 12+ you must hold BLUETOOTH_CONNECT to read adapter.name
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val has = ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            if (!has) return "Missing BLUETOOTH_CONNECT permission"
        }

        val name = btAdapter?.name
        return if (name.isNullOrBlank()) "Unknown" else name
    }


    // ---------------- BluetoothService.Listener ----------------

    override fun onLog(msg: String) = appendLog(msg)

    override fun onConnected(deviceName: String) {
        appendLog("Connected to $deviceName")

        // Map roles to symbols: client (the tapper) = O, host (listener) = X
        val role = btService.currentRole
        val mySymbol = if (role == BluetoothService.Role.CLIENT) "O" else "X"

        // Handoff: release listener here to avoid routing messages to the lobby during transition
        btService.detachListener()

        // Switch screens immediately (no delay needed now)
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
    }

    // ---------------- UI utils ----------------

    private fun appendLog(s: String) = runOnUiThread { tvLog.append("• $s\n") }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}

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
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.example.meseretictactoe.bt.BtKeeper
import com.example.meseretictactoe.bt.BluetoothService
import com.example.meseretictactoe.bt.BtDiscoveryReceiver
import android.os.Handler
import android.os.Looper


class BluetoothConnectActivity : AppCompatActivity(), BluetoothService.Listener {

    // UI
    private lateinit var btnEnable: Button
    private lateinit var btnDiscover: Button
    private lateinit var btnDiscoverable: Button
    private lateinit var btnSend: Button
    private lateinit var list: ListView
    private lateinit var etMessage: EditText
    private lateinit var tvLog: TextView

    // BT
    private lateinit var btService: BluetoothService
    private val discovered = mutableListOf<BluetoothDevice>()
    private lateinit var devicesAdapter: ArrayAdapter<String>
    private var discoveryReceiver: BtDiscoveryReceiver? = null

    private val btAdapter: BluetoothAdapter by lazy {
        (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    // Launchers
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

    // ---------------- Activity lifecycle ----------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Create a simple layout named activity_bluetooth_connect with matching IDs (see note below)
        setContentView(R.layout.activity_test_bluetooth1)

        // Views
        btnEnable = findViewById(R.id.btnEnable)
        btnDiscover = findViewById(R.id.btnDiscover)
        btnDiscoverable = findViewById(R.id.btnDiscoverable)
        btnSend = findViewById(R.id.btnSend)
        list = findViewById(R.id.listDevices)
        etMessage = findViewById(R.id.etMessage)
        tvLog = findViewById(R.id.tvLog)

        // Service (process-wide)
        btService = BtKeeper.service(this)
        btService.startServer() // safe if called more than once

        // List
        devicesAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        list.adapter = devicesAdapter

        // Clicks
        btnEnable.setOnClickListener { ensureBluetoothOn() }
        btnDiscover.setOnClickListener { discoverAndShow() }
        btnDiscoverable.setOnClickListener { requestDiscoverable() }
        btnSend.setOnClickListener { btService.send(etMessage.text.toString()) }
        list.setOnItemClickListener { _, _, position, _ ->
            connectTo(discovered[position])
        }
    }

    override fun onStart() {
        super.onStart()
        btService.attachListener(this)
    }

    override fun onStop() {
        super.onStop()
//        btService.detachListener()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopDiscovery() // Do NOT stop the BluetoothService here; we want to persist the socket
    }

    // ---------------- Bluetooth helpers ----------------

    private fun ensureBluetoothOn() {
        if (!btAdapter.isEnabled) {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            enableBt.launch(intent)
        } else {
            toast("Bluetooth already ON")
        }
        reqPerms.launch(neededPerms)
    }

    private fun requestDiscoverable() {
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
        }
        makeDiscoverable.launch(intent)
    }

    @SuppressLint("MissingPermission")
    private fun discoverAndShow() {
        if (!hasBtPerms()) { reqPerms.launch(neededPerms); return }

        discovered.clear()
        devicesAdapter.clear()

        // Show paired/bonded first
        btAdapter.bondedDevices.orEmpty().forEach { d ->
            discovered.add(d)
            devicesAdapter.add("PAIRED: ${d.name} (${d.address})")
        }

        // Set up receiver, then start discovery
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
            toast("Discovering…")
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
        stopDiscovery() // connecting while discovering is flaky on some OEMs
        btService.connect(device)
    }

    private fun hasBtPerms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                    ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    // ---------------- BluetoothService.Listener ----------------

    override fun onLog(msg: String) = appendLog(msg)

    override fun onConnected(deviceName: String) {
        appendLog("Connected to $deviceName")

        Toast.makeText(this, "Connected to $deviceName", Toast.LENGTH_SHORT).show()
        val intent = Intent(this, GameActivityRemote::class.java)
        val role = btService.currentRole
        val mySymbol = if (role == BluetoothService.Role.CLIENT) "X" else "0"
        intent.putExtra("PLAYER_SYMBOL", mySymbol)
        btService.detachListener()
        startActivity(intent)

    }

    override fun onDisconnected() {
        runOnUiThread {
            Toast.makeText(this, "Bluetooth disconnected", Toast.LENGTH_SHORT).show()
            appendLog("Disconnected")
        }
    }

    override fun onMessageReceived(text: String) {
        appendLog("RX: $text")
        // Optional: react to alerts
        if (text.contains("\"alert\"", ignoreCase = true)) {
            runOnUiThread { Toast.makeText(this, "ALERT: $text", Toast.LENGTH_LONG).show() }
        }
    }

    // ---------------- UI helpers ----------------
    private fun appendLog(s: String) = runOnUiThread { tvLog.append("• $s\n") }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}

package com.example.meseretictactoe   // ← change to your app package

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
import com.example.meseretictactoe.bt.BluetoothService
import com.example.meseretictactoe.bt.BtDiscoveryReceiver


class TestBluetooth1 : AppCompatActivity(), BluetoothService.Listener {

    private lateinit var btnEnable: Button
    private lateinit var btnDiscover: Button
    private lateinit var btnSend: Button
    private lateinit var list: ListView
    private lateinit var etMessage: EditText
    private lateinit var tvLog: TextView

    private lateinit var btService: BluetoothService
    private val discovered = mutableListOf<BluetoothDevice>()
    private lateinit var adapterList: ArrayAdapter<String>

    private val btAdapter: BluetoothAdapter by lazy {
        (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    private val enableBt = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { /* no-op */ }

    private val neededPerms: Array<String> by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private val reqPerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { /* no-op */ }

    private var discoveryReceiver: BtDiscoveryReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_test_bluetooth1)

        btnEnable = findViewById(R.id.btnEnable)
        btnDiscover = findViewById(R.id.btnDiscover)
        btnSend = findViewById(R.id.btnSend)
        list = findViewById(R.id.listDevices)
        etMessage = findViewById(R.id.etMessage)
        tvLog = findViewById(R.id.tvLog)

        btService = BluetoothService(this, this).also {
            it.startServer() // listen for incoming connections
        }

        adapterList = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        list.adapter = adapterList

        btnEnable.setOnClickListener { ensureBluetoothOn() }
        btnDiscover.setOnClickListener { discoverAndShow() }
        btnSend.setOnClickListener { btService.send(etMessage.text.toString()) }

        list.setOnItemClickListener { _, _, position, _ ->
            connectTo(discovered[position])
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopDiscovery()
        btService.stopAll()
    }

    private fun ensureBluetoothOn() {
        if (!btAdapter.isEnabled) {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            enableBt.launch(intent)
        } else {
            toast("Bluetooth already ON")
        }
        reqPerms.launch(neededPerms)
    }

    @SuppressLint("MissingPermission")
    private fun discoverAndShow() {
        if (!hasBtPerms()) { reqPerms.launch(neededPerms); return }

        discovered.clear()
        adapterList.clear()

        // Paired devices first
        btAdapter.bondedDevices.orEmpty().forEach { d ->
            discovered.add(d)
            adapterList.add("PAIRED: ${d.name} (${d.address})")
        }

        // Active discovery
        stopDiscovery()
        discoveryReceiver = BtDiscoveryReceiver(
            onFound = { d ->
                if (discovered.none { it.address == d.address }) {
                    discovered.add(d)
                    adapterList.add("FOUND: ${d.name ?: "Unknown"} (${d.address})")
                }
            },
            onFinished = { toast("Discovery finished") }
        ).also { registerReceiver(it, BtDiscoveryReceiver.filter()) }

        if (btAdapter.isDiscovering) btAdapter.cancelDiscovery()
        if (btAdapter.startDiscovery()) {
            toast("Discovering… make the other phone visible")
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
        stopDiscovery()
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

    // BluetoothService.Listener
    override fun onLog(msg: String) = appendLog(msg)
    override fun onConnected(deviceName: String) = appendLog("Connected to $deviceName")
    override fun onDisconnected() = appendLog("Disconnected")
    override fun onMessageReceived(text: String) {
        appendLog("RX: $text")
        if (text.contains("\"alert\"", ignoreCase = true)) {
            runOnUiThread { Toast.makeText(this, "ALERT: $text", Toast.LENGTH_LONG).show() }
        }
    }

    private fun appendLog(s: String) = runOnUiThread { tvLog.append("• $s\n") }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}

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
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_test_bluetooth1)

        // Views
        btnHost = findViewById(R.id.btnHost)
        btnConnect = findViewById(R.id.btnConnect)
        listDevices = findViewById(R.id.listDevices)
        tvLog = findViewById(R.id.tvLog)
        btnReset = findViewById(R.id.btnReset)

        btService = BtKeeper.service(this)

        devicesAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        listDevices.adapter = devicesAdapter

        btnHost.setOnClickListener {
            if (!ensurePermissionsAndSettings()) return@setOnClickListener

            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
            makeDiscoverable.launch(intent)

            btService.startServer()
            toast("Hosting… waiting for a client")
            appendLog("Server: listening…")
        }

        btnConnect.setOnClickListener {
            if (!ensurePermissionsAndSettings()) return@setOnClickListener

            discoverAndShow()
        }

        listDevices.setOnItemClickListener { _, _, position, _ ->
            connectTo(discovered[position])
        }

        btnReset.setOnClickListener {
            btService.stopAll()
            tvLog.text = ""
            stopDiscovery()
            toast("Bluetooth reset — stopped all connections and cleared logs")
            finish()
        }
    }

    override fun onStart() {
        super.onStart()
        ensurePermissionsAndSettings()

        btService.attachListener(this)
    }

    override fun onStop() {
        super.onStop()
        dismissStartDialog()
    }

    override fun onDestroy() {
        super.onDestroy()
        dismissStartDialog()
        stopDiscovery()
    }

    private fun isLocationEnabled(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return true
        }
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    private fun promptEnableLocation() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            toast("Please turn on device Location to discover devices.")
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            startActivity(intent)
        }
    }

    private fun ensurePermissionsAndSettings(): Boolean {
        if (!btAdapter.isEnabled) {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            enableBt.launch(intent)
            toast("Please turn on Bluetooth")
            return false
        }

        if (!isLocationEnabled()) {
            promptEnableLocation()
            return false
        }

        if (!hasBtPerms()) {
            reqPerms.launch(neededPerms)
            toast("Please grant all permissions")
            return false
        }

        return true
    }

    @SuppressLint("MissingPermission")
    private fun discoverAndShow() {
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

        btAdapter.bondedDevices.orEmpty().forEach { d ->
            discovered.add(d)
            devicesAdapter.add("PAIRED: ${d.name} (${d.address})")
        }

        stopDiscovery()
        discoveryReceiver = BtDiscoveryReceiver(
            onFound = { d ->
                if (d.name != null && discovered.none { it.address == d.address }) {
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
        if (!ensurePermissionsAndSettings()) return

        stopDiscovery()
        btService.connect(device)
        appendLog("Client: connecting to ${device.name ?: device.address}…")
    }

    private fun hasBtPerms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED &&
                    ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) ==
                    PackageManager.PERMISSION_GRANTED &&
                    ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_ADVERTISE) ==
                    PackageManager.PERMISSION_GRANTED
        } else {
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



    override fun onLog(msg: String) = appendLog(msg)

    @SuppressLint("MissingPermission")
    override fun onConnected(deviceName: String) {
        appendLog("Connected to $deviceName")


        runOnUiThread {
            // Generative AI Used: ChatGPT (OpenAI, October 25, 2025)
            // Purpose: To start a dialog that asks both players a choice on who goes first
            // Prompt: "Write a kotlin code to start a global dialog that gives the user two options, Me or Opponent that decides who goes first"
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
        appendLog("RX: $text")

        try {
            val json = JSONObject(text)
            val type = json.optString("type")

            if (type == "start_game" ) {

                val your_symbol = json.optString("your_symbol", "X")
                val opponent_name = json.optString("opponent_name", "opponent")

                val goesFirst = if (your_symbol == "X") true else false

                launchGameActivity(opponent_name, goesFirst = goesFirst)
                return
            }
        } catch (_: Exception) {
        }

    }

    private fun appendLog(s: String) = runOnUiThread { tvLog.append("• $s\n") }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
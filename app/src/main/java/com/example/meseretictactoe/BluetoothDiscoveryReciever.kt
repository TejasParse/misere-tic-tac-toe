package com.example.meseretictactoe

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log

class BluetoothDiscoveryReceiver(
    // A callback interface to send results back to the Activity
    private val listener: DiscoveryListener
) : BroadcastReceiver() {

    // This interface is what our Activity will implement
    interface DiscoveryListener {
        fun onDeviceFound(device: BluetoothDevice)
        fun onDiscoveryStarted()
        fun onDiscoveryFinished()
        fun onDiscoveryError(errorMessage: String)
    }

    private val TAG = "BTDiscoveryReceiver"

    @SuppressLint("MissingPermission") // Permissions are checked by the Activity
    override fun onReceive(context: Context, intent: Intent) {
        val action: String? = intent.action
        Log.d(TAG, "Received action: $action")

        when (action) {
            BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                Log.d(TAG, "Bluetooth discovery started.")
                listener.onDiscoveryStarted()
            }
            BluetoothDevice.ACTION_FOUND -> {
                // A device was found. Get the BluetoothDevice object.
                val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }

                // Check for valid device
                if (device != null) {
                    // We check for BLUETOOTH_CONNECT permission in the Activity
                    // before trying to get the name
                    listener.onDeviceFound(device)
                } else {
                    Log.w(TAG, "ACTION_FOUND received but device extra was null.")
                }
            }
            BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                Log.d(TAG, "Bluetooth discovery finished.")
                listener.onDiscoveryFinished()
            }
        }
    }
}
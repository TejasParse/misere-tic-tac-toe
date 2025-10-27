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
    private val listener: DiscoveryListener
) : BroadcastReceiver() {

    interface DiscoveryListener {
        fun onDeviceFound(device: BluetoothDevice)
        fun onDiscoveryStarted()
        fun onDiscoveryFinished()
        fun onDiscoveryError(errorMessage: String)
    }

    private val TAG = "BTDiscoveryReceiver"

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val action: String? = intent.action
        Log.d(TAG, "Received action: $action")

        when (action) {
            BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                Log.d(TAG, "Bluetooth discovery started.")
                listener.onDiscoveryStarted()
            }
            BluetoothDevice.ACTION_FOUND -> {
                val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }

                if (device != null) {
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
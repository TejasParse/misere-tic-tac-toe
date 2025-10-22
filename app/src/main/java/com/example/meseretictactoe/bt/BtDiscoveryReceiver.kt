package com.example.meseretictactoe.bt   // ← match your package

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

class BtDiscoveryReceiver(
    private val onFound: (BluetoothDevice) -> Unit,
    private val onFinished: () -> Unit
) : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            BluetoothDevice.ACTION_FOUND -> {
                val device: BluetoothDevice? =
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                device?.let(onFound)
            }
            BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> onFinished()
        }
    }

    companion object {
        fun filter(): IntentFilter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
    }
}

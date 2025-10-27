package com.example.meseretictactoe.bt

import android.content.Context

object BtKeeper {
    @Volatile private var instance: BluetoothService? = null

    fun service(context: Context): BluetoothService {
        return instance ?: synchronized(this) {
            instance ?: BluetoothService(context.applicationContext).also { instance = it }
        }
    }
}

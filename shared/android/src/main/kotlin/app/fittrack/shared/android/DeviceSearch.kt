package app.fittrack.shared.android

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn

/**
 * Listens for paired devices that do not connect by their address.
 *
 * A Bluetooth LE address is either public or random, and an address as text does not say which. Android learns it
 * when it hears the device and forgets it when Bluetooth or the phone restarts. From then on it takes
 * the address for a public one, and a device with a random one is never reached, however often one tries
 * (GATT_CONNECTION_TIMEOUT, 147), until a search has heard it again.
 *
 * All links share one search, because Android stops answering an app that starts more than five in 30 seconds.
 */
@SuppressLint("MissingPermission")
class DeviceSearch private constructor(private val context: Context) {
    private val heard = callbackFlow {
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) { trySend(result.device) }
        }
        // Without a search the links still try by address, so a refused one is no error.
        // No filter: one for an address would take that for a public one, too.
        runCatching { scanner?.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build(), callback) }
        awaitClose { runCatching { scanner?.stopScan(callback) } }
    }.shareIn(CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.WhileSubscribed(KEEP_MS))

    /** Waits until the device is heard. Null, without a search, while the app is out of sight: that would drain the battery. */
    suspend fun hear(address: String): BluetoothDevice? {
        if (!inSight()) return null
        return heard.first { it.address.equals(address, ignoreCase = true) }
    }

    private fun inSight() = RunningAppProcessInfo().also(ActivityManager::getMyMemoryState).importance <= RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    companion object {
        /** Bridges the pause between two attempts, so that they don't each start a search. */
        private const val KEEP_MS = 5_000L
        @SuppressLint("StaticFieldLeak") // the application's own context
        @Volatile private var instance: DeviceSearch? = null

        fun of(context: Context): DeviceSearch = context.applicationContext.let { app ->
            instance?.takeIf { it.context === app } ?: synchronized(this) {
                instance?.takeIf { it.context === app } ?: DeviceSearch(app).also { instance = it }
            }
        }
    }
}

package com.iosdevlog.ble_chat.utils

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager

/**
 * Utility class for Bluetooth-related checks and operations
 */
object BluetoothUtils {
    
    /**
     * Check if the device supports Bluetooth
     */
    fun isBluetoothSupported(context: Context): Boolean {
        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return bluetoothManager?.adapter != null
    }
    
    /**
     * Check if the device supports Bluetooth Low Energy (BLE)
     */
    fun isBLESupported(context: Context): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    }
    
    /**
     * Check if Bluetooth is currently enabled
     */
    fun isBluetoothEnabled(context: Context): Boolean {
        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return bluetoothManager?.adapter?.isEnabled == true
    }
    
    /**
     * Check if BLE advertising is supported
     */
    fun isAdvertisingSupported(context: Context): Boolean {
        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bluetoothManager?.adapter ?: return false
        
        return adapter.isEnabled && 
               adapter.bluetoothLeAdvertiser != null && 
               adapter.isMultipleAdvertisementSupported
    }
    
    /**
     * Get a user-friendly description of the current Bluetooth status
     */
    fun getBluetoothStatusDescription(context: Context): String {
        return when {
            !isBluetoothSupported(context) -> "此设备不支持蓝牙功能"
            !isBLESupported(context) -> "此设备不支持低功耗蓝牙(BLE)功能"
            !isBluetoothEnabled(context) -> "蓝牙未开启，请在设置中开启蓝牙"
            !isAdvertisingSupported(context) -> "此设备不支持蓝牙广播功能"
            else -> "蓝牙功能正常"
        }
    }
    
    /**
     * Check if all Bluetooth requirements are met
     */
    fun areBluetoothRequirementsMet(context: Context): Boolean {
        return isBluetoothSupported(context) && 
               isBLESupported(context) && 
               isBluetoothEnabled(context)
    }
}
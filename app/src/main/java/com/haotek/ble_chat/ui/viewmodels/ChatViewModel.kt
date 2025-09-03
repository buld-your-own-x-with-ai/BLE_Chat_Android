package com.iosdevlog.ble_chat.ui.viewmodels

import android.app.Application
import android.bluetooth.BluetoothDevice
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.iosdevlog.ble_chat.ble.BLEChatManager
import com.iosdevlog.ble_chat.models.ChatMessage
import com.iosdevlog.ble_chat.protocol.BLEProtocol
import com.iosdevlog.ble_chat.protocol.BLEChatError

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    
    private val bleManager = BLEChatManager(application.applicationContext)
    
    // Expose BLE manager properties
    val connectionState: LiveData<BLEProtocol.BLEConnectionState> = bleManager.connectionState
    val discoveredDevices: LiveData<List<BluetoothDevice>> = bleManager.discoveredDevices
    val isScanning: LiveData<Boolean> = bleManager.isScanning
    val isAdvertising: LiveData<Boolean> = bleManager.isAdvertising
    val receivedMessages: LiveData<List<ChatMessage>> = bleManager.receivedMessages
    val connectedDevice: LiveData<BluetoothDevice?> = bleManager.connectedDevice
    
    // Error handling
    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage
    
    // Navigation state
    private val _showDeviceList = MutableLiveData(false)
    val showDeviceList: LiveData<Boolean> = _showDeviceList
    
    private val _showChat = MutableLiveData(false)
    val showChat: LiveData<Boolean> = _showChat
    
    init {
        setupErrorHandling()
        setupConnectionStateObserver()
    }
    
    // MARK: - Public Methods
    
    fun startScanning() {
        bleManager.startScanning()
        _showDeviceList.value = true
    }
    
    fun stopScanning() {
        bleManager.stopScanning()
        _showDeviceList.value = false
    }
    
    fun startAdvertising() {
        bleManager.startAdvertising()
    }
    
    fun stopAdvertising() {
        bleManager.stopAdvertising()
    }
    
    fun connectToDevice(device: BluetoothDevice) {
        bleManager.connectToDevice(device)
    }
    
    fun disconnect() {
        bleManager.disconnect()
        _showChat.value = false
        _showDeviceList.value = false
    }
    
    fun sendMessage(message: String) {
        bleManager.sendMessage(message)
    }
    
    fun sendImage(imageData: ByteArray) {
        bleManager.sendImage(imageData)
    }
    
    fun sendVideo(videoData: ByteArray) {
        bleManager.sendVideo(videoData)
    }
    
    fun clearError() {
        _errorMessage.value = null
    }
    
    fun hideDeviceList() {
        _showDeviceList.value = false
    }
    
    fun hideChat() {
        _showChat.value = false
    }
    
    // MARK: - Private Methods
    
    private fun setupErrorHandling() {
        bleManager.onError = { error ->
            _errorMessage.postValue(error.message)
        }
    }
    
    private fun setupConnectionStateObserver() {
        bleManager.onConnectionStateChanged = { state ->
            when (state) {
                BLEProtocol.BLEConnectionState.READY -> {
                    _showDeviceList.postValue(false)
                    _showChat.postValue(true)
                }
                BLEProtocol.BLEConnectionState.DISCONNECTED -> {
                    _showChat.postValue(false)
                    _showDeviceList.postValue(false)
                }
                BLEProtocol.BLEConnectionState.CONNECTED -> {
                    // Stay in current view during connection setup
                }
                else -> {
                    // Handle other states if needed
                }
            }
        }
    }
    
    override fun onCleared() {
        super.onCleared()
        bleManager.disconnect()
    }
}
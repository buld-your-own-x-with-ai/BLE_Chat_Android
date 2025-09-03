package com.iosdevlog.ble_chat.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.iosdevlog.ble_chat.models.ChatMessage
import com.iosdevlog.ble_chat.protocol.BLEProtocol
import com.iosdevlog.ble_chat.protocol.BLEChatError
import com.iosdevlog.ble_chat.utils.BluetoothUtils
import com.google.gson.Gson
import org.json.JSONObject
import java.util.*
import kotlin.collections.HashMap

/**
 * Android BLE Chat Manager for handling BLE communication
 * Supports both central (scanner) and peripheral (advertiser) modes
 */
@SuppressLint("MissingPermission")
class BLEChatManager(private val context: Context) {
    
    companion object {
        private const val TAG = "BLEChatManager"
    }
    
    // LiveData properties for UI observation
    private val _connectionState = MutableLiveData(BLEProtocol.BLEConnectionState.DISCONNECTED)
    val connectionState: LiveData<BLEProtocol.BLEConnectionState> = _connectionState
    
    private val _discoveredDevices = MutableLiveData<List<BluetoothDevice>>(emptyList())
    val discoveredDevices: LiveData<List<BluetoothDevice>> = _discoveredDevices
    
    private val _isScanning = MutableLiveData(false)
    val isScanning: LiveData<Boolean> = _isScanning
    
    private val _isAdvertising = MutableLiveData(false)
    val isAdvertising: LiveData<Boolean> = _isAdvertising
    
    private val _receivedMessages = MutableLiveData<List<ChatMessage>>(emptyList())
    val receivedMessages: LiveData<List<ChatMessage>> = _receivedMessages
    
    private val _connectedDevice = MutableLiveData<BluetoothDevice?>()
    val connectedDevice: LiveData<BluetoothDevice?> = _connectedDevice
    
    // Bluetooth components
    private val bluetoothManager: BluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter
    private var bluetoothLeScanner: BluetoothLeScanner? = null
    private var bluetoothLeAdvertiser: BluetoothLeAdvertiser? = null
    private var bluetoothGatt: BluetoothGatt? = null
    private var bluetoothGattServer: BluetoothGattServer? = null
    
    // GATT characteristics
    private var messageCharacteristic: BluetoothGattCharacteristic? = null
    private var fileTransferCharacteristic: BluetoothGattCharacteristic? = null
    private var controlCharacteristic: BluetoothGattCharacteristic? = null
    
    // Message handling
    private val messageReassembly = HashMap<UInt, MessageReassemblyData>()
    private var messageIdCounter: UInt = 0u
    private val handler = Handler(Looper.getMainLooper())
    private val gson = Gson()
    
    // Callbacks
    var onMessageReceived: ((ChatMessage) -> Unit)? = null
    var onConnectionStateChanged: ((BLEProtocol.BLEConnectionState) -> Unit)? = null
    var onError: ((BLEChatError) -> Unit)? = null
    
    // Scan and advertise settings
    private val scanSettings = ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
        .build()
    
    private val scanFilters = listOf(
        ScanFilter.Builder()
            .setServiceUuid(android.os.ParcelUuid(BLEProtocol.CHAT_SERVICE_UUID))
            .build()
    )
    
    private val advertiseSettings = AdvertiseSettings.Builder()
        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
        .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
        .setConnectable(true)
        .build()
    
    init {
        bluetoothLeScanner = bluetoothAdapter?.bluetoothLeScanner
        bluetoothLeAdvertiser = bluetoothAdapter?.bluetoothLeAdvertiser
    }
    
    // MARK: - Public Methods
    
    /**
     * Start scanning for nearby BLE devices
     */
    fun startScanning() {
        // Comprehensive Bluetooth checks
        val bluetoothCheckResult = checkBluetoothRequirements()
        if (bluetoothCheckResult != null) {
            updateConnectionState(BLEProtocol.BLEConnectionState.ERROR)
            onError?.invoke(bluetoothCheckResult)
            return
        }
        
        try {
            bluetoothLeScanner?.startScan(scanFilters, scanSettings, scanCallback)
            _isScanning.postValue(true)
            updateConnectionState(BLEProtocol.BLEConnectionState.SCANNING)
            
            // Stop scanning after timeout
            handler.postDelayed({
                if (_isScanning.value == true) {
                    stopScanning()
                }
            }, BLEProtocol.SCAN_TIMEOUT_MS)
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception when starting scan", e)
            updateConnectionState(BLEProtocol.BLEConnectionState.ERROR)
            onError?.invoke(BLEChatError.BluetoothUnauthorized)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start scanning", e)
            updateConnectionState(BLEProtocol.BLEConnectionState.ERROR)
            onError?.invoke(BLEChatError.UnknownError("扫描启动失败: ${e.message}"))
        }
    }
    
    /**
     * Stop scanning for devices
     */
    fun stopScanning() {
        bluetoothLeScanner?.stopScan(scanCallback)
        _isScanning.postValue(false)
        if (_connectionState.value == BLEProtocol.BLEConnectionState.SCANNING) {
            updateConnectionState(BLEProtocol.BLEConnectionState.DISCONNECTED)
        }
    }
    
    /**
     * Start advertising as a peripheral
     */
    fun startAdvertising() {
        // Comprehensive Bluetooth checks
        val bluetoothCheckResult = checkBluetoothRequirements()
        if (bluetoothCheckResult != null) {
            updateConnectionState(BLEProtocol.BLEConnectionState.ERROR)
            onError?.invoke(bluetoothCheckResult)
            return
        }
        
        // Check advertising support
        if (!BluetoothUtils.isAdvertisingSupported(context)) {
            updateConnectionState(BLEProtocol.BLEConnectionState.ERROR)
            onError?.invoke(BLEChatError.AdvertisingNotSupported)
            return
        }
        
        setupGattServer()
        
        // Create minimal advertising data to avoid size limits
        val advertiseData = AdvertiseData.Builder()
            .setIncludeDeviceName(false)  // Reduce data size
            .setIncludeTxPowerLevel(false)
            .addServiceUuid(android.os.ParcelUuid(BLEProtocol.CHAT_SERVICE_UUID))
            .build()
        
        // Create scan response with device name
        val scanResponseData = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()
        
        // Use conservative advertising settings to avoid errors
        val conservativeSettings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)  // Use low power mode
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_LOW)     // Use low power level
            .setConnectable(true)
            .setTimeout(0)  // Advertise indefinitely
            .build()
        
        try {
            bluetoothLeAdvertiser?.startAdvertising(conservativeSettings, advertiseData, scanResponseData, advertiseCallback)
            _isAdvertising.postValue(true)
            updateConnectionState(BLEProtocol.BLEConnectionState.ADVERTISING)
            Log.d(TAG, "Started advertising with conservative settings")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start advertising", e)
            _isAdvertising.postValue(false)
            updateConnectionState(BLEProtocol.BLEConnectionState.ERROR)
            onError?.invoke(BLEChatError.UnknownError("Advertising failed: ${e.message}"))
        }
    }
    
    /**
     * Stop advertising
     */
    fun stopAdvertising() {
        bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
        _isAdvertising.postValue(false)
        if (_connectionState.value == BLEProtocol.BLEConnectionState.ADVERTISING) {
            updateConnectionState(BLEProtocol.BLEConnectionState.DISCONNECTED)
        }
    }
    
    /**
     * Connect to a discovered device
     */
    fun connectToDevice(device: BluetoothDevice) {
        stopScanning()
        updateConnectionState(BLEProtocol.BLEConnectionState.CONNECTING)
        
        bluetoothGatt = device.connectGatt(context, false, gattCallback)
        _connectedDevice.postValue(device)
        
        // Connection timeout
        handler.postDelayed({
            if (_connectionState.value == BLEProtocol.BLEConnectionState.CONNECTING) {
                bluetoothGatt?.disconnect()
                updateConnectionState(BLEProtocol.BLEConnectionState.ERROR)
                onError?.invoke(BLEChatError.ConnectionFailed)
            }
        }, BLEProtocol.CONNECTION_TIMEOUT_MS)
    }
    
    /**
     * Disconnect from current device
     */
    fun disconnect() {
        bluetoothGatt?.disconnect()
        bluetoothGattServer?.close()
        stopScanning()
        stopAdvertising()
        cleanup()
        updateConnectionState(BLEProtocol.BLEConnectionState.DISCONNECTED)
    }
    
    /**
     * Send a text message
     */
    fun sendMessage(message: String) {
        val chatMessage = ChatMessage(
            id = generateMessageId(),
            type = ChatMessage.MessageType.TEXT,
            content = message,
            timestamp = System.currentTimeMillis().toULong(),
            isFromCurrentUser = true
        )
        
        sendChatMessage(chatMessage)
    }
    
    /**
     * Send an image message
     */
    fun sendImage(imageData: ByteArray) {
        val chatMessage = ChatMessage(
            id = generateMessageId(),
            type = ChatMessage.MessageType.IMAGE,
            content = "Image",
            imageData = imageData,
            timestamp = System.currentTimeMillis().toULong(),
            isFromCurrentUser = true
        )
        
        sendChatMessage(chatMessage)
    }
    
    /**
     * Send a video message
     */
    fun sendVideo(videoData: ByteArray) {
        val chatMessage = ChatMessage(
            id = generateMessageId(),
            type = ChatMessage.MessageType.VIDEO,
            content = "Video",
            videoData = videoData,
            timestamp = System.currentTimeMillis().toULong(),
            isFromCurrentUser = true
        )
        
        sendChatMessage(chatMessage)
    }
    
    // MARK: - Private Methods
    
    /**
     * Check all Bluetooth requirements and return appropriate error if any check fails
     */
    private fun checkBluetoothRequirements(): BLEChatError? {
        return when {
            !BluetoothUtils.isBluetoothSupported(context) -> BLEChatError.BluetoothUnavailable
            !BluetoothUtils.isBLESupported(context) -> BLEChatError.BLENotSupported
            !BluetoothUtils.isBluetoothEnabled(context) -> BLEChatError.BluetoothDisabled
            bluetoothLeScanner == null -> BLEChatError.BLENotSupported
            else -> null
        }
    }
    
    private fun updateConnectionState(state: BLEProtocol.BLEConnectionState) {
        handler.post {
            _connectionState.value = state
            onConnectionStateChanged?.invoke(state)
        }
    }
    
    private fun setupGattServer() {
        bluetoothGattServer = bluetoothManager.openGattServer(context, gattServerCallback)
        
        // Create service
        val service = BluetoothGattService(BLEProtocol.CHAT_SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        
        // Message characteristic
        messageCharacteristic = BluetoothGattCharacteristic(
            BLEProtocol.MESSAGE_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or 
            BluetoothGattCharacteristic.PROPERTY_WRITE or 
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ or 
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )
        
        // File transfer characteristic
        fileTransferCharacteristic = BluetoothGattCharacteristic(
            BLEProtocol.FILE_TRANSFER_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or 
            BluetoothGattCharacteristic.PROPERTY_WRITE or 
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ or 
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )
        
        // Control characteristic
        controlCharacteristic = BluetoothGattCharacteristic(
            BLEProtocol.CONTROL_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or 
            BluetoothGattCharacteristic.PROPERTY_WRITE or 
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ or 
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )
        
        service.addCharacteristic(messageCharacteristic)
        service.addCharacteristic(fileTransferCharacteristic)
        service.addCharacteristic(controlCharacteristic)
        
        bluetoothGattServer?.addService(service)
    }
    
    private fun generateMessageId(): UInt {
        messageIdCounter++
        return messageIdCounter
    }
    
    private fun sendChatMessage(message: ChatMessage) {
        if (_connectionState.value != BLEProtocol.BLEConnectionState.READY) return
        
        try {
            val messageData: ByteArray
            val messageType: BLEProtocol.MessageType
            
            when (message.type) {
                ChatMessage.MessageType.IMAGE -> {
                    messageType = BLEProtocol.MessageType.IMAGE
                    if (message.imageData != null) {
                        // Create binary format: [metadata_length][metadata_json][image_data]
                        val metadata = mapOf(
                            "id" to message.id.toString(),
                            "type" to "image",
                            "content" to message.content,
                            "timestamp" to message.timestamp.toString(),
                            "isFromCurrentUser" to message.isFromCurrentUser.toString()
                        )
                        val metadataJson = gson.toJson(metadata)
                        val metadataBytes = metadataJson.toByteArray()
                        val metadataLength = metadataBytes.size.toShort()
                        
                        messageData = ByteArray(2 + metadataBytes.size + message.imageData.size)
                        messageData[0] = (metadataLength.toInt() ushr 8).toByte()
                        messageData[1] = (metadataLength.toInt() and 0xFF).toByte()
                        System.arraycopy(metadataBytes, 0, messageData, 2, metadataBytes.size)
                        System.arraycopy(message.imageData, 0, messageData, 2 + metadataBytes.size, message.imageData.size)
                        
                        Log.d(TAG, "Android: Sending binary image - metadata: ${metadataBytes.size} bytes, image: ${message.imageData.size} bytes, total: ${messageData.size} bytes")
                    } else {
                        Log.e(TAG, "Android: Image message has no image data")
                        return
                    }
                }
                else -> {
                    // For text messages, use JSON (without binary data)
                    messageType = BLEProtocol.MessageType.TEXT
                    val messageForJson = ChatMessage(
                        id = message.id,
                        type = message.type,
                        content = message.content,
                        imageData = null, // Don't include binary data in JSON
                        videoData = null,
                        timestamp = message.timestamp,
                        isFromCurrentUser = message.isFromCurrentUser
                    )
                    val messageJson = gson.toJson(messageForJson)
                    messageData = messageJson.toByteArray()
                    Log.d(TAG, "Android: Sending message JSON: $messageJson")
                }
            }
            
            Log.d(TAG, "Android: Message data bytes (${messageData.size} bytes): ${messageData.joinToString(" ") { "%02X".format(it) }}")
            val chunks = createMessageChunks(messageData, message.id, messageType)
            
            for (chunk in chunks) {
                sendChunk(chunk)
            }
            
            // Add to our own messages
            val currentMessages = _receivedMessages.value?.toMutableList() ?: mutableListOf()
            currentMessages.add(message)
            _receivedMessages.postValue(currentMessages)
            
        } catch (e: Exception) {
            Log.e(TAG, "Android: Failed to send message", e)
            onError?.invoke(BLEChatError.TransmissionFailed)
        }
    }
    
    private fun createMessageChunks(data: ByteArray, messageId: UInt, type: BLEProtocol.MessageType): List<ByteArray> {
        val maxPayloadSize = BLEProtocol.MAX_PAYLOAD_SIZE
        val chunks = mutableListOf<ByteArray>()
        val totalChunks = ((data.size + maxPayloadSize - 1) / maxPayloadSize).toShort()
        
        Log.d(TAG, "Android: Creating message chunks - messageId: $messageId, totalSize: ${data.size}, totalChunks: $totalChunks")
        Log.d(TAG, "Android: Original message data (${data.size} bytes): ${data.joinToString(" ") { "%02X".format(it) }}")
        
        for (chunkIndex in 0 until totalChunks.toInt()) {
            val startIndex = chunkIndex * maxPayloadSize
            val endIndex = minOf(startIndex + maxPayloadSize, data.size)
            val payload = data.sliceArray(startIndex until endIndex)
            
            val header = BLEProtocol.MessageHeader(
                messageType = type,
                messageId = messageId,
                timestamp = System.currentTimeMillis().toULong(),
                chunkIndex = chunkIndex.toShort(),
                totalChunks = totalChunks,
                payloadLength = payload.size.toShort(),
                flags = 0,
                crc32 = calculateCRC32(payload)
            )
            
            val chunkData = header.toByteArray() + payload
            chunks.add(chunkData)
            
            Log.d(TAG, "Android: Chunk $chunkIndex: header (${header.toByteArray().size} bytes) + payload (${payload.size} bytes) = total (${chunkData.size} bytes)")
            Log.d(TAG, "Android: Header bytes: ${header.toByteArray().joinToString(" ") { "%02X".format(it) }}")
            Log.d(TAG, "Android: Payload bytes: ${payload.joinToString(" ") { "%02X".format(it) }}")
        }
        
        return chunks
    }
    
    private fun sendChunk(chunkData: ByteArray) {
        // Print binary data being sent
        Log.d(TAG, "Android: Sending chunk (${chunkData.size} bytes): ${chunkData.joinToString(" ") { "%02X".format(it) }}")
        
        // Send via GATT client (central mode)
        bluetoothGatt?.let { gatt ->
            messageCharacteristic?.let { characteristic ->
                characteristic.value = chunkData
                gatt.writeCharacteristic(characteristic)
            }
        }
        
        // Send via GATT server (peripheral mode)
        bluetoothGattServer?.let { server ->
            messageCharacteristic?.let { characteristic ->
                characteristic.value = chunkData
                // Use the connected device instead of null
                _connectedDevice.value?.let { device ->
                    server.notifyCharacteristicChanged(device, characteristic, false)
                } ?: run {
                    Log.e(TAG, "Android: Cannot send chunk - no connected device")
                    onError?.invoke(BLEChatError.ConnectionFailed)
                }
            }
        }
    }
    
    private fun handleReceivedChunk(data: ByteArray) {
        // Print binary data being received
        Log.d(TAG, "Android: Received chunk (${data.size} bytes): ${data.joinToString(" ") { "%02X".format(it) }}")
        
        val header = BLEProtocol.MessageHeader.fromByteArray(data) ?: run {
            Log.e(TAG, "Failed to parse message header from ${data.size} bytes")
            onError?.invoke(BLEChatError.InvalidData)
            return
        }
        
        Log.d(TAG, "Android: Parsed header: messageId=${header.messageId}, type=${header.messageType}, chunkIndex=${header.chunkIndex}, totalChunks=${header.totalChunks}")
        
        val payload = data.sliceArray(BLEProtocol.HEADER_SIZE until data.size)
        Log.d(TAG, "Android: Payload (${payload.size} bytes): ${payload.joinToString(" ") { "%02X".format(it) }}")
        
        // Verify CRC
        val calculatedCRC = calculateCRC32(payload)
        if (calculatedCRC != header.crc32) {
            Log.e(TAG, "CRC mismatch: calculated=${calculatedCRC.toString(16)}, received=${header.crc32.toString(16)}")
            onError?.invoke(BLEChatError.InvalidData)
            return
        }
        
        Log.d(TAG, "Android: CRC verification passed")
        
        // Handle message reassembly
        if (header.totalChunks == 1.toShort()) {
            // Single chunk message
            Log.d(TAG, "Android: Processing single chunk message")
            processCompleteMessage(payload, header.messageType)
        } else {
            // Multi-chunk message
            Log.d(TAG, "Android: Processing multi-chunk message")
            reassembleMessage(header, payload)
        }
    }
    
    private fun reassembleMessage(header: BLEProtocol.MessageHeader, payload: ByteArray) {
        val messageId = header.messageId
        
        if (!messageReassembly.containsKey(messageId)) {
            messageReassembly[messageId] = MessageReassemblyData(
                totalChunks = header.totalChunks,
                messageType = header.messageType
            )
        }
        
        val reassemblyData = messageReassembly[messageId] ?: return
        reassemblyData.chunks[header.chunkIndex] = payload
        
        // Check if all chunks received
        if (reassemblyData.chunks.size == reassemblyData.totalChunks.toInt()) {
            val completeData = mutableListOf<Byte>()
            for (i in 0 until reassemblyData.totalChunks.toInt()) {
                reassemblyData.chunks[i.toShort()]?.let { chunkData ->
                    completeData.addAll(chunkData.toList())
                }
            }
            
            processCompleteMessage(completeData.toByteArray(), reassemblyData.messageType)
            messageReassembly.remove(messageId)
        }
    }
    
    private fun processCompleteMessage(data: ByteArray, type: BLEProtocol.MessageType) {
        try {
            Log.d(TAG, "Android: Processing complete message - type: $type, data size: ${data.size} bytes")
            Log.d(TAG, "Android: Raw data bytes: ${data.joinToString(" ") { "%02X".format(it) }}")
            
            when (type) {
                BLEProtocol.MessageType.IMAGE -> {
                    // Handle binary image message
                    if (data.size < 2) {
                        Log.e(TAG, "Android: Invalid image message format - too short (${data.size} bytes)")
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    // Read metadata length (big-endian)
                    val metadataLength = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
                    Log.d(TAG, "Android: Metadata length: $metadataLength bytes")
                    
                    if (metadataLength <= 0 || metadataLength > data.size - 2) {
                        Log.e(TAG, "Android: Invalid metadata length: $metadataLength, total data size: ${data.size}")
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    if (data.size < 2 + metadataLength) {
                        Log.e(TAG, "Android: Invalid image message format - metadata length mismatch. Expected: ${2 + metadataLength}, actual: ${data.size}")
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val metadataBytes = data.sliceArray(2 until 2 + metadataLength)
                    val imageData = data.sliceArray(2 + metadataLength until data.size)
                    
                    Log.d(TAG, "Android: Metadata bytes (${metadataBytes.size}): ${metadataBytes.joinToString(" ") { "%02X".format(it) }}")
                    Log.d(TAG, "Android: Image data size: ${imageData.size} bytes")
                    
                    val metadataJson = String(metadataBytes, Charsets.UTF_8)
                    Log.d(TAG, "Android: Processing image message - metadata: $metadataJson, image size: ${imageData.size} bytes")
                    
                    // Validate JSON format
                    if (metadataJson.isBlank()) {
                        Log.e(TAG, "Android: Empty metadata JSON")
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val jsonObject = org.json.JSONObject(metadataJson)
                    
                    // Validate required fields
                    if (!jsonObject.has("id") || !jsonObject.has("type") || !jsonObject.has("content") || 
                        !jsonObject.has("timestamp") || !jsonObject.has("isFromCurrentUser")) {
                        Log.e(TAG, "Android: Missing required fields in metadata JSON")
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val messageId = try {
                        jsonObject.getString("id").toUInt()
                    } catch (e: Exception) {
                        Log.e(TAG, "Android: Invalid message ID format", e)
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val content = jsonObject.getString("content")
                    val timestamp = try {
                        jsonObject.getString("timestamp").toULong()
                    } catch (e: Exception) {
                        Log.e(TAG, "Android: Invalid timestamp format", e)
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val isFromCurrentUser = jsonObject.getBoolean("isFromCurrentUser")
                    
                    // Validate image data
                    if (imageData.isEmpty()) {
                        Log.e(TAG, "Android: Empty image data")
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val receivedMessage = ChatMessage(
                        id = messageId,
                        type = ChatMessage.MessageType.IMAGE,
                        content = content,
                        imageData = imageData,
                        videoData = null,
                        timestamp = timestamp,
                        isFromCurrentUser = false  // Always false for received messages
                    )
                    
                    Log.d(TAG, "Android: Successfully parsed image message: id=${receivedMessage.id}, content=${receivedMessage.content}, image size=${imageData.size}")
                    
                    val currentMessages = _receivedMessages.value?.toMutableList() ?: mutableListOf()
                    currentMessages.add(receivedMessage)
                    _receivedMessages.postValue(currentMessages)
                    
                    onMessageReceived?.invoke(receivedMessage)
                }
                
                else -> {
                    // Handle JSON text message
                    val messageJson = String(data, Charsets.UTF_8)
                    Log.d(TAG, "Android: Processing text message: $messageJson")
                    
                    // Validate JSON format
                    if (messageJson.isBlank()) {
                        Log.e(TAG, "Android: Empty message JSON")
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    // Parse JSON manually to handle type conversion
                    val jsonObject = org.json.JSONObject(messageJson)
                    
                    // Validate required fields
                    if (!jsonObject.has("id") || !jsonObject.has("type") || !jsonObject.has("content") || 
                        !jsonObject.has("timestamp") || !jsonObject.has("isFromCurrentUser")) {
                        Log.e(TAG, "Android: Missing required fields in message JSON")
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val messageId = try {
                        jsonObject.getInt("id").toUInt()
                    } catch (e: Exception) {
                        Log.e(TAG, "Android: Invalid message ID format", e)
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val content = jsonObject.getString("content")
                    val isFromCurrentUser = jsonObject.getBoolean("isFromCurrentUser")
                    val timestamp = try {
                        jsonObject.getLong("timestamp").toULong()
                    } catch (e: Exception) {
                        Log.e(TAG, "Android: Invalid timestamp format", e)
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val typeString = jsonObject.getString("type")
                    
                    // Add validation for typeString
                    if (typeString.isNullOrEmpty()) {
                        Log.e(TAG, "Android: Message type is null or empty")
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val messageType = try {
                        ChatMessage.MessageType.fromString(typeString)
                    } catch (e: Exception) {
                        Log.e(TAG, "Android: Invalid message type: $typeString", e)
                        onError?.invoke(BLEChatError.InvalidData)
                        return
                    }
                    
                    val receivedMessage = ChatMessage(
                        id = messageId,
                        type = messageType,
                        content = content,
                        imageData = null,
                        videoData = null,
                        timestamp = timestamp,
                        isFromCurrentUser = false  // Always false for received messages
                    )
                    
                    Log.d(TAG, "Android: Successfully parsed text message: id=${receivedMessage.id}, content=${receivedMessage.content}")
                    
                    val currentMessages = _receivedMessages.value?.toMutableList() ?: mutableListOf()
                    currentMessages.add(receivedMessage)
                    _receivedMessages.postValue(currentMessages)
                    
                    onMessageReceived?.invoke(receivedMessage)
                }
            }
        } catch (e: org.json.JSONException) {
            Log.e(TAG, "Android: Failed to parse JSON", e)
            Log.e(TAG, "Android: Raw data that failed to parse: ${String(data, Charsets.UTF_8)}")
            onError?.invoke(BLEChatError.InvalidData)
        } catch (e: NumberFormatException) {
            Log.e(TAG, "Android: Failed to parse number format", e)
            onError?.invoke(BLEChatError.InvalidData)
        } catch (e: Exception) {
            Log.e(TAG, "Android: Failed to process message", e)
            onError?.invoke(BLEChatError.InvalidData)
        }
    }
    
    private fun calculateCRC32(data: ByteArray): UInt {
        var crc = 0xFFFFFFFFu
        for (byte in data) {
            crc = crc xor (byte.toUByte().toUInt())
            for (i in 0 until 8) {
                crc = if ((crc and 1u) != 0u) {
                    (crc shr 1) xor 0xEDB88320u
                } else {
                    crc shr 1
                }
            }
        }
        return crc.inv()
    }
    
    private fun cleanup() {
        bluetoothGatt?.close()
        bluetoothGatt = null
        bluetoothGattServer?.close()
        bluetoothGattServer = null
        messageCharacteristic = null
        fileTransferCharacteristic = null
        controlCharacteristic = null
        messageReassembly.clear()
        _connectedDevice.postValue(null)
        _discoveredDevices.postValue(emptyList())
    }
    
    // MARK: - Scan Callback
    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val currentDevices = _discoveredDevices.value?.toMutableList() ?: mutableListOf()
            
            if (!currentDevices.any { it.address == device.address }) {
                currentDevices.add(device)
                _discoveredDevices.postValue(currentDevices)
            }
        }
        
        override fun onScanFailed(errorCode: Int) {
            Log.e(TAG, "Scan failed with error code: $errorCode")
            _isScanning.postValue(false)
            onError?.invoke(BLEChatError.UnknownError("Scan failed: $errorCode"))
        }
    }
    
    // MARK: - Advertise Callback
    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            Log.d(TAG, "Advertising started successfully with settings: $settingsInEffect")
        }
        
        override fun onStartFailure(errorCode: Int) {
            val errorMessage = when (errorCode) {
                ADVERTISE_FAILED_ALREADY_STARTED -> "Advertising already started"
                ADVERTISE_FAILED_DATA_TOO_LARGE -> "Advertising data too large"
                ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "Advertising feature not supported"
                ADVERTISE_FAILED_INTERNAL_ERROR -> "Internal error"
                ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "Too many advertisers"
                else -> "Unknown error (code: $errorCode)"
            }
            Log.e(TAG, "Advertising failed: $errorMessage")
            _isAdvertising.postValue(false)
            updateConnectionState(BLEProtocol.BLEConnectionState.ERROR)
            onError?.invoke(BLEChatError.UnknownError("Advertising failed: $errorMessage"))
        }
    }
    
    // MARK: - GATT Callback (Central mode)
    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt?, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    updateConnectionState(BLEProtocol.BLEConnectionState.CONNECTED)
                    gatt?.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    cleanup()
                    updateConnectionState(BLEProtocol.BLEConnectionState.DISCONNECTED)
                }
            }
        }
        
        override fun onServicesDiscovered(gatt: BluetoothGatt?, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                val service = gatt?.getService(BLEProtocol.CHAT_SERVICE_UUID)
                service?.let {
                    messageCharacteristic = it.getCharacteristic(BLEProtocol.MESSAGE_CHARACTERISTIC_UUID)
                    fileTransferCharacteristic = it.getCharacteristic(BLEProtocol.FILE_TRANSFER_CHARACTERISTIC_UUID)
                    controlCharacteristic = it.getCharacteristic(BLEProtocol.CONTROL_CHARACTERISTIC_UUID)
                    
                    messageCharacteristic?.let { char ->
                        gatt.setCharacteristicNotification(char, true)
                    }
                    
                    updateConnectionState(BLEProtocol.BLEConnectionState.READY)
                }
            }
        }
        
        override fun onCharacteristicChanged(gatt: BluetoothGatt?, characteristic: BluetoothGattCharacteristic?) {
            characteristic?.value?.let { data ->
                handleReceivedChunk(data)
            }
        }
    }
    
    // MARK: - GATT Server Callback (Peripheral mode)
    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice?, status: Int, newState: Int) {
            Log.d(TAG, "GATT Server connection state change: device=${device?.address}, status=$status, newState=$newState")
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    Log.d(TAG, "Device connected, stopping advertising")
                    _connectedDevice.postValue(device)
                    stopAdvertising()  // Stop advertising when connected
                    updateConnectionState(BLEProtocol.BLEConnectionState.CONNECTED)
                    
                    // Transition to ready after a short delay
                    handler.postDelayed({
                        if (_connectionState.value == BLEProtocol.BLEConnectionState.CONNECTED) {
                            Log.d(TAG, "Transitioning to ready state")
                            updateConnectionState(BLEProtocol.BLEConnectionState.READY)
                        }
                    }, 1000)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    Log.d(TAG, "Device disconnected")
                    cleanup()
                    updateConnectionState(BLEProtocol.BLEConnectionState.DISCONNECTED)
                }
            }
        }
        
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice?,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic?,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            value?.let { data ->
                handleReceivedChunk(data)
            }
            
            if (responseNeeded) {
                bluetoothGattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
            }
            
            if (_connectionState.value == BLEProtocol.BLEConnectionState.CONNECTED) {
                updateConnectionState(BLEProtocol.BLEConnectionState.READY)
            }
        }
    }
}

// MARK: - Supporting Data Classes
data class MessageReassemblyData(
    val totalChunks: Short,
    val messageType: BLEProtocol.MessageType,
    val chunks: MutableMap<Short, ByteArray> = mutableMapOf()
)
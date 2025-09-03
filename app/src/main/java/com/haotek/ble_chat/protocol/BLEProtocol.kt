package com.iosdevlog.ble_chat.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.*

/**
 * BLE Protocol definitions for cross-platform compatibility
 * Matches iOS BLEProtocol.swift implementation
 */
object BLEProtocol {
    // GATT Service UUID
    val CHAT_SERVICE_UUID: UUID = UUID.fromString("550e8400-e29b-41d4-a716-446655440000")
    
    // Characteristic UUIDs
    val MESSAGE_CHARACTERISTIC_UUID: UUID = UUID.fromString("550e8400-e29b-41d4-a716-446655440001")
    val FILE_TRANSFER_CHARACTERISTIC_UUID: UUID = UUID.fromString("550e8400-e29b-41d4-a716-446655440002")
    val CONTROL_CHARACTERISTIC_UUID: UUID = UUID.fromString("550e8400-e29b-41d4-a716-446655440003")
    val AUDIO_STREAM_CHARACTERISTIC_UUID: UUID = UUID.fromString("550e8400-e29b-41d4-a716-446655440004")
    val VIDEO_STREAM_CHARACTERISTIC_UUID: UUID = UUID.fromString("550e8400-e29b-41d4-a716-446655440005")
    
    // Protocol constants
    const val MAX_MTU_SIZE = 247  // More realistic BLE MTU size
    const val MIN_MTU_SIZE = 23
    const val HEADER_SIZE = 25
    const val MAX_PAYLOAD_SIZE = MAX_MTU_SIZE - HEADER_SIZE  // 222 bytes
    const val SCAN_TIMEOUT_MS = 30000L
    const val CONNECTION_TIMEOUT_MS = 10000L
    
    // Message types
    enum class MessageType(val value: Byte) {
        TEXT(0x01),
        IMAGE(0x02),
        VIDEO(0x03),
        AUDIO(0x04),
        FILE(0x05),
        CONTROL(0x06),
        ACK(0x07),
        HEARTBEAT(0x08),
        CALL_REQUEST(0x09),
        CALL_RESPONSE(0x0A),
        CALL_END(0x0B);
        
        companion object {
            fun fromByte(value: Byte): MessageType? {
                return values().find { it.value == value }
            }
        }
    }
    
    // Connection states
    enum class BLEConnectionState {
        DISCONNECTED,
        SCANNING,
        ADVERTISING,
        CONNECTING,
        CONNECTED,
        READY,
        ERROR
    }
    
    // Message header structure (25 bytes)
    data class MessageHeader(
        val version: Byte = 1,
        val messageType: MessageType,
        val messageId: UInt,  // Changed from Int to UInt to match iOS UInt32
        val timestamp: ULong, // Changed from Long to ULong to match iOS UInt64
        val chunkIndex: Short,
        val totalChunks: Short,
        val payloadLength: Short,
        val flags: Byte,
        val crc32: UInt       // Changed from Int to UInt to match iOS UInt32
    ) {
        fun toByteArray(): ByteArray {
            val buffer = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
            buffer.put(version)
            buffer.put(messageType.value)
            buffer.putInt(messageId.toInt())  // Convert UInt to Int for ByteBuffer
            buffer.putLong(timestamp.toLong()) // Convert ULong to Long for ByteBuffer
            buffer.putShort(chunkIndex)
            buffer.putShort(totalChunks)
            buffer.putShort(payloadLength)
            buffer.put(flags)
            buffer.putInt(crc32.toInt())      // Convert UInt to Int for ByteBuffer
            return buffer.array()
        }
        
        companion object {
            fun fromByteArray(data: ByteArray): MessageHeader? {
                if (data.size < HEADER_SIZE) return null
                
                val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
                val version = buffer.get()
                val messageTypeValue = buffer.get()
                val messageType = MessageType.fromByte(messageTypeValue) ?: return null
                val messageId = buffer.getInt().toUInt()  // Convert Int to UInt
                val timestamp = buffer.getLong().toULong() // Convert Long to ULong
                val chunkIndex = buffer.getShort()
                val totalChunks = buffer.getShort()
                val payloadLength = buffer.getShort()
                val flags = buffer.get()
                val crc32 = buffer.getInt().toUInt()      // Convert Int to UInt
                
                return MessageHeader(
                    version = version,
                    messageType = messageType,
                    messageId = messageId,
                    timestamp = timestamp,
                    chunkIndex = chunkIndex,
                    totalChunks = totalChunks,
                    payloadLength = payloadLength,
                    flags = flags,
                    crc32 = crc32
                )
            }
        }
    }
}

// Error types
sealed class BLEChatError(message: String) : Exception(message) {
    object BluetoothUnavailable : BLEChatError("此设备不支持蓝牙功能")
    object BluetoothDisabled : BLEChatError("蓝牙未开启，请在设置中开启蓝牙")
    object BLENotSupported : BLEChatError("此设备不支持低功耗蓝牙(BLE)功能")
    object AdvertisingNotSupported : BLEChatError("此设备不支持蓝牙广播功能")
    object BluetoothUnauthorized : BLEChatError("需要蓝牙权限才能使用此功能")
    object ConnectionFailed : BLEChatError("连接设备失败")
    object TransmissionFailed : BLEChatError("数据传输失败")
    object InvalidData : BLEChatError("接收到无效数据")
    object Timeout : BLEChatError("操作超时")
    data class UnknownError(val errorMessage: String) : BLEChatError("未知错误: $errorMessage")
}
package com.iosdevlog.ble_chat.models

/**
 * Data model for chat messages
 */
data class ChatMessage(
    val id: UInt,        // Changed from Int to UInt to match iOS UInt32
    val type: MessageType,
    val content: String,
    val imageData: ByteArray? = null,
    val videoData: ByteArray? = null,
    val timestamp: ULong, // Changed from Long to ULong to match iOS UInt64
    val isFromCurrentUser: Boolean
) {
    enum class MessageType {
        TEXT,
        IMAGE,
        VIDEO,
        AUDIO,
        FILE;
        
        companion object {
            fun fromString(value: String): MessageType {
                return when (value.lowercase()) {
                    "text" -> TEXT
                    "image" -> IMAGE
                    "video" -> VIDEO
                    "audio" -> AUDIO
                    "file" -> FILE
                    else -> TEXT // Default to TEXT for unknown types
                }
            }
        }
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as ChatMessage

        if (id != other.id) return false
        if (type != other.type) return false
        if (content != other.content) return false
        if (imageData != null) {
            if (other.imageData == null) return false
            if (!imageData.contentEquals(other.imageData)) return false
        } else if (other.imageData != null) return false
        if (videoData != null) {
            if (other.videoData == null) return false
            if (!videoData.contentEquals(other.videoData)) return false
        } else if (other.videoData != null) return false
        if (timestamp != other.timestamp) return false
        if (isFromCurrentUser != other.isFromCurrentUser) return false

        return true
    }

    override fun hashCode(): Int {
        var result = id.toInt()  // Convert UInt to Int for hashCode
        result = 31 * result + type.hashCode()
        result = 31 * result + content.hashCode()
        result = 31 * result + (imageData?.contentHashCode() ?: 0)
        result = 31 * result + (videoData?.contentHashCode() ?: 0)
        result = 31 * result + timestamp.hashCode()
        result = 31 * result + isFromCurrentUser.hashCode()
        return result
    }
}
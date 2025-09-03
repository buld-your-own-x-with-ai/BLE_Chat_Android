package com.iosdevlog.ble_chat.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.iosdevlog.ble_chat.protocol.BLEProtocol

@Composable
fun getConnectionStateColor(state: BLEProtocol.BLEConnectionState): Color {
    return when (state) {
        BLEProtocol.BLEConnectionState.CONNECTED,
        BLEProtocol.BLEConnectionState.READY -> Color(0xFF4CAF50)
        BLEProtocol.BLEConnectionState.CONNECTING -> Color(0xFFFF9800)
        BLEProtocol.BLEConnectionState.SCANNING -> Color(0xFF2196F3)
        BLEProtocol.BLEConnectionState.ADVERTISING -> Color(0xFF9C27B0)
        BLEProtocol.BLEConnectionState.ERROR -> Color(0xFFF44336)
        BLEProtocol.BLEConnectionState.DISCONNECTED -> Color(0xFF9E9E9E)
    }
}

@Composable
fun getConnectionStateText(state: BLEProtocol.BLEConnectionState): String {
    return when (state) {
        BLEProtocol.BLEConnectionState.DISCONNECTED -> "未连接"
        BLEProtocol.BLEConnectionState.SCANNING -> "扫描中"
        BLEProtocol.BLEConnectionState.ADVERTISING -> "广播中"
        BLEProtocol.BLEConnectionState.CONNECTING -> "连接中"
        BLEProtocol.BLEConnectionState.CONNECTED -> "已连接"
        BLEProtocol.BLEConnectionState.READY -> "就绪"
        BLEProtocol.BLEConnectionState.ERROR -> "错误"
    }
}
package com.iosdevlog.ble_chat

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.iosdevlog.ble_chat.protocol.BLEProtocol
import com.iosdevlog.ble_chat.ui.common.getConnectionStateColor
import com.iosdevlog.ble_chat.ui.common.getConnectionStateText
import com.iosdevlog.ble_chat.ui.screens.ChatScreen
import com.iosdevlog.ble_chat.ui.screens.DeviceListScreen
import com.iosdevlog.ble_chat.ui.theme.BLE_ChatTheme
import com.iosdevlog.ble_chat.ui.viewmodels.ChatViewModel
import com.iosdevlog.ble_chat.utils.BluetoothUtils

class MainActivity : ComponentActivity() {
    
    private val chatViewModel: ChatViewModel by viewModels()
    
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val corePermissionsGranted = checkCorePermissions(permissions)
        val optionalPermissionsGranted = checkOptionalPermissions(permissions)
        
        if (corePermissionsGranted) {
            if (optionalPermissionsGranted) {
                Toast.makeText(this, "所有权限已授予", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "核心权限已授予，部分媒体功能可能受限", Toast.LENGTH_LONG).show()
            }
            checkBluetoothAndSetupUI()
        } else {
            Toast.makeText(this, "需要蓝牙和位置权限才能正常使用应用", Toast.LENGTH_LONG).show()
            finish()
        }
    }
    
    private val enableBluetoothLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (BluetoothUtils.isBluetoothEnabled(this)) {
            Toast.makeText(this, "蓝牙已开启", Toast.LENGTH_SHORT).show()
            setupUI()
        } else {
            Toast.makeText(this, "需要开启蓝牙才能使用此应用", Toast.LENGTH_LONG).show()
            finish()
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        // Check if device supports Bluetooth and BLE
        if (!BluetoothUtils.isBluetoothSupported(this)) {
            Toast.makeText(this, "此设备不支持蓝牙功能", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        
        if (!BluetoothUtils.isBLESupported(this)) {
            Toast.makeText(this, "此设备不支持低功耗蓝牙(BLE)功能", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        
        if (checkCorePermissionsGranted()) {
            checkBluetoothAndSetupUI()
        } else {
            requestBluetoothPermissions()
        }
    }
    
    private fun checkCorePermissionsGranted(): Boolean {
        val corePermissions = getCorePermissions()
        return corePermissions.all { permission ->
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
        }
    }
    
    private fun getRequiredPermissions(): List<String> {
        val permissions = mutableListOf<String>()
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.addAll(listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION
            ))
        } else {
            permissions.addAll(listOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ))
        }
        
        // Camera permission
        permissions.add(Manifest.permission.CAMERA)
        
        // Storage permissions based on Android version
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ uses granular media permissions
            permissions.addAll(listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            ))
        } else {
            // Pre-Android 13 uses READ_EXTERNAL_STORAGE
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        
        return permissions
    }
    
    private fun getCorePermissions(): List<String> {
        val permissions = mutableListOf<String>()
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.addAll(listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION
            ))
        } else {
            permissions.addAll(listOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ))
        }
        
        return permissions
    }
    
    private fun getOptionalPermissions(): List<String> {
        val permissions = mutableListOf<String>()
        
        // Camera permission
        permissions.add(Manifest.permission.CAMERA)
        
        // Storage permissions based on Android version
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.addAll(listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            ))
        } else {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        
        return permissions
    }
    
    private fun checkCorePermissions(permissions: Map<String, Boolean>): Boolean {
        val corePermissions = getCorePermissions()
        return corePermissions.all { permission ->
            permissions[permission] == true
        }
    }
    
    private fun checkOptionalPermissions(permissions: Map<String, Boolean>): Boolean {
        val optionalPermissions = getOptionalPermissions()
        return optionalPermissions.all { permission ->
            permissions[permission] == true
        }
    }
    
    private fun requestBluetoothPermissions() {
        val permissions = getRequiredPermissions()
        val permissionsToRequest = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        
        if (permissionsToRequest.isNotEmpty()) {
            requestPermissionLauncher.launch(permissionsToRequest.toTypedArray())
        }
    }
    

    
    private fun checkBluetoothAndSetupUI() {
        if (!BluetoothUtils.isBluetoothEnabled(this)) {
            // Request to enable Bluetooth
            val enableBtIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            enableBluetoothLauncher.launch(enableBtIntent)
        } else {
            setupUI()
        }
    }
    
    private fun setupUI() {
        setContent {
            BLE_ChatTheme {
                BLEChatApp(chatViewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BLEChatApp(viewModel: ChatViewModel) {
    val connectionState by viewModel.connectionState.observeAsState(BLEProtocol.BLEConnectionState.DISCONNECTED)
    val isScanning by viewModel.isScanning.observeAsState(false)
    val isAdvertising by viewModel.isAdvertising.observeAsState(false)
    val showDeviceList by viewModel.showDeviceList.observeAsState(false)
    val showChat by viewModel.showChat.observeAsState(false)
    val errorMessage by viewModel.errorMessage.observeAsState()
    
    // Error dialog
    errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            title = { Text("错误") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearError() }) {
                    Text("确定")
                }
            }
        )
    }
    
    // Navigation logic
    when {
        showChat -> {
            ChatScreen(viewModel = viewModel)
        }
        showDeviceList -> {
            DeviceListScreen(viewModel = viewModel)
        }
        else -> {
            MainScreen(viewModel = viewModel)
        }
    }
}

@Composable
fun MainScreen(viewModel: ChatViewModel) {
    val connectionState by viewModel.connectionState.observeAsState(BLEProtocol.BLEConnectionState.DISCONNECTED)
    val isScanning by viewModel.isScanning.observeAsState(false)
    val isAdvertising by viewModel.isAdvertising.observeAsState(false)
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // App Title
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 60.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(80.dp)
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = "BLE Chat",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Text(
                text = "蓝牙聊天应用",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        
        Spacer(modifier = Modifier.height(40.dp))
        
        // Connection Status
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(
                            color = getConnectionStateColor(connectionState),
                            shape = RoundedCornerShape(50)
                        )
                )
                
                Spacer(modifier = Modifier.width(8.dp))
                
                Text(
                    text = getConnectionStateText(connectionState),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = getConnectionStateColor(connectionState)
                )
            }
        }
        
        Spacer(modifier = Modifier.weight(1f))
        
        // Main Action Buttons
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Scan Button
            Button(
                onClick = {
                    if (isScanning) {
                        viewModel.stopScanning()
                    } else {
                        viewModel.startScanning()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isScanning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                ),
                enabled = connectionState != BLEProtocol.BLEConnectionState.CONNECTING
            ) {
                Icon(
                    imageVector = if (isScanning) Icons.Default.Close else Icons.Default.Search,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                
                Spacer(modifier = Modifier.width(8.dp))
                
                Text(
                    text = if (isScanning) "停止扫描" else "扫描设备",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            
            // Broadcast Button
            Button(
                onClick = {
                    if (isAdvertising) {
                        viewModel.stopAdvertising()
                    } else {
                        viewModel.startAdvertising()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isAdvertising) MaterialTheme.colorScheme.error else Color(0xFF4CAF50)
                ),
                enabled = connectionState != BLEProtocol.BLEConnectionState.CONNECTING
            ) {
                Icon(
                    imageVector = if (isAdvertising) Icons.Default.Close else Icons.Default.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                
                Spacer(modifier = Modifier.width(8.dp))
                
                Text(
                    text = if (isAdvertising) "停止广播" else "开始广播",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        
        Spacer(modifier = Modifier.weight(1f))
        
        // Instructions
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "使用说明:",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Text(
                    text = "• 扫描: 搜索附近的BLE聊天设备\n" +
                            "• 广播: 让其他设备发现你的设备\n" +
                            "• 点击发现的设备进行连接",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp
                )
            }
        }
        
        Spacer(modifier = Modifier.height(40.dp))
    }
}
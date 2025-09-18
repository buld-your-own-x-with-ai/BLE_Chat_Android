# BLE_Chat_Android

A Bluetooth Low Energy (BLE) chat application for Android that enables communication between nearby devices using BLE technology.

## 📱 Overview

BLE_Chat is an Android application that allows users to discover nearby BLE devices and exchange messages with them. The app features a modern UI built with Jetpack Compose and implements BLE communication protocols for real-time messaging.

## 📸 Screenshots

![BLE_Chat](Screenshots/BLE_Chat.jpg)

## 🚀 Features

- **BLE Device Discovery**: Scan and discover nearby BLE-enabled devices
- **Real-time Messaging**: Send and receive messages with connected devices
- **Modern UI**: Built with Jetpack Compose for a smooth user experience
- **Permission Handling**: Properly manages Android permissions for BLE and media access
- **Multi-platform Support**: Compatible with Android 7.0 (API level 24) and above

## 🛠️ Technical Details

### Architecture
- **MVVM Pattern**: Uses ViewModel and LiveData for state management
- **Jetpack Compose**: Modern UI toolkit for building native Android interfaces
- **Navigation Component**: Handles screen navigation with Compose Navigation
- **BLE Implementation**: Custom BLE protocol implementation for message exchange

### Key Components
- `MainActivity`: Entry point of the application
- `ChatViewModel`: Manages chat state and BLE operations
- `DeviceListScreen`: Displays available BLE devices for connection
- `ChatScreen`: Handles message display and input
- `BLEProtocol`: Implements BLE communication protocol
- `BluetoothUtils`: Helper functions for BLE operations

## 📋 Requirements

- Android 7.0 (API level 24) or higher
- Bluetooth Low Energy (BLE) support
- Camera (for optional media features)

## 🔧 Permissions

The app requires the following permissions:

- `BLUETOOTH` and related permissions for device communication
- `ACCESS_FINE_LOCATION` for BLE scanning
- `CAMERA` for media features
- Storage permissions for media handling

## 📦 Dependencies

Key dependencies include:
- Jetpack Compose UI toolkit
- Android Lifecycle components
- Navigation Compose
- CameraX for camera functionality
- Gson for JSON serialization

## 🚀 Getting Started

### Prerequisites
- Android Studio Flamingo or later
- Android device with BLE support (or emulator with BLE support)

### Installation

1. Clone the repository:
   ```bash
   git clone https://github.com/build-your-own-x-with-ai/BLE_Chat_Android.git
   ```

2. Open the project in Android Studio

3. Build and run the application

### Building

1. Open the project in Android Studio
2. Select "Build" > "Make Project" or press `Ctrl+F9` (Windows/Linux) or `Cmd+F9` (Mac)
3. The APK will be generated in the `app/build/outputs/apk/` directory

## 📱 Usage

1. Launch the app on your Android device
2. Grant necessary permissions when prompted
3. Enable Bluetooth if not already enabled
4. Scan for nearby devices using the scan button
5. Select a device to connect to
6. Start chatting with the connected device

## 📁 Project Structure

```
app/
├── src/
│   ├── main/
│   │   ├── java/com/haotek/ble_chat/
│   │   │   ├── ble/          # BLE implementation
│   │   │   ├── models/       # Data models
│   │   │   ├── protocol/     # Communication protocol
│   │   │   ├── ui/           # UI components
│   │   │   ├── utils/        # Utility classes
│   │   │   └── MainActivity.kt
│   │   └── res/              # Resources
│   └── build.gradle.kts
└── build.gradle.kts
```

## 🤝 Contributing

Contributions are welcome! Please feel free to submit a Pull Request.

1. Fork the repository
2. Create your feature branch (`git checkout -b feature/AmazingFeature`)
3. Commit your changes (`git commit -m 'Add some AmazingFeature'`)
4. Push to the branch (`git push origin feature/AmazingFeature`)
5. Open a Pull Request

## 📄 License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

## 🙏 Acknowledgments

- Built with [Android Jetpack Compose](https://developer.android.com/jetpack/compose)
- Uses [Android BLE APIs](https://developer.android.com/guide/topics/connectivity/bluetooth-le)
- Inspired by various BLE communication projects

## 📞 Support

For support, please open an issue on the GitHub repository.

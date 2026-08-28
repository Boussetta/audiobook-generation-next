# Audiobook Generation Next (AGN) - Android

A modern, feature-rich Android audiobook player application built with Kotlin and Jetpack Compose. Listen to your favorite audiobooks with an elegant Material Design 3 interface and robust audio playback engine powered by LibVLC.

## ✨ Features

- **📚 Audiobook Library Management**
  - Add audiobooks by selecting audio files from your device
  - Organize and manage your audiobook collection
  - Delete audiobooks from your library
  - Categorize books with dynamic tabs (All Books, Recent, Favorites)
  - Search functionality for quick access to audiobooks

- **🎵 Robust Audio Playback**
  - Powered by **LibVLC** for professional-grade audio playback
  - Support for multiple audio formats (MP3, M4A, WAV, FLAC, and more)
  - Background service for seamless playback while using other apps
  - Audio focus management to handle interruptions (calls, alarms, notifications)
  - Wake lock support to keep audio playing during device sleep

- **🎨 Modern UI**
  - Built with **Jetpack Compose** for a smooth, responsive user experience
  - Material Design 3 components and styling
  - Intuitive tab-based navigation
  - Colorful audiobook cover displays
  - Empty state UI guidance

- **🔔 System Integration**
  - Foreground service notifications for playback control
  - Proper permission handling for Android 10+
  - Scoped storage compatibility
  - Runtime permission requests

## 🛠️ Prerequisites

- **Android Studio**: Latest version (Arctic Fox or newer)
- **Android SDK**: API 24 (Android 7.0) minimum
- **Target SDK**: API 36 (Android 15.0)
- **Java/Kotlin**: JDK 8 or higher
- **Gradle**: 8.0+

## 📋 System Requirements

- **Minimum Android Version**: Android 7.0 (API 24)
- **Target Android Version**: Android 15.0 (API 36)
- **RAM**: 2GB minimum (4GB+ recommended)
- **Storage**: 50MB minimum for app installation

## 🚀 Getting Started

### 1. Clone the Repository

```bash
git clone https://github.com/Boussetta/audiobook-generation-next.git
cd audiobook-generation-next
```

### 2. Open in Android Studio

1. Open Android Studio
2. Select "Open an Existing Project"
3. Navigate to the project directory and click "Open"
4. Android Studio will automatically sync Gradle dependencies

### 3. Configure Build Environment

The project uses modern Gradle with version catalogs for dependency management:

```gradle
// Build targets
compileSdk = 36
minSdk = 24
targetSdk = 36
```

### 4. Build and Run

```bash
# Build the project
./gradlew build

# Run on connected device or emulator
./gradlew installDebug

# Or use Android Studio: Run > Run 'app'
```

## 📱 Permissions Required

The app requires the following Android permissions:

```xml
<!-- Audio playback and background service -->
android:permission.WAKE_LOCK
android:permission.FOREGROUND_SERVICE
android:permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK

<!-- Audio file access -->
android:permission.READ_EXTERNAL_STORAGE (Android 12 and below)
android:permission.READ_MEDIA_AUDIO (Android 13+)

<!-- System notifications -->
android:permission.POST_NOTIFICATIONS
```

These permissions are declared in `AndroidManifest.xml` and requested at runtime where needed.

## 🏗️ Project Structure

```
agn-android/
├── app/
│   ├── src/
│   │   └── main/
│   │       ├── java/com/example/test2/
│   │       │   ├── MainActivity.kt              # Main activity and app entry point
│   │       │   ├── LibraryScreen.kt             # Audiobook library UI (Compose)
│   │       │   ├── AudioService.kt              # Background audio playback service
│   │       │   ├── Navigation.kt                # Navigation configuration
│   │       │   └── ui/theme/                    # Material Design 3 theming
│   │       ├── res/                             # Android resources
│   │       └── AndroidManifest.xml              # App manifest
│   ├── build.gradle.kts                         # App-level build configuration
│   └── proguard-rules.pro                       # ProGuard/R8 rules
├── gradle/                                       # Gradle wrapper files
├── build.gradle.kts                             # Root-level build configuration
├── settings.gradle.kts                          # Gradle settings and dependencies
├── gradle.properties                            # Gradle properties
└── README.md                                    # This file
```

### AudiobookPlayer
- **Purpose**: Display and control active audio playback
- **Features**:
  - Real-time playback progress visualization
  - Play/Pause controls with visual feedback
  - Current time and total duration display
  - Waveform animation during playback
  - Playback status monitoring through bound AudioService
  - Responsive UI that adapts to playback state changes

### Navigation
- Jetpack Compose Navigation for seamless screen transitions
- Type-safe route definitions using sealed classes
- Bidirectional navigation between Library and Player screens
- Audio service lifecycle management integrated with navigation

## 🎯 Key Components

### MainActivity
- Entry point of the application
- Manages app lifecycle and navigation
- Handles main UI composition

### LibraryScreen
- **Purpose**: Display and manage audiobook library
- **Features**:
  - Dynamic audiobook list with lazy loading
  - Tab-based filtering (All Books, Recent, Favorites)
  - Audio file picker with URI handling
  - File metadata extraction (name, size, duration estimation)
  - Delete confirmation dialogs

### AudioService
- **Purpose**: Handle background audio playback
- **Features**:
  - LibVLC integration for robust media playback
  - Coroutine-based async operations
  - Audio focus request handling
  - Foreground service notification management
  - Thread-safe state management with Mutex

### Navigation
- Jetpack Compose Navigation for seamless screen transitions
- Type-safe route definitions

## 📦 Dependencies

### Core Android Libraries
- `androidx.core:core-ktx`
- `androidx.lifecycle:lifecycle-runtime-ktx`
- `androidx.activity:activity-compose`

### Jetpack Compose
- `androidx.compose.ui:ui`
- `androidx.compose.material3:material3`
- `androidx.compose.material:material-icons-extended`
- `androidx.navigation:navigation-compose`

### Media & Audio
- `org.videolan.android:libvlc-all` - Professional media player engine

### Testing
- `junit:junit`
- `androidx.test.ext:androidx.test.ext-junit`
- `androidx.test.espresso:espresso-core`

All dependencies are managed through Gradle version catalogs in `libs.versions.toml`.

## 🎨 UI/UX Design

The application uses **Material Design 3** with:
- Custom color schemes for audiobook covers
- Responsive layouts that adapt to different screen sizes
- Smooth animations and transitions
- Clear typography hierarchy
- Accessibility-first approach

## 🔧 Build Configuration

### Gradle Configuration
- **Language**: Kotlin DSL
- **Kotlin Compiler**: 1.5.1
- **Build System**: Gradle 8.0+

### Proguard/R8
- Minification enabled for release builds
- Custom ProGuard rules in `proguard-rules.pro`

## 🚨 Audio Permissions (Android 10+)

The app properly handles modern Android permission requirements:

- **Scoped Storage**: Compatibility with Android 10+ file access restrictions
- **Runtime Permissions**: Requests permissions dynamically when needed
- **Foreground Service Type**: Declares `mediaPlayback` foreground service type for Android 12+

## 🏛️ Architecture

The application follows a **Service-based Architecture** with clear separation of concerns:

```
┌─────────────────────────────────────────┐
│        MainActivity (UI Layer)           │
│  - Lifecycle management                 │
│  - Permission handling                  │
│  - Service binding/unbinding            │
└──────────────┬──────────────────────────┘
               │
    ┌──────────┴──────────┐
    │                     │
┌───▼─────────────┐  ┌────▼──────────────┐
│ NavigationGraph │  │  AudioService     │
│ - Routing logic │  │  (Background)     │
│ - Screen flow   │  │  - LibVLC init    │
└───┬─────────────┘  │  - Playback       │
    │                │  - Audio Focus    │
    │                │  - Notifications  │
┌───▼──────────────────┴────────────────┐
│  Composable Screens                   │
│  - LibraryScreen                      │
│  - AudiobookPlayer                    │
│  - UI Components & State Management   │
└───────────────────────────────────────┘
```

### Architecture Highlights:
- **Bound Service Pattern**: MainActivity binds to AudioService for playback control
- **Coroutine-based Concurrency**: Thread-safe operations with Mutex locks
- **State Management**: Reactive UI updates via Compose state management
- **Lifecycle Integration**: Proper cleanup and resource management
- **Async File Operations**: Non-blocking URI and metadata operations

## 🐛 Troubleshooting

### Audio File Not Playing
- Ensure the audio file format is supported (MP3, M4A, WAV, FLAC, OGG, etc.)
- Check that READ_MEDIA_AUDIO permission is granted
- Verify audio file is not corrupted by testing with a known working file
- Ensure file is in an accessible location (Music, Downloads, Documents)

### Playback Service Crashes
- Check logcat for LibVLC initialization errors: `adb logcat | grep LibVLC`
- Ensure sufficient device memory (minimum 2GB, 4GB recommended)
- Try clearing app cache: Settings > Apps > [App Name] > Storage > Clear Cache
- For persistent crashes, uninstall and reinstall the app

### Permission Denied Errors
- Manually grant permissions in Settings > Apps > [App Name] > Permissions
- Reinstall the app to ensure fresh permission requests
- For Android 13+, ensure READ_MEDIA_AUDIO is granted (not READ_EXTERNAL_STORAGE)

### Audio Quality Issues
- **Crackling or Distorted Audio**:
  - Reduce playback volume to prevent audio clipping
  - Check for conflicting audio apps or system sound enhancements
  - Test with a different audio file format

- **Choppy Playback or Stuttering**:
  - Close background apps to free up memory
  - Disable background restrictions in Battery settings
  - Reduce UI complexity (disable animations if necessary)

### Service Connection Issues
- **Playback stops when app is backgrounded**:
  - Ensure app is not restricted in Battery Optimization settings
  - Add app to whitelist: Settings > Battery > Battery Saver > Allowed apps
  - Check device RAM - insufficient memory may trigger service termination

### LibVLC Format Support Issues
- Check if the audio codec is supported by LibVLC
- Supported codecs: MP3, AAC, FLAC, OGG Vorbis, WAV, and more
- For unsupported formats, use a converter tool (e.g., FFmpeg) to convert to MP3
- Report codec issues with device model and Android version

### LibVLC Format Support Issues
- Check if the audio codec is supported by LibVLC
- Supported codecs: MP3, AAC, FLAC, OGG Vorbis, WAV, and more
- For unsupported formats, use a converter tool (e.g., FFmpeg) to convert to MP3
- Report codec issues with device model and Android version

## 🔨 Development & Contribution

### Setting Up Development Environment

1. **Clone and Setup**:
   ```bash
   git clone https://github.com/Boussetta/audiobook-generation-next.git
   cd audiobook-generation-next
   ```

2. **Install Dependencies**:
   - Android Studio will automatically download Gradle and all dependencies on first sync
   - Ensure you have Android SDK API level 36 installed

3. **Configure Emulator or Device**:
   - Use Android API 24+ emulator or physical device with Android 7.0+
   - Enable USB Debugging if using a physical device

### Building & Testing

```bash
# Build debug APK
./gradlew build

# Run on device/emulator
./gradlew installDebug

# Run unit tests
./gradlew test

# Run instrumented tests
./gradlew connectedAndroidTest
```

### Development Best Practices
- **Code Style**: Follow Kotlin conventions and Android best practices
- **Logging**: Use Log.d() for debugging, Log.e() for errors
- **Thread Safety**: Prefer coroutines over threads; use Mutex for shared state
- **Permissions**: Always check permissions before accessing restricted resources
- **Memory**: Avoid memory leaks by properly canceling coroutines in cleanup

### Contributing
- Fork the repository and create a feature branch
- Make your changes following the project structure
- Test thoroughly on multiple Android versions
- Submit a Pull Request with a clear description of changes
- Ensure all tests pass before submitting

## 📋 Testing

The project includes testing infrastructure:

- **Unit Tests**: Located in `app/src/test/`
- **Instrumented Tests**: Located in `app/src/androidTest/`
- **Test Runner**: AndroidJUnitRunner

```bash
# Run all tests
./gradlew test androidTest

# Run specific test class
./gradlew test -k AudioServiceTest
```

## 📝 Version History

**Current Version**: 1.0
- Initial release with core audiobook playback functionality
- LibVLC integration for multi-format audio support
- Material Design 3 UI with Jetpack Compose
- Background playback service with audio focus management
- Library management with add/delete functionality

## 📞 Support & Feedback

- **Report Issues**: Open an issue on [GitHub Issues](https://github.com/Boussetta/audiobook-generation-next/issues)
- **Feature Requests**: Suggest new features in the Discussions tab
- **Contact Author**: [@Boussetta](https://github.com/Boussetta)

## 📄 License

MIT License

Copyright (c) 2026 AGN Contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## 👨‍💻 Author

Created by [@Boussetta](https://github.com/Boussetta)

---

**Last Updated**: August 2026  
**Current Version**: 1.0

For more details on contribution guidelines and support, please see the Development & Contribution and Support & Feedback sections above.
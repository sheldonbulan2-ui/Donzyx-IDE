# Donzyx IDE

Native Android AI-Powered Mobile IDE (`com.donzyx.ide`) built with **Kotlin 2.0**, **Jetpack Compose**, **Material 3**, **Room**, **DataStore**, **EncryptedSharedPreferences (AES-256-GCM)**, **OkHttp/SSE**, **ZXing QR**, and **Sora Editor**.

## Supported Development Stacks
1. **Full Web** — HTML5, CSS3, JS, PHP 8.2/SQLite, Node.js/Vite scaffolds + embedded `127.0.0.1` HTTP/1.1 preview server + LAN Wi-Fi QR sharing + embedded WebView preview.
2. **Android APK** — Java & Kotlin scaffolds, package ID validation, SDK selectors, APK Builder pipeline status, Cloud Build (GitHub Actions) fallback indicator, and `FileProvider` APK installer.
3. **Python** — Console, FastAPI, Flask, AI/Data scaffolds, `.venv` isolation setup, `requirements.txt`, and shell runner console.
4. **C++ Native** — C++17/C++20/C++23, CMake/Makefile/Direct GCC/Ninja scaffolds, warnings/debug flags, and CMake/shell build console.

## Key Features
- **35 Screens & Sheets** mapped from the 33 unique UI reference designs in `images/` (Onboarding, Auth + Biometrics, Diagnostics, Distro Picker, Live Bootstrap, ANSI Logs, Permissions, AI Setup, Home Dashboard, 4 Project Wizards, Projects Hub, File Explorer, Multi-Stack Sora Code Editor, APK Builder, Local Web Server, Python/C++ Consoles, Multi-Tab Terminal, AI Chat, Autonomous Agent, Unified Diff Review + Atomic Rollback, `+` Attachment Sheet, Voice Coding Mode, Model Picker, API Keys Manager, MCP Servers, Skills & Plugins, Appearance & Theme, SQLite Viewer & Git, About & Updates).
- **Centralized Design System:** Runtime-switchable **Dark**, **OLED Black**, **Editorial Light**, and **System** themes, 4 Accent palettes (`Indigo`, `Cyan`, `Emerald`, `Amber`), 4 Stack tokens, `4dp` grid, reduced-motion compliance.
- **Security by Default:** Canonical `PathSandbox` traversal protection, `SecretRedactor` log filtering, Keystore AES-256-GCM secret storage, privacy-safe `DNZ-XXXX-XXXX` Device ID, strict `network_security_config.xml` (`usesCleartextTraffic="false"` globally, loopback/LAN only for dev preview).

## Build & Test Commands
Set `JAVA_HOME` to JDK 17/21 and `ANDROID_HOME` to your Android SDK path:
```powershell
$env:JAVA_HOME = "C:\Users\angeles\.jdks\jbr-21.0.11"
$env:ANDROID_HOME = "C:\Users\angeles\AppData\Local\Android\Sdk"
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
```

## APK Output
`app/build/outputs/apk/debug/app-debug.apk`

# Donzyx IDE — Implementation Plan

## 1. Discovery Summary (Phase 1)
- **Workspace:** `c:\DONZYX.ide` (greenfield Android project — no prior source code or Gradle files).
- **UI References:** `c:\DONZYX.ide\images\` — 34 JPEGs (33 unique screens; `(30)` and `(31)` share MD5 `8DEC9361`). All 33 screens visually inspected and mapped to Groups A–E.
- **Host Toolchain:**
  - JDK 21: `C:\Program Files\Android\Android Studio1\jbr` (and `~/.jdks/jbr-21.0.11`)
  - Android SDK: `C:\Users\angeles\AppData\Local\Android\Sdk`
  - Platforms installed: `android-30`, `android-34`, `android-35`, `android-36`, `android-36.1`, `android-37.0`
  - Build Tools: `34.0.0`, `35.0.0`, `35.0.1`, `36.0.0`
  - NDK: `27.0.12077973`, `28.2.13676358` | CMake: `3.22.1`, `4.1.2`
  - Cached Gradle distributions: `8.10.2`, `8.12`, `8.14.6`, `9.x`
- **Target Configuration:** `com.donzyx.ide`, `minSdk = 28`, `compileSdk = 35`, `targetSdk = 35`, Kotlin 2.0+, Jetpack Compose Material 3, ARM64-first with ABI detection.

## 2. Reference Screen Inventory (33 Unique Images -> 35 Screens/Sheets)
| # | Reference Image | Screen | Group |
|---|----------------|--------|-------|
| 1 | `(0)` | Splash / Welcome (`Code • Build • Run • AI`, `</>` logo, 4 stack pills) | A |
| 2 | `(1)` | Register / Sign In (`2a`/`2b`, Device ID, OAuth hooks, Offline mode, Biometrics) | A |
| 3 | `(2)` | Device Diagnostics & Compatibility Check (live `Build`/`MemoryInfo`/`StatFs`) | A |
| 4 | `(3)` | Choose Linux Distribution (Ubuntu 24.04, Debian 12, Alpine musl warning, Arch) | A |
| 5 | `(4)` | Installing Environment (Live 10-step Bootstrap + ring progress + log tail) | A |
| 6 | `(5)` | Installation Logs (ANSI colored monospace viewer, filters, export, retry) | A |
| 7 | `(6)` | Permissions Required (real runtime/settings switches, `ON_RESUME` refresh) | A |
| 8 | `(7)` | Home Dashboard (greeting pill, storage bar, hero CTA, 2x2 stacks, recents) | B |
| 9 | `(8)` | Choose Project Type (4 stack cards with toolchains) | B |
| 10 | `(9)` | Configure Web Project (PHP/Static/Express/Vite, port check, live tree) | B |
| 11 | `(10)` | Configure APK Project (package ID validation, SDK, Java/Kotlin, keystore) | B |
| 12 | `(11)` | Configure Python Project (template, `.venv`, requirements.txt, live tree) | B |
| 13 | `(12)` | Configure C++ Project (CMake/Make/GCC/Ninja, C++17/20/23, flags, tree) | B |
| 14 | `(13)` | Projects Workspace Hub (search, filter chips, active project card, overflow) | B |
| 15 | `(14)` | File Explorer (collapsible tree, search, dotfiles, CRUD/ZIP/Send-to-AI) | B |
| 16 | `(15)` | Code Editor — Full Web (`Sora Editor`, tabs, AI auto-suggest, symbol bar) | C |
| 17 | `(16)` | Code Editor — Python (`.venv` pill, mini console, AI fix, symbol bar) | C |
| 18 | `(17)` | Code Editor — C++ (`C++20` pill, copilot card, Compile & Run, symbol bar) | C |
| 19 | `(18)` | APK Builder & Compiler (progress ring, Gradle tasks, `FileProvider` install) | C |
| 20 | `(19)` | Local Web Server (PHP/SQLite/Node/OpenCode toggles, LAN QR, WebView preview) | C |
| 21 | `(20)` | Python Interpreter Console (PTY, `.venv`, `pip install`, soft keys) | C |
| 22 | `(21)` | C++ Build & Run Console (CMake/GCC PTY, exit code, Clean/Run/GDB/Asm) | C |
| 23 | `(22)` | Multi-Tab Terminal & Error Logs (`bash`, OpenCode, REPL, GCC, PHP, Errors) | D |
| 24 | `(23)` | AI Chat Dashboard (model pill, threads, streaming Markdown, code chips) | D |
| 25 | `(24)` | AI Autonomous Agent (Thinking, Execution Plan, Workspace Updates, Approvals) | D |
| 26 | `(25)` | AI Code Review / Unified Diff Viewer (red/green lines, Approve/Reject/Revert) | D |
| 27 | `(26)` | Chat `+` Attachment Sheet (2x3 grid: photo, images, file, project, audio, MCP) | D |
| 28 | `(27)` | Voice Coding Mode (`SpeechRecognizer`, animated orb + waveform, context) | D |
| 29 | `(28)` | Select AI Model Sheet & API Keys Manager (Free, Local `.gguf`, BYOK) | D |
| 30 | `(29)` | MCP Servers Manager (stdio/OpenCode/SSE/HTTP, JSON import/export, handshake) | E |
| 31 | `(30/31)` | Skills & Plugins Manager (Installed/Marketplace/Custom, `.zip`/`SKILL.md`) | E |
| 32 | `(32)` | Appearance & Theme Settings (Dark/OLED/Light/System, 4 accents, font/sliders) | E |
| 33 | `(33)` | About, Device Summary & OTA Updates (manifest check, Device ID, changelog) | E |
| +2 | Spec | AI Engine First-Run Setup (Screen 8) + SQLite/MariaDB Viewer & Git Panel (Screen 34) | A/E |

## 3. Architecture Overview
Clean Architecture (Presentation -> Domain -> Data) with strictly isolated packages under `com.donzyx.ide`:
- `core/ui/`: Centralized design tokens (`Dark`, `OLED Black`, `Editorial Light`, `System`), 4 accents (`Indigo`, `Cyan`, `Emerald`, `Amber`), 4 stack colors (`Web #38BDF8`, `APK #34D399`, `Python #FBBF24`, `C++ #A78BFA`), typography, spacing (`4dp` grid), radii, elevation, reusable components (`DonzyxButton`, `DonzyxCard`, `DonzyxBadge`, `DonzyxSheet`, `DonzyxTextField`, `DonzyxEmptyState`, `DonzyxErrorBanner`, `DonzyxSkeleton`, `DonzyxToast`), motion utilities with reduced-motion support, and adaptive phone/tablet navigation scaffolds.
- `core/data/`: Room database (`AppDatabase` with 11 entities & DAOs), Preferences DataStore (`SettingsDataStore`), bundled JSON manifests (`free_models_manifest.json`, `distros_manifest.json`, `local_models_manifest.json`, `updates_manifest.json`), OkHttp/SSE client, and repositories.
- `core/security/`: `KeystoreManager` (`EncryptedSharedPreferences` AES-256-GCM), `DeviceIdService` (`DNZ-XXXX-XXXX`), `PathSandbox` (canonical path traversal protection), `SecretRedactor`.
- `core/logging/`: `DonzyxLogger` (`DEBUG/INFO/WARNING/ERROR/FATAL`) writing redacted rolling logs.
- `core/service/`: `DonzyxForegroundService` (`dataSync` + `WakeLock`), `ResumableDownloader` (`Range` + SHA-256).
- `engine/`:
  - `proot/`: `PRootRuntime`, `DistroBootstrapper`, `RootFsManager`
  - `terminal/`: `PtySessionManager`, `AnsiParser`
  - `editor/`: `SoraEditorController`, `LanguageRegistry`
  - `server/`: `LocalWebServerManager` (real embedded JVM HTTP server for local preview + PRoot PHP/Node/SQLite process orchestrator)
  - `builders/`: `ProjectScaffolder`, `ApkBuildEngine`, `CloudBuildClient`, `PythonRunner`, `CppBuildEngine`
  - `ai/`: `AiRouter`, `SseStreamClient`, `LocalLlamaEngine`, `AiAgentOrchestrator`, `DiffEngine`
  - `mcp/`: `McpClientManager`, `SkillRegistry`, `PluginManager`
- `features/`: `onboarding`, `dashboard`, `projects`, `explorer`, `editor`, `runtime`, `agent`, `settings`.

## 4. Key Engineering & Platform Decisions
- **DI:** Lightweight explicit `AppContainer` (or Hilt — using manual constructor injection container avoids KSP/Hilt annotation-processing version conflicts while keeping 100% testability and fast builds; Room uses KSP). Wait — let's use **Room + KSP** and a clean `AppContainer` singleton exposed via `DonzyxApplication` & `CompositionLocal`, keeping builds fast, deterministic, and easy to inspect/test.
- **Sora Editor:** Use `io.github.Rosemoe.sora-editor:editor` + `language-textmate` when resolved cleanly; provide real code editor view with syntax highlighting, undo/redo, find/replace, line numbers, bracket matching, dirty tracking, and stack symbol bar.
- **Real Local Web Server:** In addition to launching PRoot `php -S` / `node`, include a real lightweight Android-native `ServerSocket` HTTP/1.1 preview server serving project HTML/CSS/JS files from `127.0.0.1:<port>` (and LAN interface when enabled) so live WebView preview works immediately even before a user downloads a 480 MB Linux RootFS!
- **Real File Operations & Sandboxing:** All project files live under `filesDir/donzyx_workspace/projects/<project>/` and every explorer & AI tool call passes through `PathSandbox.resolveSafe(root, relative)`.
- **Real Shell Execution:** On-device PTY/process sessions run through `ProcessBuilder` targeting PRoot when installed, or Android `/system/bin/sh` with clear environment labeling when PRoot RootFS is not yet downloaded. Never simulate fake command output.
- **Zero-Fake Progress & Status:** `OperationState<T>` seals every async workflow. Missing BYOK keys, GitHub PATs, PRoot RootFS, or `.gguf` files display clear `Not Configured` / `Unavailable` status with direct action CTAs.
- **Security:** `usesCleartextTraffic="false"` globally with `network_security_config.xml` permitting HTTP only on loopback (`127.0.0.1`, `localhost`) and private RFC1918 LAN ranges. `FileProvider` used for APK installs.

## 5. 10-Phase Execution Roadmap
1. **Phase 1 — Discovery** (Complete)
2. **Phase 2 — Architecture** (Gradle wrapper, version catalog, Room DB, DataStore, Security, Logger, `OperationState`, Manifest, Nav graph, bundled JSON manifests) -> `./gradlew assembleDebug`
3. **Phase 3 — Design System** (Theme tokens, 4 palettes, 4 accents, 4 stacks, reusable components, animations, adaptive scaffolds) -> `./gradlew assembleDebug`
4. **Phase 4 — Core Implementation** (4A Onboarding/Auth/Diagnostics/Permissions/Distro/AI Setup, 4B PRoot/Bootstrap/Logs/Terminal, 4C Dashboard/Wizards/Scaffolding/Hub/Explorer, 4D Code Editor Web/Python/C++) -> `./gradlew assembleDebug` after each
5. **Phase 5 — Interactions & Motion** (Transitions, indicators, shimmer, press scales, collapsible Thinking/tree, voice orb waveform, toast, reduced motion) -> `./gradlew assembleDebug`
6. **Phase 6 — Integration** (6A Web Server/QR/WebView, Python runner, C++ runner, APK Builder/Cloud Build, 6B AI Router/SSE/Agent/Diff/Rollback/Attach/Voice/Models/API Keys, 6C MCP/Skills/Appearance/SQLite & Git/About & Updates) -> `./gradlew assembleDebug`
7. **Phase 7 — Testing & QA Automation** (Unit tests: PathSandbox, SecretRedactor, DeviceId, DiffEngine/Rollback, ProjectScaffolder, Manifest parsing, OperationState, plus lint & build)
8. **Phase 8 — Optimization** (Recomposition stability, lifecycle cleanup, debounced search, pagination, TalkBack labels, `48dp` targets, contrast, tablet/landscape)
9. **Phase 9 — Final Verification** (`./gradlew clean assembleDebug testDebugUnitTest lintDebug`, code hygiene check for zero `TODO()`, zero fake progress, zero hardcoded secrets)
10. **Phase 10 — Documentation & Delivery Report** (`README.md`, `docs/ARCHITECTURE.md`, 10-item final report)

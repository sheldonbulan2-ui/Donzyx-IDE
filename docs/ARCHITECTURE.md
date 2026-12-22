# Donzyx IDE — Architecture

## Package Layout (`com.donzyx.ide`)
```text
app/src/main/java/com/donzyx/ide/
├── AppContainer.kt / DonzyxApplication.kt / MainActivity.kt
├── core/
│   ├── state/OperationState.kt          # Typed async state machine
│   ├── security/                        # KeystoreManager, DeviceIdService, PathSandbox, SecretRedactor
│   ├── logging/DonzyxLogger.kt          # Rolling file logger with SecretRedactor
│   ├── service/                         # DonzyxForegroundService, ResumableDownloader (HTTP Range + SHA-256)
│   ├── data/
│   │   ├── database/                    # Room (11 entities & DAOs)
│   │   ├── datastore/                   # Preferences DataStore (runtime themes & editor settings)
│   │   └── manifests/                   # Bundled offline JSON manifests + remote update checker
│   └── ui/
│       ├── theme/                       # Tokens (Dark/OLED/Light/System, 4 accents, 4 stacks)
│       ├── components/                  # DonzyxButton, Card, Badge, TextField, Switch, Logo, ProgressRing, Toast
│       └── animations/                  # Shimmer, PulsingStatusDot, VoiceWaveformCanvas, ReducedMotion
├── engine/
│   ├── diagnostics/DeviceDiagnostics.kt # Live Build/MemoryInfo/StatFs scanner
│   ├── proot/PRootRuntime.kt            # Workspace layout, optional RootFS download, Phantom Killer ADB fix
│   ├── terminal/PtySessionManager.kt    # Multi-tab ProcessBuilder shell + ANSI stripper
│   ├── builders/ProjectScaffolder.kt    # Real project generators for Web, APK, Python, C++
│   ├── server/LocalWebServerManager.kt  # Embedded HTTP/1.1 ServerSocket preview + ZXing QR
│   ├── explorer/FileWorkspaceManager.kt # Sandboxed tree listing, CRUD, ZIP export
│   ├── db/SqliteInspector.kt            # SQLite schema browser & query runner
│   └── ai/                              # AiRouter (OpenAI-compat HTTP/SSE), DiffEngine (LCS + atomic apply/revert)
└── features/
    ├── navigation/Routes.kt
    ├── onboarding/                      # Screens 1–8
    ├── dashboard/                       # Screen 9 + Drawer + Bottom Nav
    ├── projects/                        # Screens 10–15
    ├── explorer/                        # Screen 16
    ├── editor/                          # Screens 17–19 (Sora Editor)
    ├── runtime/                         # Screens 20–24
    ├── agent/                           # Screens 25–30
    └── settings/                        # Screens 31–35 + Settings Hub
```

## Security Model
- **Path Traversal Prevention:** Every File Explorer, Web Server static file serve, and DiffEngine write routes through `PathSandbox.resolveSafe(projectRoot, relativePath)`.
- **Secret Redaction:** `DonzyxLogger` passes every line through `SecretRedactor.redact(...)` matching OpenAI/OpenRouter/Groq/Cerebras/Anthropic/Google/GitHub/GitLab key patterns, Bearer headers, and JSON/query secret fields.
- **Encrypted Storage:** `KeystoreManager` wraps `EncryptedSharedPreferences` (`AES256_SIV` keys, `AES256_GCM` values).
- **Network Security:** `usesCleartextTraffic="false"` globally; `network_security_config.xml` allows HTTP strictly for `127.0.0.1`, `localhost`, `10.0.2.2`, and `.local`.

## Optional External Prerequisites (Honest Status)
- **PRoot Linux RootFS & native `libproot.so`:** Not bundled inside the lightweight APK; must be packaged into `jniLibs/arm64-v8a/` and RootFS downloaded on demand for native `gcc`, `python3`, `php-cli`, `node`, and on-device `gradle`/`aapt2` compilation.
- **Cloud AI Providers:** Backed by bundled `free_models_manifest.json` (`Gemini 2.5 Flash`, `DeepSeek R1 OpenRouter`, `Llama 3.3 Groq`, `Llama 3.1 Cerebras`). Free-tier API keys are configured in `Model Picker > Configure API Keys`.
- **Cloud APK Build:** Requires a user-supplied GitHub PAT configured in `Settings > API Keys`.
- **Offline `.gguf` Local Inference:** Requires downloading a compatible `.gguf` model matching device RAM (`1.5B–3B` for 6–8 GB RAM, `7B` for 12–16 GB RAM) and integrating the `llama.cpp` native runtime binary.

## Android 12+ Phantom Process Killer
When background shells terminate with exit code `137`, the Terminal UI surfaces an inline diagnostic banner with copyable ADB remediation commands.

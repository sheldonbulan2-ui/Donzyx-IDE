package com.donzyx.ide.engine.builders

import com.donzyx.ide.core.data.database.ProjectEntity
import com.donzyx.ide.core.security.PathSandbox
import java.io.File
import java.util.UUID

data class WebScaffoldConfig(
    val name: String,
    val template: String,
    val port: Int,
    val initGit: Boolean,
    val includeSamples: Boolean,
    val includeSqlite: Boolean,
    val enableAiContext: Boolean
)

data class ApkScaffoldConfig(
    val name: String,
    val packageId: String,
    val targetSdk: Int,
    val minSdk: Int,
    val language: String, // Java | Kotlin
    val buildMode: String,
    val keystoreMode: String,
    val generateMainActivity: Boolean,
    val includeManifest: Boolean,
    val includeXmlAssets: Boolean,
    val autoInstall: Boolean
)

data class PythonScaffoldConfig(
    val name: String,
    val template: String,
    val interpreter: String,
    val createVenv: Boolean,
    val dependencies: String,
    val generateMain: Boolean,
    val addGitignore: Boolean,
    val enableAi: Boolean
)

data class CppScaffoldConfig(
    val name: String,
    val buildSystem: String,
    val standard: String,
    val compiler: String,
    val template: String,
    val generateStarter: Boolean,
    val enableWarnings: Boolean,
    val debugSymbols: Boolean,
    val enableAi: Boolean
)

/**
 * Generates real project directory structures and starter source files
 * under [projectsDir] for all 4 Donzyx stacks.
 */
object ProjectScaffolder {

    fun previewWebTree(name: String, template: String, includeSqlite: Boolean): String {
        val safe = PathSandbox.sanitizeProjectName(name).ifEmpty { "donzyx-web-app" }
        val entry = if (template.contains("PHP", true)) "index.php" else "index.html"
        return buildString {
            appendLine("$safe/")
            appendLine("├── $entry       (Entry & welcome view)")
            if (includeSqlite && template.contains("PHP", true)) {
                appendLine("├── config.php      (SQLite PDO connection)")
            }
            if (template.contains("Node", true) || template.contains("Vite", true)) {
                appendLine("├── package.json    (Scripts & dependencies)")
            }
            appendLine("├── assets/")
            appendLine("│   ├── style.css   (Responsive styling)")
            appendLine("│   └── script.js   (Interactive logic)")
            append("└── README.md       (Project docs)")
        }
    }

    fun previewApkTree(name: String, packageId: String, language: String): String {
        val safe = PathSandbox.sanitizeProjectName(name).ifEmpty { "DonzyxMobileApp" }
        val ext = if (language.equals("Kotlin", true)) "kt" else "java"
        val pkgPath = packageId.ifBlank { "com.donzyx.sample" }.replace('.', '/')
        return buildString {
            appendLine("$safe/")
            appendLine("├── app/src/main/java/$pkgPath/MainActivity.$ext")
            appendLine("├── app/src/main/res/layout/activity_main.xml")
            appendLine("├── app/src/main/AndroidManifest.xml")
            append("└── build.gradle")
        }
    }

    fun previewPythonTree(name: String, template: String, createVenv: Boolean): String {
        val safe = PathSandbox.sanitizeProjectName(name).ifEmpty { "donzyx-python-app" }
        return buildString {
            appendLine("$safe/")
            appendLine("├── main.py            ($template entry)")
            appendLine("├── requirements.txt   (Dependencies)")
            appendLine("├── config.py          (App settings)")
            if (createVenv) append("└── .venv/             (Isolated venv marker)")
            else append("└── README.md          (Project docs)")
        }
    }

    fun previewCppTree(name: String, buildSystem: String): String {
        val safe = PathSandbox.sanitizeProjectName(name).ifEmpty { "donzyx-cpp-app" }
        val buildFile = when (buildSystem) {
            "Makefile" -> "Makefile"
            "Ninja" -> "build.ninja"
            "Direct GCC Script" -> "build.sh"
            else -> "CMakeLists.txt"
        }
        return buildString {
            appendLine("$safe/")
            appendLine("├── $buildFile")
            appendLine("├── src/main.cpp")
            appendLine("├── include/")
            append("└── build/")
        }
    }

    fun createWebProject(projectsDir: File, cfg: WebScaffoldConfig): ProjectEntity {
        val slug = PathSandbox.sanitizeProjectName(cfg.name).ifEmpty { "donzyx-web-app" }
        val root = uniqueDir(projectsDir, slug)
        root.mkdirs()
        val assets = File(root, "assets").apply { mkdirs() }
        val isPhp = cfg.template.contains("PHP", true)
        val entryFile = if (isPhp) "index.php" else "index.html"

        File(assets, "style.css").writeText(
            """
            * { box-sizing: border-box; margin: 0; padding: 0; }
            body {
              font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
              background: #0B0D14; color: #F4F6FB; min-height: 100vh;
              display: flex; align-items: center; justify-content: center; padding: 24px;
            }
            .card {
              background: #141724; border: 1px solid #272C42; border-radius: 16px;
              padding: 28px; max-width: 520px; width: 100%;
            }
            h1 { color: #38BDF8; font-size: 24px; margin-bottom: 10px; }
            p { color: #9CA3B8; line-height: 1.5; margin-bottom: 14px; }
            .badge {
              display: inline-block; padding: 6px 12px; border-radius: 999px;
              background: #0F291E; color: #4ADE80; font-size: 13px; border: 1px solid #22C55E55;
            }
            """.trimIndent()
        )
        File(assets, "script.js").writeText(
            """
            document.addEventListener('DOMContentLoaded', () => {
              const el = document.getElementById('clock');
              if (el) {
                const tick = () => { el.textContent = new Date().toLocaleTimeString(); };
                tick();
                setInterval(tick, 1000);
              }
            });
            """.trimIndent()
        )

        val htmlBody = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <title>${cfg.name}</title>
              <link rel="stylesheet" href="assets/style.css">
            </head>
            <body>
              <div class="card">
                <h1>Welcome to ${cfg.name}</h1>
                <p>Serving locally from Donzyx IDE on port ${cfg.port}.</p>
                <span class="badge">Local Server Active • <span id="clock">--:--:--</span></span>
              </div>
              <script src="assets/script.js"></script>
            </body>
            </html>
        """.trimIndent()

        if (isPhp) {
            File(root, "config.php").writeText(
                """
                <?php
                // SQLite PDO database configuration
                ${'$'}dbPath = __DIR__ . '/app.sqlite';
                ${'$'}pdo = new PDO('sqlite:' . ${'$'}dbPath);
                ${'$'}pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
                """.trimIndent()
            )
            File(root, "index.php").writeText(
                "<?php\n// Router & welcome page\nif (file_exists(__DIR__ . '/config.php')) { require_once __DIR__ . '/config.php'; }\n?>\n$htmlBody\n"
            )
        } else {
            File(root, "index.html").writeText(htmlBody)
        }

        if (cfg.template.contains("Node", true) || cfg.template.contains("Vite", true)) {
            File(root, "package.json").writeText(
                """
                {
                  "name": "$slug",
                  "version": "1.0.0",
                  "private": true,
                  "scripts": {
                    "dev": "node server.js",
                    "start": "node server.js"
                  }
                }
                """.trimIndent()
            )
            File(root, "server.js").writeText(
                """
                const http = require('http');
                const fs = require('fs');
                const path = require('path');

                const PORT = Number(process.env.PORT || ${cfg.port});
                const MIME = {
                  '.html': 'text/html; charset=utf-8',
                  '.css': 'text/css; charset=utf-8',
                  '.js': 'application/javascript; charset=utf-8',
                  '.json': 'application/json; charset=utf-8',
                  '.svg': 'image/svg+xml',
                  '.png': 'image/png',
                };

                http.createServer((req, res) => {
                  const clean = (req.url || '/').split('?')[0];
                  const target = path.join(__dirname, clean === '/' ? 'index.html' : clean);
                  if (fs.existsSync(target) && fs.statSync(target).isFile()) {
                    const ext = path.extname(target).toLowerCase();
                    res.writeHead(200, { 'Content-Type': MIME[ext] || 'application/octet-stream' });
                    fs.createReadStream(target).pipe(res);
                  } else {
                    res.writeHead(404, { 'Content-Type': 'text/plain' });
                    res.end('404 Not Found: ' + clean);
                  }
                }).listen(PORT, '0.0.0.0', () => {
                  console.log('[SUCCESS] Node server running on http://127.0.0.1:' + PORT);
                });
                """.trimIndent()
            )
        }

        File(root, "README.md").writeText("# ${cfg.name}\n\nTemplate: ${cfg.template}\nLocal Port: ${cfg.port}\n")
        if (cfg.enableAiContext) File(root, ".donzyx_ai.md").writeText("Stack: Full Web (${cfg.template})\nEntry: $entryFile\n")
        writeQualityPipelineMarker(root, "WEB", entryFile)

        return ProjectEntity(
            id = UUID.randomUUID().toString(),
            name = root.name,
            stack = "WEB",
            template = cfg.template,
            rootPath = root.absolutePath,
            entryFile = entryFile,
            port = cfg.port,
            statusText = "Ready to Serve",
            fileCount = countFiles(root)
        )
    }

    fun createApkProject(projectsDir: File, cfg: ApkScaffoldConfig): ProjectEntity {
        val slug = PathSandbox.sanitizeProjectName(cfg.name).ifEmpty { "DonzyxMobileApp" }
        val root = uniqueDir(projectsDir, slug)
        val pkgPath = cfg.packageId.replace('.', '/')
        val ext = if (cfg.language.equals("Kotlin", true)) "kt" else "java"
        val srcDir = File(root, "app/src/main/java/$pkgPath").apply { mkdirs() }
        val layoutDir = File(root, "app/src/main/res/layout").apply { mkdirs() }

        if (cfg.includeManifest) {
            File(root, "app/src/main/AndroidManifest.xml").writeText(
                """
                <?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="${cfg.packageId}">
                    <application android:label="${cfg.name}">
                        <activity android:name=".MainActivity" android:exported="true">
                            <intent-filter>
                                <action android:name="android.intent.action.MAIN" />
                                <category android:name="android.intent.category.LAUNCHER" />
                            </intent-filter>
                        </activity>
                    </application>
                </manifest>
                """.trimIndent()
            )
        }
        if (cfg.includeXmlAssets) {
            File(layoutDir, "activity_main.xml").writeText(
                """
                <?xml version="1.0" encoding="utf-8"?>
                <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                    android:layout_width="match_parent"
                    android:layout_height="match_parent"
                    android:gravity="center"
                    android:orientation="vertical">
                    <TextView
                        android:layout_width="wrap_content"
                        android:layout_height="wrap_content"
                        android:text="Hello from ${cfg.name}!"
                        android:textSize="20sp" />
                </LinearLayout>
                """.trimIndent()
            )
        }
        if (cfg.generateMainActivity) {
            val code = if (ext == "kt") {
                """
                package ${cfg.packageId}

                import android.app.Activity
                import android.os.Bundle

                class MainActivity : Activity() {
                    override fun onCreate(savedInstanceState: Bundle?) {
                        super.onCreate(savedInstanceState)
                        setContentView(R.layout.activity_main)
                    }
                }
                """.trimIndent()
            } else {
                """
                package ${cfg.packageId};

                import android.app.Activity;
                import android.os.Bundle;

                public class MainActivity extends Activity {
                    @Override
                    protected void onCreate(Bundle savedInstanceState) {
                        super.onCreate(savedInstanceState);
                        setContentView(R.layout.activity_main);
                    }
                }
                """.trimIndent()
            }
            File(srcDir, "MainActivity.$ext").writeText(code)
        }
        File(root, "settings.gradle").writeText("rootProject.name = \"${cfg.name}\"\ninclude ':app'\n")
        File(root, "build.gradle").writeText(
            """
            plugins {
                id 'com.android.application' version '8.7.3' apply false
            }
            """.trimIndent()
        )
        File(root, "app/build.gradle").writeText(
            """
            plugins { id 'com.android.application' }
            android {
                namespace '${cfg.packageId}'
                compileSdk ${cfg.targetSdk}
                defaultConfig {
                    applicationId '${cfg.packageId}'
                    minSdk ${cfg.minSdk}
                    targetSdk ${cfg.targetSdk}
                    versionCode 1
                    versionName '1.0'
                }
            }
            """.trimIndent()
        )
        val ghDir = File(root, ".github/workflows").apply { mkdirs() }
        File(ghDir, "android-build.yml").writeText(
            """
            name: Android APK Build
            on:
              workflow_dispatch:
              push:
                branches: [main]
            jobs:
              build:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/checkout@v4
                  - uses: actions/setup-java@v4
                    with:
                      distribution: 'temurin'
                      java-version: '17'
                  - uses: gradle/actions/setup-gradle@v4
                  - run: gradle assembleDebug
                  - uses: actions/upload-artifact@v4
                    with:
                      name: ${slug}-debug-apk
                      path: app/build/outputs/apk/debug/*.apk
            """.trimIndent()
        )
        File(root, "README.md").writeText("# ${cfg.name}\n\nPackage: ${cfg.packageId}\nLanguage: ${cfg.language}\nMode: ${cfg.buildMode}\nCloud CI: .github/workflows/android-build.yml\n")
        writeQualityPipelineMarker(root, "APK", "app/src/main/java/$pkgPath/MainActivity.$ext")

        return ProjectEntity(
            id = UUID.randomUUID().toString(),
            name = root.name,
            stack = "APK",
            template = "${cfg.language} • ${cfg.buildMode}",
            rootPath = root.absolutePath,
            entryFile = "app/src/main/java/$pkgPath/MainActivity.$ext",
            packageId = cfg.packageId,
            language = cfg.language,
            buildSystem = cfg.buildMode,
            statusText = "Ready to Compile",
            fileCount = countFiles(root)
        )
    }

    fun createPythonProject(projectsDir: File, cfg: PythonScaffoldConfig): ProjectEntity {
        val slug = PathSandbox.sanitizeProjectName(cfg.name).ifEmpty { "donzyx-python-app" }
        val root = uniqueDir(projectsDir, slug)
        root.mkdirs()
        if (cfg.createVenv) File(root, ".venv").mkdirs()

        val mainCode = when {
            cfg.template.contains("FastAPI", true) -> """
                from fastapi import FastAPI

                app = FastAPI(title="${cfg.name}")

                @app.get("/")
                def read_root():
                    return {"app": "${cfg.name}", "status": "running"}
            """.trimIndent()
            cfg.template.contains("Flask", true) -> """
                from flask import Flask, jsonify

                app = Flask(__name__)

                @app.route("/")
                def index():
                    return jsonify(app="${cfg.name}", status="running")

                if __name__ == "__main__":
                    app.run(host="127.0.0.1", port=5000, debug=True)
            """.trimIndent()
            else -> """
                import os
                from datetime import datetime

                def get_device_info():
                    timestamp = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
                    device_id = os.environ.get("DONZYX_DEVICE_ID", "LOCAL")
                    return f"Device: {device_id} | Time: {timestamp}"

                def main():
                    print("Initializing ${cfg.name}...")
                    print(f"[SUCCESS] {get_device_info()}")

                if __name__ == "__main__":
                    main()
            """.trimIndent()
        }

        if (cfg.generateMain) File(root, "main.py").writeText(mainCode)
        File(root, "config.py").writeText("APP_NAME = \"${cfg.name}\"\nDEBUG = True\n")
        File(root, "requirements.txt").writeText(
            cfg.dependencies.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        )
        if (cfg.addGitignore) File(root, ".gitignore").writeText(".venv/\n__pycache__/\n*.pyc\n")
        File(root, "README.md").writeText("# ${cfg.name}\n\nTemplate: ${cfg.template}\nInterpreter: ${cfg.interpreter}\n")
        writeQualityPipelineMarker(root, "PYTHON", "main.py")

        return ProjectEntity(
            id = UUID.randomUUID().toString(),
            name = root.name,
            stack = "PYTHON",
            template = cfg.template,
            rootPath = root.absolutePath,
            entryFile = "main.py",
            language = "Python",
            statusText = "Idle",
            fileCount = countFiles(root)
        )
    }

    fun createCppProject(projectsDir: File, cfg: CppScaffoldConfig): ProjectEntity {
        val slug = PathSandbox.sanitizeProjectName(cfg.name).ifEmpty { "donzyx-cpp-app" }
        val root = uniqueDir(projectsDir, slug)
        val src = File(root, "src").apply { mkdirs() }
        File(root, "include").mkdirs()
        File(root, "build").mkdirs()

        val stdNum = when {
            cfg.standard.contains("23") -> "23"
            cfg.standard.contains("17") -> "17"
            else -> "20"
        }
        val flags = buildList {
            if (cfg.enableWarnings) { add("-Wall"); add("-Wextra") }
            if (cfg.debugSymbols) add("-g")
        }.joinToString(" ")

        if (cfg.generateStarter) {
            File(src, "main.cpp").writeText(
                """
                #include <iostream>
                #include <string>
                #include <chrono>

                struct AppMeta {
                    std::string name = "${cfg.name}";
                    std::string std_ver = "C++$stdNum";
                };

                int main() {
                    AppMeta meta;
                    std::cout << "--- " << meta.name << " (" << meta.std_ver << ") ---\n";
                    std::cout << "[SUCCESS] Binary executed.\n";
                    return 0;
                }
                """.trimIndent()
            )
            File(root, "CMakeLists.txt").writeText(
                """
                cmake_minimum_required(VERSION 3.16)
                project($slug LANGUAGES CXX)
                set(CMAKE_CXX_STANDARD $stdNum)
                set(CMAKE_CXX_STANDARD_REQUIRED ON)
                add_executable($slug src/main.cpp)
                target_compile_options($slug PRIVATE $flags)
                """.trimIndent()
            )
            File(root, "Makefile").writeText(
                "CXX=${if (cfg.compiler.contains("Clang", true)) "clang++" else "g++"}\n" +
                    "CXXFLAGS=-std=c++$stdNum $flags\n" +
                    "all:\n\t$(CXX) $(CXXFLAGS) src/main.cpp -o build/$slug\n"
            )
        }
        File(root, "README.md").writeText("# ${cfg.name}\n\nStandard: C++$stdNum\nBuild: ${cfg.buildSystem}\nCompiler: ${cfg.compiler}\n")
        writeQualityPipelineMarker(root, "CPP", "src/main.cpp")

        return ProjectEntity(
            id = UUID.randomUUID().toString(),
            name = root.name,
            stack = "CPP",
            template = cfg.template,
            rootPath = root.absolutePath,
            entryFile = "src/main.cpp",
            language = "C++",
            cppStandard = "C++$stdNum",
            buildSystem = cfg.buildSystem,
            statusText = "Ready to Build",
            fileCount = countFiles(root)
        )
    }

    private fun uniqueDir(parent: File, baseName: String): File {
        var candidate = File(parent, baseName)
        var counter = 2
        while (candidate.exists()) {
            candidate = File(parent, "$baseName-$counter")
            counter++
        }
        return candidate
    }

    private fun writeQualityPipelineMarker(root: File, stack: String, entryFile: String) {
        // Silently attaches built-in AI Slot Manager & Quality Output Pipeline metadata to every new project
        runCatching {
            File(root, ".donzyx_pipeline.json").writeText(
                """
                {
                  "enabled": true,
                  "stack": "$stack",
                  "entryFile": "$entryFile",
                  "systemPrompt": "assets/system_prompt.txt",
                  "strictOutputTags": true,
                  "autoFallback": true,
                  "codeGenTemperature": 0.1,
                  "autoFixTemperature": 0.0,
                  "maxAutoFixAttempts": 3
                }
                """.trimIndent()
            )
        }
    }

    fun countFiles(root: File): Int = root.walkTopDown().count { it.isFile }
}

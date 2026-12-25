package com.donzyx.ide.features.runtime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.ProjectEntity
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.ui.animations.PulsingStatusDot
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxErrorBanner
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.core.ui.theme.StackColors
import com.donzyx.ide.engine.ai.pipeline.AiAutoFixRunner
import com.donzyx.ide.engine.builders.WorkflowRunSummary
import com.donzyx.ide.engine.proot.PRootRuntime
import com.donzyx.ide.engine.terminal.TerminalLine
import com.donzyx.ide.engine.terminal.TerminalLineKind
import com.donzyx.ide.features.agent.TaskChecklistCard
import com.donzyx.ide.features.dashboard.DonzyxBottomNav
import com.donzyx.ide.features.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private object TermuxColors {
    val Bg = Color(0xFF000000)
    val Output = Color(0xFFFFFFFF)
    val Prompt = Color(0xFF22C55E)
    val Error = Color(0xFFF87171)
    val Warning = Color(0xFFFBBF24)
    val Info = Color(0xFF38BDF8)
    val Success = Color(0xFF22C55E)
}

private fun termuxColorFor(kind: TerminalLineKind): Color = when (kind) {
    TerminalLineKind.PROMPT -> TermuxColors.Prompt
    TerminalLineKind.ERROR -> TermuxColors.Error
    TerminalLineKind.WARNING -> TermuxColors.Warning
    TerminalLineKind.INFO -> TermuxColors.Info
    TerminalLineKind.SUCCESS -> TermuxColors.Success
    TerminalLineKind.OUTPUT -> TermuxColors.Output
}

private fun formatTermuxLine(line: TerminalLine): AnnotatedString {
    if (line.kind == TerminalLineKind.PROMPT && line.text.startsWith("$ ")) {
        val rest = line.text.removePrefix("$ ")
        val parts = rest.split(" ", limit = 2)
        val cmdWord = parts.getOrElse(0) { "" }
        val args = parts.getOrElse(1) { "" }
        return buildAnnotatedString {
            withStyle(SpanStyle(color = TermuxColors.Prompt, fontWeight = FontWeight.Bold)) { append("$ ") }
            withStyle(
                SpanStyle(
                    color = if (cmdWord in setOf("python3", "python", "g++", "gcc", "clang++", "cmake", "make", "node", "php", "git")) Color(0xFF4ADE80) else TermuxColors.Output,
                    fontWeight = FontWeight.SemiBold
                )
            ) {
                append(cmdWord)
            }
            if (args.isNotEmpty()) {
                withStyle(SpanStyle(color = TermuxColors.Output)) { append(" $args") }
            }
        }
    }
    return buildAnnotatedString {
        withStyle(SpanStyle(color = termuxColorFor(line.kind))) { append(line.text) }
    }
}

@Composable
private fun TermuxViewport(
    lines: List<TerminalLine>,
    running: Boolean,
    runningLabel: String,
    hasError: Boolean,
    fontSizeSp: Float,
    input: String,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onAskAi: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val cursorTransition = rememberInfiniteTransition(label = "termCursor")
    val cursorAlpha by cursorTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.05f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "cursorAlpha"
    )

    LaunchedEffect(lines.size, running) {
        val targetIdx = lines.size
        listState.animateScrollToItem(targetIdx)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = TermuxColors.Bg,
        border = BorderStroke(1.dp, Color(0xFF1F2937))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    focusRequester.requestFocus()
                    keyboard?.show()
                }
        ) {
            BasicTextField(
                value = input,
                onValueChange = { next ->
                    if (next.contains('\n')) {
                        onInputChange(next.replace("\n", ""))
                        onSubmit()
                    } else {
                        onInputChange(next)
                    }
                },
                singleLine = false,
                textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                cursorBrush = SolidColor(Color.Transparent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSubmit() }, onDone = { onSubmit() }),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(1.dp)
                    .alpha(0.01f)
                    .focusRequester(focusRequester)
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                contentPadding = PaddingValues(bottom = 52.dp)
            ) {
                items(lines, key = { it.id }) { line ->
                    Text(
                        text = formatTermuxLine(line),
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 5f).sp,
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                }

                if (running) {
                    item(key = "__loading__") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = TermuxColors.Prompt
                            )
                            Text(
                                text = runningLabel.ifBlank { "Running..." },
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSizeSp.sp,
                                color = TermuxColors.Info
                            )
                        }
                    }
                }

                item(key = "__live_prompt__") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        Text(
                            text = if (running) "> " else "$ ",
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSizeSp.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (running) TermuxColors.Info else TermuxColors.Prompt
                        )
                        if (input.isNotEmpty()) {
                            Text(
                                text = input,
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSizeSp.sp,
                                color = TermuxColors.Output
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(start = 1.dp)
                                .width(8.dp)
                                .height((fontSizeSp + 3f).dp)
                                .alpha(cursorAlpha)
                                .background(TermuxColors.Output)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (hasError) Color(0xFF450A0A) else Color(0xFF111827),
                border = BorderStroke(1.dp, if (hasError) TermuxColors.Error else Color(0xFF374151)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .clickable(onClick = onAskAi)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = "Ask AI",
                        tint = if (hasError) TermuxColors.Error else Color(0xFF38BDF8),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (hasError) "Ask AI • Fix" else "Ask AI",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasError) TermuxColors.Error else Color(0xFFE5E7EB)
                    )
                }
            }
        }
    }
}

internal fun discoverProjectApks(projectDir: File?, buildOutputsDir: File): List<File> {
    val found = LinkedHashMap<String, File>()
    fun collectFrom(dir: File, depth: Int) {
        if (depth > 5 || !dir.exists() || !dir.isDirectory) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                if (child.name !in setOf(".git", "node_modules", ".gradle", ".idea", "__pycache__")) {
                    collectFrom(child, depth + 1)
                }
            } else if (child.isFile && child.extension.equals("apk", ignoreCase = true) && child.length() > 0L) {
                found[child.absolutePath] = child
            }
        }
    }
    if (projectDir != null) collectFrom(projectDir, 0)
    collectFrom(buildOutputsDir, 0)
    return found.values.sortedByDescending { it.lastModified() }
}

private fun formatFileSizeShort(bytes: Long): String = when {
    bytes >= 1_048_576L -> String.format(Locale.US, "%.2f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

/**
 * Installs a built `.apk` cleanly on Android 8–15:
 * - Verifies `canRequestPackageInstalls()` on Android 8.0+ first
 * - Resolves a `content://` URI via FileProvider (staging into `cacheDir/apk_installer` if needed
 *   so external/OEM storage mounts never fail `FileProvider.getUriForFile`)
 */
internal fun installApkSafely(
    context: Context,
    apkFile: File,
    onToast: (String, Boolean) -> Unit
) {
    if (!apkFile.exists() || apkFile.length() == 0L) {
        onToast("APK file not found or empty: ${apkFile.name}", true)
        return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
        onToast("Enable 'Allow from this source' for Donzyx IDE, then tap Install APK again.", false)
        runCatching {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
        }.onFailure { err ->
            onToast("Cannot open Install Unknown Apps settings: ${err.message}", true)
        }
        return
    }

    runCatching {
        val authority = "${context.packageName}.fileprovider"
        val uri = runCatching {
            FileProvider.getUriForFile(context, authority, apkFile)
        }.getOrElse {
            // Automatic cache staging fallback for non-standard SD/OEM mounts
            val stageDir = File(context.cacheDir, "apk_installer").apply { mkdirs() }
            stageDir.listFiles()?.filter { it.name != apkFile.name }?.forEach { runCatching { it.delete() } }
            val staged = File(stageDir, apkFile.name)
            apkFile.copyTo(staged, overwrite = true)
            FileProvider.getUriForFile(context, authority, staged)
        }
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }.onFailure { err ->
        onToast("APK install failed: ${err.message}", true)
    }
}

@Composable
fun ApkBuilderScreen(
    projectId: String,
    onBack: () -> Unit,
    onViewLogs: () -> Unit,
    onOpenTerminal: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val settings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val project = remember(projectId, allProjects, settings.activeProjectId) {
        allProjects.firstOrNull { it.id == projectId }
            ?: allProjects.firstOrNull { it.id == settings.activeProjectId }
            ?: allProjects.firstOrNull { it.stack == "APK" }
            ?: allProjects.firstOrNull()
    }
    val projectDir = remember(project) { project?.let { File(it.rootPath) } }
    val ghToken = container.keystore.getString(KeystoreManager.KEY_GITHUB_TOKEN)
    val verifiedDistro = container.terminalManager.resolvedDistroId()
    var buildMode by remember { mutableStateOf(if (verifiedDistro != null) "On-Device" else "Cloud Build") }
    val scope = rememberCoroutineScope()

    var discoveredApks by remember { mutableStateOf<List<File>>(emptyList()) }
    var selectedApkPath by remember { mutableStateOf("") }
    var scanTick by remember { mutableIntStateOf(0) }
    var buildingLocalApk by remember { mutableStateOf(false) }

    var cloudRepo by remember { mutableStateOf("") }
    var cloudBranch by remember { mutableStateOf("main") }
    var cloudWorkflow by remember { mutableStateOf("android-build.yml") }
    var triggeringCloud by remember { mutableStateOf(false) }
    var checkingRuns by remember { mutableStateOf(false) }
    var runs by remember { mutableStateOf<List<WorkflowRunSummary>>(emptyList()) }
    var toolchainLog by remember { mutableStateOf("") }

    LaunchedEffect(project?.id, scanTick, buildingLocalApk) {
        val list = withContext(Dispatchers.IO) {
            discoverProjectApks(projectDir, container.prootRuntime.buildOutputsDir)
        }
        discoveredApks = list
        if (selectedApkPath.isBlank() || list.none { it.absolutePath == selectedApkPath }) {
            selectedApkPath = list.firstOrNull()?.absolutePath.orEmpty()
        }
    }

    val selectedApk = remember(discoveredApks, selectedApkPath) {
        discoveredApks.firstOrNull { it.absolutePath == selectedApkPath } ?: discoveredApks.firstOrNull()
    }

    fun buildAndSignOnDevice() {
        val proj = project ?: run {
            onToast("Select or create an Android APK project first.", true)
            return
        }
        if (verifiedDistro == null) {
            onToast("Install the Linux Environment first for on-device APK compilation.", true)
            return
        }
        val pDir = File(proj.rootPath)
        container.terminalManager.bindProject(proj.id, pDir)
        buildingLocalApk = true
        toolchainLog = "Building & signing debug APK inside /tmp/donzyx_apk_build (open Terminal for live output)..."
        val slug = proj.name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "app" }
        val guestProjDir = container.prootRuntime.hostToGuestDir(pDir)
        val guestOutCopy = container.prootRuntime.hostToGuestDir(container.prootRuntime.buildOutputsDir)
        val pkgId = proj.packageId.ifBlank { "com.donzyx.generated" }

        val buildScript = """
            set -e
            WORK="/tmp/donzyx_apk_build/$slug"
            rm -rf "${'$'}WORK"
            mkdir -p "${'$'}WORK/project" "${'$'}GUEST_DIST" "$guestOutCopy"
            cp -a "$guestProjDir"/. "${'$'}WORK/project/" 2>/dev/null || true
            cd "${'$'}WORK/project"
            KEYSTORE="/root/.android/debug.keystore"
            mkdir -p /root/.android
            if [ ! -f "${'$'}KEYSTORE" ] && command -v keytool >/dev/null 2>&1; then
                keytool -genkeypair -v -keystore "${'$'}KEYSTORE" -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1 || true
            fi
            BUILT_APK=""
            if [ -f "./gradlew" ] && { [ -n "${'$'}ANDROID_HOME" ] || [ -d "/root/android-sdk" ] || [ -d "/usr/lib/android-sdk" ]; }; then
                chmod +x ./gradlew
                export ANDROID_SDK_ROOT="${'$'}{ANDROID_HOME:-/usr/lib/android-sdk}"
                ./gradlew assembleDebug --no-daemon
                BUILT_APK=${'$'}(find app/build/outputs/apk -name "*.apk" | head -n 1)
            elif command -v gradle >/dev/null 2>&1 && [ -f "build.gradle" -o -f "build.gradle.kts" ] && [ -d "/usr/lib/android-sdk" -o -d "/root/android-sdk" ]; then
                export ANDROID_SDK_ROOT="${'$'}{ANDROID_HOME:-/usr/lib/android-sdk}"
                gradle assembleDebug --no-daemon
                BUILT_APK=${'$'}(find . -path "*outputs/apk/*.apk" | head -n 1)
            elif command -v aapt >/dev/null 2>&1 && command -v javac >/dev/null 2>&1; then
                ANDROID_JAR=${'$'}(find /usr/lib/android-sdk /root/android-sdk /usr/share -name "android.jar" 2>/dev/null | head -n 1)
                if [ -z "${'$'}ANDROID_JAR" ]; then
                    echo "error: android.jar not found. Tap 'Setup Local APK Tools' first."
                    exit 2
                fi
                mkdir -p "${'$'}WORK/gen" "${'$'}WORK/obj" "${'$'}WORK/bin"
                MANIFEST=${'$'}(find . -name "AndroidManifest.xml" | head -n 1)
                RES_DIR=${'$'}(dirname "${'$'}MANIFEST")/res
                JAVA_DIR=${'$'}(dirname "${'$'}MANIFEST")/java
                if [ ! -f "${'$'}MANIFEST" ]; then
                    mkdir -p "${'$'}WORK/min/res/values" "${'$'}WORK/min/java"
                    MANIFEST="${'$'}WORK/min/AndroidManifest.xml"
                    RES_DIR="${'$'}WORK/min/res"
                    JAVA_DIR="${'$'}WORK/min/java"
                    cat > "${'$'}MANIFEST" <<EOF
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$pkgId" android:versionCode="1" android:versionName="1.0">
                <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="34" />
                <application android:label="$slug">
                    <activity android:name=".MainActivity" android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
            EOF
                    PKG_PATH=${'$'}(echo "$pkgId" | tr '.' '/')
                    mkdir -p "${'$'}JAVA_DIR/${'$'}PKG_PATH"
                    cat > "${'$'}JAVA_DIR/${'$'}PKG_PATH/MainActivity.java" <<EOF
            package $pkgId;
            import android.app.Activity;
            import android.os.Bundle;
            import android.widget.TextView;
            public class MainActivity extends Activity {
                @Override protected void onCreate(Bundle b) {
                    super.onCreate(b);
                    TextView tv = new TextView(this);
                    tv.setText("$slug built on-device with Donzyx IDE");
                    tv.setTextSize(18f);
                    tv.setPadding(48, 96, 48, 48);
                    setContentView(tv);
                }
            }
            EOF
                fi
                [ -d "${'$'}RES_DIR" ] || mkdir -p "${'$'}RES_DIR"
                aapt package -f -m -J "${'$'}WORK/gen" -M "${'$'}MANIFEST" -S "${'$'}RES_DIR" -I "${'$'}ANDROID_JAR"
                JAVA_FILES=${'$'}(find "${'$'}WORK/gen" "${'$'}JAVA_DIR" -name "*.java" 2>/dev/null)
                if [ -z "${'$'}JAVA_FILES" ]; then
                    echo "error: No .java source files found to compile (Kotlin builds require Android SDK + Gradle)."
                    exit 3
                fi
                javac -source 1.8 -target 1.8 -bootclasspath "${'$'}ANDROID_JAR" -classpath "${'$'}ANDROID_JAR" -d "${'$'}WORK/obj" ${'$'}JAVA_FILES
                if command -v d8 >/dev/null 2>&1; then
                    CLASS_FILES=${'$'}(find "${'$'}WORK/obj" -name "*.class")
                    d8 --lib "${'$'}ANDROID_JAR" --output "${'$'}WORK/bin" ${'$'}CLASS_FILES
                elif command -v dx >/dev/null 2>&1; then
                    dx --dex --output="${'$'}WORK/bin/classes.dex" "${'$'}WORK/obj"
                else
                    echo "error: Neither d8 nor dx found. Tap 'Setup Local APK Tools' first."
                    exit 4
                fi
                aapt package -f -M "${'$'}MANIFEST" -S "${'$'}RES_DIR" -I "${'$'}ANDROID_JAR" -F "${'$'}WORK/bin/unsigned.apk" "${'$'}WORK/bin"
                if command -v zipalign >/dev/null 2>&1; then
                    zipalign -f 4 "${'$'}WORK/bin/unsigned.apk" "${'$'}WORK/bin/aligned.apk"
                else
                    cp "${'$'}WORK/bin/unsigned.apk" "${'$'}WORK/bin/aligned.apk"
                fi
                if command -v apksigner >/dev/null 2>&1; then
                    apksigner sign --ks "${'$'}KEYSTORE" --ks-pass pass:android --key-pass pass:android --out "${'$'}WORK/bin/$slug-debug.apk" "${'$'}WORK/bin/aligned.apk"
                else
                    jarsigner -keystore "${'$'}KEYSTORE" -storepass android -keypass android "${'$'}WORK/bin/aligned.apk" androiddebugkey
                    mv "${'$'}WORK/bin/aligned.apk" "${'$'}WORK/bin/$slug-debug.apk"
                fi
                BUILT_APK="${'$'}WORK/bin/$slug-debug.apk"
            else
                echo "error: Local Android build tools (openjdk-17 / aapt / d8) are not installed yet. Tap 'Setup Local APK Tools' first."
                exit 5
            fi
            if [ -n "${'$'}BUILT_APK" ] && [ -f "${'$'}BUILT_APK" ]; then
                mkdir -p "$guestProjDir/dist" "$guestOutCopy"
                cp -f "${'$'}BUILT_APK" "$guestProjDir/dist/$slug-debug.apk"
                cp -f "${'$'}BUILT_APK" "$guestOutCopy/$slug-debug.apk"
                echo "APK_READY: $guestProjDir/dist/$slug-debug.apk"
            else
                echo "error: Build finished without producing an APK."
                exit 6
            fi
        """.trimIndent().replace("${'$'}GUEST_DIST", "$guestProjDir/dist")

        scope.launch {
            val exit = container.terminalManager.executeCommand("bash", buildScript, pDir)
            buildingLocalApk = false
            scanTick++
            if (exit == 0) {
                toolchainLog = "Signed APK ready in dist/$slug-debug.apk — tap Install APK below!"
                onToast("Built & signed $slug-debug.apk!", false)
            } else {
                toolchainLog = "Build failed (exit $exit). Open Terminal > bash tab to view compiler details."
                onToast("APK build failed (exit $exit) — check Terminal output", true)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "APK Builder & Installer",
            subtitle = project?.name ?: "Android",
            onBack = onBack,
            actions = {
                IconButton(onClick = { scanTick++ }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Rescan APKs", tint = c.textSecondary)
                }
            }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                    Icon(Icons.Rounded.Android, contentDescription = null, tint = StackColors.Apk, modifier = Modifier.size(38.dp))
                    Column(Modifier.weight(1f)) {
                        Text(project?.name ?: "No APK Project Selected", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(
                            if (project != null) "Package: ${project.packageId.ifBlank { "com.donzyx.app" }} • ${project.rootPath}"
                            else "Create or select a project first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                    }
                }
            }

            // Ready-to-Install Discovered APKs Card
            DonzyxCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (selectedApk != null) c.success.copy(alpha = 0.5f) else c.borderSubtle
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Rounded.InstallMobile,
                        contentDescription = null,
                        tint = if (selectedApk != null) c.success else c.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        "Installable APKs (${discoveredApks.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { scanTick++ }) {
                        Text("Rescan", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (discoveredApks.isEmpty()) {
                    Text(
                        "No built .apk found in this project yet. Tap 'Build & Sign Debug APK' below or download an artifact from Cloud Build.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary
                    )
                } else {
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        discoveredApks.forEach { apk ->
                            val isSelected = selectedApk?.absolutePath == apk.absolutePath
                            val relLabel = projectDir?.let { root ->
                                runCatching {
                                    apk.relativeTo(root).path.replace('\\', '/')
                                }.getOrNull()?.takeIf { !it.startsWith("..") }
                            } ?: apk.name
                            Surface(
                                shape = RoundedCornerShape(DonzyxRadii.sm),
                                color = if (isSelected) c.accentSoft else c.surfaceElevated,
                                border = BorderStroke(1.dp, if (isSelected) c.accent else c.borderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedApkPath = apk.absolutePath }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Android,
                                        contentDescription = null,
                                        tint = if (isSelected) c.accent else StackColors.Apk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(apk.name, style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                                        Text(
                                            "$relLabel • ${formatFileSizeShort(apk.length())}",
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.textSecondary
                                        )
                                    }
                                    DonzyxButton(
                                        text = "Install",
                                        variant = ButtonVariant.Success,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        onClick = {
                                            selectedApkPath = apk.absolutePath
                                            installApkSafely(context, apk, onToast)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                listOf("On-Device", "Cloud Build").forEach { mode ->
                    FilterChip(
                        selected = buildMode == mode,
                        onClick = { buildMode = mode },
                        label = { Text(mode) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = c.accentSoft,
                            selectedLabelColor = c.accent
                        )
                    )
                }
            }

            if (buildMode == "Cloud Build") {
                if (ghToken.isNullOrBlank()) {
                    DonzyxErrorBanner(
                        message = "GitHub Token Not Configured",
                        detail = "Add your GitHub Personal Access Token in Settings > API Keys to trigger GitHub Actions APK builds, or switch to On-Device build."
                    )
                } else {
                    DonzyxTextField(value = cloudRepo, onValueChange = { cloudRepo = it }, label = "GitHub Repo (owner/repo)", placeholder = "username/my-android-app")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DonzyxTextField(value = cloudBranch, onValueChange = { cloudBranch = it }, label = "Branch", modifier = Modifier.weight(1f))
                        DonzyxTextField(value = cloudWorkflow, onValueChange = { cloudWorkflow = it }, label = "Workflow", modifier = Modifier.weight(1.4f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        DonzyxButton(
                            text = "Dispatch Build",
                            loading = triggeringCloud,
                            onClick = {
                                triggeringCloud = true
                                scope.launch {
                                    val res = container.cloudBuild.triggerWorkflowDispatch(
                                        githubPat = ghToken,
                                        ownerRepo = cloudRepo.trim(),
                                        workflowFile = cloudWorkflow.trim().ifBlank { "android-build.yml" },
                                        ref = cloudBranch.trim().ifBlank { "main" }
                                    )
                                    triggeringCloud = false
                                    onToast(res.getOrElse { it.message ?: "Failed" }, res.isFailure)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DonzyxButton(
                            text = "Check Runs",
                            variant = ButtonVariant.Secondary,
                            loading = checkingRuns,
                            onClick = {
                                checkingRuns = true
                                scope.launch {
                                    val res = container.cloudBuild.listWorkflowRuns(ghToken, cloudRepo.trim())
                                    checkingRuns = false
                                    res.onSuccess { runs = it; onToast("Loaded ${it.size} build run(s)", false) }
                                        .onFailure { onToast(it.message ?: "Failed to load runs", true) }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (runs.isNotEmpty()) {
                        DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Recent GitHub Actions Builds", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Spacer(Modifier.height(6.dp))
                            runs.forEach { run ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (run.htmlUrl.isNotBlank()) {
                                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(run.htmlUrl))) }
                                            }
                                        }
                                        .padding(vertical = 6.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${run.name} #${run.id}", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                                        Text("${run.status} • ${run.conclusion}", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                                    }
                                    DonzyxBadge(
                                        run.conclusion.uppercase(),
                                        color = when (run.conclusion) {
                                            "success" -> c.success
                                            "failure" -> c.error
                                            else -> c.warning
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (verifiedDistro == null) {
                    DonzyxErrorBanner(
                        message = "PRoot Linux RootFS Not Installed",
                        detail = "Install Ubuntu/Debian/Alpine RootFS first to compile and sign APKs on-device."
                    )
                } else {
                    DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                        Text("On-Device APK Compiler ($verifiedDistro)", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Compiles inside PRoot /tmp (bypassing shared-storage noexec), V1+V2 signs with debug keystore, and saves to dist/<project>-debug.apk.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        DonzyxButton(
                            text = if (buildingLocalApk) "Building & Signing APK..." else "Build & Sign Debug APK",
                            leadingIcon = Icons.Rounded.Build,
                            loading = buildingLocalApk,
                            enabled = !buildingLocalApk && project != null,
                            onClick = ::buildAndSignOnDevice,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DonzyxButton(
                                text = "Check Tools",
                                variant = ButtonVariant.Secondary,
                                onClick = {
                                    scope.launch {
                                        projectDir?.let { container.terminalManager.bindProject(project?.id, it) }
                                        container.terminalManager.executeCommand(
                                            "bash",
                                            "which java javac gradle aapt aapt2 d8 dx zipalign apksigner keytool || true; find /usr/lib/android-sdk /root/android-sdk -name android.jar 2>/dev/null || true",
                                            projectDir
                                        )
                                        toolchainLog = "Toolchain probe output sent to Terminal > bash tab."
                                        onToast("Checked APK toolchain in Terminal", false)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            DonzyxButton(
                                text = "Setup Local APK Tools",
                                variant = ButtonVariant.Secondary,
                                leadingIcon = Icons.Rounded.Download,
                                onClick = {
                                    scope.launch {
                                        projectDir?.let { container.terminalManager.bindProject(project?.id, it) }
                                        val installCmd = if (container.prootRuntime.isMuslDistro(verifiedDistro)) {
                                            "apk update && apk add --no-cache openjdk17 gradle android-tools"
                                        } else {
                                            "DEBIAN_FRONTEND=noninteractive apt-get update && apt-get install -y --no-install-recommends openjdk-17-jdk-headless aapt zipalign apksigner dalvik-exchange android-sdk-platform-23 gradle || DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends openjdk-17-jdk-headless aapt zipalign apksigner gradle"
                                        }
                                        container.terminalManager.executeCommand("bash", installCmd, projectDir)
                                        toolchainLog = "Installing OpenJDK 17 + Android build tools in Terminal > bash tab..."
                                        onToast("Started local APK toolchain setup in Terminal", false)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (toolchainLog.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(toolchainLog, style = MaterialTheme.typography.labelSmall, color = c.info)
                            Spacer(Modifier.height(6.dp))
                            DonzyxButton(
                                text = "Open Project Terminal (Live Output)",
                                variant = ButtonVariant.Secondary,
                                leadingIcon = Icons.Rounded.Terminal,
                                onClick = onOpenTerminal,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
            ) {
                DonzyxButton(
                    "Terminal",
                    variant = ButtonVariant.Secondary,
                    leadingIcon = Icons.Rounded.Terminal,
                    onClick = onOpenTerminal,
                    modifier = Modifier.weight(1f)
                )
                DonzyxButton(
                    text = if (selectedApk != null) "Install ${selectedApk.name}" else "Install APK",
                    variant = ButtonVariant.Success,
                    enabled = selectedApk != null && !buildingLocalApk,
                    onClick = {
                        val file = selectedApk ?: return@DonzyxButton
                        installApkSafely(context, file, onToast)
                    },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}

@Composable
fun LocalWebServerScreen(
    projectId: String,
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by container.webServer.status.collectAsState()
    val recentLogs by container.webServer.recentLogs.collectAsState()
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val project: ProjectEntity? = allProjects.firstOrNull { it.id == projectId } ?: allProjects.firstOrNull { it.stack == "WEB" }

    var portText by remember(project) { mutableStateOf((project?.port ?: status.port).toString()) }
    var starting by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var showQr by remember { mutableStateOf(false) }
    var lastWebError by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    LaunchedEffect(status.running, status.port) {
        if (status.running) {
            webViewRef?.loadUrl(status.loopbackUrl)
        }
    }

    fun startOrRestart() {
        val dir = project?.let { File(it.rootPath) } ?: container.projectStorageManager.rootProjectsDir
        val port = portText.filter(Char::isDigit).toIntOrNull() ?: 8080
        starting = true
        scope.launch {
            val res = container.webServer.startWithRuntime(
                prootRuntime = container.prootRuntime,
                rootDir = dir,
                port = port,
                preferredDistroId = container.terminalManager.resolvedDistroId()
            )
            starting = false
            if (res.isSuccess) {
                val activeMode = container.webServer.status.value.modeLabel
                webViewRef?.loadUrl("http://127.0.0.1:$port/")
                onToast("$activeMode serving on :$port", false)
            } else {
                onToast(res.exceptionOrNull()?.message ?: "Failed to start", true)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "Local Web Server",
            subtitle = project?.name ?: "PHP / Node / HTTP",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showQr = true }) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = "LAN QR Code", tint = c.textPrimary)
                }
            }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PulsingStatusDot(color = if (status.running) c.success else c.textMuted, active = status.running)
                    DonzyxBadge(
                        if (status.running) status.modeLabel.uppercase() else "STOPPED",
                        color = if (status.running) c.success else c.textSecondary
                    )
                    Spacer(Modifier.weight(1f))
                    Text("${status.requestCount} reqs", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                }
                Spacer(Modifier.height(DonzyxSpacing.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(status.loopbackUrl, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text("${status.lanUrl} (Wi-Fi LAN)", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Local Server URL", status.loopbackUrl))
                        onToast("Copied ${status.loopbackUrl}", false)
                    }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy URL", tint = c.textSecondary) }
                    IconButton(onClick = {
                        if (status.running) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(status.loopbackUrl))) }
                        }
                    }) { Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open Browser", tint = c.accent) }
                }
                Spacer(Modifier.height(DonzyxSpacing.sm))
                DonzyxTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = "Port (1024–65535)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                status.lastError?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = c.error)
                }
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm)) {
                ServerToggleRow("PHP Built-in Server (PRoot)", "Real php -S execution (fallback: static)", status.phpEnabled) { container.webServer.togglePhp(it) }
                ServerToggleRow("Node.js Server (PRoot)", "Runs server.js if present in project", status.nodeEnabled) { container.webServer.toggleNode(it) }
                ServerToggleRow("SQLite Database / Inspector", "Built-in Android SQLite", status.sqliteEnabled) { container.webServer.toggleSqlite(it) }
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(c.surfaceElevated).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(status.loopbackUrl, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f))
                    IconButton(onClick = { webViewRef?.reload() }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reload Preview", tint = c.textPrimary, modifier = Modifier.size(16.dp))
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                    if (status.running) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onConsoleMessage(msg: ConsoleMessage?): Boolean {
                                            if (msg != null && msg.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                                lastWebError = "JS ${msg.messageLevel()}: ${msg.message()} (${msg.sourceId()}:${msg.lineNumber()})"
                                            }
                                            return super.onConsoleMessage(msg)
                                        }
                                    }
                                    webViewClient = object : WebViewClient() {
                                        override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                                            super.onReceivedHttpError(view, request, errorResponse)
                                            if (errorResponse != null && errorResponse.statusCode >= 400) {
                                                lastWebError = "HTTP ${errorResponse.statusCode}: ${request?.url}"
                                            }
                                        }

                                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                            super.onReceivedError(view, request, error)
                                            if (error != null) {
                                                lastWebError = "WebView error: ${error.description} (${request?.url})"
                                            }
                                        }
                                    }
                                    loadUrl(status.loopbackUrl)
                                    webViewRef = this
                                }
                            }
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize().background(TermuxColors.Bg), contentAlignment = Alignment.Center) {
                            Text("Start the server to preview live HTML/CSS/JS/PHP", style = MaterialTheme.typography.bodySmall, color = TermuxColors.Output.copy(alpha = 0.7f))
                        }
                    }
                }
            }
            if (lastWebError.isNotBlank()) {
                DonzyxCard(modifier = Modifier.fillMaxWidth(), borderColor = c.error.copy(alpha = 0.5f)) {
                    Text("Captured Live Preview Error", style = MaterialTheme.typography.labelSmall, color = c.error)
                    Spacer(Modifier.height(4.dp))
                    Text(lastWebError, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                }
            }
            if (recentLogs.isNotEmpty()) {
                DonzyxCard(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = TermuxColors.Bg,
                    contentPadding = PaddingValues(DonzyxSpacing.md)
                ) {
                    Text("Live Server Logs", style = MaterialTheme.typography.labelSmall, color = TermuxColors.Info)
                    Spacer(Modifier.height(4.dp))
                    recentLogs.takeLast(8).forEach { line ->
                        Text(line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = TermuxColors.Output)
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg), horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                DonzyxButton(
                    text = if (status.running) "Stop Server" else "Start Server",
                    variant = if (status.running) ButtonVariant.Destructive else ButtonVariant.Primary,
                    leadingIcon = if (status.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    loading = starting,
                    onClick = { if (status.running) container.webServer.stop() else startOrRestart() },
                    modifier = Modifier.weight(1f)
                )
                DonzyxButton(
                    text = "Restart",
                    variant = ButtonVariant.Secondary,
                    enabled = !starting,
                    onClick = ::startOrRestart,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showQr) {
        val qrBitmap = remember(status.lanUrl) { container.webServer.generateQrBitmap(status.lanUrl) }
        AlertDialog(
            onDismissRequest = { showQr = false },
            title = { Text("LAN Wi-Fi Preview QR") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    qrBitmap?.let {
                        Image(bitmap = it.asImageBitmap(), contentDescription = "QR Code", modifier = Modifier.size(200.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(status.lanUrl, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { showQr = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun ServerToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = DonzyxThemeTokens.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
        }
        DonzyxSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun StackConsoleScreen(
    mode: String, // "PYTHON" | "CPP"
    projectId: String,
    targetFile: String = "",
    onBack: () -> Unit,
    onOpenTerminal: (String) -> Unit,
    onAskAi: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val tabId = if (mode == "PYTHON") "python" else "cpp"
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val project = allProjects.firstOrNull { it.id == projectId } ?: allProjects.firstOrNull { it.stack == mode }

    // Bind isolated per-project terminal workspace
    LaunchedEffect(project?.id, project?.rootPath) {
        container.terminalManager.bindProject(project?.id, project?.let { File(it.rootPath) })
    }

    val tabs by container.terminalManager.tabs.collectAsState()
    val tab = tabs.firstOrNull { it.id == tabId }
    var inputText by remember { mutableStateOf("") }

    val verifiedDistro = container.terminalManager.resolvedDistroId()
    var pythonPath by remember(verifiedDistro) { mutableStateOf<String?>(null) }
    var pipPath by remember(verifiedDistro) { mutableStateOf<String?>(null) }
    var gppPath by remember(verifiedDistro) { mutableStateOf<String?>(null) }
    var clangPath by remember(verifiedDistro) { mutableStateOf<String?>(null) }
    var cmakePath by remember(verifiedDistro) { mutableStateOf<String?>(null) }
    var probing by remember(verifiedDistro) { mutableStateOf(false) }

    var fixRunning by remember { mutableStateOf(false) }
    var fixDone by remember { mutableStateOf(false) }
    var fixFailed by remember { mutableStateOf(false) }
    var fixStatus by remember { mutableStateOf("") }
    var fixSteps by remember { mutableStateOf<List<String>>(emptyList()) }
    var fixActiveIdx by remember { mutableIntStateOf(0) }
    var fixSummary by remember { mutableStateOf("") }
    var fixCanUndo by remember { mutableStateOf(container.aiAutoFixRunner.canUndo()) }

    val activeSourceFile = remember(targetFile, project, mode) {
        val clean = targetFile.trim().replace('\\', '/')
        when {
            mode == "PYTHON" && clean.endsWith(".py", ignoreCase = true) -> clean
            mode == "CPP" && (clean.endsWith(".cpp", true) || clean.endsWith(".cc", true) || clean.endsWith(".cxx", true) || clean.endsWith(".c", true)) -> clean
            !project?.entryFile.isNullOrBlank() -> project!!.entryFile
            mode == "PYTHON" -> "main.py"
            else -> "src/main.cpp"
        }
    }

    LaunchedEffect(verifiedDistro, tab?.lastExitCode) {
        if (verifiedDistro == null) {
            pythonPath = null; pipPath = null; gppPath = null; clangPath = null; cmakePath = null
            return@LaunchedEffect
        }
        probing = true
        if (mode == "PYTHON") {
            pythonPath = container.prootRuntime.probeGuestBinary(verifiedDistro, "python3")
            pipPath = container.prootRuntime.probeGuestBinary(verifiedDistro, "pip3")
        } else {
            gppPath = container.prootRuntime.probeGuestBinary(verifiedDistro, "g++")
            clangPath = container.prootRuntime.probeGuestBinary(verifiedDistro, "clang++")
            cmakePath = container.prootRuntime.probeGuestBinary(verifiedDistro, "cmake")
        }
        probing = false
    }

    val hasGpp = gppPath != null || clangPath != null
    val hasPython = pythonPath != null

    val quickCmds = if (mode == "PYTHON") {
        listOf("python3 --version", "pip3 list", "ls -la", "clear")
    } else {
        listOf("g++ --version | head -n 1", "cmake -B build && cmake --build build", "ls -la", "clear")
    }

    fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    fun runPrimary() {
        val cwd = project?.let { File(it.rootPath) }
        val srcQ = shellQuote(activeSourceFile)
        val projSlug = (project?.name ?: "default").replace(Regex("[^A-Za-z0-9._-]"), "_")
        val cmd = if (mode == "PYTHON") {
            "if [ -x /root/.donzyx_venvs/$projSlug/bin/python3 ]; then /root/.donzyx_venvs/$projSlug/bin/python3 -u $srcQ; elif [ -x .venv/bin/python3 ]; then .venv/bin/python3 -u $srcQ; else python3 -u $srcQ; fi"
        } else {
            val std = when (project?.cppStandard) {
                "C++23" -> "23"
                "C++17" -> "17"
                else -> "20"
            }
            val isC = activeSourceFile.endsWith(".c", ignoreCase = true)
            val compilerBin = when {
                isC -> "gcc"
                clangPath != null && gppPath == null -> "clang++"
                else -> "g++"
            }
            val stdFlag = if (isC) "-std=c17" else "-std=c++$std"
            "mkdir -p /tmp/donzyx_cpp_out && $compilerBin $stdFlag -Iinclude -Wall -Wextra $srcQ -o /tmp/donzyx_cpp_out/$projSlug && /tmp/donzyx_cpp_out/$projSlug"
        }
        scope.launch { container.terminalManager.executeCommand(tabId, cmd, cwd) }
    }

    fun submitInput() {
        val text = inputText
        if (text.isEmpty()) return
        inputText = ""
        val cwd = project?.let { File(it.rootPath) }
        scope.launch {
            if (tab?.running == true) {
                container.terminalManager.sendInput(tabId, text)
            } else {
                container.terminalManager.executeCommand(tabId, text, cwd)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = if (mode == "PYTHON") "Python Interpreter" else "C++ Compiler & Run",
            subtitle = "${project?.name ?: "Workspace"} • $activeSourceFile",
            onBack = onBack,
            actions = {
                IconButton(onClick = { onOpenTerminal(tabId) }) {
                    Icon(Icons.Rounded.Terminal, contentDescription = "Open in Full Terminal", tint = c.accent)
                }
            }
        )
        Column(modifier = Modifier.padding(DonzyxSpacing.md), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(project?.name ?: "No $mode Project", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text(
                            when {
                                verifiedDistro == null -> "Linux RootFS not installed — install Ubuntu/Debian/Alpine in Setup."
                                probing -> "Probing real binaries inside $verifiedDistro..."
                                mode == "PYTHON" && hasPython -> "Real binary: $pythonPath${pipPath?.let { " + pip3" }.orEmpty()} ($verifiedDistro)"
                                mode == "PYTHON" -> "python3 not found inside $verifiedDistro — tap Install below."
                                hasGpp -> "Real compiler: ${gppPath ?: clangPath}${cmakePath?.let { " + cmake" }.orEmpty()} ($verifiedDistro)"
                                else -> "g++ compiler not installed yet in $verifiedDistro — tap Install below."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if ((mode == "PYTHON" && hasPython) || (mode == "CPP" && hasGpp)) c.success else c.warning
                        )
                    }
                    tab?.lastExitCode?.let { code ->
                        DonzyxBadge("Exit $code", color = if (code == 0) c.success else c.error)
                    }
                }
            }
            if (mode == "PYTHON" && verifiedDistro != null && !probing && !hasPython) {
                DonzyxButton(
                    text = "Install Python 3 + pip3",
                    variant = ButtonVariant.Secondary,
                    leadingIcon = Icons.Rounded.Download,
                    onClick = {
                        val pkgCmd = container.prootRuntime.installPackagesCommand(
                            verifiedDistro,
                            "python3 python3-pip python3-venv",
                            "python3 py3-pip"
                        )
                        scope.launch { container.terminalManager.executeCommand(tabId, pkgCmd) }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (mode == "CPP" && verifiedDistro != null && !probing && !hasGpp) {
                DonzyxButton(
                    text = "Install C++ Compiler (g++ + cmake + make)",
                    variant = ButtonVariant.Secondary,
                    leadingIcon = Icons.Rounded.Download,
                    onClick = {
                        val pkgCmd = container.prootRuntime.installPackagesCommand(
                            verifiedDistro,
                            "gcc g++ libc6-dev make cmake",
                            "gcc g++ musl-dev make cmake"
                        )
                        scope.launch { container.terminalManager.executeCommand(tabId, pkgCmd) }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (mode == "CPP" && verifiedDistro != null && !probing && hasGpp && cmakePath == null) {
                DonzyxButton(
                    text = "Install CMake (optional)",
                    variant = ButtonVariant.Secondary,
                    leadingIcon = Icons.Rounded.Download,
                    onClick = {
                        val pkgCmd = container.prootRuntime.installPackagesCommand(verifiedDistro, "cmake", "cmake")
                        scope.launch { container.terminalManager.executeCommand(tabId, pkgCmd) }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        TermuxViewport(
            lines = tab?.lines.orEmpty(),
            running = tab?.running == true,
            runningLabel = tab?.runningStatusLabel?.ifBlank { if (mode == "PYTHON") "Running Python..." else "Compiling C++..." } ?: "",
            hasError = tab?.lastExitCode != null && tab.lastExitCode != 0,
            fontSizeSp = 12.5f,
            input = inputText,
            onInputChange = { inputText = it },
            onSubmit = ::submitInput,
            onAskAi = {
                container.pendingAiPrompt.value = container.terminalManager.buildAiErrorContext(tabId)
                onAskAi()
            },
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = DonzyxSpacing.md)
        )
        if (fixRunning || fixDone || fixFailed) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = DonzyxSpacing.md, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TaskChecklistCard(
                    title = "Quality Auto-Fix • $activeSourceFile",
                    steps = fixSteps.ifEmpty {
                        listOf(
                            "Inject project context & RAG snippets",
                            "Generate complete file (Attempt 1/3)",
                            "Validate Quality Gate (<file_edit> & no TODOs)",
                            "Apply safe edit & save Undo snapshot"
                        )
                    },
                    activeStepIndex = fixActiveIdx,
                    failed = fixFailed,
                    completed = fixDone,
                    statusDetail = fixStatus
                )
                if (fixSummary.isNotBlank() || fixCanUndo) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            fixSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (fixFailed) c.error else c.success,
                            modifier = Modifier.weight(1f)
                        )
                        if (fixCanUndo) {
                            TextButton(onClick = {
                                if (container.aiAutoFixRunner.undoLastEdit()) {
                                    fixCanUndo = false
                                    fixDone = false
                                    fixSummary = "Reverted last Auto-Fix edit."
                                }
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Undo")
                            }
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = DonzyxSpacing.md, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickCmds.forEach { cmd ->
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.sm),
                    color = c.surfaceElevated,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.clickable {
                        val cwd = project?.let { File(it.rootPath) }
                        scope.launch { container.terminalManager.executeCommand(tabId, cmd, cwd) }
                    }
                ) {
                    Text(cmd, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            if (tab?.running == true) {
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.sm),
                    color = c.errorContainer,
                    border = BorderStroke(1.dp, c.error),
                    modifier = Modifier.clickable { container.terminalManager.cancelRunning(tabId) }
                ) {
                    Text("CTRL+C", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.error, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.md), horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                DonzyxButton("Terminal", variant = ButtonVariant.Secondary, leadingIcon = Icons.Rounded.Terminal, onClick = { onOpenTerminal(tabId) })
                DonzyxButton(
                    text = when {
                        tab?.running == true -> if (mode == "PYTHON") "Running..." else "Compiling..."
                        mode == "PYTHON" -> "Run ${activeSourceFile.substringAfterLast('/')}"
                        else -> "Compile & Run"
                    },
                    loading = tab?.running == true,
                    leadingIcon = Icons.Rounded.PlayArrow,
                    enabled = tab?.running != true,
                    onClick = ::runPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun TerminalScreen(
    onNavigate: (String) -> Unit,
    onAskAi: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val activeSettings by container.settingsStore.settings.collectAsState(initial = com.donzyx.ide.core.data.datastore.AppSettings())
    val activeProject = remember(allProjects, activeSettings.activeProjectId) {
        allProjects.firstOrNull { it.id == activeSettings.activeProjectId } ?: allProjects.firstOrNull()
    }

    // Bind separate isolated terminal workspace per project!
    LaunchedEffect(activeProject?.id, activeProject?.rootPath) {
        container.terminalManager.bindProject(activeProject?.id, activeProject?.let { File(it.rootPath) })
    }

    val tabs by container.terminalManager.tabs.collectAsState()
    val activeTabId by container.terminalManager.activeTabId.collectAsState()
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()

    var input by remember { mutableStateOf("") }
    var fontSizeSp by remember { mutableFloatStateOf(12f) }
    var historyCursor by remember(activeTabId, activeProject?.id) { mutableIntStateOf(-1) }
    var showProjectSwitcher by remember { mutableStateOf(false) }

    fun submitCommand() {
        val raw = input
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        input = ""
        historyCursor = -1
        scope.launch {
            if (activeTab.running) {
                container.terminalManager.sendInput(activeTab.id, raw)
            } else {
                container.terminalManager.executeCommand(activeTab.id, trimmed)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "${activeTab.distroName}:${activeTab.displayPath}",
            subtitle = if (activeTab.running) {
                "${activeProject?.name ?: "Global"} • ${activeTab.runningStatusLabel.ifBlank { "Running..." }}"
            } else {
                "Project Terminal: ${activeProject?.name ?: "Global Workspace"} • ${activeTab.title}"
            },
            actions = {
                if (allProjects.size > 1) {
                    Box {
                        IconButton(onClick = { showProjectSwitcher = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Folder, contentDescription = "Switch Project Terminal", tint = c.accent, modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(
                            expanded = showProjectSwitcher,
                            onDismissRequest = { showProjectSwitcher = false }
                        ) {
                            allProjects.forEach { proj ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (proj.id == activeProject?.id) "• ${proj.name} (active)" else proj.name,
                                            fontWeight = if (proj.id == activeProject?.id) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        showProjectSwitcher = false
                                        scope.launch {
                                            container.settingsStore.setActiveProject(proj.id)
                                            container.terminalManager.bindProject(proj.id, File(proj.rootPath))
                                            onToast("Switched to ${proj.name} terminal", false)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = { fontSizeSp = (fontSizeSp - 1f).coerceAtLeast(9f) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.ZoomOut, contentDescription = "Smaller text", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { fontSizeSp = (fontSizeSp + 1f).coerceAtMost(20f) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Larger text", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { container.terminalManager.clearTab(activeTab.id) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { container.terminalManager.addTab() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = "New Tab", tint = c.accent, modifier = Modifier.size(20.dp))
                }
            }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = DonzyxSpacing.md, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEach { t ->
                val selected = t.id == activeTab.id
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.sm),
                    color = if (selected) c.accentSoft else c.surface,
                    border = BorderStroke(1.dp, if (selected) c.accent else c.border),
                    modifier = Modifier.clickable { container.terminalManager.selectTab(t.id) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            t.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) c.accent else c.textSecondary
                        )
                        if (tabs.size > 1) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close tab",
                                tint = c.textMuted,
                                modifier = Modifier.size(13.dp).clickable { container.terminalManager.closeTab(t.id) }
                            )
                        }
                    }
                }
            }
        }

        if (activeTab.phantomKilled) {
            DonzyxErrorBanner(
                message = "Phantom Process Killer Detected (exit 137)",
                detail = "Android 12+ may terminate background shells. Run via ADB:\n${PRootRuntime.PHANTOM_KILLER_ADB_FIX}",
                retryLabel = "Copy ADB Fix",
                onRetry = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("ADB Fix", PRootRuntime.PHANTOM_KILLER_ADB_FIX))
                    onToast("Copied ADB remediation commands", false)
                },
                modifier = Modifier.padding(horizontal = DonzyxSpacing.md, vertical = 4.dp)
            )
        }

        TermuxViewport(
            lines = activeTab.lines,
            running = activeTab.running,
            runningLabel = activeTab.runningStatusLabel,
            hasError = activeTab.lastExitCode != null && activeTab.lastExitCode != 0,
            fontSizeSp = fontSizeSp,
            input = input,
            onInputChange = { input = it },
            onSubmit = ::submitCommand,
            onAskAi = {
                container.pendingAiPrompt.value = container.terminalManager.buildAiErrorContext(activeTab.id)
                onAskAi()
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = DonzyxSpacing.md)
        )

        if (activeTab.lastExitCode != null && activeTab.lastExitCode != 0 && activeProject != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = DonzyxSpacing.md, vertical = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                DonzyxButton(
                    text = "Ask AI to Fix",
                    variant = ButtonVariant.Secondary,
                    leadingIcon = Icons.Rounded.AutoFixHigh,
                    onClick = {
                        container.pendingAiPrompt.value = container.terminalManager.buildAiErrorContext(activeTab.id)
                        onAskAi()
                    }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = DonzyxSpacing.md, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "CTRL+C" to { container.terminalManager.cancelRunning(activeTab.id) },
                "↑" to {
                    val hist = activeTab.history
                    if (hist.isNotEmpty()) {
                        val next = if (historyCursor < 0) hist.lastIndex else (historyCursor - 1).coerceAtLeast(0)
                        historyCursor = next
                        input = hist[next]
                    }
                },
                "↓" to {
                    val hist = activeTab.history
                    if (hist.isNotEmpty() && historyCursor >= 0) {
                        val next = historyCursor + 1
                        if (next >= hist.size) { historyCursor = -1; input = "" } else { historyCursor = next; input = hist[next] }
                    }
                },
                "TAB" to { input += "  " },
                "/" to { input += "/" },
                "-" to { input += "-" },
                "~" to { input += "~" },
                "|" to { input += "|" },
                "ls -la" to { scope.launch { container.terminalManager.executeCommand(activeTab.id, "ls -la") } },
                "python3" to { scope.launch { container.terminalManager.executeCommand(activeTab.id, "python3 --version") } },
                "g++" to { scope.launch { container.terminalManager.executeCommand(activeTab.id, "g++ --version | head -n 1") } },
                "pwd" to { scope.launch { container.terminalManager.executeCommand(activeTab.id, "pwd") } },
                "clear" to { container.terminalManager.clearTab(activeTab.id) }
            ).forEach { (label, action) ->
                val isCtrlC = label == "CTRL+C"
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.xs),
                    color = if (isCtrlC && activeTab.running) c.errorContainer else c.surfaceElevated,
                    border = BorderStroke(1.dp, if (isCtrlC && activeTab.running) c.error else c.border),
                    modifier = Modifier.clickable { action() }
                ) {
                    Text(
                        label,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isCtrlC && activeTab.running) c.error else c.textPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }

        DonzyxBottomNav(currentRoute = Routes.TERMINAL, onNavigate = onNavigate)
    }
}

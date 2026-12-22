package com.donzyx.ide.engine.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.compose.runtime.Immutable
import java.io.File
import java.util.Locale

enum class CheckStatus { PASS, WARN, FAIL }

@Immutable
data class DiagnosticItem(
    val title: String,
    val summary: String,
    val status: CheckStatus,
    val detail: String = ""
)

@Immutable
data class DeviceSnapshot(
    val model: String,
    val androidVersion: String,
    val apiLevel: Int,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val isArm64: Boolean,
    val totalRamGb: Double,
    val availRamGb: Double,
    val totalStorageGb: Double,
    val freeStorageGb: Double,
    val cpuCores: Int,
    val items: List<DiagnosticItem>
) {
    val hasFailure: Boolean get() = items.any { it.status == CheckStatus.FAIL }
    val allPassed: Boolean get() = items.none { it.status != CheckStatus.PASS }
    val ramCompatLabel: String get() = when {
        totalRamGb >= 11.0 -> "Up to 7B Q4"
        totalRamGb >= 5.5 -> "1.5B–3B Q4"
        else -> "Cloud AI recommended"
    }
}

object DeviceDiagnostics {
    fun scan(context: Context, rootFsInstalled: Boolean, deviceId: String): DeviceSnapshot {
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val primaryAbi = abis.firstOrNull() ?: "unknown"
        val isArm64 = abis.any { it.equals("arm64-v8a", ignoreCase = true) }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val availRamGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)

        val stat = StatFs(context.filesDir.absolutePath)
        val totalStorageGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)
        val freeStorageGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        val cores = Runtime.getRuntime().availableProcessors()

        val prootLib = File(context.applicationInfo.nativeLibraryDir, "libproot.so")

        val osStatus = when {
            Build.VERSION.SDK_INT >= 28 && isArm64 -> CheckStatus.PASS
            Build.VERSION.SDK_INT >= 28 -> CheckStatus.WARN
            else -> CheckStatus.FAIL
        }
        val ramStatus = when {
            totalRamGb >= 6.0 -> CheckStatus.PASS
            totalRamGb >= 3.5 -> CheckStatus.WARN
            else -> CheckStatus.FAIL
        }
        val storageStatus = when {
            freeStorageGb >= 4.0 -> CheckStatus.PASS
            freeStorageGb >= 1.5 -> CheckStatus.WARN
            else -> CheckStatus.FAIL
        }

        val items = listOf(
            DiagnosticItem(
                title = "OS & Architecture",
                summary = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) • $primaryAbi ($cores cores)",
                status = osStatus,
                detail = if (isArm64) "ARM64 native toolchain compatible." else "Non-ARM64 ABI detected; PRoot binaries may require fallback."
            ),
            DiagnosticItem(
                title = "RAM / Memory",
                summary = "${fmt(totalRamGb)} GB RAM (${fmt(availRamGb)} GB Available)",
                status = ramStatus,
                detail = if (totalRamGb < 6.0) "Under 6 GB RAM: cloud AI and Cloud APK Build recommended." else "Sufficient for local builds and lightweight models."
            ),
            DiagnosticItem(
                title = "Storage Space",
                summary = "${fmt(totalStorageGb)} GB Total (${fmt(freeStorageGb)} GB Free)",
                status = storageStatus,
                detail = if (freeStorageGb < 4.0) "4 GB+ recommended for Linux RootFS and SDK toolchains." else "Sufficient for workspace and toolchains."
            ),
            DiagnosticItem(
                title = "On-Device Toolchains",
                summary = when {
                    rootFsInstalled -> "PRoot RootFS installed and workspace mounted"
                    prootLib.exists() -> "PRoot native library ready — RootFS download pending"
                    else -> "Native workspace ready (PRoot binary not bundled in this build)"
                },
                status = if (rootFsInstalled || prootLib.exists()) CheckStatus.PASS else CheckStatus.WARN,
                detail = "Projects, editor, local HTTP preview server, and shell work immediately."
            ),
            DiagnosticItem(
                title = "AI Copilot Engine",
                summary = "Cloud BYOK/Free ready • Local GGUF tier: ${
                    when {
                        totalRamGb >= 11.0 -> "7B Q4 compatible"
                        totalRamGb >= 5.5 -> "1.5B–3B Q4 compatible"
                        else -> "Cloud recommended"
                    }
                }",
                status = CheckStatus.PASS,
                detail = "Device ID: $deviceId"
            )
        )

        return DeviceSnapshot(
            model = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = Build.VERSION.RELEASE ?: "?",
            apiLevel = Build.VERSION.SDK_INT,
            primaryAbi = primaryAbi,
            supportedAbis = abis,
            isArm64 = isArm64,
            totalRamGb = totalRamGb,
            availRamGb = availRamGb,
            totalStorageGb = totalStorageGb,
            freeStorageGb = freeStorageGb,
            cpuCores = cores,
            items = items
        )
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)
}

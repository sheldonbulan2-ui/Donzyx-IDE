package com.donzyx.ide.engine.proot

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import com.donzyx.ide.core.data.manifests.DistroEntry
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.service.DonzyxForegroundService
import com.donzyx.ide.core.service.ResumableDownloader
import com.donzyx.ide.core.storage.ProjectStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import android.system.Os
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlin.coroutines.coroutineContext

data class BootstrapStep(
    val index: Int,
    val title: String,
    val completed: Boolean = false,
    val active: Boolean = false,
    val failed: Boolean = false,
    val detail: String = ""
)

data class BootstrapUpdate(
    val stepIndex: Int,
    val overallProgress: Float,
    val headline: String,
    val subText: String,
    val steps: List<BootstrapStep>,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBps: Long = 0L,
    val etaSec: Long? = null,
    val completed: Boolean = false,
    val failed: Boolean = false,
    val failedStepIndex: Int? = null,
    val error: String? = null
)

/**
 * 100% real Android PRoot Linux userspace installer & runtime launcher.
 * - Zero fake delays, zero hardcoded success
 * - Uses bundled real Termux PRoot binaries inside nativeLibraryDir (useLegacyPackaging=true)
 * - Streams real RootFS downloads (.tar.gz / .tar.xz), SHA-256 verification, and Commons Compress extraction
 * - Runs real apt-get/apk installs inside PRoot and verifies exit code 0 before marking ready
 */
class PRootRuntime(
    private val context: Context,
    private val downloader: ResumableDownloader,
    val projectStorageManager: ProjectStorageManager = ProjectStorageManager()
) {
    val workspaceRoot: File = File(context.filesDir, "donzyx_workspace")
    val projectsDir: File get() = projectStorageManager.rootProjectsDir
    val rootfsBaseDir: File = File(context.filesDir, "rootfs")
    val donzyxConfigDir: File = File(workspaceRoot, ".donzyx")
    val mcpDir: File = File(donzyxConfigDir, "mcp")
    val skillsDir: File = File(donzyxConfigDir, "skills")
    val pluginsDir: File = File(donzyxConfigDir, "plugins")
    val localModelsDir: File = File(workspaceRoot, "local_ai_models")
    val buildOutputsDir: File = File(context.filesDir, "build_outputs")
    val logsDir: File = File(context.filesDir, "logs")
    val setupLogFile: File = File(logsDir, "setup_install.log")
    val prootTmpDir: File = File(context.cacheDir, "proot_tmp")

    private val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
    val prootBinary = File(nativeLibDir, "libproot.so")
    val prootLoader = File(nativeLibDir, "libproot-loader.so")
    val prootLoader32 = File(nativeLibDir, "libproot-loader32.so")
    val tallocLib = File(nativeLibDir, "libtalloc.so")
    val shmemLib = File(nativeLibDir, "libandroid-shmem.so")

    fun ensureDirectories() {
        listOf(
            workspaceRoot, rootfsBaseDir, donzyxConfigDir,
            mcpDir, skillsDir, pluginsDir, localModelsDir, buildOutputsDir, logsDir, prootTmpDir
        ).forEach { dir -> if (!dir.exists()) dir.mkdirs() }
        // Only touch shared Phone Storage/donzyxideprojects after runtime storage permission is granted
        if (ProjectStorageManager.hasStoragePermission(context)) {
            projectStorageManager.ensureRootDirectoryExists(context)
        }
    }

    fun rootFsDirFor(distroId: String): File = File(rootfsBaseDir, distroId)

    fun isProotBinaryReady(): Boolean =
        prootBinary.exists() && tallocLib.exists() && shmemLib.exists() && prootLoader.exists()

    fun isRootFsVerified(distroId: String): Boolean {
        val dir = rootFsDirFor(distroId)
        val marker = File(dir, ".donzyx_verified")
        val sh = File(dir, "bin/sh")
        return marker.exists() && sh.exists()
    }

    /**
     * Resolves any actually installed & verified RootFS on disk (prefers [preferredId]),
     * preventing silent fallback to Android /system/bin/sh when a different distro is installed.
     */
    fun findVerifiedDistroId(preferredId: String? = null): String? {
        if (!preferredId.isNullOrBlank() && isRootFsVerified(preferredId)) return preferredId
        val candidates = listOf("ubuntu-24.04", "debian-12", "alpine-3.20")
        candidates.firstOrNull { isRootFsVerified(it) }?.let { return it }
        return rootfsBaseDir.listFiles().orEmpty()
            .firstOrNull { it.isDirectory && isRootFsVerified(it.name) }
            ?.name
    }

    fun isMuslDistro(distroId: String): Boolean =
        distroId.contains("alpine", ignoreCase = true) ||
            File(rootFsDirFor(distroId), "sbin/apk").exists()

    fun hasGuestBinary(distroId: String, binaryName: String): Boolean {
        if (!isProotBinaryReady() || !isRootFsVerified(distroId)) return false
        val root = rootFsDirFor(distroId)
        val paths = listOf("usr/local/bin", "usr/bin", "bin", "usr/sbin", "sbin")
        return paths.any { dir ->
            val candidate = File(root, "$dir/$binaryName")
            if (candidate.exists()) return@any true
            // Android File.exists() returns false for guest absolute symlinks (e.g. /etc/alternatives/g++)
            runCatching { Os.lstat(candidate.absolutePath) != null }.getOrDefault(false)
        }
    }

    /** Real in-PRoot binary check using POSIX `command -v`, returning resolved path or null. */
    suspend fun probeGuestBinary(distroId: String, binaryName: String): String? = withContext(Dispatchers.IO) {
        if (!isProotBinaryReady() || !isRootFsVerified(distroId)) return@withContext null
        val safeName = binaryName.filter { it.isLetterOrDigit() || it in setOf('-', '_', '+', '.') }
        if (safeName.isEmpty()) return@withContext null
        val out = StringBuilder()
        val exit = runCatching {
            execStreaming(distroId, "command -v \"$safeName\"", "/") { line ->
                if (out.isEmpty() && line.isNotBlank()) out.append(line.trim())
            }
        }.getOrDefault(-1)
        if (exit == 0 && out.isNotBlank()) out.toString() else null
    }

    fun installPackagesCommand(distroId: String, debianPkgs: String, alpinePkgs: String): String =
        if (isMuslDistro(distroId)) {
            "apk update && apk add --no-cache $alpinePkgs"
        } else {
            val aptOpts = "-o Acquire::Retries=3 -o Acquire::http::Timeout=20 -o Acquire::https::Timeout=20 " +
                "-o Acquire::Languages=none -o APT::Install-Recommends=false -o APT::Install-Suggests=false " +
                "-o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold"
            "export DEBIAN_FRONTEND=noninteractive; dpkg --configure -a || true; " +
                "apt-get $aptOpts update && apt-get $aptOpts install -y --no-install-recommends $debianPkgs && apt-get clean"
        }

    fun isArm64Device(): Boolean =
        Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }

    fun getTotalRamMb(): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 4096L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem / (1024L * 1024L)
    }

    fun isLowRamDevice(): Boolean = getTotalRamMb() <= 4200L

    fun defaultSteps(): List<BootstrapStep> = listOf(
        BootstrapStep(1, "Verify device ABI, RAM, PRoot binaries & free storage"),
        BootstrapStep(2, "Download official Linux RootFS archive (resumable + SHA-256)"),
        BootstrapStep(3, "Extract RootFS (POSIX perms, symlinks, ZipSlip guard)"),
        BootstrapStep(4, "Write /etc/resolv.conf, /etc/hosts & workspace dirs"),
        BootstrapStep(5, "Verify PRoot /bin/sh executes uname -m"),
        BootstrapStep(6, "Fast package index & core toolchain install"),
        BootstrapStep(7, "Configure OpenCode workspace dirs, PATH & Device ID"),
        BootstrapStep(8, "Run real verification gate & loopback check")
    )

    fun buildPRootProcess(
        distroId: String,
        command: String,
        workingDirInGuest: String = "/workspace/projects",
        extraEnv: Map<String, String> = emptyMap()
    ): ProcessBuilder {
        ensureDirectories()
        val rootDir = rootFsDirFor(distroId)
        val guestTmp = File(rootDir, "tmp")
        if (!guestTmp.exists()) guestTmp.mkdirs()
        runCatching { Os.chmod(guestTmp.absolutePath, 0b1_111_111_111) } // 1777 sticky tmp for g++/gcc/cc1plus
        val args = mutableListOf(
            prootBinary.absolutePath,
            "--link2symlink",
            "-0",
            "-r", rootDir.absolutePath,
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            "-b", "${workspaceRoot.absolutePath}:/workspace",
        )
        if (ProjectStorageManager.hasStoragePermission(context) && projectsDir.exists()) {
            args.add("-b")
            args.add("${projectsDir.absolutePath}:/workspace/projects")
        }
        args.addAll(
            listOf(
                "-w", workingDirInGuest,
                "/usr/bin/env", "-i",
                "HOME=/root",
                "TMPDIR=/tmp",
                "TERM=xterm-256color",
                "LANG=C.UTF-8",
                "PYTHONUNBUFFERED=1",
                "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                "/bin/sh", "-c", command
            )
        )
        return ProcessBuilder(args).apply {
            redirectErrorStream(true)
            environment().apply {
                put("LD_LIBRARY_PATH", nativeLibDir.absolutePath)
                put("PROOT_TMP_DIR", prootTmpDir.absolutePath)
                put("PROOT_LOADER", prootLoader.absolutePath)
                if (prootLoader32.exists()) {
                    put("PROOT_LOADER_32", prootLoader32.absolutePath)
                }
                put("PROOT_NO_SECCOMP", "1")
                putAll(extraEnv)
            }
        }
    }

    private fun logLine(tag: String, line: String) {
        val clean = line.trimEnd()
        if (clean.isEmpty()) return
        DonzyxLogger.info(tag, clean)
        runCatching {
            setupLogFile.parentFile?.mkdirs()
            setupLogFile.appendText("[$tag] $clean\n")
        }
    }

    /**
     * Full real bootstrap pipeline. Fails loudly and honestly if any required binary,
     * download, extraction, package install, or verification gate fails.
     */
    suspend fun installDistro(
        distro: DistroEntry,
        deviceId: String,
        startFromStep: Int = 0,
        onUpdate: (BootstrapUpdate) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val steps = defaultSteps().toMutableList()
        var currentStep = startFromStep.coerceIn(0, steps.lastIndex)

        fun emit(
            idx: Int,
            progress: Float,
            headline: String,
            sub: String,
            done: Boolean = false,
            failed: Boolean = false,
            error: String? = null,
            bytes: Long = 0L,
            total: Long = 0L,
            speed: Long = 0L,
            eta: Long? = null
        ) {
            currentStep = idx
            for (i in steps.indices) {
                steps[i] = steps[i].copy(
                    completed = done || (i < idx && !steps[i].failed),
                    active = !done && !failed && i == idx,
                    failed = failed && i == idx
                )
            }
            val pct = (progress * 100).toInt().coerceIn(0, 100)
            if (!done && !failed) {
                DonzyxForegroundService.updateTask(context, "Setting up ${distro.name}", headline, pct)
            }
            onUpdate(
                BootstrapUpdate(
                    stepIndex = idx,
                    overallProgress = progress.coerceIn(0f, 1f),
                    headline = headline,
                    subText = sub,
                    steps = steps.toList(),
                    downloadedBytes = bytes,
                    totalBytes = total,
                    speedBps = speed,
                    etaSec = eta,
                    completed = done,
                    failed = failed,
                    failedStepIndex = if (failed) idx else null,
                    error = error
                )
            )
        }

        val result = runCatching {
            ensureDirectories()
            if (startFromStep == 0) {
                runCatching { setupLogFile.writeText("") }
            }
            val totalRamMb = getTotalRamMb()
            val lowRam = isLowRamDevice()
            val minStorageMb = if (lowRam) 900L else 1200L
            val statInitial = StatFs(context.filesDir.absolutePath)
            var lastFreeMb = statInitial.availableBytes / (1024L * 1024L)

            logLine(
                "SYS",
                "Starting REAL PRoot bootstrap for ${distro.name} " +
                    "(API ${Build.VERSION.SDK_INT}, ABI ${Build.SUPPORTED_ABIS.joinToString()}, " +
                    "RAM=${totalRamMb}MB, profile=${if (lowRam) "LITE" else "FULL"})"
            )

            // Step 0: Hardware, PRoot binary & free storage gate
            if (startFromStep <= 0) {
                coroutineContext.ensureActive()
                emit(0, 0.04f, "Checking device & PRoot binaries...", "RAM: ${totalRamMb} MB • Free: $lastFreeMb MB")
                check(isProotBinaryReady()) {
                    "PRoot native libraries missing from ${nativeLibDir.absolutePath} " +
                        "(proot=${prootBinary.exists()}, talloc=${tallocLib.exists()}, shmem=${shmemLib.exists()}, loader=${prootLoader.exists()})"
                }
                val stat = StatFs(context.filesDir.absolutePath)
                lastFreeMb = stat.availableBytes / (1024L * 1024L)
                logLine("SYS", "Free storage: $lastFreeMb MB (min $minStorageMb MB) | RAM: $totalRamMb MB | PRoot binaries verified in $nativeLibDir")
                check(lastFreeMb >= minStorageMb) {
                    "Insufficient free storage: ${lastFreeMb} MB free (at least ${minStorageMb} MB required for ${distro.name})."
                }
            }

            val isArm64 = isArm64Device()
            val downloadUrl = if (!isArm64 && distro.armhfUrl.isNotBlank()) distro.armhfUrl else distro.archUrl
            val expectedSha = if (!isArm64 && distro.armhfSha256.isNotBlank()) distro.armhfSha256 else distro.sha256
            check(downloadUrl.startsWith("https://")) {
                "No compatible RootFS archive URL for ABI ${Build.SUPPORTED_ABIS.firstOrNull()} (${distro.name})"
            }
            val archiveExt = if (downloadUrl.endsWith(".tar.xz", true)) ".tar.xz" else ".tar.gz"
            val archiveFile = File(rootfsBaseDir, "${distro.id}-rootfs$archiveExt")
            val rootDir = rootFsDirFor(distro.id)

            // Step 1: Real streaming HTTPS RootFS download + SHA-256 verification
            if (startFromStep <= 1) {
                coroutineContext.ensureActive()
                emit(1, 0.08f, "Downloading ${distro.name}...", downloadUrl)
                logLine("NET", "Downloading $downloadUrl")
                val dl = downloader.download(
                    url = downloadUrl,
                    destination = archiveFile,
                    expectedSha256 = expectedSha
                ) { p ->
                    val frac = if (p.totalBytes > 0L) p.bytesRead.toFloat() / p.totalBytes.toFloat() else 0f
                    val readMb = p.bytesRead / (1024 * 1024)
                    val totalMb = if (p.totalBytes > 0L) p.totalBytes / (1024 * 1024) else distro.estimatedMb.toLong()
                    val speedMb = String.format(java.util.Locale.US, "%.2f", p.speedBps / (1024.0 * 1024.0))
                    emit(
                        idx = 1,
                        progress = 0.08f + frac * 0.30f,
                        headline = "Downloading ${distro.name} ($readMb / $totalMb MB)",
                        sub = "${speedMb} MB/s" + (p.etaSec?.let { " • ETA ${it}s" } ?: ""),
                        bytes = p.bytesRead,
                        total = p.totalBytes,
                        speed = p.speedBps,
                        eta = p.etaSec
                    )
                }
                dl.getOrThrow()
                check(RootFsExtractor.isValidArchiveHeader(archiveFile)) {
                    "Downloaded file is not a valid gzip/xz archive: ${archiveFile.name}"
                }
                logLine("OK", "Archive verified (${archiveFile.length() / (1024 * 1024)} MB)")
            }

            // Step 2: Real Commons Compress extraction
            if (startFromStep <= 2) {
                coroutineContext.ensureActive()
                if (rootDir.exists() && startFromStep <= 2) {
                    emit(2, 0.40f, "Cleaning previous RootFS directory...", rootDir.name)
                    rootDir.deleteRecursively()
                }
                rootDir.mkdirs()
                logLine("SYS", "Extracting ${archiveFile.name} into ${rootDir.absolutePath}")
                val extRes = RootFsExtractor.extract(archiveFile, rootDir) { count, entryName ->
                    val p = (0.40f + (count.coerceAtMost(12000) / 12000f) * 0.16f)
                    emit(2, p, "Extracting RootFS ($count entries)...", entryName.takeLast(52))
                }
                val extractedCount = extRes.getOrThrow()
                logLine("OK", "Extracted $extractedCount archive entries cleanly")
            }

            // Step 3: DNS, hosts & workspace layout
            if (startFromStep <= 3) {
                coroutineContext.ensureActive()
                emit(3, 0.57f, "Configuring DNS, hosts & directories...", distro.id)
                val etc = File(rootDir, "etc").apply { mkdirs() }
                File(etc, "resolv.conf").writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n")
                File(etc, "hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
                File(rootDir, "workspace").mkdirs()
                File(donzyxConfigDir, "env.sh").writeText(
                    "export DONZYX_DEVICE_ID=\"$deviceId\"\n" +
                        "export DONZYX_DISTRO=\"${distro.id}\"\n" +
                        "export PATH=\"/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin\"\n"
                )
                logLine("CFG", "Wrote /etc/resolv.conf, /etc/hosts and env.sh")
            }

            // Step 4: Verify PRoot /bin/sh actually executes uname -m
            if (startFromStep <= 4) {
                coroutineContext.ensureActive()
                emit(4, 0.60f, "Verifying PRoot container boot...", "/bin/sh -c 'uname -m'")
                val unameOut = StringBuilder()
                val exit = execStreaming(distro.id, "uname -m", workingDirInGuest = "/") { line ->
                    unameOut.appendLine(line)
                    logLine("SYS", line)
                    emit(4, 0.62f, "PRoot boot check...", line.take(64))
                }
                check(exit == 0) {
                    "PRoot failed to boot /bin/sh (exit=$exit). Output: ${unameOut.toString().trim()}"
                }
                logLine("OK", "PRoot container booted successfully (${unameOut.toString().trim()})")
            }

            // Step 5: Fast real package manager update + adaptive toolchain install (ALWAYS includes python3 + gcc/g++ + make!)
            if (startFromStep <= 5) {
                coroutineContext.ensureActive()
                val profileLabel = if (lowRam) "Core Compiler Profile (≤4 GB RAM)" else "Full Toolchain Profile"
                val installCmd = if (distro.libc == "musl") {
                    val pkgs = if (lowRam) {
                        "bash curl git ca-certificates python3 py3-pip gcc g++ musl-dev make php82 sqlite"
                    } else {
                        "bash curl git ca-certificates python3 py3-pip gcc g++ musl-dev make cmake nodejs npm php82 php82-sqlite3 sqlite"
                    }
                    "apk update && apk add --no-cache $pkgs"
                } else {
                    val aptOpts = "-o Acquire::Retries=3 -o Acquire::http::Timeout=20 -o Acquire::https::Timeout=20 " +
                        "-o Acquire::Languages=none -o APT::Install-Recommends=false -o APT::Install-Suggests=false " +
                        "-o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold"
                    val pkgs = if (lowRam) {
                        "curl git ca-certificates python3 python3-pip python3-venv gcc g++ libc6-dev make php-cli sqlite3"
                    } else {
                        "curl git ca-certificates python3 python3-pip python3-venv gcc g++ libc6-dev make cmake nodejs npm php-cli php-sqlite3 sqlite3"
                    }
                    "export DEBIAN_FRONTEND=noninteractive; " +
                        "dpkg --configure -a || true; " +
                        "apt-get $aptOpts update && " +
                        "apt-get $aptOpts install -y --no-install-recommends $pkgs && " +
                        "apt-get clean && rm -rf /var/lib/apt/lists/*"
                }
                emit(5, 0.65f, "Installing core runtimes ($profileLabel)...", "Skips bloat & translations for faster setup.")
                logLine("APT", "Profile=$profileLabel | Executing optimized install")
                var linesSeen = 0
                var exit = execStreaming(distro.id, installCmd, workingDirInGuest = "/root") { line ->
                    linesSeen++
                    logLine("APT", line)
                    val p = (0.65f + (linesSeen.coerceAtMost(450) / 450f) * 0.27f)
                    emit(5, p, "Installing packages ($linesSeen lines)...", line.take(68))
                }
                if (exit != 0) {
                    // Automatic 1-shot self-healing retry (fixes transient network drops & dpkg locks)
                    coroutineContext.ensureActive()
                    logLine("APT", "First attempt exited with $exit — running self-healing recovery & retry...")
                    emit(5, 0.72f, "Recovering & retrying package install...", "Auto-fixing locks and interrupted packages")
                    val repairCmd = if (distro.libc == "musl") {
                        "apk fix || true; $installCmd"
                    } else {
                        "rm -f /var/lib/dpkg/lock* /var/cache/apt/archives/lock /var/lib/apt/lists/lock || true; " +
                            "dpkg --configure -a || true; $installCmd"
                    }
                    exit = execStreaming(distro.id, repairCmd, workingDirInGuest = "/root") { line ->
                        linesSeen++
                        logLine("APT", line)
                        val p = (0.72f + (linesSeen.coerceAtMost(500) / 500f) * 0.20f)
                        emit(5, p, "Retrying install ($linesSeen lines)...", line.take(68))
                    }
                }
                check(exit == 0) {
                    "Package installation failed (exit=$exit). Check View Logs for exact apt/apk output."
                }
                logLine("OK", "Core package installation succeeded ($profileLabel)")
            }

            // Step 6: Workspace folders & device binding
            if (startFromStep <= 6) {
                coroutineContext.ensureActive()
                emit(6, 0.93f, "Configuring workspace directories...", deviceId)
                File(donzyxConfigDir, "device_binding.txt").writeText("device_id=$deviceId\ndistro=${distro.id}\nprofile=${if (lowRam) "lite" else "full"}\n")
                execStreaming(distro.id, "mkdir -p /root/.donzyx/mcp /root/.donzyx/skills /root/.donzyx/plugins /root/local_ai_models /root/build_outputs /workspace/projects", "/") {
                    logLine("CFG", it)
                }
            }

            // Step 7: Real verification gate (always verifies python3, g++, php, git & loopback)
            coroutineContext.ensureActive()
            emit(7, 0.96f, "Running real toolchain verification gate...", "python3, g++, php, git, loopback")
            val verifyCmd = if (lowRam) {
                "set -e; uname -m; python3 --version; g++ --version | head -n 1; (php -v || php82 -v) | head -n 1; git --version"
            } else {
                "set -e; uname -m; python3 --version; gcc --version | head -n 1; g++ --version | head -n 1; node -v; (php -v || php82 -v) | head -n 1; git --version"
            }
            val exit = execStreaming(distro.id, verifyCmd, "/") { line ->
                logLine("OK", line)
            }
            check(exit == 0) {
                "Verification gate failed (exit=$exit). One or more core toolchains did not execute inside PRoot."
            }

            // Loopback bind check
            ServerSocket().use { ss ->
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("127.0.0.1", 0))
            }
            File(rootDir, ".donzyx_verified").writeText("verified=true\ndevice_id=$deviceId\ndistro=${distro.id}\nprofile=${if (lowRam) "lite" else "full"}\n")
            logLine("OK", "All verification checks passed for ${distro.name}")
            emit(
                7,
                1.0f,
                "Environment Verified & Ready",
                if (lowRam) "Lite toolchain ready for low-RAM device (${distro.name})" else "All toolchains passed inside PRoot (${distro.name})",
                done = true
            )
        }

        DonzyxForegroundService.stop(context)
        result.onFailure { err ->
            val rawMsg = err.message ?: "Unknown bootstrap failure"
            val statNow = runCatching { StatFs(context.filesDir.absolutePath).availableBytes / (1024L * 1024L) }.getOrDefault(0L)
            val ramNow = runCatching { getTotalRamMb() }.getOrDefault(0L)
            val diagnosed = diagnoseError(currentStep, rawMsg, statNow, ramNow)
            logLine("ERR", "Bootstrap failed at step ${currentStep + 1}: $rawMsg")
            emit(
                idx = currentStep,
                progress = steps.count { it.completed }.toFloat() / steps.size,
                headline = "Installation Failed",
                sub = "Step ${currentStep + 1}: ${steps[currentStep].title}",
                failed = true,
                error = diagnosed
            )
        }
        result
    }

    private fun diagnoseError(stepIndex: Int, raw: String, freeMb: Long, totalRamMb: Long): String {
        val lower = raw.lowercase()
        val advice = when {
            lower.contains("enospc") || lower.contains("no space left") || lower.contains("insufficient free storage") ->
                "What to do: Free up storage (currently ${freeMb} MB free), clear cache or unused apps, then tap Retry Step."
            lower.contains("killed") || lower.contains("137") || lower.contains("out of memory") || lower.contains("cannot allocate") ->
                "What to do: Low memory detected (${totalRamMb} MB RAM). Close background apps, disable battery saver, and tap Retry Step."
            lower.contains("resolving") || lower.contains("timeout") || lower.contains("unable to locate") || lower.contains("network") || lower.contains("failed to fetch") || lower.contains("unknown host") ->
                "What to do: Check Wi-Fi/mobile data, turn off VPN or Private DNS temporarily, wait a few seconds, then tap Retry Step."
            lower.contains("sha-256") || lower.contains("not a valid gzip") || lower.contains("corrupt") || lower.contains("unexpected end") ->
                "What to do: Archive download was incomplete/corrupted. Tap Retry Step to resume cleanly or restart from Step 2."
            lower.contains("dpkg") || lower.contains("lock") ->
                "What to do: Package manager was interrupted. Tap Retry Step — Donzyx IDE will auto-repair locks and continue."
            lower.contains("permission denied") || lower.contains("seccomp") || lower.contains("sigsys") || lower.contains("exit=255") ->
                "What to do: Android restricted PRoot execution. Set Battery usage to Unrestricted for Donzyx IDE in Settings and retry (Android 12–15 may need Phantom Process Killer disabled via ADB)."
            stepIndex == 0 && lower.contains("native libraries missing") ->
                "What to do: Reinstall the latest Donzyx IDE APK from the web panel so native PRoot libraries are extracted cleanly."
            else ->
                "What to do: Tap View Logs to inspect the exact output, verify internet & storage (${freeMb} MB free), then tap Retry Step."
        }
        return "$raw\n\n$advice"
    }

    suspend fun execCapture(
        distroId: String,
        command: String,
        workingDirInGuest: String = "/workspace/projects",
        maxLines: Int = 200
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val lines = mutableListOf<String>()
        val exit = execStreaming(distroId, command, workingDirInGuest) { line ->
            if (lines.size < maxLines) lines.add(line)
        }
        exit to lines.joinToString("\n")
    }

    fun hostToGuestDir(hostDir: File): String {
        val projRel = runCatching {
            hostDir.canonicalFile.relativeTo(projectsDir.canonicalFile).path.replace('\\', '/')
        }.getOrNull()
        if (projRel != null && !projRel.startsWith("..")) {
            return if (projRel.isEmpty() || projRel == ".") "/workspace/projects" else "/workspace/projects/$projRel"
        }
        val wsRel = runCatching {
            hostDir.canonicalFile.relativeTo(workspaceRoot.canonicalFile).path.replace('\\', '/')
        }.getOrDefault("projects")
        return when {
            wsRel.isEmpty() || wsRel == "." -> "/workspace"
            wsRel.startsWith("..") -> "/workspace/projects"
            else -> "/workspace/$wsRel"
        }
    }

    suspend fun execStreaming(
        distroId: String,
        command: String,
        workingDirInGuest: String = "/workspace/projects",
        onLine: (String) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val process = buildPRootProcess(distroId, command, workingDirInGuest).start()
        try {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    onLine(line)
                }
            }
            process.waitFor()
        } catch (e: Exception) {
            runCatching { process.destroyForcibly() }
            throw e
        }
    }

    companion object {
        val PHANTOM_KILLER_ADB_FIX = """
            adb shell "/system/bin/device_config set_sync_disabled_for_tests persistent"
            adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"
            adb shell settings put global settings_enable_monitor_phantom_procs false
        """.trimIndent()
    }
}

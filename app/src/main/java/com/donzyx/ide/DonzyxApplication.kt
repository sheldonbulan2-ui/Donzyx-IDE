package com.donzyx.ide

import android.app.Application
import androidx.compose.runtime.staticCompositionLocalOf
import com.donzyx.ide.core.security.SecretRedactor
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer not provided")
}

class DonzyxApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        container = AppContainer(this)
    }

    private fun installCrashLogger() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val logsDir = File(filesDir, "logs").apply { mkdirs() }
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val sanitized = SecretRedactor.redact(sw.toString())
                File(logsDir, "crash_latest.log").writeText(
                    "=== CRASH ${Date()} | Thread: ${thread.name} | API ${android.os.Build.VERSION.SDK_INT} ===\n$sanitized\n"
                )
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }
}

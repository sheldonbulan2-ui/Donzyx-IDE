package com.donzyx.ide.core.logging

import androidx.compose.runtime.Immutable
import com.donzyx.ide.core.security.SecretRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class LogLevel(val tag: String) {
    DEBUG("DBG"),
    INFO("INFO"),
    WARNING("WARN"),
    ERROR("ERR"),
    FATAL("FATAL")
}

@Immutable
data class LogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val category: String,
    val message: String
) {
    fun formatLine(): String = "[$timestamp] [${category}] [${level.tag}] $message"
}

/**
 * Centralized structured logger with mandatory [SecretRedactor] filtering,
 * bounded in-memory ring buffer for live UI tails, and rolling log file output.
 */
object DonzyxLogger {
    private const val MAX_ENTRIES = 1200
    private const val MAX_LOG_FILE_BYTES = 2L * 1024L * 1024L // 2 MB

    private val idGen = AtomicLong(1L)
    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss", Locale.US) }
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    @Volatile
    private var logFile: File? = null

    fun init(logsDir: File) {
        runCatching {
            if (!logsDir.exists()) logsDir.mkdirs()
            val file = File(logsDir, "donzyx_runtime.log")
            if (file.exists() && file.length() > MAX_LOG_FILE_BYTES) {
                val backup = File(logsDir, "donzyx_runtime.prev.log")
                if (backup.exists()) backup.delete()
                file.renameTo(backup)
            }
            logFile = file
        }
    }

    fun debug(category: String, message: String) = log(LogLevel.DEBUG, category, message)
    fun info(category: String, message: String) = log(LogLevel.INFO, category, message)
    fun warn(category: String, message: String) = log(LogLevel.WARNING, category, message)
    fun error(category: String, message: String, throwable: Throwable? = null) {
        val full = if (throwable != null) "$message (${throwable.javaClass.simpleName}: ${throwable.message})" else message
        log(LogLevel.ERROR, category, full)
    }

    fun fatal(category: String, message: String, throwable: Throwable? = null) {
        val full = if (throwable != null) "$message (${throwable.javaClass.simpleName}: ${throwable.message})" else message
        log(LogLevel.FATAL, category, full)
    }

    fun log(level: LogLevel, category: String, rawMessage: String) {
        val safeMessage = SecretRedactor.redact(rawMessage)
        val ts = timeFormat.get()?.format(Date()) ?: "00:00:00"
        val entry = LogEntry(
            id = idGen.getAndIncrement(),
            timestamp = ts,
            level = level,
            category = category.take(6).uppercase(Locale.US),
            message = safeMessage
        )
        synchronized(this) {
            val current = _entries.value
            _entries.value = if (current.size >= MAX_ENTRIES) {
                current.drop(current.size - MAX_ENTRIES + 1) + entry
            } else {
                current + entry
            }
            runCatching {
                logFile?.appendText(entry.formatLine() + "\n")
            }
        }
    }

    fun clear() {
        synchronized(this) {
            _entries.value = emptyList()
        }
    }

    fun exportText(): String = _entries.value.joinToString("\n") { it.formatLine() }
}

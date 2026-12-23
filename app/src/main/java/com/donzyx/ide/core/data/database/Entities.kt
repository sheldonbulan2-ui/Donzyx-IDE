package com.donzyx.ide.core.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ProjectStack(val label: String, val badge: String) {
    WEB("Full Web", "Web"),
    APK("Android APK", "APK"),
    PYTHON("Python", "Python"),
    CPP("C++ Native", "C++")
}

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val stack: String, // WEB | APK | PYTHON | CPP
    val template: String,
    val rootPath: String,
    val entryFile: String,
    val port: Int = 8080,
    val packageId: String = "",
    val language: String = "",
    val cppStandard: String = "C++20",
    val buildSystem: String = "",
    val statusText: String = "Idle",
    val fileCount: Int = 0,
    val lastOpenedMs: Long = System.currentTimeMillis(),
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_threads")
data class ChatThreadEntity(
    @PrimaryKey val id: String,
    val title: String,
    val projectId: String? = null,
    val modelId: String = "",
    val archived: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val threadId: String,
    val role: String, // user | assistant | system
    val content: String,
    val thinking: String = "",
    val generatedFilesCsv: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_steps")
data class AgentStepEntity(
    @PrimaryKey val id: String,
    val threadId: String,
    val orderIndex: Int,
    val title: String,
    val status: String, // PENDING | RUNNING | DONE | FAILED
    val detail: String = ""
)

@Entity(tableName = "diff_snapshots")
data class DiffSnapshotEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val filePath: String,
    val originalContent: String,
    val proposedContent: String,
    val status: String, // PENDING | APPLIED | REJECTED | REVERTED
    val summary: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "mcp_servers")
data class McpServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val transport: String, // LOCAL_STDIO | OPENCODE_CLI | REMOTE_SSE | HTTP
    val badge: String,
    val endpoint: String,
    val toolsCsv: String,
    val enabled: Boolean = false,
    val connected: Boolean = false,
    val authRequired: Boolean = false,
    val lastStatus: String = "Not Connected"
)

@Entity(tableName = "skills")
data class SkillEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val description: String,
    val version: String,
    val author: String,
    val enabled: Boolean = true,
    val isCustom: Boolean = false,
    val instructions: String = ""
)

@Entity(tableName = "plugins")
data class PluginEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val description: String,
    val version: String,
    val author: String,
    val enabled: Boolean = true,
    val installed: Boolean = true
)

@Entity(tableName = "build_history")
data class BuildHistoryEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val target: String,
    val status: String, // SUCCESS | FAILED | CANCELLED
    val exitCode: Int,
    val durationMs: Long,
    val outputPath: String = "",
    val logSummary: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "install_log_entries")
data class InstallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: String,
    val tag: String,
    val message: String
)

@Entity(tableName = "custom_api_providers")
data class CustomApiProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val modelId: String,
    val protocol: String = "OPENAI_COMPAT", // OPENAI_COMPAT | ANTHROPIC | OLLAMA
    val enabled: Boolean = true,
    val lastTestStatus: String = "Not Tested"
)

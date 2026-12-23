package com.donzyx.ide.core.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProjectEntity::class,
        ChatThreadEntity::class,
        ChatMessageEntity::class,
        AgentStepEntity::class,
        DiffSnapshotEntity::class,
        McpServerEntity::class,
        SkillEntity::class,
        PluginEntity::class,
        BuildHistoryEntity::class,
        InstallLogEntity::class,
        CustomApiProviderEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun chatDao(): ChatDao
    abstract fun agentStepDao(): AgentStepDao
    abstract fun diffSnapshotDao(): DiffSnapshotDao
    abstract fun mcpServerDao(): McpServerDao
    abstract fun skillDao(): SkillDao
    abstract fun pluginDao(): PluginDao
    abstract fun buildHistoryDao(): BuildHistoryDao
    abstract fun installLogDao(): InstallLogDao
    abstract fun customApiProviderDao(): CustomApiProviderDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_threads ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "donzyx.db"
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration()
                .build()
                .also { INSTANCE = it }
        }

        val defaultMcpServers = listOf(
            McpServerEntity(
                id = "filesystem-mcp-server",
                name = "filesystem-mcp-server",
                transport = "LOCAL_STDIO",
                badge = "Read/Write",
                endpoint = "builtin://workspace-sandbox",
                toolsCsv = "list_directory,read_file,write_file,replace_in_file,grep_search",
                enabled = true,
                connected = true,
                authRequired = false,
                lastStatus = "Built-in Sandbox Ready"
            ),
            McpServerEntity(
                id = "sqlite-database-mcp",
                name = "sqlite-database-mcp",
                transport = "LOCAL_STDIO",
                badge = "Query",
                endpoint = "builtin://sqlite-engine",
                toolsCsv = "execute_query,describe_tables,list_schemas",
                enabled = true,
                connected = true,
                authRequired = false,
                lastStatus = "Built-in SQLite Ready"
            ),
            McpServerEntity(
                id = "git-tools-mcp",
                name = "git-tools-mcp",
                transport = "OPENCODE_CLI",
                badge = "Version Control",
                endpoint = "opencode://git-tools",
                toolsCsv = "git_status,git_commit,git_diff,git_log",
                enabled = false,
                connected = false,
                authRequired = false,
                lastStatus = "Requires PRoot Git / OpenCode"
            ),
            McpServerEntity(
                id = "github-api-mcp",
                name = "github-api-mcp",
                transport = "REMOTE_SSE",
                badge = "Auth Required",
                endpoint = "https://api.githubcopilot.com/mcp/",
                toolsCsv = "search_repositories,create_issue,get_file_contents",
                enabled = false,
                connected = false,
                authRequired = true,
                lastStatus = "Not Configured — Add GitHub PAT"
            )
        )

        val defaultPlugins = listOf(
            PluginEntity(
                id = "cpp-native-toolchain",
                name = "C++ Native Toolchain",
                category = "Compiler Pack",
                description = "GCC 13, G++, CMake build integration, and GDB debugger bridge.",
                version = "v1.4.0",
                author = "Donzyx Team",
                enabled = true,
                installed = true
            ),
            PluginEntity(
                id = "python-dev-kit",
                name = "Python Developer Kit",
                category = "Language Pack",
                description = "Python 3.11+ interpreter, pip manager, and isolated virtualenv workflows.",
                version = "v2.1.2",
                author = "Donzyx Team",
                enabled = true,
                installed = true
            ),
            PluginEntity(
                id = "full-web-stack",
                name = "Full Web Stack (PHP & Node)",
                category = "Server Pack",
                description = "Local HTTP preview, PHP 8.2/SQLite runner, and Node.js/Vite bridge.",
                version = "v2.3.5",
                author = "Donzyx Team",
                enabled = true,
                installed = true
            ),
            PluginEntity(
                id = "android-build-assistant",
                name = "Android Build Assistant",
                category = "Build Tool",
                description = "Gradle task runner, AAPT2 packaging checklist, and FileProvider installer.",
                version = "v1.8.2",
                author = "Donzyx Team",
                enabled = true,
                installed = true
            )
        )

        val defaultSkills = listOf(
            SkillEntity(
                id = "skill-kotlin-compose",
                name = "Kotlin & Compose Architect",
                category = "Android",
                description = "Clean Architecture, Material 3 tokens, StateFlow, and Compose performance guidance.",
                version = "v1.0.0",
                author = "Donzyx Team",
                enabled = true,
                instructions = "Prefer immutable state, Material 3 design tokens, Dispatchers.IO for I/O, and explicit error states."
            ),
            SkillEntity(
                id = "skill-php-sqlite-secure",
                name = "Secure PHP & SQLite Builder",
                category = "Full Web",
                description = "Parameterized PDO SQLite queries, XSS escaping, and responsive mobile-first layouts.",
                version = "v1.0.0",
                author = "Donzyx Team",
                enabled = true,
                instructions = "Always use prepared statements with PDO SQLite and escape HTML output via htmlspecialchars."
            ),
            SkillEntity(
                id = "skill-cpp20-modern",
                name = "Modern C++20 & CMake",
                category = "C++ Native",
                description = "RAII, smart pointers, warnings-as-clean CMakeLists, and safe bounds checking.",
                version = "v1.0.0",
                author = "Donzyx Team",
                enabled = true,
                instructions = "Target C++20 with -Wall -Wextra, avoid raw owning pointers, and provide clean CMake targets."
            )
        )
    }
}

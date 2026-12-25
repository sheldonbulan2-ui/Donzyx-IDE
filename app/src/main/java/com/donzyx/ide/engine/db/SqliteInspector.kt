package com.donzyx.ide.engine.db

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File

data class SqlResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val message: String? = null
)

data class SqlColumnSchema(
    val cid: Int,
    val name: String,
    val type: String,
    val notNull: Boolean,
    val defaultValue: String?,
    val primaryKey: Boolean
)

/**
 * Full-featured on-device SQLite Studio engine:
 * - Auto-discovers .db / .sqlite / .sqlite3 files inside the active project folder
 * - Creates new SQLite database files on disk
 * - Lists tables, inspects table schemas (PRAGMA table_info), and executes read/write/DDL SQL safely
 * - Handles BLOB columns without crashing (hex preview) and exports query results to RFC-4180 CSV
 */
object SqliteInspector {

    private val dbExtensions = setOf("db", "sqlite", "sqlite3", "db3")
    private val ignoredDirs = setOf(".git", "node_modules", "build", ".gradle", ".venv", "__pycache__")

    fun discoverDatabaseFiles(projectDir: File?, ideInternalDb: File? = null): List<File> {
        val found = LinkedHashSet<File>()
        if (projectDir != null && projectDir.exists() && projectDir.isDirectory) {
            runCatching {
                projectDir.walkTopDown()
                    .maxDepth(4)
                    .onEnter { dir -> dir == projectDir || dir.name !in ignoredDirs }
                    .filter { f ->
                        f.isFile && (f.extension.lowercase() in dbExtensions || isSqliteMagicHeader(f))
                    }
                    .sortedBy { it.name.lowercase() }
                    .forEach { found.add(it) }
            }
        }
        if (ideInternalDb != null && ideInternalDb.exists()) {
            found.add(ideInternalDb)
        }
        return found.toList()
    }

    private fun isSqliteMagicHeader(file: File): Boolean {
        if (file.length() < 16L) return false
        return runCatching {
            val header = ByteArray(15)
            file.inputStream().use { it.read(header) }
            String(header, Charsets.US_ASCII) == "SQLite format 3"
        }.getOrDefault(false)
    }

    fun createDatabase(targetFile: File, seedStarterTable: Boolean = true): Result<File> = runCatching {
        targetFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(targetFile, null).use { db ->
            if (seedStarterTable) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS notes (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                        "title TEXT NOT NULL, " +
                        "created_at TEXT DEFAULT CURRENT_TIMESTAMP);"
                )
            }
        }
        targetFile
    }

    fun listTables(dbFile: File): Result<List<String>> = runCatching {
        check(dbFile.exists()) { "Database file not found: ${dbFile.name}" }
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val tables = mutableListOf<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type IN ('table','view') AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata' ORDER BY name",
                null
            ).use { c ->
                while (c.moveToNext()) tables.add(c.getString(0))
            }
            tables
        }
    }

    fun inspectTableSchema(dbFile: File, tableName: String): Result<List<SqlColumnSchema>> = runCatching {
        check(dbFile.exists()) { "Database file not found" }
        val safeTable = quoteIdentifier(tableName)
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val cols = mutableListOf<SqlColumnSchema>()
            db.rawQuery("PRAGMA table_info($safeTable)", null).use { c ->
                while (c.moveToNext()) {
                    cols.add(
                        SqlColumnSchema(
                            cid = c.getInt(0),
                            name = c.getString(1).orEmpty(),
                            type = c.getString(2).orEmpty().ifBlank { "ANY" },
                            notNull = c.getInt(3) != 0,
                            defaultValue = if (c.isNull(4)) null else c.getString(4),
                            primaryKey = c.getInt(5) != 0
                        )
                    )
                }
            }
            cols
        }
    }

    fun executeQuery(dbFile: File, sql: String, limit: Int = 200): Result<SqlResult> = runCatching {
        check(dbFile.exists()) { "Database file not found: ${dbFile.name}" }
        val trimmed = sql.trim()
        require(trimmed.isNotEmpty()) { "Enter an SQL statement to execute." }
        val upper = trimmed.uppercase()
        val isRead = upper.startsWith("SELECT") ||
            upper.startsWith("PRAGMA") ||
            upper.startsWith("WITH") ||
            upper.startsWith("EXPLAIN")

        val flags = if (isRead) SQLiteDatabase.OPEN_READONLY else SQLiteDatabase.OPEN_READWRITE
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, flags).use { db ->
            if (isRead) {
                db.rawQuery(trimmed, null).use { c ->
                    val cols = c.columnNames.toList()
                    val rows = mutableListOf<List<String>>()
                    var count = 0
                    while (c.moveToNext() && count < limit) {
                        rows.add((0 until c.columnCount).map { idx -> readCellSafe(c, idx) })
                        count++
                    }
                    SqlResult(cols, rows, "${rows.size} row(s) returned")
                }
            } else {
                val statements = splitSqlStatements(trimmed)
                db.beginTransaction()
                try {
                    for (stmt in statements) {
                        db.execSQL(stmt)
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                SqlResult(emptyList(), emptyList(), "Executed ${statements.size} statement(s) successfully.")
            }
        }
    }

    private fun readCellSafe(c: Cursor, idx: Int): String {
        return when (c.getType(idx)) {
            Cursor.FIELD_TYPE_NULL -> "NULL"
            Cursor.FIELD_TYPE_INTEGER -> c.getLong(idx).toString()
            Cursor.FIELD_TYPE_FLOAT -> c.getDouble(idx).toString()
            Cursor.FIELD_TYPE_BLOB -> {
                val bytes = c.getBlob(idx) ?: ByteArray(0)
                val preview = bytes.take(12).joinToString("") { "%02x".format(it) }
                "<BLOB ${bytes.size}B: 0x$preview${if (bytes.size > 12) "..." else ""}>"
            }
            else -> c.getString(idx).orEmpty()
        }
    }

    fun splitSqlStatements(sql: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < sql.length) {
            val ch = sql[i]
            when {
                ch == '\'' && !inDouble -> {
                    current.append(ch)
                    if (inSingle && i + 1 < sql.length && sql[i + 1] == '\'') {
                        current.append('\'')
                        i++
                    } else {
                        inSingle = !inSingle
                    }
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                    current.append(ch)
                }
                ch == ';' && !inSingle && !inDouble -> {
                    val stmt = current.toString().trim()
                    if (stmt.isNotEmpty()) result.add(stmt)
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
            i++
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) result.add(tail)
        return result
    }

    fun quoteIdentifier(identifier: String): String =
        "\"" + identifier.replace("\"", "\"\"") + "\""

    fun exportToCsv(result: SqlResult): String {
        if (result.columns.isEmpty()) return ""
        fun esc(cell: String): String {
            return if (cell.contains(',') || cell.contains('"') || cell.contains('\n') || cell.contains('\r')) {
                "\"" + cell.replace("\"", "\"\"") + "\""
            } else cell
        }
        return buildString {
            appendLine(result.columns.joinToString(",") { esc(it) })
            result.rows.forEach { row ->
                appendLine(row.joinToString(",") { esc(it) })
            }
        }
    }
}

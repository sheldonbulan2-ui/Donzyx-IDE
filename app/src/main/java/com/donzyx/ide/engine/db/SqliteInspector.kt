package com.donzyx.ide.engine.db

import android.database.sqlite.SQLiteDatabase
import java.io.File

data class SqlResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val message: String? = null
)

/**
 * Lightweight on-device SQLite inspector and query runner for Screen 34.
 */
object SqliteInspector {

    fun listTables(dbFile: File): Result<List<String>> = runCatching {
        check(dbFile.exists()) { "Database file not found: ${dbFile.name}" }
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val tables = mutableListOf<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
                null
            ).use { c ->
                while (c.moveToNext()) tables.add(c.getString(0))
            }
            tables
        }
    }

    fun executeQuery(dbFile: File, sql: String, limit: Int = 100): Result<SqlResult> = runCatching {
        check(dbFile.exists()) { "Database file not found" }
        val trimmed = sql.trim()
        require(trimmed.isNotEmpty()) { "SQL query is empty" }
        val isRead = trimmed.startsWith("SELECT", true) || trimmed.startsWith("PRAGMA", true) || trimmed.startsWith("WITH", true)
        val flags = if (isRead) SQLiteDatabase.OPEN_READONLY else SQLiteDatabase.OPEN_READWRITE
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, flags).use { db ->
            if (isRead) {
                db.rawQuery(trimmed, null).use { c ->
                    val cols = c.columnNames.toList()
                    val rows = mutableListOf<List<String>>()
                    var count = 0
                    while (c.moveToNext() && count < limit) {
                        rows.add((0 until c.columnCount).map { idx ->
                            if (c.isNull(idx)) "NULL" else c.getString(idx).orEmpty()
                        })
                        count++
                    }
                    SqlResult(cols, rows, "${rows.size} row(s) returned")
                }
            } else {
                db.execSQL(trimmed)
                SqlResult(emptyList(), emptyList(), "Statement executed successfully.")
            }
        }
    }
}

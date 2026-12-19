package com.chatposter.db

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File

actual class DatabaseDriverFactory(
    private val dbFile: File = defaultDesktopDbFile(),
) {
    actual fun createDriver(): SqlDriver {
        dbFile.parentFile?.mkdirs()
        val existed = dbFile.exists() && dbFile.length() > 0L
        val driver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}")
        val schemaVersion = ChatPosterDatabase.Schema.version
        if (!existed) {
            ChatPosterDatabase.Schema.create(driver)
            driver.execute(null, "PRAGMA user_version = $schemaVersion", 0)
        } else {
            val currentVersion = queryUserVersion(driver)
            if (currentVersion < schemaVersion) {
                if (currentVersion == 0L) {
                    if (!hasColumn(driver, "recipients", "text_only")) {
                        ChatPosterDatabase.Schema.migrate(driver, 1L, schemaVersion)
                    }
                } else {
                    ChatPosterDatabase.Schema.migrate(driver, currentVersion, schemaVersion)
                }
                driver.execute(null, "PRAGMA user_version = $schemaVersion", 0)
            }
        }
        return driver
    }

    private fun queryUserVersion(driver: SqlDriver): Long =
        driver.executeQuery(
            identifier = null,
            sql = "PRAGMA user_version",
            mapper = { cursor ->
                val v = if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L
                QueryResult.Value(v)
            },
            parameters = 0,
        ).value

    private fun hasColumn(driver: SqlDriver, tableName: String, columnName: String): Boolean =
        driver.executeQuery(
            identifier = null,
            sql = "PRAGMA table_info($tableName)",
            mapper = { cursor ->
                var found = false
                while (cursor.next().value) {
                    if (cursor.getString(1)?.equals(columnName, ignoreCase = true) == true) {
                        found = true
                        break
                    }
                }
                QueryResult.Value(found)
            },
            parameters = 0,
        ).value

    companion object {
        fun defaultDesktopDbFile(): File {
            val home = System.getProperty("user.home")
            return File(home, ".chat-poster/chat_poster.db")
        }
    }
}

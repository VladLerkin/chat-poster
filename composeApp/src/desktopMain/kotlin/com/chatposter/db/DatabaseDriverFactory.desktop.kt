package com.chatposter.db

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
        if (!existed) {
            ChatPosterDatabase.Schema.create(driver)
        }
        return driver
    }

    companion object {
        fun defaultDesktopDbFile(): File {
            val home = System.getProperty("user.home")
            return File(home, ".chat-poster/chat_poster.db")
        }
    }
}

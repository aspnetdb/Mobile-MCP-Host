package com.mobilemcphost.shared.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.mobilemcphost.shared.db.AppDatabase

// Compiled on macOS hosts only (see shared/build.gradle.kts).
actual class DatabaseDriverFactory {
    actual fun createDriver(): SqlDriver =
        NativeSqliteDriver(AppDatabase.Schema, "mobile-mcp-host.db")
}

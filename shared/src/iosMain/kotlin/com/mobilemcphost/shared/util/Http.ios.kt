package com.mobilemcphost.shared.util

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin

// Compiled on macOS hosts only (see shared/build.gradle.kts).
actual fun createPlatformHttpClient(): HttpClient = HttpClient(Darwin) {
    expectSuccess = false
    engine {
        configureSession {
            timeoutIntervalForRequest = 600.0
            timeoutIntervalForResource = 600.0
        }
    }
}

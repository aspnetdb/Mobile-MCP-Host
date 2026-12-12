package com.mobilemcphost.shared.util

import io.ktor.client.HttpClient

/** Platform HttpClient with long read timeout (SSE streams stay open). */
expect fun createPlatformHttpClient(): HttpClient

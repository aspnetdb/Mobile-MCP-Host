package com.mobilemcphost.shared.util

import kotlinx.datetime.Clock
import kotlin.random.Random

private val HEX = "0123456789abcdef".toCharArray()

/** Random 128-bit hex id (UUID-like, without java.util in common code). */
fun randomId(): String {
    val bytes = Random.nextBytes(16)
    val sb = StringBuilder(32)
    for (b in bytes) {
        val v = b.toInt() and 0xFF
        sb.append(HEX[v shr 4])
        sb.append(HEX[v and 0x0F])
    }
    return sb.toString()
}

fun nowIso(): String = Clock.System.now().toString()

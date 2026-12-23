package com.example.wireguard

import java.util.UUID

enum class LogSeverity {
    INFO, WARNING, ERROR
}

enum class LogCategory {
    VPN, CONFIG, BACKEND, PERMISSION, SYSTEM
}

data class LogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val severity: LogSeverity,
    val category: LogCategory,
    val message: String
)

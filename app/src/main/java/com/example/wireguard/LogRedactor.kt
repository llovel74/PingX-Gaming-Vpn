package com.example.wireguard

/**
 * Ensures private keys, preshared keys, and raw 32-byte Base64 WireGuard key material
 * are never written to application logs or diagnostic exports.
 */
object LogRedactor {
    private val keyAssignmentRegex = Regex(
        pattern = "(?i)(privatekey|presharedkey)\\s*=\\s*[^\\s\\r\\n]+",
        option = RegexOption.IGNORE_CASE
    )
    private val base64KeyRegex = Regex("(?<![A-Za-z0-9+/=])[A-Za-z0-9+/]{43}=(?![A-Za-z0-9+/=])")

    fun redact(message: String): String {
        val step1 = keyAssignmentRegex.replace(message) { match ->
            "${match.groupValues[1]} = [REDACTED]"
        }
        return base64KeyRegex.replace(step1, "[REDACTED_KEY]")
    }
}

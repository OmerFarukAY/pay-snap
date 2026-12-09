package com.omerfarukay.paysnap.features.groups.domain

/**
 * Encodes and parses QR invite payloads (e.g. `paysnap://join?code=ABC123` or plain invite codes).
 */
object QrInvitePayload {

    private const val SCHEME_PREFIX = "paysnap://join?code="

    fun encode(inviteCode: String): String {
        val clean = InviteCodeGenerator.sanitize(inviteCode)
        return "$SCHEME_PREFIX$clean"
    }

    fun extractInviteCode(rawValue: String?): String? {
        val trimmed = rawValue?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        val candidate = when {
            trimmed.startsWith("paysnap://", ignoreCase = true) -> {
                val queryPart = trimmed.substringAfter("?", missingDelimiterValue = "")
                queryPart
                    .split("&")
                    .firstOrNull { it.startsWith("code=", ignoreCase = true) }
                    ?.substringAfter("=")
                    .orEmpty()
            }
            trimmed.contains("code=", ignoreCase = true) -> {
                trimmed
                    .substringAfter("code=", missingDelimiterValue = "")
                    .substringBefore("&")
            }
            else -> trimmed
        }

        val sanitized = InviteCodeGenerator.sanitize(candidate)
        return sanitized.takeIf { InviteCodeGenerator.isValidFormat(it) }
    }
}

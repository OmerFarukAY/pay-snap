package com.omerfarukay.paysnap.features.groups.domain

import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Encodes and parses QR / web invite payloads (e.g. `paysnap://join?code=ABC123`,
 * `https://denk.omerfarukay.com/join/DNK-7BDG6H`, or plain invite codes).
 */
object QrInvitePayload {

    private const val SCHEME_PREFIX = "paysnap://join?code="
    const val WEB_JOIN_BASE_URL = "https://denk.omerfarukay.com/join/"

    fun encode(inviteCode: String): String {
        val clean = InviteCodeGenerator.sanitize(inviteCode)
        return "$SCHEME_PREFIX$clean"
    }

    fun shareUrl(inviteCode: String): String {
        val clean = InviteCodeGenerator.sanitize(inviteCode)
        return "$WEB_JOIN_BASE_URL$clean"
    }

    fun extractInviteCode(rawValue: String?): String? {
        val trimmed = rawValue?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        val withoutFragment = trimmed.substringBefore("#")
        val rawCandidate = when {
            withoutFragment.startsWith("paysnap://", ignoreCase = true) -> {
                val queryPart = withoutFragment.substringAfter("?", missingDelimiterValue = "")
                queryPart
                    .split("&")
                    .firstOrNull { it.startsWith("code=", ignoreCase = true) }
                    ?.substringAfter("=")
                    .orEmpty()
            }
            else -> {
                val codeIdx = withoutFragment.indexOf("code=", ignoreCase = true)
                if (codeIdx >= 0) {
                    withoutFragment
                        .substring(codeIdx + 5)
                        .substringBefore("&")
                } else {
                    val withoutQuery = withoutFragment.substringBefore("?")
                    val joinMatch = Regex("""/join/([^/]+)/?$""", RegexOption.IGNORE_CASE).find(withoutQuery)
                    joinMatch?.groupValues?.get(1) ?: withoutQuery
                }
            }
        }

        val decoded = runCatching {
            URLDecoder.decode(rawCandidate, StandardCharsets.UTF_8.name())
        }.getOrDefault(rawCandidate)

        val sanitized = InviteCodeGenerator.sanitize(decoded)
        return sanitized.takeIf { InviteCodeGenerator.isValidFormat(it) }
    }
}

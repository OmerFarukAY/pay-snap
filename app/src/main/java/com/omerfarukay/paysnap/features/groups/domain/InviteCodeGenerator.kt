package com.omerfarukay.paysnap.features.groups.domain

import java.security.SecureRandom
import java.util.Locale

/**
 * Helper for generating and sanitizing high-entropy human-friendly invite codes.
 * Uses an unambiguous 30-char alphabet (30^6 = 729M combinations).
 * Exact 1:1 port of lib/features/groups/domain/invite_code_generator.dart.
 */
object InviteCodeGenerator {
    private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    private val random = SecureRandom()
    private val validRegex = Regex("^DNK-[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{4,6}$")

    fun generate(): String {
        val sb = StringBuilder("DNK-")
        repeat(6) {
            sb.append(ALPHABET[random.nextInt(ALPHABET.length)])
        }
        return sb.toString()
    }

    fun sanitize(input: String): String {
        val trimmedUpper = input.trim().uppercase(Locale.ROOT)
        if (trimmedUpper.isEmpty()) return ""
        val hasExplicitPrefix = trimmedUpper.startsWith("DNK-") || trimmedUpper.startsWith("DNK ")
        var clean = trimmedUpper.replace(" ", "").replace("-", "")
        if (clean == "DNK") return ""
        if (hasExplicitPrefix || (clean.startsWith("DNK") && clean.length > 6)) {
            clean = clean.substring(3)
        }
        return if (clean.isNotEmpty()) "DNK-$clean" else ""
    }

    fun isValidFormat(code: String): Boolean {
        val clean = sanitize(code)
        return validRegex.matches(clean)
    }
}

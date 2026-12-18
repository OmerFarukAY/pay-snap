package com.omerfarukay.paysnap.features.receipts.domain.ai

import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptTextTokenizer
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

/**
 * Gemini'den dönen yapılandırılmış JSON yanıtını inceleyen ve doğrulayan saf Kotlin ayrıştırıcı.
 * Kontrolsüz hiçbir girdi kabul edilmez; tüm finansal ve metinsel alanlar yerel kurallara göre teyit edilir.
 */
object AiResultParser {

    private const val MAX_STRING_LENGTH = 100
    private const val MAX_ITEMS = 200
    private const val MAX_PRICE_KURUS = 100_000_000L // 1.000.000,00 ₺ tavan sınır (reddetme)
    private const val MAX_REASONABLE_ITEM_PRICE_KURUS = 100_000_00L // 100.000,00 ₺ üzeri şüpheli

    private val PLACEHOLDER_KEYWORDS = setOf(
        "BELIRSIZ", "OKUNAMADI", "BILINMIYOR", "TANIMSIZ", "SILIK", "UNKNOWN", "UNREADABLE"
    )

    private data class CandidateAiItem(
        val id: String,
        val name: String,
        val rawNameLength: Int,
        val quantity: Int,
        val priceKurus: Long,
        val correctionApplied: Boolean
    )

    /** Keep the original draft when any required proposal field cannot be verified. */
    internal fun parseStructured(response: String?): Result<AiCorrectionResult> = runCatching {
        val root = JSONObject(requireNotNull(response))
        require(root.opt("hasUnreadableFields") == false)
        // Cloud repair must not reinterpret a receipt's currency or its decimal separator.
        val currency = if (root.isNull("currencyCode")) null else root.opt("currencyCode") as? String
        require(currency == null || currency == "TRY")
        require(root.has("merchantName") && (root.isNull("merchantName") || root.opt("merchantName") is String))
        val total = structuredAmount(root, "detectedTotalText", nullable = false)
        val discount = structuredAmount(root, "discountText", nullable = true)
        require(discount == null || discount > 0)
        val rows = root.getJSONArray("items")
        require(rows.length() in 1..MAX_ITEMS)
        val items = (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            val name = (row.opt("name") as? String)?.trim().orEmpty()
            require(name.length in 1..MAX_STRING_LENGTH && name.none { Character.isISOControl(it) })
            require(name.count(Char::isLetter) >= 2 && !isUncertaintyPlaceholder(name))
            require(!ReceiptTextTokenizer.isDiscountLine(name))
            val quantity = requireNotNull(parseStrictQuantity(row))
            val amount = requireNotNull(structuredAmount(row, "priceText", nullable = false))
            ReceiptItem(name = name, quantity = quantity, totalPriceKurus = amount, confidenceWarning = true)
        }
        val discounts = discount?.let {
            listOf(ReceiptItem(name = "Discount", quantity = 1, totalPriceKurus = -it, confidenceWarning = true))
        }.orEmpty()
        val net = items.sumOf { it.totalPriceKurus } - (discount ?: 0)
        require(net >= 0 && net == total)
        AiCorrectionResult(
            merchantName = (root.opt("merchantName") as? String)?.trim()
                ?.takeIf(String::isNotBlank)?.take(MAX_STRING_LENGTH),
            items = items + discounts,
            aiDetectedTotalKurus = total,
        )
    }

    private fun structuredAmount(obj: JSONObject, key: String, nullable: Boolean): Long? {
        require(obj.has(key))
        if (obj.isNull(key) && nullable) return null
        val rawLiteral = obj.opt(key) as? String ?: throw IllegalArgumentException("Missing printed amount")
        val literal = rawLiteral.trim().removePrefix("*").trim()
        require(STRUCTURED_PRICE.matches(literal))
        val amount = requireNotNull(ReceiptTextTokenizer.parsePriceKurus(literal))
        require(!amount.correctionApplied && amount.kurus in 0..MAX_PRICE_KURUS)
        return amount.kurus
    }

    private val STRUCTURED_PRICE = Regex("""(?:\d+|\d{1,3}(?:\.\d{3})+)(?:,\d{2})?""")

    fun parse(
        rawResponse: String?,
        idProvider: () -> String = { UUID.randomUUID().toString() }
    ): Result<AiCorrectionResult> {
        if (rawResponse.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Yapay zeka yanıtı boş döndü."))
        }

        return try {
            val cleanJson = extractJsonContent(rawResponse.trim())
            val root = JSONObject(cleanJson)

            val rawMerchant = root.optNonNullString("merchantName").trim()
            val merchantName = if (rawMerchant.isNotBlank()) {
                rawMerchant.take(MAX_STRING_LENGTH)
            } else {
                null
            }

            val rawTotalText = root.optNonNullString("detectedTotalText")
                .ifBlank { root.optNonNullString("detectedTotal") }
                .ifBlank { root.optNonNullString("totalText") }
            val detectedTotalKurus = if (rawTotalText.isNotBlank()) {
                ReceiptTextTokenizer.parsePriceKurus(rawTotalText)?.kurus
                    ?.takeIf { it in 1L..MAX_PRICE_KURUS }
            } else {
                null
            }

            val itemsArray: JSONArray? = root.optJSONArray("items")
            if (itemsArray == null || itemsArray.length() == 0) {
                return Result.failure(IllegalArgumentException("Yapay zeka yanıtında ürün listesi ('items') bulunamadı veya boş."))
            }

            val candidates = mutableListOf<CandidateAiItem>()
            val limit = minOf(itemsArray.length(), MAX_ITEMS)

            for (i in 0 until limit) {
                val itemObj = itemsArray.optJSONObject(i) ?: continue

                val rawName = itemObj.optNonNullString("name")
                    .map { ch -> if (Character.isISOControl(ch)) ' ' else ch }
                    .joinToString("")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (rawName.isBlank()) continue
                val name = rawName.take(MAX_STRING_LENGTH).trim()
                if (name.isBlank()) continue

                val quantity = parseStrictQuantity(itemObj) ?: continue

                val priceText = itemObj.optNonNullString("priceText")
                    .ifBlank { itemObj.optNonNullString("totalPriceText") }
                    .ifBlank { itemObj.optNonNullString("price") }

                if (priceText.isBlank()) continue

                val parseResult = ReceiptTextTokenizer.parsePriceKurus(priceText) ?: continue
                val priceKurus = parseResult.kurus

                // 0 veya "0,00" fiyat kontrolü
                if (priceKurus == 0L) {
                    continue
                }

                // Aşırı büyük mutlak fiyat (1 milyon TL üzeri çöp/halüsinasyon)
                if (abs(priceKurus) > MAX_PRICE_KURUS) {
                    continue
                }

                // Negatif fiyat kuralı: Yalnızca açık indirim/iade durumunda kabul edilir
                if (priceKurus < 0L && !ReceiptTextTokenizer.isDiscountLine(name)) {
                    continue
                }

                candidates.add(
                    CandidateAiItem(
                        id = idProvider(),
                        name = name,
                        rawNameLength = rawName.length,
                        quantity = quantity,
                        priceKurus = priceKurus,
                        correctionApplied = parseResult.correctionApplied
                    )
                )
            }

            if (candidates.isEmpty()) {
                return Result.failure(IllegalArgumentException("Yapay zeka yanıtında geçerli kurallara uyan bir ürün satırı bulunamadı."))
            }

            val calculatedTotalKurus = candidates.sumOf { it.priceKurus }
            val positiveSum = candidates.filter { it.priceKurus > 0L }.sumOf { it.priceKurus }
            val totalNegativeAbs = candidates.filter { it.priceKurus < 0L }.sumOf { abs(it.priceKurus) }
            val hasKnownTotalMismatch = detectedTotalKurus != null && detectedTotalKurus != calculatedTotalKurus

            val parsedItems = candidates.map { candidate ->
                val isTruncatedName = candidate.rawNameLength > MAX_STRING_LENGTH
                val isAmbiguousName = candidate.name.count { it.isLetter() } < 2 ||
                    (candidate.name.length <= 2 && !ReceiptTextTokenizer.isKnownShortItemName(candidate.name)) ||
                    isUncertaintyPlaceholder(candidate.name)
                val isSuspiciousPrice = abs(candidate.priceKurus) > MAX_REASONABLE_ITEM_PRICE_KURUS ||
                    (candidate.priceKurus < 0L && (abs(candidate.priceKurus) > positiveSum || totalNegativeAbs > positiveSum))

                val confidenceWarning = hasKnownTotalMismatch ||
                    candidate.correctionApplied ||
                    isTruncatedName ||
                    isAmbiguousName ||
                    isSuspiciousPrice

                ReceiptItem(
                    id = candidate.id,
                    name = candidate.name,
                    quantity = candidate.quantity,
                    totalPriceKurus = candidate.priceKurus,
                    confidenceWarning = confidenceWarning
                )
            }

            Result.success(
                AiCorrectionResult(
                    merchantName = merchantName,
                    items = parsedItems,
                    aiDetectedTotalKurus = detectedTotalKurus
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Yapay zeka yanıtı JSON şemasına uymuyor.", e))
        }
    }

    private fun JSONObject.optNonNullString(key: String): String {
        if (isNull(key)) return ""
        return optString(key, "")
    }

    /**
     * Kural: Kesirli (ör. 1.5), string veya 1..99 dışı adetler sessizce yuvarlanmaz; reddedilir.
     */
    private fun parseStrictQuantity(itemObj: JSONObject): Int? {
        if (itemObj.isNull("quantity")) return null
        val raw = itemObj.opt("quantity") ?: return null
        val intVal = when (raw) {
            is Int -> raw
            is Long -> if (raw in 1L..99L) raw.toInt() else return null
            is Double -> {
                if (!raw.isFinite() || raw % 1.0 != 0.0) return null
                raw.toInt()
            }
            is Float -> {
                if (!raw.isFinite() || raw % 1.0f != 0.0f) return null
                raw.toInt()
            }
            else -> return null
        }
        return intVal.takeIf { it in 1..99 }
    }

    private fun isUncertaintyPlaceholder(name: String): Boolean {
        if (name.contains('?')) return true
        val normalized = ReceiptTextTokenizer.normalizeForComparison(name)
        val tokens = normalized.split(Regex("""[^A-Z0-9]+""")).filter { it.isNotBlank() }
        return tokens.any { it in PLACEHOLDER_KEYWORDS }
    }

    /**
     * Markdown kod çitlerini (```json ... ```) temizler.
     */
    private fun extractJsonContent(text: String): String {
        var content = text
        if (content.startsWith("```")) {
            val firstLineEnd = content.indexOf('\n')
            if (firstLineEnd != -1) {
                content = content.substring(firstLineEnd + 1)
            }
        }
        if (content.endsWith("```")) {
            content = content.substring(0, content.length - 3)
        }
        return content.trim()
    }
}

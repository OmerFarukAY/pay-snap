package com.example.paysnap.domain.ai

import com.example.paysnap.domain.ai.model.AiCorrectionResult
import com.example.paysnap.domain.model.ReceiptItem
import com.example.paysnap.domain.parser.ReceiptTextTokenizer
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Gemini'den dönen yapılandırılmış JSON yanıtını inceleyen ve doğrulayan saf Kotlin ayrıştırıcı.
 * Kontrolsüz hiçbir girdi kabul edilmez; tüm finansal ve metinsel alanlar yerel kurallara göre teyit edilir.
 */
object AiResultParser {

    private const val MAX_STRING_LENGTH = 100
    private const val MAX_PRICE_KURUS = 100_000_000L // 1.000.000,00 ₺ tavan sınır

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

            val rawMerchant = root.optString("merchantName", "").trim()
            val merchantName = if (rawMerchant.isNotBlank()) {
                rawMerchant.take(MAX_STRING_LENGTH)
            } else {
                null
            }

            val rawTotalText = root.optString("detectedTotalText", "")
                .ifBlank { root.optString("detectedTotal", "") }
                .ifBlank { root.optString("totalText", "") }
            val detectedTotalKurus = if (rawTotalText.isNotBlank()) {
                ReceiptTextTokenizer.parsePriceKurus(rawTotalText)?.kurus
            } else {
                null
            }

            val itemsArray: JSONArray? = root.optJSONArray("items")
            if (itemsArray == null || itemsArray.length() == 0) {
                return Result.failure(IllegalArgumentException("Yapay zeka yanıtında ürün listesi ('items') bulunamadı veya boş."))
            }

            val parsedItems = mutableListOf<ReceiptItem>()

            for (i in 0 until itemsArray.length()) {
                val itemObj = itemsArray.optJSONObject(i) ?: continue

                val rawName = itemObj.optString("name", "").trim()
                if (rawName.isBlank()) continue
                val name = rawName.take(MAX_STRING_LENGTH)

                val quantity = itemObj.optInt("quantity", -1)
                // Kural: Geçersiz adetler sessizce yuvarlanmaz, doğrudan reddedilir
                if (quantity < 1 || quantity > 99) {
                    continue
                }

                val priceText = itemObj.optString("priceText", "")
                    .ifBlank { itemObj.optString("totalPriceText", "") }
                    .ifBlank { itemObj.optString("price", "") }

                if (priceText.isBlank()) continue

                val parseResult = ReceiptTextTokenizer.parsePriceKurus(priceText) ?: continue
                val priceKurus = parseResult.kurus

                // 0 veya "0,00" fiyat kontrolü
                if (priceKurus == 0L) {
                    continue
                }

                // Aşırı büyük fiyat (1 milyon TL üzeri çöp/halüsinasyon)
                if (priceKurus > MAX_PRICE_KURUS) {
                    continue
                }

                // Negatif fiyat kuralı: Yalnızca açık indirim/iade durumunda kabul edilir
                if (priceKurus < 0L && !isLegitimateDiscount(name, priceText)) {
                    continue
                }

                parsedItems.add(
                    ReceiptItem(
                        id = idProvider(),
                        name = name,
                        quantity = quantity,
                        totalPriceKurus = priceKurus,
                        confidenceWarning = true // AI kalemleri inceleme gerektirir
                    )
                )
            }

            if (parsedItems.isEmpty()) {
                return Result.failure(IllegalArgumentException("Yapay zeka yanıtında geçerli kurallara uyan bir ürün satırı bulunamadı."))
            }

            Result.success(
                AiCorrectionResult(
                    merchantName = merchantName,
                    items = parsedItems,
                    aiDetectedTotalKurus = detectedTotalKurus
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Yapay zeka yanıtı JSON şemasına uymuyor: ${e.message}", e))
        }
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

    private fun isLegitimateDiscount(name: String, priceText: String): Boolean {
        val upper = name.uppercase(Locale.forLanguageTag("tr-TR"))
        return upper.contains("İNDİRİM") ||
                upper.contains("INDIRIM") ||
                upper.contains("DISCOUNT") ||
                upper.contains("İADE") ||
                upper.contains("IADE") ||
                upper.contains("KAMPANYA") ||
                upper.contains("ISKONTO") ||
                upper.contains("TENZILAT")
    }
}

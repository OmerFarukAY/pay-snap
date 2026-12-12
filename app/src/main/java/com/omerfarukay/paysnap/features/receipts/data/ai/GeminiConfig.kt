package com.omerfarukay.paysnap.features.receipts.data.ai

/**
 * Gemini REST servis yapılandırması.
 * Kural: Model adı resmi dokümantasyona uygun olarak tek bir sabitte tanımlanır.
 */
object GeminiConfig {
    const val MODEL_NAME = "gemini-3.5-flash-lite"
    const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    val generateContentEndpoint: String
        get() = "$BASE_URL/$MODEL_NAME:generateContent"
}

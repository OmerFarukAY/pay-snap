package com.example.paysnap.data.ai

/**
 * Gemini REST servis yapılandırması.
 * Kural: Model adı resmi dokümantasyona uygun olarak tek bir sabitte tanımlanır.
 */
object GeminiConfig {
    const val MODEL_NAME = "gemini-2.5-flash"
    const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    val generateContentEndpoint: String
        get() = "$BASE_URL/$MODEL_NAME:generateContent"
}


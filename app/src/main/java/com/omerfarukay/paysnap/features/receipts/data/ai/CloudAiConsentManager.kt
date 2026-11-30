package com.omerfarukay.paysnap.features.receipts.data.ai

import android.content.Context
import android.content.SharedPreferences

/**
 * Fiş verilerinin Google Cloud AI servisine gönderilmesine dair
 * kullanıcı açık rızasını (consent) yöneten kalıcı saklayıcı.
 * SharedPreferences üzerinde yalnızca boolean bayrak tutar; hassas veri saklamaz.
 */
open class CloudAiConsentManager(context: Context) {

    private val prefs: SharedPreferences? = try {
        context.applicationContext.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )
    } catch (_: Exception) {
        null
    }

    open fun isConsented(): Boolean {
        return prefs?.getBoolean(KEY_AI_CONSENT, false) ?: false
    }

    open fun setConsent(granted: Boolean) {
        prefs?.edit()?.putBoolean(KEY_AI_CONSENT, granted)?.apply()
    }

    open fun revokeConsent() {
        prefs?.edit()?.putBoolean(KEY_AI_CONSENT, false)?.apply()
    }

    companion object {
        private const val PREFS_NAME = "paysnap_privacy_prefs"
        private const val KEY_AI_CONSENT = "key_cloud_ai_consent_granted"
    }
}

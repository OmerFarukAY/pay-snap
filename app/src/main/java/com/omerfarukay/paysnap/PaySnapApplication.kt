package com.omerfarukay.paysnap

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PaySnapApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initializeFirebaseSafely()
    }

    private fun initializeFirebaseSafely() {
        try {
            val app = FirebaseApp.initializeApp(this)
            if (app == null) {
                Log.w(TAG, "Firebase not configured yet (missing google-services.json).")
                return
            }

            val appCheck = FirebaseAppCheck.getInstance()
            if (BuildConfig.DEBUG) {
                // Reflection avoids referencing debug-only factory in release builds.
                try {
                    val debugFactoryClass = Class.forName(
                        "com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory"
                    )
                    val getInstance = debugFactoryClass.getMethod("getInstance")
                    val factory = getInstance.invoke(null)
                        as com.google.firebase.appcheck.AppCheckProviderFactory
                    appCheck.installAppCheckProviderFactory(factory)
                } catch (e: Throwable) {
                    Log.w(TAG, "Debug App Check provider unavailable: ${e.message}")
                }
            } else {
                appCheck.installAppCheckProviderFactory(
                    PlayIntegrityAppCheckProviderFactory.getInstance()
                )
            }

            FirebaseCrashlytics.getInstance()
                .setCrashlyticsCollectionEnabled(!BuildConfig.DEBUG)
        } catch (e: Throwable) {
            Log.w(TAG, "Firebase initialization notice: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "PaySnapApplication"
    }
}

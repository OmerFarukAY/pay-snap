package com.omerfarukay.paysnap

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class PaySnapApplication : Application() {

    private val appInitScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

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

            // Defer AppCheck reflection and Crashlytics init off Frame-1 main thread to prevent cold-start Davey jank
            appInitScope.launch {
                runCatching {
                    val appCheck = FirebaseAppCheck.getInstance()
                    if (BuildConfig.DEBUG) {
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
                }.onFailure { e ->
                    Log.w(TAG, "AppCheck initialization notice: ${e.message}")
                }

                runCatching {
                    FirebaseCrashlytics.getInstance()
                        .setCrashlyticsCollectionEnabled(!BuildConfig.DEBUG)
                }.onFailure { e ->
                    Log.w(TAG, "Crashlytics initialization notice: ${e.message}")
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Firebase initialization notice: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "PaySnapApplication"
    }
}

package com.omerfarukay.paysnap.di

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.network.ConnectivityNetworkMonitor
import com.omerfarukay.paysnap.core.network.NetworkMonitor
import com.omerfarukay.paysnap.features.auth.data.AuthRepository
import com.omerfarukay.paysnap.features.auth.data.FirebaseAuthRepository
import com.omerfarukay.paysnap.features.expenses.data.ExpenseRepository
import com.omerfarukay.paysnap.features.expenses.data.FirestoreExpenseRepository
import com.omerfarukay.paysnap.features.groups.data.FirestoreGroupRepository
import com.omerfarukay.paysnap.features.groups.data.GroupRepository
import com.omerfarukay.paysnap.features.settlements.data.FirestoreSettlementRepository
import com.omerfarukay.paysnap.features.settlements.data.SettlementRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Safe Firebase service locator that works seamlessly once google-services.json is present
 * and degrades cleanly without crashing if the app is launched before Firebase config is added.
 */
@Singleton
class FirebaseProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val isConfigured: Boolean
        get() = FirebaseApp.getApps(context).isNotEmpty()

    val authOrNull: FirebaseAuth?
        get() = if (isConfigured) FirebaseAuth.getInstance() else null

    val firestoreOrNull: FirebaseFirestore? by lazy {
        if (!isConfigured) return@lazy null
        FirebaseFirestore.getInstance().apply {
            runCatching {
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                    .build()
            }
        }
    }

    fun requireAuth(): FirebaseAuth = authOrNull ?: throw AppException(
        message = "Firebase is not configured yet. Add google-services.json to app/.",
        code = "operation-not-allowed",
    )

    fun requireFirestore(): FirebaseFirestore = firestoreOrNull ?: throw AppException(
        message = "Firebase is not configured yet. Add google-services.json to app/.",
        code = "network-unavailable",
    )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: FirebaseAuthRepository): AuthRepository

    @Binds
    @Singleton
    abstract fun bindGroupRepository(impl: FirestoreGroupRepository): GroupRepository

    @Binds
    @Singleton
    abstract fun bindExpenseRepository(impl: FirestoreExpenseRepository): ExpenseRepository

    @Binds
    @Singleton
    abstract fun bindSettlementRepository(impl: FirestoreSettlementRepository): SettlementRepository

    @Binds
    @Singleton
    abstract fun bindNetworkMonitor(impl: ConnectivityNetworkMonitor): NetworkMonitor
}

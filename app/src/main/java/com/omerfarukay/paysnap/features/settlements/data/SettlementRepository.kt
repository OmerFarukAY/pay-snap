package com.omerfarukay.paysnap.features.settlements.data

import android.util.Log
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.Query
import com.omerfarukay.paysnap.BuildConfig
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.di.FirebaseProvider
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

interface SettlementRepository {
    fun watchGroupSettlements(groupId: String): Flow<List<SettlementRecord>>
    suspend fun recordSettlement(settlement: SettlementRecord)
    suspend fun deleteSettlement(groupId: String, settlementId: String)
}

@Singleton
class FirestoreSettlementRepository @Inject constructor(
    private val firebaseProvider: FirebaseProvider,
) : SettlementRepository {

    override fun watchGroupSettlements(groupId: String): Flow<List<SettlementRecord>> {
        val firestore = firebaseProvider.firestoreOrNull ?: return flowOf(emptyList())
        return callbackFlow {
            var hasEmitted = false
            val registration = firestore.collection("groups")
                .document(groupId)
                .collection("settlements")
                .orderBy("settledAt", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        recordNonFatal(error)
                        Log.w("FirestoreSettlementRepo", "watchGroupSettlements error: ${error.message}")
                        // Never wipe settled debts back to unpaid on transient listener error
                        if (!hasEmitted) {
                            hasEmitted = true
                            trySend(emptyList())
                        }
                        return@addSnapshotListener
                    }
                    val list = snapshot?.documents?.mapNotNull { doc ->
                        doc.data?.let { SettlementRecord.fromMap(it, doc.id) }
                    } ?: emptyList()
                    hasEmitted = true
                    trySend(list)
                }
            awaitClose { registration.remove() }
        }
    }

    override suspend fun recordSettlement(settlement: SettlementRecord) {
        val firestore = firebaseProvider.requireFirestore()
        try {
            val docRef = firestore.collection("groups")
                .document(settlement.groupId)
                .collection("settlements")
                .document(settlement.id)

            firestore.runTransaction { transaction ->
                val snap = transaction.get(docRef)
                if (snap.exists()) {
                    // Idempotent guard: already recorded concurrently
                    return@runTransaction null
                }
                transaction.set(docRef, settlement.toMap())
                null
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException(
                message = "Failed to record settlement: ${e.message}",
                code = "settlement-record-failed",
                originalError = e,
            )
        }
    }

    override suspend fun deleteSettlement(groupId: String, settlementId: String) {
        val firestore = firebaseProvider.requireFirestore()
        try {
            firestore.collection("groups")
                .document(groupId)
                .collection("settlements")
                .document(settlementId)
                .delete()
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException(
                message = "Failed to delete settlement: ${e.message}",
                code = "settlement-delete-failed",
                originalError = e,
            )
        }
    }

    private fun recordNonFatal(error: Throwable) {
        if (!BuildConfig.DEBUG) {
            runCatching { FirebaseCrashlytics.getInstance().recordException(error) }
        }
    }
}

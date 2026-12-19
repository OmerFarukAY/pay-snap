package com.omerfarukay.paysnap.features.auth.data

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import com.google.firebase.Timestamp
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.omerfarukay.paysnap.BuildConfig
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.errors.AuthAlreadyLinkedException
import com.omerfarukay.paysnap.core.errors.AuthCancelledException
import com.omerfarukay.paysnap.core.errors.AuthConflictException
import com.omerfarukay.paysnap.core.errors.AuthReauthRequiredException
import com.omerfarukay.paysnap.core.utils.LocaleManager
import com.omerfarukay.paysnap.di.FirebaseProvider
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.settings.data.PreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

interface AuthRepository {
    val authStateChanges: Flow<String?>
    val linkedProvidersChanges: Flow<List<String>>
    val currentUid: String?
    val isAnonymous: Boolean
    val isRecentLogin: Boolean
    val linkedProviderIds: List<String>
    val currentEmail: String?

    suspend fun ensureAnonymousUser(): String
    suspend fun fetchUserProfile(): UserProfile?
    suspend fun saveUserProfile(profile: UserProfile)
    suspend fun updateDisplayName(newName: String)
    suspend fun updatePreferredCurrency(currencyCode: String)
    suspend fun updateLanguageCode(languageCode: String)
    suspend fun deleteAccount(activityContext: Context?)
    suspend fun ensureRecentLoginForDeletion(activityContext: Context?)
    suspend fun deleteFirebaseAuthAccount(activityContext: Context?)
    suspend fun deleteUserDocument(uid: String)
    suspend fun linkGoogleAccount(activityContext: Context)
    suspend fun linkCredential(credential: AuthCredential)
    suspend fun signInWithExistingCredential(credential: AuthCredential)
    suspend fun signInWithGoogle(activityContext: Context)
    suspend fun signOut()
}

@Singleton
class FirebaseAuthRepository @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val firebaseProvider: FirebaseProvider,
    private val preferencesRepository: PreferencesRepository,
    private val googleCredentialHelper: GoogleCredentialHelper,
) : AuthRepository {

    private val ensureAuthMutex = Mutex()

    override val authStateChanges: Flow<String?>
        get() {
            val auth = firebaseProvider.authOrNull ?: return flowOf(null)
            return callbackFlow {
                val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                    trySend(firebaseAuth.currentUser?.uid)
                }
                auth.addAuthStateListener(listener)
                trySend(auth.currentUser?.uid)
                awaitClose { auth.removeAuthStateListener(listener) }
            }
        }

    override val linkedProvidersChanges: Flow<List<String>>
        get() {
            val auth = firebaseProvider.authOrNull ?: return flowOf(emptyList())
            return callbackFlow {
                val listener = FirebaseAuth.IdTokenListener { firebaseAuth ->
                    val ids = firebaseAuth.currentUser?.providerData?.map { it.providerId } ?: emptyList()
                    trySend(ids)
                }
                auth.addIdTokenListener(listener)
                val initial = auth.currentUser?.providerData?.map { it.providerId } ?: emptyList()
                trySend(initial)
                awaitClose { auth.removeIdTokenListener(listener) }
            }
        }

    override val currentUid: String?
        get() = firebaseProvider.authOrNull?.currentUser?.uid

    override val isAnonymous: Boolean
        get() = firebaseProvider.authOrNull?.currentUser?.isAnonymous ?: true

    override val isRecentLogin: Boolean
        get() {
            val user = firebaseProvider.authOrNull?.currentUser ?: return true
            if (user.isAnonymous) return true
            val lastSignIn = user.metadata?.lastSignInTimestamp ?: return false
            val elapsedMs = System.currentTimeMillis() - lastSignIn
            return elapsedMs < (4 * 60 + 30) * 1000L
        }

    override val linkedProviderIds: List<String>
        get() = firebaseProvider.authOrNull?.currentUser?.providerData?.map { it.providerId } ?: emptyList()

    override val currentEmail: String?
        get() = firebaseProvider.authOrNull?.currentUser?.email

    override suspend fun signOut() {
        preferencesRepository.clearCachedUserProfile()
        runCatching {
            CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
        }
        firebaseProvider.authOrNull?.signOut()
    }

    override suspend fun ensureAnonymousUser(): String = ensureAuthMutex.withLock {
        val auth = firebaseProvider.requireAuth()
        try {
            var currentUser = auth.currentUser
            if (currentUser != null && !currentUser.isAnonymous) {
                auth.signOut()
                currentUser = null
            }

            if (currentUser != null) {
                try {
                    currentUser.getIdToken(false).await()
                    return@withLock currentUser.uid
                } catch (e: CancellationException) {
                    throw e
                } catch (e: FirebaseAuthInvalidUserException) {
                    auth.signOut()
                    currentUser = null
                } catch (e: FirebaseAuthInvalidCredentialsException) {
                    auth.signOut()
                    currentUser = null
                } catch (e: FirebaseAuthException) {
                    val code = e.errorCode.uppercase(Locale.ROOT)
                    if (code == "ERROR_USER_NOT_FOUND" || code == "ERROR_USER_DISABLED" || code == "ERROR_USER_TOKEN_EXPIRED") {
                        auth.signOut()
                        currentUser = null
                    } else {
                        return@withLock currentUser.uid
                    }
                } catch (_: Throwable) {
                    // Preserve existing anonymous UID on transient network failures
                    return@withLock currentUser.uid
                }
            }

            val result = auth.signInAnonymously().await()
            val user = result.user ?: throw AppException(
                message = "Unable to initialize anonymous session.",
                code = "auth-failed",
            )
            user.uid
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun fetchUserProfile(): UserProfile? {
        val uid = currentUid ?: return null
        val firestore = firebaseProvider.firestoreOrNull

        if (firestore != null) {
            try {
                val doc = withTimeout(10_000L) {
                    firestore.collection("users").document(uid).get().await()
                }
                if (doc.exists() && doc.data != null) {
                    val data = doc.data!!
                    if ((data["status"] as? String) == "deleted") {
                        preferencesRepository.clearCachedUserProfile()
                        return null
                    }
                    val profile = UserProfile.fromMap(data, doc.id)
                    preferencesRepository.cacheUserProfile(profile)
                    return profile
                } else {
                    // Do not resurrect remotely deleted profiles from local cache
                    preferencesRepository.clearCachedUserProfile()
                    return null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                recordNonFatal(e)
                Log.w(TAG, "fetchUserProfile remote failed, falling back to cache: ${e.message}")
            }
        }

        val cached = preferencesRepository.readCachedUserProfile()
        return if (cached != null && cached.uid == uid) cached else null
    }

    override suspend fun saveUserProfile(profile: UserProfile) {
        val sanitized = profile.copy(
            displayName = profile.displayName.trim().take(50).ifEmpty { "User" },
            preferredCurrency = profile.preferredCurrency.trim().uppercase(Locale.ROOT).take(3).ifEmpty { "TRY" },
            languageCode = profile.languageCode.trim().lowercase(Locale.ROOT).take(5).ifEmpty { "en" },
        )
        val firestore = firebaseProvider.firestoreOrNull
        if (firestore != null) {
            try {
                val userRef = firestore.collection("users").document(sanitized.uid)
                val existingDoc = userRef.get().await()
                if (existingDoc.exists()) {
                    // Update mutable fields only so original sub-ms Firestore createdAt is preserved
                    userRef.update(
                        mapOf(
                            "displayName" to sanitized.displayName,
                            "preferredCurrency" to sanitized.preferredCurrency,
                            "languageCode" to sanitized.languageCode,
                            "updatedAt" to Timestamp(sanitized.updatedAt),
                        )
                    ).await()
                } else {
                    userRef.set(sanitized.toMap()).await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                recordNonFatal(e)
                throw AppException.fromFirebase(e)
            }
        }
        preferencesRepository.cacheUserProfile(sanitized)
    }

    override suspend fun updateDisplayName(newName: String) {
        val uid = currentUid ?: return
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed.length > 50) {
            throw AppException(
                message = "Display name must be between 1 and 50 characters.",
                code = "invalid-name",
            )
        }
        val existing = fetchUserProfile()
        val now = Date()
        val updated = (existing ?: UserProfile(
            uid = uid,
            displayName = trimmed,
            createdAt = now,
            updatedAt = now,
        )).copy(displayName = trimmed, updatedAt = now)

        saveUserProfile(updated)
        syncMemberDisplayNameInGroups(uid, trimmed)
    }

    private suspend fun syncMemberDisplayNameInGroups(uid: String, displayName: String) {
        val firestore = firebaseProvider.firestoreOrNull ?: return
        try {
            val userGroupsSnap = firestore.collection("users")
                .document(uid)
                .collection("user_groups")
                .get()
                .await()
            for (groupDoc in userGroupsSnap.documents) {
                try {
                    val memberRef = firestore.collection("groups")
                        .document(groupDoc.id)
                        .collection("members")
                        .document(uid)
                    val memberSnap = memberRef.get().await()
                    if (!memberSnap.exists()) continue
                    if (memberSnap.get("leftAt") != null) continue
                    memberRef.update(
                        mapOf(
                            "displayName" to displayName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                } catch (e: Throwable) {
                    Log.w(TAG, "Failed to sync displayName in group ${groupDoc.id}: ${e.message}")
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to list user_groups for displayName sync: ${e.message}")
        }
    }

    override suspend fun updatePreferredCurrency(currencyCode: String) {
        val uid = currentUid ?: return
        val existing = fetchUserProfile() ?: preferencesRepository.readCachedUserProfile()?.takeIf { it.uid == uid } ?: return
        val now = Date()
        val upper = currencyCode.trim().uppercase(Locale.ROOT)
        val updated = existing.copy(preferredCurrency = upper, updatedAt = now)
        saveUserProfile(updated)
    }

    override suspend fun updateLanguageCode(languageCode: String) {
        val uid = currentUid ?: return
        val existing = fetchUserProfile() ?: preferencesRepository.readCachedUserProfile()?.takeIf { it.uid == uid } ?: return
        val now = Date()
        val lower = languageCode.trim().lowercase(Locale.ROOT)
        val updated = existing.copy(languageCode = lower, updatedAt = now)
        saveUserProfile(updated)
    }

    override suspend fun ensureRecentLoginForDeletion(activityContext: Context?) {
        val user = firebaseProvider.authOrNull?.currentUser ?: return
        if (isRecentLogin) return
        try {
            reauthenticateCurrentUser(user, activityContext)
        } catch (e: CancellationException) {
            throw e
        } catch (cancelled: AuthCancelledException) {
            throw cancelled
        } catch (e: AuthReauthRequiredException) {
            throw e
        } catch (e: Throwable) {
            throw AuthReauthRequiredException(originalError = e)
        }
    }

    override suspend fun deleteAccount(activityContext: Context?) {
        try {
            val uid = currentUid
            if (uid != null) {
                deleteUserDocument(uid)
            } else {
                preferencesRepository.clearCachedUserProfile()
            }
            deleteFirebaseAuthAccount(activityContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun deleteFirebaseAuthAccount(activityContext: Context?) {
        val user = firebaseProvider.authOrNull?.currentUser ?: return
        try {
            user.delete().await()
            preferencesRepository.clearCachedUserProfile()
        } catch (e: FirebaseAuthException) {
            if (e.errorCode == "ERROR_REQUIRES_RECENT_LOGIN" || e.errorCode == "requires-recent-login") {
                try {
                    reauthenticateCurrentUser(user, activityContext)
                    user.delete().await()
                    preferencesRepository.clearCachedUserProfile()
                    return
                } catch (cancelled: AuthCancelledException) {
                    throw cancelled
                } catch (_: Throwable) {
                    throw AuthReauthRequiredException(originalError = e)
                }
            }
            recordNonFatal(e)
            throw mapFirebaseAuthException(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    private suspend fun reauthenticateCurrentUser(user: FirebaseUser, activityContext: Context?) {
        val providerIds = user.providerData.map { it.providerId }.toSet()
        if ("google.com" in providerIds && activityContext != null) {
            val credential = googleCredentialHelper.getGoogleAuthCredential(activityContext)
            user.reauthenticate(credential).await()
        } else {
            throw AuthReauthRequiredException()
        }
    }

    override suspend fun deleteUserDocument(uid: String) {
        val firestore = firebaseProvider.firestoreOrNull ?: return
        try {
            val userRef = firestore.collection("users").document(uid)
            val now = Timestamp(Date())

            val deleteRefs = mutableListOf<DocumentReference>()
            val userGroupsSnap = userRef.collection("user_groups").get().await()
            userGroupsSnap.documents.forEach { deleteRefs.add(it.reference) }

            val joinRequestsSnap = userRef.collection("join_requests").get().await()
            joinRequestsSnap.documents.forEach { deleteRefs.add(it.reference) }

            // Chunk subcollection deletes below Firestore's 500-op WriteBatch limit
            for (chunk in deleteRefs.chunked(450)) {
                val batch = firestore.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }

            val userDoc = userRef.get().await()
            if (userDoc.exists()) {
                userRef.update(
                    mapOf(
                        "displayName" to "Deleted User",
                        "status" to "deleted",
                        "deletedAt" to now,
                        "updatedAt" to now,
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun linkGoogleAccount(activityContext: Context) {
        val auth = firebaseProvider.requireAuth()
        val user = auth.currentUser ?: throw AppException(
            message = "No active session to link.",
            code = "no-current-user",
        )
        var pendingCredential: AuthCredential? = null
        try {
            val credential = googleCredentialHelper.getGoogleAuthCredential(activityContext)
            pendingCredential = credential
            user.linkWithCredential(credential).await()
            syncLinkedProfileName()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            val mapped = mapFirebaseAuthException(e, pendingCredential)
            if (mapped !is AuthCancelledException) recordNonFatal(e)
            throw mapped
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun linkCredential(credential: AuthCredential) {
        val auth = firebaseProvider.requireAuth()
        val user = auth.currentUser ?: throw AppException(
            message = "No active session to link.",
            code = "no-current-user",
        )
        try {
            user.linkWithCredential(credential).await()
            syncLinkedProfileName()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            val mapped = mapFirebaseAuthException(e, credential)
            if (mapped !is AuthCancelledException) recordNonFatal(e)
            throw mapped
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun signInWithExistingCredential(credential: AuthCredential) {
        val auth = firebaseProvider.requireAuth()
        try {
            preferencesRepository.clearCachedUserProfile()
            val result = auth.signInWithCredential(credential).await()
            val user = result.user ?: throw AppException(
                message = "Unable to switch account.",
                code = "sign-in-failed",
            )
            ensureProfileForOAuthUser(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            val mapped = mapFirebaseAuthException(e)
            if (mapped !is AuthCancelledException) recordNonFatal(e)
            throw mapped
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun signInWithGoogle(activityContext: Context) {
        val auth = firebaseProvider.requireAuth()
        try {
            val credential = googleCredentialHelper.getGoogleAuthCredential(activityContext)
            val result = auth.signInWithCredential(credential).await()
            val user = result.user ?: throw AppException(
                message = "Unable to sign in with Google.",
                code = "sign-in-failed",
            )
            ensureProfileForOAuthUser(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthCancelledException) {
            throw e
        } catch (e: FirebaseAuthException) {
            val mapped = mapFirebaseAuthException(e)
            if (mapped !is AuthCancelledException) recordNonFatal(e)
            throw mapped
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    private suspend fun ensureProfileForOAuthUser(user: FirebaseUser): UserProfile {
        val existing = fetchUserProfile()
        if (existing != null) return existing

        val rawDisplayName = user.displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: user.email?.substringBefore("@")?.takeIf { it.isNotEmpty() }
            ?: "User"
        val displayName = rawDisplayName.take(50)
        val systemLocale = LocaleManager.systemLocale()
        val defaultCurrency = Currency.getDefaultCurrencyForLocale(
            systemLocale.language,
            systemLocale.country,
        ).code
        val languageCode = systemLocale.language.lowercase(Locale.ROOT).ifEmpty { "en" }
        val now = Date()
        val profile = UserProfile(
            uid = user.uid,
            displayName = displayName,
            preferredCurrency = defaultCurrency,
            languageCode = languageCode,
            createdAt = now,
            updatedAt = now,
        )
        saveUserProfile(profile)
        return profile
    }

    private suspend fun syncLinkedProfileName() {
        val user = firebaseProvider.authOrNull?.currentUser ?: return
        try {
            val profile = fetchUserProfile()
            val oauthName = user.displayName?.trim()
            if (profile != null && profile.displayName.trim().isEmpty() && !oauthName.isNullOrEmpty()) {
                updateDisplayName(oauthName)
            }
        } catch (_: Throwable) {
        }
    }

    private fun mapFirebaseAuthException(
        e: FirebaseAuthException,
        fallbackCredential: AuthCredential? = null,
    ): AppException {
        val code = e.errorCode.lowercase(Locale.ROOT)
        val message = e.message.orEmpty().lowercase(Locale.ROOT)
        val combined = "$code $message"

        if (combined.contains("cancel")) {
            return AuthCancelledException(originalError = e)
        }

        if (e is FirebaseAuthUserCollisionException ||
            code.contains("credential_already_in_use") ||
            code.contains("credential-already-in-use") ||
            code.contains("email_already_in_use") ||
            code.contains("account_exists_with_different_credential")
        ) {
            val anon = firebaseProvider.authOrNull?.currentUser?.isAnonymous ?: false
            if (!anon) {
                return AuthAlreadyLinkedException(originalError = e)
            }
            val collision = e as? FirebaseAuthUserCollisionException
            return AuthConflictException(
                message = "This account is already associated with another Denk profile.",
                code = "credential-already-in-use",
                credential = collision?.updatedCredential ?: fallbackCredential,
                conflictingEmail = collision?.email,
                originalError = e,
            )
        }

        if (code.contains("provider_already_linked") || code.contains("provider-already-linked")) {
            return AppException(
                message = "This provider is already linked to your account.",
                code = "provider-already-linked",
                originalError = e,
            )
        }

        if (code.contains("operation_not_allowed") || code.contains("operation-not-allowed")) {
            return AppException(
                message = "Google Sign-In is not enabled in Firebase Console.",
                code = "operation-not-allowed",
                originalError = e,
            )
        }

        if (code.contains("invalid_credential") || code.contains("invalid-credential")) {
            return AppException(
                message = "Invalid Google credentials. Please try again.",
                code = "invalid-credential",
                originalError = e,
            )
        }

        if (code.contains("network") || combined.contains("network")) {
            return AppException(
                message = "No internet connection. Please check your network and try again.",
                code = "network-request-failed",
                originalError = e,
            )
        }

        return AppException.fromFirebase(e)
    }

    private fun recordNonFatal(error: Throwable) {
        if (!BuildConfig.DEBUG) {
            runCatching { FirebaseCrashlytics.getInstance().recordException(error) }
        }
    }

    companion object {
        private const val TAG = "FirebaseAuthRepo"
    }
}

package com.omerfarukay.paysnap.features.auth.presentation

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.AuthCredential
import com.google.firebase.firestore.ListenerRegistration
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.errors.AuthCancelledException
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.core.utils.LocaleManager
import com.omerfarukay.paysnap.di.FirebaseProvider
import com.omerfarukay.paysnap.features.auth.data.AuthRepository
import com.omerfarukay.paysnap.features.auth.domain.AccountDeletionService
import com.omerfarukay.paysnap.features.auth.domain.OwnedGroupBlock
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.groups.data.GroupRepository
import com.omerfarukay.paysnap.features.receipts.data.ai.CloudAiConsentManager
import com.omerfarukay.paysnap.features.receipts.data.local.ReceiptArchiveRepository
import com.omerfarukay.paysnap.features.settings.data.PreferencesRepository
import androidx.glance.appwidget.updateAll
import com.omerfarukay.paysnap.widget.PaySnapSummaryWidget
import com.omerfarukay.paysnap.widget.WidgetSummaryStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import java.util.Locale
import javax.inject.Inject

data class AuthUiState(
    val isLoading: Boolean = true,
    val profile: UserProfile? = null,
    val isAnonymous: Boolean = true,
    val linkedProviderIds: List<String> = emptyList(),
    val currentEmail: String? = null,
    val isGoogleSigningIn: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val languageCode: String? = null,
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val authRepository: AuthRepository,
    private val groupRepository: GroupRepository,
    private val accountDeletionService: AccountDeletionService,
    private val preferencesRepository: PreferencesRepository,
    private val firebaseProvider: FirebaseProvider,
    private val receiptArchiveRepository: ReceiptArchiveRepository,
    private val cloudAiConsentManager: CloudAiConsentManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    @Volatile
    private var isDeletingFullAccount = false

    @Volatile
    private var isSwitchingAccount = false

    @Volatile
    private var isCreatingProfile = false

    private var userDocListener: ListenerRegistration? = null

    init {
        viewModelScope.launch {
            preferencesRepository.themeModeFlow.collect { mode ->
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
        viewModelScope.launch {
            preferencesRepository.languageCodeFlow.collect { lang ->
                _uiState.update { it.copy(languageCode = lang) }
                if (!lang.isNullOrBlank()) {
                    LocaleManager.applyLanguage(lang)
                }
            }
        }
        viewModelScope.launch {
            authRepository.linkedProvidersChanges.collect { providers ->
                _uiState.update {
                    it.copy(
                        linkedProviderIds = providers,
                        isAnonymous = authRepository.isAnonymous,
                        currentEmail = authRepository.currentEmail,
                    )
                }
            }
        }
        viewModelScope.launch {
            authRepository.authStateChanges.collect { uid ->
                if (isSwitchingAccount || isCreatingProfile) return@collect
                attachUserDocDeletionWatcher(uid)
                refreshProfileInternal()
            }
        }
    }

    private suspend fun clearAllLocalUserData() {
        groupRepository.clearCache()
        runCatching { receiptArchiveRepository.clearAllLocalReceipts() }
        runCatching { cloudAiConsentManager.revokeConsent() }
        runCatching { WidgetSummaryStore.clear(appContext) }
        withContext(Dispatchers.IO) {
            runCatching {
                appContext.cacheDir?.let { cacheRoot ->
                    File(cacheRoot, "reports").takeIf { it.exists() }?.deleteRecursively()
                }
            }
        }
        // Best-effort Firestore local cache clear WITHOUT calling terminate().
        // FirebaseProvider.firestoreOrNull caches a process-scoped lazy singleton; calling
        // terminate() would leave that singleton permanently terminated and crash any
        // subsequent sign-in or account switch in the same process with
        // "The client has already been terminated".
        // clearPersistence() succeeds if Firestore has not yet started and fails harmlessly
        // with FAILED_PRECONDITION if already active.
        try {
            firebaseProvider.firestoreOrNull?.clearPersistence()?.await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Expected FAILED_PRECONDITION when Firestore client is active in the same process.
        }
    }

    private fun attachUserDocDeletionWatcher(uid: String?) {
        userDocListener?.remove()
        userDocListener = null
        val firestore = firebaseProvider.firestoreOrNull ?: return
        if (uid == null) return

        userDocListener = firestore.collection("users")
            .document(uid)
            .addSnapshotListener { snapshot, _ ->
                val isRemotelyDeleted = snapshot != null &&
                    (!snapshot.exists() || snapshot.getString("status") == "deleted")
                if (isRemotelyDeleted &&
                    _uiState.value.profile?.uid == uid &&
                    !isDeletingFullAccount &&
                    !isSwitchingAccount &&
                    !isCreatingProfile
                ) {
                    viewModelScope.launch {
                        clearAllLocalUserData()
                        authRepository.signOut()
                        refreshProfileInternal()
                    }
                }
            }
    }

    private suspend fun refreshProfileInternal() {
        val profile = runCatching { authRepository.fetchUserProfile() }.getOrNull()
        _uiState.update {
            it.copy(
                isLoading = false,
                profile = profile,
                isAnonymous = authRepository.isAnonymous,
                linkedProviderIds = authRepository.linkedProviderIds,
                currentEmail = authRepository.currentEmail,
            )
        }
    }

    suspend fun setDisplayName(
        name: String,
        preferredCurrency: String? = null,
        languageCode: String? = null,
    ) {
        val trimmed = name.trim()
        if (trimmed.length < 2 || trimmed.length > 50) {
            throw AppException(
                message = "Name must be between 2 and 50 characters.",
                code = "invalid-name",
            )
        }
        isCreatingProfile = true
        try {
            val uid = authRepository.ensureAnonymousUser()
            val now = Date()
            val locale = LocaleManager.systemLocale()
            val defaultCurr = Currency.getDefaultCurrencyForLocale(locale.language, locale.country).code
            val defaultLang = locale.language.lowercase(Locale.ROOT).ifEmpty { "en" }

            val newProfile = UserProfile(
                uid = uid,
                displayName = trimmed,
                preferredCurrency = preferredCurrency ?: defaultCurr,
                languageCode = languageCode ?: defaultLang,
                createdAt = now,
                updatedAt = now,
            )
            authRepository.saveUserProfile(newProfile)
            attachUserDocDeletionWatcher(uid)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    profile = newProfile,
                    isAnonymous = authRepository.isAnonymous,
                    linkedProviderIds = authRepository.linkedProviderIds,
                    currentEmail = authRepository.currentEmail,
                )
            }
        } finally {
            isCreatingProfile = false
        }
    }

    suspend fun signInWithGoogle(activityContext: Context) {
        if (_uiState.value.isGoogleSigningIn) return
        _uiState.update { it.copy(isGoogleSigningIn = true) }
        isCreatingProfile = true
        try {
            authRepository.signInWithGoogle(activityContext)
            attachUserDocDeletionWatcher(authRepository.currentUid)
            refreshProfileInternal()
        } catch (e: AuthCancelledException) {
            cleanupOrphanedOAuthSession()
            throw e
        } catch (e: Throwable) {
            cleanupOrphanedOAuthSession()
            throw e
        } finally {
            isCreatingProfile = false
            _uiState.update { it.copy(isGoogleSigningIn = false) }
        }
    }

    private suspend fun cleanupOrphanedOAuthSession() {
        runCatching {
            val user = firebaseProvider.authOrNull?.currentUser
            if (user != null && !user.isAnonymous) {
                val profile = authRepository.fetchUserProfile()
                if (profile == null || profile.displayName.trim().isEmpty()) {
                    authRepository.signOut()
                }
            }
        }
    }

    suspend fun updateDisplayName(newName: String) {
        val current = _uiState.value.profile ?: return
        val trimmed = newName.trim()
        if (trimmed.length < 2 || trimmed.length > 50) {
            throw AppException(
                message = "Name must be between 2 and 50 characters.",
                code = "invalid-name",
            )
        }
        authRepository.updateDisplayName(trimmed)
        _uiState.update {
            it.copy(profile = current.copy(displayName = trimmed, updatedAt = Date()))
        }
    }

    suspend fun updatePreferredCurrency(currencyCode: String) {
        val code = currencyCode.trim().uppercase(Locale.ROOT)
        val current = _uiState.value.profile
        runCatching { authRepository.updatePreferredCurrency(code) }
        if (current != null) {
            _uiState.update {
                it.copy(profile = current.copy(preferredCurrency = code, updatedAt = Date()))
            }
        } else {
            refreshProfileInternal()
        }
    }

    suspend fun updateLanguageCode(languageCode: String?) {
        preferencesRepository.setLanguageCode(languageCode)
        LocaleManager.applyLanguage(languageCode)
        runCatching { PaySnapSummaryWidget().updateAll(appContext) }
        val effective = languageCode?.takeIf { it != "system" } ?: LocaleManager.currentEffectiveLanguageCode()
        runCatching { authRepository.updateLanguageCode(effective) }
        _uiState.update { state ->
            state.copy(
                languageCode = languageCode?.takeIf { it != "system" },
                profile = state.profile?.copy(languageCode = effective, updatedAt = Date()),
            )
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    suspend fun linkGoogle(activityContext: Context) {
        authRepository.linkGoogleAccount(activityContext)
        refreshProfileInternal()
    }

    suspend fun switchToExistingAccount(credential: AuthCredential) {
        isSwitchingAccount = true
        try {
            val uid = authRepository.currentUid
            if (uid != null) {
                // Verify ownership blocks BEFORE deleting any anonymous user data
                val blocks = accountDeletionService.analyzeOwnershipBlocks(uid)
                if (blocks.isNotEmpty()) {
                    throw AppException(
                        message = "Ownership transfer required before switching accounts.",
                        code = "ownership-transfer-required",
                    )
                }
                accountDeletionService.cleanupUserGroups(uid = uid, continueOnError = false)
                runCatching {
                    authRepository.deleteUserDocument(uid)
                }.onFailure {
                    Log.w(TAG, "Firestore user document cleanup warning: ${it.message}")
                }
            }
            userDocListener?.remove()
            userDocListener = null
            runCatching {
                firebaseProvider.authOrNull?.currentUser?.delete()?.await()
            }
            clearAllLocalUserData()
            authRepository.signInWithExistingCredential(credential)
            attachUserDocDeletionWatcher(authRepository.currentUid)
            refreshProfileInternal()
        } finally {
            isSwitchingAccount = false
        }
    }

    suspend fun analyzeOwnershipBlocks(): List<OwnedGroupBlock> {
        val uid = authRepository.currentUid ?: return emptyList()
        return accountDeletionService.analyzeOwnershipBlocks(uid)
    }

    suspend fun transferGroupOwnership(
        groupId: String,
        currentOwnerUid: String,
        newOwnerUid: String,
        newOwnerDisplayName: String,
    ) {
        groupRepository.transferOwnership(
            groupId = groupId,
            currentOwnerUid = currentOwnerUid,
            newOwnerUid = newOwnerUid,
            newOwnerDisplayName = newOwnerDisplayName,
        )
    }

    suspend fun deleteAccountFull(activityContext: Context?) {
        isDeletingFullAccount = true
        try {
            val uid = authRepository.currentUid
            if (uid != null) {
                accountDeletionService.executeFullDeletion(uid, activityContext)
            }
            userDocListener?.remove()
            userDocListener = null
            clearAllLocalUserData()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    profile = null,
                    isAnonymous = true,
                    linkedProviderIds = emptyList(),
                    currentEmail = null,
                )
            }
        } finally {
            isDeletingFullAccount = false
        }
    }

    suspend fun signOut() {
        userDocListener?.remove()
        userDocListener = null
        clearAllLocalUserData()
        authRepository.signOut()
        _uiState.update {
            it.copy(
                isLoading = false,
                profile = null,
                isAnonymous = true,
                linkedProviderIds = emptyList(),
                currentEmail = null,
            )
        }
    }

    override fun onCleared() {
        userDocListener?.remove()
        super.onCleared()
    }

    companion object {
        private const val TAG = "AuthViewModel"
    }
}

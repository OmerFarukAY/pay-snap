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
import com.omerfarukay.paysnap.features.settings.data.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.Date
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
    private val authRepository: AuthRepository,
    private val groupRepository: GroupRepository,
    private val accountDeletionService: AccountDeletionService,
    private val preferencesRepository: PreferencesRepository,
    private val firebaseProvider: FirebaseProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    @Volatile
    private var isDeletingFullAccount = false

    @Volatile
    private var isSwitchingAccount = false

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
                LocaleManager.applyLanguage(lang)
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
                if (isSwitchingAccount) return@collect
                attachUserDocDeletionWatcher(uid)
                refreshProfileInternal()
            }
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
                if (snapshot != null && !snapshot.exists() &&
                    _uiState.value.profile?.uid == uid &&
                    !isDeletingFullAccount &&
                    !isSwitchingAccount
                ) {
                    viewModelScope.launch {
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
        val uid = authRepository.ensureAnonymousUser()
        val now = Date()
        val locale = LocaleManager.systemLocale()
        val defaultCurr = Currency.getDefaultCurrencyForLocale(locale.language, locale.country).code
        val defaultLang = locale.language.lowercase().ifEmpty { "en" }

        val newProfile = UserProfile(
            uid = uid,
            displayName = trimmed,
            preferredCurrency = preferredCurrency ?: defaultCurr,
            languageCode = languageCode ?: defaultLang,
            createdAt = now,
            updatedAt = now,
        )
        authRepository.saveUserProfile(newProfile)
        _uiState.update {
            it.copy(
                isLoading = false,
                profile = newProfile,
                isAnonymous = authRepository.isAnonymous,
                linkedProviderIds = authRepository.linkedProviderIds,
                currentEmail = authRepository.currentEmail,
            )
        }
    }

    suspend fun signInWithGoogle(activityContext: Context) {
        if (_uiState.value.isGoogleSigningIn) return
        _uiState.update { it.copy(isGoogleSigningIn = true) }
        try {
            authRepository.signInWithGoogle(activityContext)
            refreshProfileInternal()
        } catch (e: AuthCancelledException) {
            cleanupOrphanedOAuthSession()
            throw e
        } catch (e: Throwable) {
            cleanupOrphanedOAuthSession()
            throw e
        } finally {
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
        val code = currencyCode.trim().uppercase()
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
                accountDeletionService.cleanupUserGroups(uid)
                firebaseProvider.firestoreOrNull?.let { fs ->
                    runCatching {
                        withTimeout(3000L) {
                            fs.collection("users").document(uid).delete().await()
                        }
                    }.onFailure {
                        Log.w(TAG, "Firestore hard-delete warning: ${it.message}")
                    }
                }
            }
            runCatching {
                firebaseProvider.authOrNull?.currentUser?.delete()?.await()
            }
            groupRepository.clearCache()
            authRepository.signInWithExistingCredential(credential)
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
            groupRepository.clearCache()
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
        groupRepository.clearCache()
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

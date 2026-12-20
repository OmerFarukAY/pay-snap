package com.omerfarukay.paysnap.features.auth

import android.content.Context
import android.content.ContextWrapper
import androidx.lifecycle.ViewModelStore
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.GoogleAuthProvider
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.errors.AuthCancelledException
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.di.FirebaseProvider
import com.omerfarukay.paysnap.features.auth.data.AuthRepository
import com.omerfarukay.paysnap.features.auth.domain.AccountDeletionService
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.auth.presentation.AuthViewModel
import com.omerfarukay.paysnap.features.groups.data.GroupRepository
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.GuestParticipant
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.receipts.data.ai.CloudAiConsentManager
import com.omerfarukay.paysnap.features.receipts.data.local.ReceiptArchiveRepository
import com.omerfarukay.paysnap.features.receipts.data.local.ScannedReceiptDao
import com.omerfarukay.paysnap.features.receipts.data.local.ScannedReceiptEntity
import com.omerfarukay.paysnap.features.receipts.data.local.ScannedReceiptItemEntity
import com.omerfarukay.paysnap.features.receipts.data.local.ScannedReceiptWithItems
import com.omerfarukay.paysnap.features.settings.data.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val viewModelStore = ViewModelStore()
    private val now = Date()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        testDispatcher.scheduler.advanceUntilIdle()
        Dispatchers.resetMain()
    }

    private fun awaitIoAndAdvance(
        scope: kotlinx.coroutines.test.TestScope,
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + 2_000L
        while (!condition() && System.currentTimeMillis() < deadline) {
            scope.testScheduler.advanceUntilIdle()
            if (condition()) break
            Thread.sleep(10L)
        }
        scope.testScheduler.advanceUntilIdle()
    }

    private data class Harness(
        val viewModel: AuthViewModel,
        val authRepo: FakeAuthRepository,
        val groupRepo: FakeGroupRepository,
        val dao: FakeScannedReceiptDao,
        val consentManager: FakeCloudAiConsentManager,
        val context: TestFilesContext,
    )

    private fun createHarness(
        initialUid: String? = null,
        initialProfile: UserProfile? = null,
    ): Harness {
        val context = TestFilesContext(tempFolder.newFolder())
        val authRepo = FakeAuthRepository(initialUid = initialUid, profile = initialProfile)
        val groupRepo = FakeGroupRepository()
        val preferencesRepo = PreferencesRepository(context)
        val firebaseProvider = FirebaseProvider(context)
        val accountDeletionService = AccountDeletionService(authRepo, groupRepo)
        val dao = FakeScannedReceiptDao()
        val receiptArchiveRepo = ReceiptArchiveRepository(context, dao)
        val consentManager = FakeCloudAiConsentManager(context)
        val viewModel = AuthViewModel(
            appContext = context,
            authRepository = authRepo,
            groupRepository = groupRepo,
            accountDeletionService = accountDeletionService,
            preferencesRepository = preferencesRepo,
            firebaseProvider = firebaseProvider,
            receiptArchiveRepository = receiptArchiveRepo,
            cloudAiConsentManager = consentManager,
        ).also { viewModelStore.put("vm_${System.nanoTime()}", it) }
        return Harness(viewModel, authRepo, groupRepo, dao, consentManager, context)
    }

    private fun sampleProfile(
        uid: String = "u1",
        displayName: String = "Omer",
        currency: String = "TRY",
        languageCode: String = "tr",
    ) = UserProfile(
        uid = uid,
        displayName = displayName,
        preferredCurrency = currency,
        languageCode = languageCode,
        createdAt = now,
        updatedAt = now,
    )

    @Test
    fun init_loadsProfileAndLinkedProvidersFromAuthChanges() = runTest(testDispatcher) {
        val profile = sampleProfile("u1", "Omer")
        val h = createHarness(initialUid = "u1", initialProfile = profile)
        h.authRepo.isAnonymous = false
        h.authRepo.currentEmail = "omer@example.com"
        h.authRepo.linkedProviderIds = listOf("google.com")
        h.authRepo.linkedProvidersChanges.value = listOf("google.com")

        advanceUntilIdle()

        val state = h.viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(profile, state.profile)
        assertFalse(state.isAnonymous)
        assertEquals("omer@example.com", state.currentEmail)
        assertEquals(listOf("google.com"), state.linkedProviderIds)
    }

    @Test
    fun setThemeMode_persistsAndUpdatesUiState() = runTest(testDispatcher) {
        val h = createHarness()
        advanceUntilIdle()

        h.viewModel.setThemeMode(AppThemeMode.DARK)
        awaitIoAndAdvance(this) { h.viewModel.uiState.value.themeMode == AppThemeMode.DARK }

        assertEquals(AppThemeMode.DARK, h.viewModel.uiState.value.themeMode)
    }

    @Test
    fun setDisplayName_rejectsInvalidNamesWithoutCallingAuthRepo() = runTest(testDispatcher) {
        val h = createHarness()
        advanceUntilIdle()

        for (invalid in listOf("   ", "A", "x".repeat(51))) {
            try {
                h.viewModel.setDisplayName(invalid)
                fail("Expected invalid-name AppException for '$invalid'")
            } catch (e: AppException) {
                assertEquals("invalid-name", e.code)
            }
        }

        assertEquals(0, h.authRepo.ensureAnonymousCalls)
        assertTrue(h.authRepo.savedProfiles.isEmpty())
    }

    @Test
    fun setDisplayName_trimsValidNameAndUpdatesProfile() = runTest(testDispatcher) {
        val h = createHarness()
        advanceUntilIdle()

        h.viewModel.setDisplayName("  Omer Faruk  ", preferredCurrency = "USD", languageCode = "en")
        advanceUntilIdle()

        assertEquals(1, h.authRepo.ensureAnonymousCalls)
        assertEquals(1, h.authRepo.savedProfiles.size)
        val saved = h.authRepo.savedProfiles.single()
        assertEquals("Omer Faruk", saved.displayName)
        assertEquals("USD", saved.preferredCurrency)
        assertEquals("en", saved.languageCode)
        assertEquals(saved, h.viewModel.uiState.value.profile)
    }

    @Test
    fun updateDisplayName_validatesAndUpdatesRepositoryAndState() = runTest(testDispatcher) {
        val h = createHarness(initialUid = "u1", initialProfile = sampleProfile("u1", "Old Name"))
        advanceUntilIdle()

        for (invalid in listOf("A", "x".repeat(51))) {
            try {
                h.viewModel.updateDisplayName(invalid)
                fail("Expected invalid-name AppException")
            } catch (e: AppException) {
                assertEquals("invalid-name", e.code)
            }
        }
        assertTrue(h.authRepo.updatedDisplayNames.isEmpty())

        h.viewModel.updateDisplayName("  New Name  ")
        assertEquals(listOf("New Name"), h.authRepo.updatedDisplayNames)
        assertEquals("New Name", h.viewModel.uiState.value.profile?.displayName)
    }

    @Test
    fun updatePreferredCurrency_trimsAndUppercases() = runTest(testDispatcher) {
        val h = createHarness(initialUid = "u1", initialProfile = sampleProfile("u1", "Omer", "TRY"))
        advanceUntilIdle()

        h.viewModel.updatePreferredCurrency("  eur ")

        assertEquals(listOf("EUR"), h.authRepo.updatedCurrencies)
        assertEquals("EUR", h.viewModel.uiState.value.profile?.preferredCurrency)
    }

    @Test
    fun signInWithGoogle_resetsLoadingOnCancelAndRefreshesProfileOnSuccess() = runTest(testDispatcher) {
        val h = createHarness(initialUid = null, initialProfile = null)
        advanceUntilIdle()

        h.authRepo.googleSignInError = AuthCancelledException()
        try {
            h.viewModel.signInWithGoogle(h.context)
            fail("Expected AuthCancelledException")
        } catch (_: AuthCancelledException) {
            // Expected
        }
        assertFalse(h.viewModel.uiState.value.isGoogleSigningIn)

        val googleProfile = sampleProfile("g-uid", "Google User")
        h.authRepo.googleSignInError = null
        h.authRepo.googleSignInSuccessProfile = googleProfile
        h.viewModel.signInWithGoogle(h.context)
        advanceUntilIdle()

        assertFalse(h.viewModel.uiState.value.isGoogleSigningIn)
        assertEquals(googleProfile, h.viewModel.uiState.value.profile)
    }

    @Test
    fun switchToExistingAccount_whenOwnershipBlocked_abortsBeforeAnyCleanupOrSignIn() = runTest(testDispatcher) {
        val h = createHarness(initialUid = "anon-1", initialProfile = sampleProfile("anon-1", "Guest"))
        h.groupRepo.ownedGroups = listOf(
            GroupModel(
                id = "g1",
                name = "Trip",
                defaultCurrency = "TRY",
                inviteCode = "DNK-123456",
                createdBy = "anon-1",
                createdAt = now,
                updatedAt = now,
                memberCount = 2,
                memberUids = listOf("anon-1", "u2"),
            )
        )
        h.groupRepo.membersByGroup["g1"] = listOf(
            GroupMember("anon-1", "Guest", MemberRole.OWNER, now),
            GroupMember("u2", "Friend", MemberRole.MEMBER, now),
        )
        advanceUntilIdle()

        val cred = GoogleAuthProvider.getCredential("id-token", null)
        try {
            h.viewModel.switchToExistingAccount(cred)
            fail("Expected ownership-transfer-required")
        } catch (e: AppException) {
            assertEquals("ownership-transfer-required", e.code)
        }

        assertTrue(h.groupRepo.deletedGroups.isEmpty())
        assertTrue(h.authRepo.deletedUserDocs.isEmpty())
        assertEquals(0, h.groupRepo.clearCacheCalls)
        assertEquals(0, h.consentManager.revokeCalls)
        assertEquals(0, h.dao.deleteAllCalls)
        assertTrue(h.authRepo.signedInCredentials.isEmpty())
    }

    @Test
    fun switchToExistingAccount_whenUnblocked_cleansDataClearsCachesAndSignsIn() = runTest(testDispatcher) {
        val h = createHarness(initialUid = "anon-1", initialProfile = sampleProfile("anon-1", "Guest"))
        h.groupRepo.ownedGroups = listOf(
            GroupModel(
                id = "solo",
                name = "Solo",
                defaultCurrency = "TRY",
                inviteCode = "DNK-111111",
                createdBy = "anon-1",
                createdAt = now,
                updatedAt = now,
                memberCount = 1,
                memberUids = listOf("anon-1"),
            )
        )
        h.groupRepo.membersByGroup["solo"] = listOf(GroupMember("anon-1", "Guest", MemberRole.OWNER, now))
        advanceUntilIdle()

        val targetProfile = sampleProfile("google-2", "Real User")
        h.authRepo.nextCredentialProfile = targetProfile
        val cred = GoogleAuthProvider.getCredential("id-token", null)

        h.viewModel.switchToExistingAccount(cred)
        awaitIoAndAdvance(this) { h.dao.deleteAllCalls == 1 }

        assertEquals(listOf("solo"), h.groupRepo.deletedGroups)
        assertEquals(listOf("anon-1"), h.authRepo.deletedUserDocs)
        assertEquals(1, h.groupRepo.clearCacheCalls)
        assertEquals(1, h.consentManager.revokeCalls)
        assertEquals(1, h.dao.deleteAllCalls)
        assertEquals(listOf(cred), h.authRepo.signedInCredentials)
        assertEquals(targetProfile, h.viewModel.uiState.value.profile)
    }

    @Test
    fun deleteAccountFull_deletesAccountClearsCachesAndResetsUiState() = runTest(testDispatcher) {
        val h = createHarness(initialUid = "u1", initialProfile = sampleProfile("u1", "Omer"))
        h.authRepo.isAnonymous = false
        h.authRepo.currentEmail = "omer@example.com"
        h.authRepo.linkedProviderIds = listOf("google.com")
        advanceUntilIdle()

        h.viewModel.deleteAccountFull(null)
        awaitIoAndAdvance(this) { h.dao.deleteAllCalls == 1 }

        assertEquals(listOf("u1"), h.authRepo.deletedUserDocs)
        assertEquals(1, h.authRepo.deleteFirebaseAuthAccountCalls)
        assertEquals(1, h.groupRepo.clearCacheCalls)
        assertEquals(1, h.consentManager.revokeCalls)
        assertEquals(1, h.dao.deleteAllCalls)

        val state = h.viewModel.uiState.value
        assertNull(state.profile)
        assertTrue(state.isAnonymous)
        assertTrue(state.linkedProviderIds.isEmpty())
        assertNull(state.currentEmail)
        assertFalse(state.isLoading)
    }

    @Test
    fun signOut_clearsCachesSignsOutAndResetsUiState() = runTest(testDispatcher) {
        val h = createHarness(initialUid = "u1", initialProfile = sampleProfile("u1", "Omer"))
        h.authRepo.isAnonymous = false
        h.authRepo.currentEmail = "omer@example.com"
        h.authRepo.linkedProviderIds = listOf("google.com")
        val reportsDir = File(h.context.cacheDir, "reports").apply { mkdirs() }
        val exportedPdf = File(reportsDir, "denk_trip_123.pdf").apply { writeText("pdf") }
        advanceUntilIdle()

        h.viewModel.signOut()
        awaitIoAndAdvance(this) { h.dao.deleteAllCalls == 1 && !reportsDir.exists() }

        assertEquals(1, h.authRepo.signOutCalls)
        assertEquals(1, h.groupRepo.clearCacheCalls)
        assertEquals(1, h.consentManager.revokeCalls)
        assertEquals(1, h.dao.deleteAllCalls)
        assertFalse(exportedPdf.exists())
        assertFalse(reportsDir.exists())

        val state = h.viewModel.uiState.value
        assertNull(state.profile)
        assertTrue(state.isAnonymous)
        assertTrue(state.linkedProviderIds.isEmpty())
        assertNull(state.currentEmail)
        assertNotNull(state)
    }

    @Test
    fun signOut_thenSignInAgainInSameSessionSucceeds() = runTest(testDispatcher) {
        val h = createHarness(initialUid = "u1", initialProfile = sampleProfile("u1", "Omer"))
        advanceUntilIdle()

        h.viewModel.signOut()
        awaitIoAndAdvance(this) { h.dao.deleteAllCalls == 1 }
        assertNull(h.viewModel.uiState.value.profile)

        val nextProfile = sampleProfile("u2", "Second User")
        h.authRepo.googleSignInSuccessProfile = nextProfile
        h.viewModel.signInWithGoogle(h.context)
        advanceUntilIdle()

        assertEquals(nextProfile, h.viewModel.uiState.value.profile)
    }

    @Test
    fun deleteAccountFull_deletesExportedReportsCache() = runTest(testDispatcher) {
        val h = createHarness(initialUid = "u1", initialProfile = sampleProfile("u1", "Omer"))
        val reportsDir = File(h.context.cacheDir, "reports").apply { mkdirs() }
        val exportedPdf = File(reportsDir, "denk_summary.pdf").apply { writeText("pdf") }
        advanceUntilIdle()

        h.viewModel.deleteAccountFull(null)
        awaitIoAndAdvance(this) { h.dao.deleteAllCalls == 1 && !reportsDir.exists() }

        assertFalse(exportedPdf.exists())
        assertFalse(reportsDir.exists())
    }

    private class TestFilesContext(private val tempDir: File) : ContextWrapper(null) {
        private val cacheRoot = File(tempDir, "cache").apply { mkdirs() }
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = tempDir
        override fun getCacheDir(): File = cacheRoot
    }

    private class FakeCloudAiConsentManager(context: Context) : CloudAiConsentManager(context) {
        var revokeCalls = 0
        override fun revokeConsent() {
            revokeCalls += 1
        }
    }

    private class FakeScannedReceiptDao : ScannedReceiptDao {
        var deleteAllCalls = 0
        override suspend fun insertReceipt(receipt: ScannedReceiptEntity) = Unit
        override suspend fun insertItems(items: List<ScannedReceiptItemEntity>) = Unit
        override suspend fun deleteItemsByExpenseId(expenseId: String) = Unit
        override fun observeByExpenseId(expenseId: String): Flow<ScannedReceiptWithItems?> = emptyFlow()
        override suspend fun getByExpenseId(expenseId: String): ScannedReceiptWithItems? = null
        override fun observeByGroupId(groupId: String): Flow<List<ScannedReceiptWithItems>> = emptyFlow()
        override suspend fun getByGroupId(groupId: String): List<ScannedReceiptWithItems> = emptyList()
        override suspend fun deleteByExpenseId(expenseId: String) = Unit
        override suspend fun deleteByGroupId(groupId: String) = Unit
        override suspend fun deleteAll() {
            deleteAllCalls += 1
        }
    }

    private class FakeAuthRepository(
        initialUid: String? = null,
        var profile: UserProfile? = null,
    ) : AuthRepository {
        override val authStateChanges = MutableStateFlow(initialUid)
        override val linkedProvidersChanges = MutableStateFlow<List<String>>(emptyList())
        override val currentUid: String? get() = authStateChanges.value
        override var isAnonymous: Boolean = true
        override var isRecentLogin: Boolean = true
        override var linkedProviderIds: List<String> = emptyList()
        override var currentEmail: String? = null

        var ensureAnonymousCalls = 0
        var signOutCalls = 0
        var deleteFirebaseAuthAccountCalls = 0
        var googleSignInError: Throwable? = null
        var googleSignInSuccessProfile: UserProfile? = null
        var nextCredentialProfile: UserProfile? = null

        val savedProfiles = mutableListOf<UserProfile>()
        val updatedDisplayNames = mutableListOf<String>()
        val updatedCurrencies = mutableListOf<String>()
        val deletedUserDocs = mutableListOf<String>()
        val signedInCredentials = mutableListOf<AuthCredential>()

        override suspend fun ensureAnonymousUser(): String {
            ensureAnonymousCalls += 1
            val uid = currentUid ?: "anon-generated"
            authStateChanges.value = uid
            return uid
        }

        override suspend fun fetchUserProfile(): UserProfile? = profile

        override suspend fun saveUserProfile(profile: UserProfile) {
            savedProfiles.add(profile)
            this.profile = profile
        }

        override suspend fun updateDisplayName(newName: String) {
            updatedDisplayNames.add(newName)
            profile = profile?.copy(displayName = newName)
        }

        override suspend fun updatePreferredCurrency(currencyCode: String) {
            updatedCurrencies.add(currencyCode)
            profile = profile?.copy(preferredCurrency = currencyCode)
        }

        override suspend fun updateLanguageCode(languageCode: String) {
            profile = profile?.copy(languageCode = languageCode)
        }

        override suspend fun deleteAccount(activityContext: Context?) = Unit
        override suspend fun ensureRecentLoginForDeletion(activityContext: Context?) = Unit

        override suspend fun deleteFirebaseAuthAccount(activityContext: Context?) {
            deleteFirebaseAuthAccountCalls += 1
            profile = null
            isAnonymous = true
            linkedProviderIds = emptyList()
            currentEmail = null
            authStateChanges.value = null
        }

        override suspend fun deleteUserDocument(uid: String) {
            deletedUserDocs.add(uid)
        }

        override suspend fun linkGoogleAccount(activityContext: Context) = Unit
        override suspend fun linkCredential(credential: AuthCredential) = Unit

        override suspend fun signInWithExistingCredential(credential: AuthCredential) {
            signedInCredentials.add(credential)
            nextCredentialProfile?.let {
                profile = it
                authStateChanges.value = it.uid
            }
        }

        override suspend fun signInWithGoogle(activityContext: Context) {
            googleSignInError?.let { throw it }
            googleSignInSuccessProfile?.let {
                profile = it
                isAnonymous = false
                authStateChanges.value = it.uid
            }
        }

        override suspend fun signOut() {
            signOutCalls += 1
            profile = null
            isAnonymous = true
            linkedProviderIds = emptyList()
            currentEmail = null
            authStateChanges.value = null
        }
    }

    private class FakeGroupRepository : GroupRepository {
        var ownedGroups: List<GroupModel> = emptyList()
        var memberOnlyGroupIds: List<String> = emptyList()
        val membersByGroup = mutableMapOf<String, List<GroupMember>>()
        val deletedGroups = mutableListOf<String>()
        var clearCacheCalls = 0

        override fun clearCache() {
            clearCacheCalls += 1
        }

        override suspend fun getOwnedGroups(uid: String): List<GroupModel> = ownedGroups
        override suspend fun getMemberOnlyGroupIds(uid: String): List<String> = memberOnlyGroupIds
        override suspend fun getGroupMembersList(groupId: String): List<GroupMember> =
            membersByGroup[groupId].orEmpty()

        override suspend fun deleteGroup(groupId: String) {
            deletedGroups.add(groupId)
        }

        override fun watchGuests(groupId: String): Flow<List<GuestParticipant>> = emptyFlow()
        override suspend fun saveGuest(groupId: String, guestId: String?, name: String) = Unit
        override suspend fun archiveGuest(groupId: String, guestId: String) = Unit
        override suspend fun restoreGuest(groupId: String, guestId: String) = Unit
        override suspend fun renameGroup(groupId: String, name: String) = Unit
        override fun watchUserGroups(uid: String): Flow<List<GroupModel>> = emptyFlow()
        override fun watchGroup(groupId: String): Flow<GroupModel?> = emptyFlow()
        override suspend fun getGroup(groupId: String): GroupModel? = null
        override suspend fun createGroup(name: String, description: String?, defaultCurrency: String, creator: UserProfile): GroupModel =
            error("unused")
        override suspend fun resolveInviteCode(inviteCode: String): GroupModel = error("unused")
        override suspend fun createJoinRequest(inviteCode: String, user: UserProfile): JoinRequestModel = error("unused")
        override fun watchGroupJoinRequests(groupId: String): Flow<List<JoinRequestModel>> = emptyFlow()
        override fun watchUserJoinRequests(uid: String): Flow<List<JoinRequestModel>> = emptyFlow()
        override suspend fun approveJoinRequest(groupId: String, request: JoinRequestModel, approvedBy: String) = Unit
        override suspend fun rejectJoinRequest(groupId: String, requestUid: String, rejectedBy: String) = Unit
        override suspend fun undoRejectJoinRequest(groupId: String, requestUid: String) = Unit
        override suspend fun getJoinRequest(groupId: String, uid: String): JoinRequestModel? = null
        override suspend fun cancelJoinRequest(groupId: String, uid: String) = Unit
        override suspend fun deleteUserJoinRequest(groupId: String, uid: String) = Unit
        override fun watchGroupMembers(groupId: String): Flow<List<GroupMember>> = emptyFlow()
        override suspend fun checkIfUserIsMember(groupId: String, uid: String): Boolean = false
        override suspend fun leaveGroup(groupId: String, uid: String) = Unit
        override suspend fun removeMember(groupId: String, uid: String, removedBy: String?) = Unit
        override suspend fun transferOwnership(groupId: String, currentOwnerUid: String, newOwnerUid: String, newOwnerDisplayName: String) = Unit
        override suspend fun leaveGroupAsNonOwner(groupId: String, uid: String, isAccountDeletion: Boolean) = Unit
        override suspend fun anonymizeUserInSettlements(groupId: String, uid: String) = Unit
        override suspend fun updateMemberRole(groupId: String, uid: String, newRole: MemberRole) = Unit
    }
}

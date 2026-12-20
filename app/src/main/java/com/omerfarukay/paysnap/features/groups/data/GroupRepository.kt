package com.omerfarukay.paysnap.features.groups.data

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.errors.PresentationSafety
import com.omerfarukay.paysnap.di.FirebaseProvider
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupBalanceCalculator
import com.omerfarukay.paysnap.features.groups.domain.GuestParticipant
import com.omerfarukay.paysnap.features.groups.domain.GuestRoster
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupMembershipPolicy
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.GroupRenamePolicy
import com.omerfarukay.paysnap.features.groups.domain.InviteCodeGenerator
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestStatus
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.receipts.data.local.ReceiptArchiveRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

interface GroupRepository {
    fun watchGuests(groupId: String): Flow<List<GuestParticipant>>
    suspend fun saveGuest(groupId: String, guestId: String?, name: String)
    suspend fun archiveGuest(groupId: String, guestId: String)
    suspend fun restoreGuest(groupId: String, guestId: String)
    suspend fun renameGroup(groupId: String, name: String)
    suspend fun deleteGroup(groupId: String)
    fun watchUserGroups(uid: String): Flow<List<GroupModel>>
    fun watchGroup(groupId: String): Flow<GroupModel?>
    suspend fun getGroup(groupId: String): GroupModel?
    suspend fun createGroup(
        name: String,
        description: String? = null,
        defaultCurrency: String,
        creator: UserProfile,
    ): GroupModel

    suspend fun resolveInviteCode(inviteCode: String): GroupModel
    suspend fun createJoinRequest(inviteCode: String, user: UserProfile): JoinRequestModel
    fun watchGroupJoinRequests(groupId: String): Flow<List<JoinRequestModel>>
    fun watchUserJoinRequests(uid: String): Flow<List<JoinRequestModel>>
    suspend fun approveJoinRequest(groupId: String, request: JoinRequestModel, approvedBy: String)
    suspend fun rejectJoinRequest(groupId: String, requestUid: String, rejectedBy: String)
    suspend fun undoRejectJoinRequest(groupId: String, requestUid: String)
    suspend fun getJoinRequest(groupId: String, uid: String): JoinRequestModel?
    suspend fun cancelJoinRequest(groupId: String, uid: String)
    suspend fun deleteUserJoinRequest(groupId: String, uid: String)
    fun watchGroupMembers(groupId: String): Flow<List<GroupMember>>
    suspend fun checkIfUserIsMember(groupId: String, uid: String): Boolean
    suspend fun isUserRemovedFromGroupOnServer(groupId: String, uid: String): Boolean = true
    suspend fun leaveGroup(groupId: String, uid: String)
    suspend fun removeMember(groupId: String, uid: String, removedBy: String? = null)
    suspend fun getOwnedGroups(uid: String): List<GroupModel>
    suspend fun getMemberOnlyGroupIds(uid: String): List<String>
    suspend fun transferOwnership(
        groupId: String,
        currentOwnerUid: String,
        newOwnerUid: String,
        newOwnerDisplayName: String,
    )

    suspend fun getGroupMembersList(groupId: String): List<GroupMember>
    suspend fun leaveGroupAsNonOwner(groupId: String, uid: String, isAccountDeletion: Boolean = true)
    suspend fun anonymizeUserInSettlements(groupId: String, uid: String)
    suspend fun updateMemberRole(groupId: String, uid: String, newRole: MemberRole)
    fun clearCache()
}

@Singleton
class FirestoreGroupRepository @Inject constructor(
    private val firebaseProvider: FirebaseProvider,
    private val receiptArchiveRepository: ReceiptArchiveRepository,
) : GroupRepository {

    private val groupCache = ConcurrentHashMap<String, GroupModel>()

    override fun clearCache() {
        groupCache.clear()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun watchUserGroups(uid: String): Flow<List<GroupModel>> {
        val firestore = firebaseProvider.firestoreOrNull ?: return flowOf(emptyList())
        val groupIds = callbackFlow {
            val registration = firestore.collection("users").document(uid).collection("user_groups")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(AppException.fromFirebase(error))
                    } else {
                        trySend(snapshot?.documents.orEmpty().map { it.id })
                    }
                }
            awaitClose { registration.remove() }
        }

        // The index establishes membership. Observe the canonical documents for live metadata.
        return groupIds.distinctUntilChanged().flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyList())
            else combine(ids.map(::watchGroup)) { groups -> groups.filterNotNull() }
        }
    }

    override fun watchGroup(groupId: String): Flow<GroupModel?> {
        val firestore = firebaseProvider.firestoreOrNull ?: return flowOf(null)
        return callbackFlow {
            val docRef = firestore.collection("groups").document(groupId)
            val lock = Any()
            var isClosed = false
            var currentRegistration: ListenerRegistration? = null
            var verifyJob: Job? = null
            var permissionRetryCount = 0

            fun attachListener() {
                synchronized(lock) {
                    if (isClosed) return
                    currentRegistration?.remove()
                    currentRegistration = docRef.addSnapshotListener { doc, error ->
                        if (error != null) {
                            Log.w(TAG, "watchGroup($groupId) listener error (${error.code}): ${error.message}")
                            if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                                synchronized(lock) {
                                    if (isClosed) return@addSnapshotListener
                                    verifyJob?.cancel()
                                    verifyJob = launch {
                                        delay(300L)
                                        val serverResult = runCatching { docRef.get(Source.SERVER).await() }
                                        val serverDoc = serverResult.getOrNull()
                                        if (serverDoc != null) {
                                            if (serverDoc.exists() && serverDoc.data != null) {
                                                val model = GroupModel.fromMap(serverDoc.data!!, serverDoc.id)
                                                groupCache[groupId] = model
                                                trySend(model)
                                                val shouldReattach = synchronized(lock) {
                                                    if (!isClosed && permissionRetryCount < 2) {
                                                        permissionRetryCount += 1
                                                        true
                                                    } else false
                                                }
                                                if (shouldReattach) attachListener()
                                            } else {
                                                groupCache.remove(groupId)
                                                trySend(null)
                                            }
                                        } else {
                                            val err = serverResult.exceptionOrNull()
                                            if (err is CancellationException) throw err
                                            if (err is FirebaseFirestoreException &&
                                                err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                                            ) {
                                                groupCache.remove(groupId)
                                                trySend(null)
                                            }
                                        }
                                    }
                                }
                            }
                            return@addSnapshotListener
                        }
                        if (doc == null || !doc.exists() || doc.data == null) {
                            // Local cache misses before server sync do not prove the group was deleted or access revoked.
                            if (doc?.metadata?.isFromCache == true) return@addSnapshotListener
                            groupCache.remove(groupId)
                            trySend(null)
                        } else {
                            synchronized(lock) { permissionRetryCount = 0 }
                            val model = GroupModel.fromMap(doc.data!!, doc.id)
                            groupCache[groupId] = model
                            trySend(model)
                        }
                    }
                }
            }

            attachListener()
            awaitClose {
                synchronized(lock) {
                    isClosed = true
                    verifyJob?.cancel()
                    currentRegistration?.remove()
                }
            }
        }
    }

    override suspend fun getGroup(groupId: String): GroupModel? {
        val firestore = firebaseProvider.requireFirestore()
        return try {
            val doc = firestore.collection("groups").document(groupId).get().await()
            if (!doc.exists() || doc.data == null) return null
            GroupModel.fromMap(doc.data!!, doc.id).also { groupCache[groupId] = it }
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun createGroup(
        name: String,
        description: String?,
        defaultCurrency: String,
        creator: UserProfile,
    ): GroupModel {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty() || trimmedName.length > 60) {
            throw AppException(
                message = "Group name must be between 1 and 60 characters.",
                code = "invalid-name",
            )
        }
        val firestore = firebaseProvider.requireFirestore()
        try {
            val groupId = UUID.randomUUID().toString()
            var inviteCode = InviteCodeGenerator.generate()
            for (attempt in 0 until 3) {
                val existing = firestore.collection("invites").document(inviteCode).get().await()
                if (!existing.exists()) break
                inviteCode = InviteCodeGenerator.generate()
            }

            val now = Date()
            val upperCurrency = defaultCurrency.uppercase(java.util.Locale.ROOT)
            val newGroup = GroupModel(
                id = groupId,
                name = trimmedName,
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                defaultCurrency = upperCurrency,
                inviteCode = inviteCode,
                createdBy = creator.uid,
                createdAt = now,
                updatedAt = now,
                memberCount = 1,
                memberUids = listOf(creator.uid),
                active = true,
            )
            val creatorMember = GroupMember(
                uid = creator.uid,
                displayName = creator.displayName,
                role = MemberRole.OWNER,
                joinedAt = now,
            )

            val batch = firestore.batch()
            val groupRef = firestore.collection("groups").document(groupId)
            batch.set(groupRef, newGroup.toMap())

            val memberRef = groupRef.collection("members").document(creator.uid)
            batch.set(memberRef, creatorMember.toMap())

            val userGroupRef = firestore.collection("users")
                .document(creator.uid)
                .collection("user_groups")
                .document(groupId)
            batch.set(
                userGroupRef,
                newGroup.toMap() + mapOf(
                    "groupId" to groupId,
                    "joinedAt" to Timestamp(now),
                )
            )

            val inviteRef = firestore.collection("invites").document(inviteCode)
            batch.set(
                inviteRef,
                mapOf(
                    "inviteCode" to inviteCode,
                    "groupId" to groupId,
                    "groupName" to trimmedName,
                    "defaultCurrency" to upperCurrency,
                    "memberCount" to 1,
                    "createdBy" to creator.uid,
                    "createdAt" to Timestamp(now),
                    "active" to true,
                )
            )

            batch.commit().await()
            groupCache[groupId] = newGroup
            return newGroup
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override fun watchGuests(groupId: String): Flow<List<GuestParticipant>> {
        val firestore = firebaseProvider.firestoreOrNull ?: return flowOf(emptyList())
        return callbackFlow {
            var hasSnapshot = false
            val registration = firestore.collection("groups").document(groupId)
                .collection("guests").document("roster")
                .addSnapshotListener { snapshot, error ->
                    if (error == null) {
                        hasSnapshot = true
                        trySend(GuestRoster.fromMap(snapshot?.data).participants)
                    } else if (!hasSnapshot) {
                        // Groups remain usable with rules deployed before guest support.
                        trySend(emptyList())
                    }
                }
            awaitClose { registration.remove() }
        }
    }

    override suspend fun saveGuest(groupId: String, guestId: String?, name: String) {
        val validatedName = GuestRoster.validName(name)
            ?: throw AppException("Invalid guest name.", "invalid-guest-name")
        val id = guestId ?: GuestParticipant.newId()
        updateGuestRoster(groupId, id) { it.update(id, validatedName, create = guestId == null) }
    }

    override suspend fun archiveGuest(groupId: String, guestId: String) {
        PresentationSafety.requireDestructiveActionAllowed()
        updateGuestRoster(groupId, guestId, checkArchiveBalance = true) {
            it.update(guestId, name = null, create = false)
        }
    }

    override suspend fun restoreGuest(groupId: String, guestId: String) {
        updateGuestRoster(groupId, guestId) { it.restore(guestId) }
    }

    private suspend fun updateGuestRoster(
        groupId: String,
        guestId: String,
        checkArchiveBalance: Boolean = false,
        update: (GuestRoster) -> GuestRoster,
    ) {
        if (!GuestParticipant.isGuestId(guestId)) throw AppException("Guest not found.", "not-found")
        val auth = firebaseProvider.requireAuth()
        val uid = auth.currentUser?.uid ?: throw AppException("Access restricted.", "permission-denied")
        val firestore = firebaseProvider.requireFirestore()
        val groupRef = firestore.collection("groups").document(groupId)
        val memberRef = groupRef.collection("members").document(uid)
        val rosterRef = groupRef.collection("guests").document("roster")
        try {
            if (checkArchiveBalance) {
                // Use server ledger data. Even if a later ledger edit creates a balance,
                // archived guests remain in the ledger and can still settle it.
                val group = groupRef.get(Source.SERVER).await()
                val member = memberRef.get(Source.SERVER).await()
                if (!GroupRenamePolicy.canRename(
                        uid, group.getString("createdBy"), (group.get("memberUids") as? List<*>)?.contains(uid),
                        member.exists() && member.get("leftAt") == null,
                        member.getString("role") == MemberRole.ADMIN.firestoreValue,
                    )
                ) throw AppException("Access restricted.", "permission-denied")
                val expenses = groupRef.collection("expenses").get(Source.SERVER).await().documents.map { doc ->
                    ExpenseModel.fromMap(checkNotNull(doc.data), doc.id)
                }
                val settlements = groupRef.collection("settlements").get(Source.SERVER).await().documents.map { doc ->
                    SettlementRecord.fromMap(checkNotNull(doc.data), doc.id)
                }
                val summaries = GroupBalanceCalculator.calculateByCurrency(
                    expenses, emptyList(), group.getString("defaultCurrency") ?: "TRY", settlements,
                )
                if (!GuestRoster.canArchive(guestId, summaries)) {
                    throw AppException("Guest balance must be settled.", "guest-open-balance")
                }
            }
            firestore.runTransaction { transaction ->
                val group = transaction.get(groupRef)
                val member = transaction.get(memberRef)
                if (auth.currentUser?.uid != uid || !GroupRenamePolicy.canRename(
                        uid, group.getString("createdBy"), (group.get("memberUids") as? List<*>)?.contains(uid),
                        member.exists() && member.get("leftAt") == null,
                        member.getString("role") == MemberRole.ADMIN.firestoreValue,
                    )
                ) throw AppException("Access restricted.", "permission-denied")
                val roster = GuestRoster.fromMap(transaction.get(rosterRef).data)
                val updated = update(roster)
                if (updated != roster) transaction.set(rosterRef, updated.toMap(guestId))
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun renameGroup(groupId: String, name: String) {
        val newName = GroupRenamePolicy.validName(name) ?: throw AppException(
            "Invalid group name.", "invalid-name",
        )
        val auth = firebaseProvider.requireAuth()
        val uid = auth.currentUser?.uid ?: throw AppException("Access restricted.", "permission-denied")
        val firestore = firebaseProvider.requireFirestore()
        val groupRef = firestore.collection("groups").document(groupId)
        try {
            firestore.runTransaction { transaction ->
                val group = transaction.get(groupRef)
                if (!group.exists()) throw AppException("Group not found.", "not-found")
                val member = transaction.get(groupRef.collection("members").document(uid))
                val memberUids = group.get("memberUids") as? List<*>
                if (auth.currentUser?.uid != uid || !GroupRenamePolicy.canRename(
                        uid = uid,
                        creatorUid = group.getString("createdBy"),
                        listedMember = memberUids?.contains(uid),
                        activeMember = member.exists() && member.get("leftAt") == null,
                        admin = member.getString("role") == MemberRole.ADMIN.firestoreValue,
                    )
                ) {
                    throw AppException("Access restricted.", "permission-denied")
                }
                if (newName == group.getString("name")) return@runTransaction

                val invite = group.getString("inviteCode")?.takeIf { it.isNotBlank() }
                    ?.let { transaction.get(firestore.collection("invites").document(it)) }
                transaction.update(groupRef, mapOf("name" to newName, "updatedAt" to FieldValue.serverTimestamp()))
                if (invite?.getString("groupId") == groupId) {
                    transaction.update(invite.reference, "groupName", newName)
                }
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun resolveInviteCode(inviteCode: String): GroupModel {
        val cleanCode = InviteCodeGenerator.sanitize(inviteCode)
        if (!InviteCodeGenerator.isValidFormat(cleanCode)) {
            throw AppException(
                message = "Invalid invite code format. Expected DNK-XXXXXX.",
                code = "invalid-code-format",
            )
        }
        val firestore = firebaseProvider.requireFirestore()
        try {
            val inviteDoc = firestore.collection("invites").document(cleanCode).get().await()
            if (!inviteDoc.exists() || inviteDoc.data == null) {
                throw AppException(
                    message = "Invite code not found or expired.",
                    code = "invite-not-found",
                )
            }
            val data = inviteDoc.data!!
            val isActive = (data["active"] as? Boolean) ?: true
            if (!isActive) {
                throw AppException(
                    message = "This invite code is no longer active.",
                    code = "invite-inactive",
                )
            }
            val groupId = data["groupId"] as String
            val groupName = (data["groupName"] as? String) ?: ""
            val defaultCurrency = (data["defaultCurrency"] as? String) ?: "TRY"
            val createdBy = (data["createdBy"] as? String) ?: ""
            val createdAt = (data["createdAt"] as? Timestamp)?.toDate() ?: Date()

            return GroupModel(
                id = groupId,
                name = groupName,
                defaultCurrency = defaultCurrency,
                inviteCode = cleanCode,
                createdBy = createdBy,
                createdAt = createdAt,
                updatedAt = createdAt,
                memberCount = (data["memberCount"] as? Number)?.toInt() ?: 1,
                active = isActive,
            )
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun createJoinRequest(inviteCode: String, user: UserProfile): JoinRequestModel {
        val group = resolveInviteCode(inviteCode)
        val firestore = firebaseProvider.requireFirestore()
        val now = Date()
        try {
            val isMember = checkIfUserIsMember(groupId = group.id, uid = user.uid)
            if (isMember) {
                throw AppException(
                    message = "You are already a member of this group.",
                    code = "already-member",
                )
            }

            val requestRef = firestore.collection("groups")
                .document(group.id)
                .collection("joinRequests")
                .document(user.uid)
            val existingReq = requestRef.get().await()
            var rejectionCount = 0
            var createdAt = now

            if (existingReq.exists() && existingReq.data != null) {
                val existingModel = JoinRequestModel.fromMap(existingReq.data!!, existingReq.id)
                if (existingModel.isPending) {
                    throw AppException(
                        message = "You already have a pending request for this group.",
                        code = "request-already-pending",
                    )
                }
                rejectionCount = existingModel.rejectionCount
                if (rejectionCount >= 3) {
                    throw AppException(
                        message = "You have reached the limit to join this group.",
                        code = "rejection-limit-reached",
                    )
                }
                createdAt = existingModel.createdAt
            }

            val requestModel = JoinRequestModel(
                id = user.uid,
                groupId = group.id,
                uid = user.uid,
                displayName = user.displayName,
                status = JoinRequestStatus.PENDING,
                inviteCode = group.inviteCode,
                createdAt = createdAt,
                updatedAt = now,
                rejectionCount = rejectionCount,
                groupName = group.name,
                defaultCurrency = group.defaultCurrency,
            )

            val existingStatus = if (existingReq.exists() && existingReq.data != null) {
                JoinRequestModel.fromMap(existingReq.data!!, existingReq.id).status
            } else {
                null
            }

            if (existingStatus != null && existingStatus != JoinRequestStatus.REJECTED) {
                // Prior approved or cancelled doc cannot be updated to pending by rule; delete first.
                requestRef.delete().await()
            }

            val userReqRef = firestore.collection("users")
                .document(user.uid)
                .collection("join_requests")
                .document(group.id)

            val batch = firestore.batch()
            if (existingStatus == JoinRequestStatus.REJECTED) {
                batch.update(
                    requestRef,
                    mapOf(
                        "status" to JoinRequestStatus.PENDING.firestoreValue,
                        "inviteCode" to group.inviteCode,
                        "updatedAt" to Timestamp(now),
                        "resolvedAt" to FieldValue.delete(),
                        "resolvedBy" to FieldValue.delete(),
                    )
                )
            } else {
                batch.set(requestRef, requestModel.toMap())
            }

            batch.set(
                userReqRef,
                requestModel.toMap() + mapOf(
                    "groupName" to group.name,
                    "defaultCurrency" to group.defaultCurrency,
                )
            )
            batch.commit().await()

            return requestModel
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override fun watchGroupJoinRequests(groupId: String): Flow<List<JoinRequestModel>> {
        val firestore = firebaseProvider.firestoreOrNull ?: return flowOf(emptyList())
        return callbackFlow {
            val registration = firestore.collection("groups")
                .document(groupId)
                .collection("joinRequests")
                .whereEqualTo("status", "pending")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val list = snapshot?.documents?.mapNotNull { doc ->
                        doc.data?.let { JoinRequestModel.fromMap(it, doc.id) }
                    } ?: emptyList()
                    trySend(list)
                }
            awaitClose { registration.remove() }
        }
    }

    override fun watchUserJoinRequests(uid: String): Flow<List<JoinRequestModel>> {
        val firestore = firebaseProvider.firestoreOrNull ?: return flowOf(emptyList())
        return callbackFlow {
            val registration = firestore.collection("users")
                .document(uid)
                .collection("join_requests")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val list = snapshot?.documents?.mapNotNull { doc ->
                        doc.data?.let { JoinRequestModel.fromMap(it, doc.id) }
                    } ?: emptyList()
                    trySend(list)
                }
            awaitClose { registration.remove() }
        }
    }

    override suspend fun approveJoinRequest(
        groupId: String,
        request: JoinRequestModel,
        approvedBy: String,
    ) {
        val firestore = firebaseProvider.requireFirestore()
        val now = Date()
        val tsNow = Timestamp(now)
        try {
            val groupRef = firestore.collection("groups").document(groupId)
            val reqRef = groupRef.collection("joinRequests").document(request.uid)
            val memberRef = groupRef.collection("members").document(request.uid)
            val userGroupRef = firestore.collection("users")
                .document(request.uid)
                .collection("user_groups")
                .document(groupId)
            val userReqRef = firestore.collection("users")
                .document(request.uid)
                .collection("join_requests")
                .document(groupId)

            firestore.runTransaction { tx ->
                val groupDoc = tx.get(groupRef)
                val groupData = groupDoc.data ?: emptyMap()
                val existingUids = (groupData["memberUids"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                val alreadyInUids = request.uid in existingUids
                val updatedUids = if (alreadyInUids) existingUids else existingUids + request.uid
                val newCount = updatedUids.size
                val existingMemberDoc = tx.get(memberRef)

                // 1. Mark request approved
                tx.update(
                    reqRef,
                    mapOf(
                        "status" to JoinRequestStatus.APPROVED.firestoreValue,
                        "resolvedAt" to tsNow,
                        "resolvedBy" to approvedBy,
                        "updatedAt" to tsNow,
                    )
                )

                // 2. Add or reactivate (clear leftAt) member record
                if (existingMemberDoc.exists()) {
                    tx.update(
                        memberRef,
                        mapOf(
                            "leftAt" to FieldValue.delete(),
                            "displayName" to request.displayName,
                            "inviteCode" to request.inviteCode,
                            "role" to MemberRole.MEMBER.firestoreValue,
                            "updatedAt" to tsNow,
                        )
                    )
                } else {
                    val member = GroupMember(
                        uid = request.uid,
                        displayName = request.displayName,
                        role = MemberRole.MEMBER,
                        joinedAt = now,
                        inviteCode = request.inviteCode,
                    )
                    tx.set(memberRef, member.toMap())
                }

                // 3. Update group memberUids, memberCount, lastAddedUid
                if (!alreadyInUids) {
                    tx.update(
                        groupRef,
                        mapOf(
                            "memberUids" to updatedUids,
                            "memberCount" to newCount,
                            "lastAddedUid" to request.uid,
                            "updatedAt" to tsNow,
                        )
                    )
                }

                // 4. Add denormalized summary to user's user_groups
                tx.set(
                    userGroupRef,
                    groupData + mapOf(
                        "id" to groupId,
                        "groupId" to groupId,
                        "memberCount" to newCount,
                        "memberUids" to updatedUids,
                        "updatedAt" to tsNow,
                        "joinedAt" to tsNow,
                    )
                )

                // 5. Upsert user's join_requests mirror (safe even if mirror doc was missing)
                tx.set(
                    userReqRef,
                    mapOf(
                        "id" to request.uid,
                        "uid" to request.uid,
                        "groupId" to groupId,
                        "status" to JoinRequestStatus.APPROVED.firestoreValue,
                        "resolvedAt" to tsNow,
                        "resolvedBy" to approvedBy,
                        "updatedAt" to tsNow,
                    ),
                    SetOptions.merge(),
                )
                null
            }.await()
            groupCache.remove(groupId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun rejectJoinRequest(groupId: String, requestUid: String, rejectedBy: String) {
        val firestore = firebaseProvider.requireFirestore()
        val tsNow = Timestamp(Date())
        try {
            val batch = firestore.batch()
            val reqRef = firestore.collection("groups")
                .document(groupId)
                .collection("joinRequests")
                .document(requestUid)
            batch.update(
                reqRef,
                mapOf(
                    "status" to JoinRequestStatus.REJECTED.firestoreValue,
                    "rejectionCount" to FieldValue.increment(1),
                    "resolvedAt" to tsNow,
                    "resolvedBy" to rejectedBy,
                    "updatedAt" to tsNow,
                )
            )

            val userReqRef = firestore.collection("users")
                .document(requestUid)
                .collection("join_requests")
                .document(groupId)
            batch.set(
                userReqRef,
                mapOf(
                    "groupId" to groupId,
                    "uid" to requestUid,
                    "status" to JoinRequestStatus.REJECTED.firestoreValue,
                    "rejectionCount" to FieldValue.increment(1),
                    "resolvedAt" to tsNow,
                    "resolvedBy" to rejectedBy,
                    "updatedAt" to tsNow,
                ),
                SetOptions.merge(),
            )
            batch.commit().await()
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun undoRejectJoinRequest(groupId: String, requestUid: String) {
        val firestore = firebaseProvider.requireFirestore()
        val tsNow = Timestamp(Date())
        try {
            val batch = firestore.batch()
            val reqRef = firestore.collection("groups")
                .document(groupId)
                .collection("joinRequests")
                .document(requestUid)
            batch.update(
                reqRef,
                mapOf(
                    "status" to JoinRequestStatus.PENDING.firestoreValue,
                    "rejectionCount" to FieldValue.increment(-1),
                    "resolvedAt" to FieldValue.delete(),
                    "resolvedBy" to FieldValue.delete(),
                    "updatedAt" to tsNow,
                )
            )

            val userReqRef = firestore.collection("users")
                .document(requestUid)
                .collection("join_requests")
                .document(groupId)
            batch.set(
                userReqRef,
                mapOf(
                    "groupId" to groupId,
                    "uid" to requestUid,
                    "status" to JoinRequestStatus.PENDING.firestoreValue,
                    "rejectionCount" to FieldValue.increment(-1),
                    "resolvedAt" to FieldValue.delete(),
                    "resolvedBy" to FieldValue.delete(),
                    "updatedAt" to tsNow,
                ),
                SetOptions.merge(),
            )
            batch.commit().await()
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun getJoinRequest(groupId: String, uid: String): JoinRequestModel? {
        val firestore = firebaseProvider.firestoreOrNull ?: return null
        return try {
            val doc = firestore.collection("groups")
                .document(groupId)
                .collection("joinRequests")
                .document(uid)
                .get()
                .await()
            if (!doc.exists() || doc.data == null) null else JoinRequestModel.fromMap(doc.data!!, doc.id)
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun cancelJoinRequest(groupId: String, uid: String) {
        val firestore = firebaseProvider.requireFirestore()
        try {
            val batch = firestore.batch()
            batch.delete(
                firestore.collection("groups").document(groupId)
                    .collection("joinRequests").document(uid)
            )
            batch.delete(
                firestore.collection("users").document(uid)
                    .collection("join_requests").document(groupId)
            )
            batch.commit().await()
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun deleteUserJoinRequest(groupId: String, uid: String) {
        val firestore = firebaseProvider.firestoreOrNull ?: return
        runCatching {
            firestore.collection("users")
                .document(uid)
                .collection("join_requests")
                .document(groupId)
                .delete()
                .await()
        }
    }

    override fun watchGroupMembers(groupId: String): Flow<List<GroupMember>> {
        val firestore = firebaseProvider.firestoreOrNull ?: return flowOf(emptyList())
        return callbackFlow {
            val membersRef = firestore.collection("groups")
                .document(groupId)
                .collection("members")
            val lock = Any()
            var isClosed = false
            var hasEmitted = false
            var currentRegistration: ListenerRegistration? = null
            var verifyJob: Job? = null
            var permissionRetryCount = 0

            fun attachListener() {
                synchronized(lock) {
                    if (isClosed) return
                    currentRegistration?.remove()
                    currentRegistration = membersRef.addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            Log.w(TAG, "watchGroupMembers($groupId) listener error (${error.code}): ${error.message}")
                            if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                                synchronized(lock) {
                                    if (isClosed) return@addSnapshotListener
                                    verifyJob?.cancel()
                                    verifyJob = launch {
                                        delay(300L)
                                        val serverResult = runCatching { membersRef.get(Source.SERVER).await() }
                                        val serverSnap = serverResult.getOrNull()
                                        if (serverSnap != null) {
                                            val list = serverSnap.documents.mapNotNull { doc ->
                                                doc.data?.let { GroupMember.fromMap(it, doc.id) }
                                            }
                                            hasEmitted = true
                                            trySend(list)
                                            val shouldReattach = synchronized(lock) {
                                                if (!isClosed && permissionRetryCount < 2) {
                                                    permissionRetryCount += 1
                                                    true
                                                } else false
                                            }
                                            if (shouldReattach) attachListener()
                                        } else {
                                            val err = serverResult.exceptionOrNull()
                                            if (err is CancellationException) throw err
                                            if (err is FirebaseFirestoreException &&
                                                err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                                            ) {
                                                hasEmitted = true
                                                trySend(emptyList())
                                            } else if (!hasEmitted) {
                                                hasEmitted = true
                                                trySend(emptyList())
                                            }
                                        }
                                    }
                                }
                            } else if (!hasEmitted) {
                                hasEmitted = true
                                trySend(emptyList())
                            }
                            return@addSnapshotListener
                        }
                        val list = snapshot?.documents?.mapNotNull { doc ->
                            doc.data?.let { GroupMember.fromMap(it, doc.id) }
                        } ?: emptyList()
                        synchronized(lock) { permissionRetryCount = 0 }
                        hasEmitted = true
                        trySend(list)
                    }
                }
            }

            attachListener()
            awaitClose {
                synchronized(lock) {
                    isClosed = true
                    verifyJob?.cancel()
                    currentRegistration?.remove()
                }
            }
        }
    }

    override suspend fun isUserRemovedFromGroupOnServer(groupId: String, uid: String): Boolean {
        if (uid.isBlank()) return false
        val firestore = firebaseProvider.firestoreOrNull ?: return false
        return try {
            val groupRef = firestore.collection("groups").document(groupId)
            val groupDoc = groupRef.get(Source.SERVER).await()
            if (!groupDoc.exists() || groupDoc.data == null) {
                return true
            }
            val memberUids = (groupDoc.get("memberUids") as? List<*>)
                ?.mapNotNull { it?.toString() }
                ?: emptyList()
            val memberDoc = groupRef.collection("members").document(uid).get(Source.SERVER).await()
            GroupMembershipPolicy.isServerConfirmedRemoved(
                groupExists = true,
                groupMemberUids = memberUids,
                memberDocExists = memberDoc.exists(),
                memberHasLeft = memberDoc.get("leftAt") != null,
                currentUserUid = uid,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        } catch (_: Throwable) {
            // Network or transient errors must never falsely mark the user as removed.
            false
        }
    }

    override suspend fun checkIfUserIsMember(groupId: String, uid: String): Boolean {
        val firestore = firebaseProvider.firestoreOrNull ?: return false
        return try {
            val groupDoc = firestore.collection("groups").document(groupId).get(Source.DEFAULT).await()
            val memberUids = (groupDoc.get("memberUids") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
            if (uid in memberUids) return true

            val memberDoc = firestore.collection("groups")
                .document(groupId)
                .collection("members")
                .document(uid)
                .get(Source.DEFAULT)
                .await()
            memberDoc.exists() && memberDoc.get("leftAt") == null
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun leaveGroup(groupId: String, uid: String) {
        val firestore = firebaseProvider.requireFirestore()
        try {
            val groupRef = firestore.collection("groups").document(groupId)
            val groupDoc = groupRef.get().await()
            val groupData = groupDoc.data ?: emptyMap()
            val createdBy = groupData["createdBy"] as? String

            var successorAdminUid: String? = null
            if (createdBy == uid) {
                val membersSnap = groupRef.collection("members").get().await()
                successorAdminUid = membersSnap.documents.firstOrNull { doc ->
                    doc.id != uid &&
                        doc.getString("role") == MemberRole.ADMIN.firestoreValue &&
                        doc.get("leftAt") == null
                }?.id
                if (successorAdminUid == null) {
                    throw AppException(
                        message = "Promote an admin before leaving this group.",
                        code = "creator-must-promote-admin",
                    )
                }
            }

            val batch = firestore.batch()
            val now = Timestamp(Date())

            // Soft-leave preserves historical expense/report member attribution while revoking access
            val memberRef = groupRef.collection("members").document(uid)
            batch.update(
                memberRef,
                mapOf(
                    "leftAt" to now,
                    "updatedAt" to now,
                )
            )
            batch.delete(firestore.collection("users").document(uid).collection("user_groups").document(groupId))
            batch.delete(groupRef.collection("joinRequests").document(uid))
            batch.delete(firestore.collection("users").document(uid).collection("join_requests").document(groupId))

            val groupUpdates = mutableMapOf<String, Any>(
                "memberUids" to FieldValue.arrayRemove(uid),
                "memberCount" to FieldValue.increment(-1),
                "lastRemovedUid" to uid,
                "updatedAt" to now,
            )
            if (successorAdminUid != null) {
                groupUpdates["successorAdminUid"] = successorAdminUid
            }
            batch.update(groupRef, groupUpdates)
            batch.commit().await()
            groupCache.remove(groupId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun removeMember(groupId: String, uid: String, removedBy: String?) {
        val firestore = firebaseProvider.requireFirestore()
        try {
            val groupRef = firestore.collection("groups").document(groupId)
            val groupDoc = groupRef.get().await()
            val groupData = groupDoc.data ?: emptyMap()
            val actorUid = removedBy
                ?: firebaseProvider.authOrNull?.currentUser?.uid
                ?: (groupData["createdBy"] as? String ?: "")
            val inviteCode = (groupData["inviteCode"] as? String) ?: ""

            val memberRef = groupRef.collection("members").document(uid)
            val memberDoc = memberRef.get().await()
            val displayName = (memberDoc.getString("displayName")) ?: "Member"

            val batch = firestore.batch()
            val now = Timestamp(Date())

            // Soft-leave preserves historical expense/report names while revoking all group permissions
            batch.update(
                memberRef,
                mapOf(
                    "leftAt" to now,
                    "updatedAt" to now,
                )
            )
            batch.delete(firestore.collection("users").document(uid).collection("user_groups").document(groupId))

            batch.update(
                groupRef,
                mapOf(
                    "memberUids" to FieldValue.arrayRemove(uid),
                    "memberCount" to FieldValue.increment(-1),
                    "lastRemovedUid" to uid,
                    "updatedAt" to now,
                )
            )

            val kickedData = mapOf(
                "id" to uid,
                "groupId" to groupId,
                "uid" to uid,
                "displayName" to displayName,
                "status" to JoinRequestStatus.REJECTED.firestoreValue,
                "inviteCode" to inviteCode,
                "rejectionCount" to 2,
                "resolvedBy" to actorUid,
                "resolvedAt" to now,
                "createdAt" to now,
                "updatedAt" to now,
            )
            batch.set(
                groupRef.collection("joinRequests").document(uid),
                kickedData,
                SetOptions.merge(),
            )
            batch.set(
                firestore.collection("users").document(uid).collection("join_requests").document(groupId),
                kickedData,
                SetOptions.merge(),
            )

            batch.commit().await()
            groupCache.remove(groupId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun deleteGroup(groupId: String) {
        PresentationSafety.requireDestructiveActionAllowed()
        val firestore = firebaseProvider.requireFirestore()
        val callerUid = firebaseProvider.authOrNull?.currentUser?.uid
        try {
            val groupRef = firestore.collection("groups").document(groupId)
            val groupDoc = groupRef.get().await()
            if (!groupDoc.exists()) return

            // Ordered deletion:
            // 1) expenses, settlements, invites, user join_requests mirrors, joinRequests,
            //    other users' user_groups, and other members' docs FIRST.
            // 2) caller's own user_groups, caller's own member doc, and groupRef LAST in one atomic batch
            //    so isGroupAdmin / isEffectiveGroupLeader stays true until the final commit.
            val preRefs = LinkedHashMap<String, DocumentReference>()
            val finalRefs = LinkedHashMap<String, DocumentReference>()
            fun addPre(ref: DocumentReference) {
                if (ref.path !in finalRefs) preRefs[ref.path] = ref
            }
            fun addFinal(ref: DocumentReference) {
                preRefs.remove(ref.path)
                finalRefs[ref.path] = ref
            }

            groupRef.collection("expenses").get().await().documents.forEach { addPre(it.reference) }
            groupRef.collection("settlements").get().await().documents.forEach { addPre(it.reference) }

            val inviteCode = groupDoc.getString("inviteCode")
            if (!inviteCode.isNullOrEmpty()) {
                addPre(firestore.collection("invites").document(inviteCode))
            }

            val joinRequestsSnap = groupRef.collection("joinRequests").get().await()
            // Delete users/{reqUid}/join_requests/{groupId} mirrors BEFORE groups/{groupId}/joinRequests/{reqUid}
            for (doc in joinRequestsSnap.documents) {
                addPre(firestore.collection("users").document(doc.id).collection("join_requests").document(groupId))
            }
            for (doc in joinRequestsSnap.documents) {
                addPre(doc.reference)
            }

            val membersSnap = groupRef.collection("members").get().await()
            // Delete other users' user_groups BEFORE their member docs (rule checks member existence)
            for (doc in membersSnap.documents) {
                val userGroupRef = firestore.collection("users").document(doc.id).collection("user_groups").document(groupId)
                if (doc.id == callerUid) {
                    addFinal(userGroupRef)
                } else {
                    addPre(userGroupRef)
                }
            }
            val createdBy = groupDoc.getString("createdBy")
            if (createdBy != null && createdBy != callerUid) {
                addPre(firestore.collection("users").document(createdBy).collection("user_groups").document(groupId))
            }

            for (doc in membersSnap.documents) {
                if (doc.id == callerUid) {
                    addFinal(doc.reference)
                } else {
                    addPre(doc.reference)
                }
            }

            val guestRosterRef = groupRef.collection("guests").document("roster")
            try {
                if (guestRosterRef.get().await().exists()) addFinal(guestRosterRef)
            } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
                if (e.code != com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                // Older deployed rules have no guests path.
            }
            addFinal(groupRef)

            for (chunk in preRefs.values.toList().chunked(450)) {
                val batch = firestore.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }

            if (finalRefs.isNotEmpty()) {
                val finalBatch = firestore.batch()
                finalRefs.values.forEach { finalBatch.delete(it) }
                finalBatch.commit().await()
            }

            groupCache.remove(groupId)
            runCatching { receiptArchiveRepository.deleteReceiptsForGroup(groupId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun getOwnedGroups(uid: String): List<GroupModel> {
        val firestore = firebaseProvider.requireFirestore()
        return try {
            val userGroupsSnap = firestore.collection("users")
                .document(uid)
                .collection("user_groups")
                .get()
                .await()
            val result = mutableListOf<GroupModel>()
            for (doc in userGroupsSnap.documents) {
                // Always read authoritative group doc to avoid stale denormalized createdBy after transferOwnership
                val liveDoc = runCatching {
                    firestore.collection("groups").document(doc.id).get().await()
                }.getOrNull()
                val group = if (liveDoc != null && liveDoc.exists() && liveDoc.data != null) {
                    GroupModel.fromMap(liveDoc.data!!, liveDoc.id).also { groupCache[doc.id] = it }
                } else {
                    doc.data?.takeIf { it.containsKey("name") && it.containsKey("defaultCurrency") }
                        ?.let { GroupModel.fromMap(it, doc.id) }
                }
                if (group != null && group.createdBy == uid && uid in group.memberUids) {
                    result.add(group)
                }
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun getMemberOnlyGroupIds(uid: String): List<String> {
        val firestore = firebaseProvider.requireFirestore()
        return try {
            val userGroupsSnap = firestore.collection("users")
                .document(uid)
                .collection("user_groups")
                .get()
                .await()
            val result = mutableListOf<String>()
            for (doc in userGroupsSnap.documents) {
                val liveDoc = runCatching {
                    firestore.collection("groups").document(doc.id).get().await()
                }.getOrNull()
                val group = if (liveDoc != null && liveDoc.exists() && liveDoc.data != null) {
                    GroupModel.fromMap(liveDoc.data!!, liveDoc.id).also { groupCache[doc.id] = it }
                } else {
                    doc.data?.takeIf { it.containsKey("name") && it.containsKey("defaultCurrency") }
                        ?.let { GroupModel.fromMap(it, doc.id) }
                }
                if (group != null && group.createdBy != uid && uid in group.memberUids) {
                    result.add(group.id)
                }
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun transferOwnership(
        groupId: String,
        currentOwnerUid: String,
        newOwnerUid: String,
        newOwnerDisplayName: String,
    ) {
        val firestore = firebaseProvider.requireFirestore()
        try {
            val now = Timestamp(Date())
            val groupRef = firestore.collection("groups").document(groupId)
            val groupDoc = groupRef.get().await()
            val groupData = groupDoc.data ?: emptyMap()

            val batch = firestore.batch()

            batch.update(
                groupRef,
                mapOf("createdBy" to newOwnerUid, "updatedAt" to now)
            )
            batch.update(
                groupRef.collection("members").document(newOwnerUid),
                mapOf("role" to "owner", "updatedAt" to now)
            )
            batch.update(
                groupRef.collection("members").document(currentOwnerUid),
                mapOf("role" to "member", "updatedAt" to now)
            )

            // Keep both users' denormalized user_groups summaries in sync with the new owner
            val updatedSummary = groupData + mapOf(
                "id" to groupId,
                "groupId" to groupId,
                "createdBy" to newOwnerUid,
                "updatedAt" to now,
            )
            batch.set(
                firestore.collection("users").document(currentOwnerUid)
                    .collection("user_groups").document(groupId),
                updatedSummary,
                SetOptions.merge(),
            )
            batch.set(
                firestore.collection("users").document(newOwnerUid)
                    .collection("user_groups").document(groupId),
                updatedSummary,
                SetOptions.merge(),
            )

            batch.commit().await()
            groupCache.remove(groupId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun getGroupMembersList(groupId: String): List<GroupMember> {
        val firestore = firebaseProvider.requireFirestore()
        return try {
            val snap = firestore.collection("groups")
                .document(groupId)
                .collection("members")
                .get()
                .await()
            snap.documents.mapNotNull { doc -> doc.data?.let { GroupMember.fromMap(it, doc.id) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun leaveGroupAsNonOwner(
        groupId: String,
        uid: String,
        isAccountDeletion: Boolean,
    ) {
        val firestore = firebaseProvider.requireFirestore()
        try {
            val batch = firestore.batch()
            val now = Timestamp(Date())
            val memberRef = firestore.collection("groups").document(groupId).collection("members").document(uid)

            // Always soft-leave so historical expenses/reports stay intact
            val memberUpdates = mutableMapOf<String, Any>(
                "leftAt" to now,
                "updatedAt" to now,
            )
            if (isAccountDeletion) {
                memberUpdates["displayName"] = "Deleted User"
            }
            batch.update(memberRef, memberUpdates)

            batch.delete(firestore.collection("users").document(uid).collection("user_groups").document(groupId))
            batch.delete(firestore.collection("groups").document(groupId).collection("joinRequests").document(uid))
            batch.delete(firestore.collection("users").document(uid).collection("join_requests").document(groupId))

            batch.update(
                firestore.collection("groups").document(groupId),
                mapOf(
                    "memberUids" to FieldValue.arrayRemove(uid),
                    "memberCount" to FieldValue.increment(-1),
                    "lastRemovedUid" to uid,
                    "updatedAt" to now,
                )
            )
            batch.commit().await()
            groupCache.remove(groupId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun anonymizeUserInSettlements(groupId: String, uid: String) {
        // Settlement update is strictly false in firestore.rules to protect financial integrity.
        Log.d(TAG, "Settlement records are immutable per firestore.rules (group=$groupId, uid=$uid)")
    }

    override suspend fun updateMemberRole(groupId: String, uid: String, newRole: MemberRole) {
        val firestore = firebaseProvider.requireFirestore()
        try {
            val now = Timestamp(Date())
            firestore.collection("groups")
                .document(groupId)
                .collection("members")
                .document(uid)
                .update(
                    mapOf(
                        "role" to newRole.firestoreValue,
                        "updatedAt" to now,
                    )
                )
                .await()
            groupCache.remove(groupId)
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    companion object {
        private const val TAG = "FirestoreGroupRepo"
    }
}

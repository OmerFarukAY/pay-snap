const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { after, before, test } = require('node:test');
const assert = require('node:assert/strict');
const { initializeTestEnvironment, assertFails, assertSucceeds } = require('@firebase/rules-unit-testing');
const {
  deleteDoc,
  deleteField,
  doc,
  getDoc,
  runTransaction,
  setDoc,
  updateDoc,
  writeBatch,
  Timestamp,
} = require('firebase/firestore');

const projectId = 'demo-denk-guest';
const host = process.env.FIRESTORE_EMULATOR_HOST;
if (!/^127\.0\.0\.1:\d+$/.test(host ?? '')) {
  throw new Error('Start a loopback Firestore emulator for demo-denk-guest before running this suite.');
}

const owner = 'sec-owner';
const admin = 'sec-admin';
const member = 'sec-member';
const member2 = 'sec-member-2';
const joiner = 'sec-joiner';
const victim = 'sec-victim';
const deletedUser = 'sec-deleted';
const now = Timestamp.now();

let env;
const db = (uid, tokenOptions) => env.authenticatedContext(uid, tokenOptions).firestore();
const ref = (uidOrDb, path) => doc(typeof uidOrDb === 'string' ? db(uidOrDb) : uidOrDb, path);

async function seedGroup(groupId, {
  createdBy = owner,
  memberUids = [owner, admin, member],
  roles = { [owner]: 'owner', [admin]: 'admin', [member]: 'member' },
  inviteCode = `DNK-${groupId.replace(/[^A-Za-z0-9]/g, '').toUpperCase().slice(0, 6)}`,
  inviteActive = true,
} = {}) {
  await env.withSecurityRulesDisabled(async (context) => {
    const firestore = context.firestore();
    await setDoc(doc(firestore, 'groups', groupId), {
      id: groupId,
      name: `Group ${groupId}`,
      defaultCurrency: 'TRY',
      inviteCode,
      createdBy,
      createdAt: now,
      updatedAt: now,
      memberCount: memberUids.length,
      memberUids,
      active: true,
    });
    for (const [uid, role] of Object.entries(roles)) {
      await setDoc(doc(firestore, 'groups', groupId, 'members', uid), {
        uid,
        displayName: uid,
        role,
        joinedAt: now,
      });
      await setDoc(doc(firestore, 'users', uid, 'user_groups', groupId), {
        id: groupId,
        groupId,
        name: `Group ${groupId}`,
        defaultCurrency: 'TRY',
        createdBy,
      });
    }
    await setDoc(doc(firestore, 'invites', inviteCode), {
      inviteCode,
      groupId,
      groupName: `Group ${groupId}`,
      defaultCurrency: 'TRY',
      createdBy,
      createdAt: now,
      active: inviteActive,
    });
  });
}

before(async () => {
  env = await initializeTestEnvironment({
    projectId,
    firestore: { rules: readFileSync(join(__dirname, '..', 'firestore.rules'), 'utf8') },
  });
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (context) => {
    const firestore = context.firestore();
    for (const uid of [owner, admin, member, member2, joiner, victim]) {
      await setDoc(doc(firestore, 'users', uid), { uid });
    }
    await setDoc(doc(firestore, 'users', deletedUser), { uid: deletedUser, status: 'deleted' });
  });
});

after(async () => {
  if (env) await env.cleanup();
});

test('[CRITICAL 1] departed creator cannot re-enter, hijack ownership, kick, or delete invites', async () => {
  const groupId = 'crit1-departed';
  const inviteCode = 'DNK-CRIT01';
  await seedGroup(groupId, { inviteCode });

  // Creator self-leaves cleanly with active admin as successor
  const ownerDb = db(owner);
  await assertSucceeds(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/${groupId}/members/${owner}`), { leftAt: now, updatedAt: now });
    tx.delete(doc(ownerDb, `users/${owner}/user_groups/${groupId}`));
    tx.update(doc(ownerDb, `groups/${groupId}`), {
      memberUids: [admin, member],
      memberCount: 2,
      lastRemovedUid: owner,
      successorAdminUid: admin,
      updatedAt: now,
    });
  }));

  // Departed creator cannot read group
  await assertFails(getDoc(ref(owner, `groups/${groupId}`)));

  // Departed creator cannot re-create owner member doc on an existing group (even if member doc were deleted)
  await env.withSecurityRulesDisabled(async (context) => {
    await deleteDoc(doc(context.firestore(), `groups/${groupId}/members/${owner}`));
  });
  await assertFails(setDoc(ref(owner, `groups/${groupId}/members/${owner}`), {
    uid: owner,
    displayName: 'Hijacker',
    role: 'owner',
    joinedAt: now,
  }));

  // Orphaned active member doc without memberUids membership does NOT grant isGroupMember read access
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), `groups/${groupId}/members/${owner}`), {
      uid: owner,
      displayName: 'Orphan',
      role: 'owner',
      joinedAt: now,
    });
  });
  await assertFails(getDoc(ref(owner, `groups/${groupId}`)));

  // Departed creator cannot kick members (Case 4)
  await assertFails(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/${groupId}/members/${member}`), { leftAt: now, updatedAt: now });
    tx.update(doc(ownerDb, `groups/${groupId}`), {
      memberUids: [admin],
      memberCount: 1,
      lastRemovedUid: member,
      updatedAt: now,
    });
  }));

  // Departed creator cannot transfer ownership (Case 5 + members Case 4)
  await assertFails(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/${groupId}`), { createdBy: member, updatedAt: now });
    tx.update(doc(ownerDb, `groups/${groupId}/members/${member}`), { role: 'owner', updatedAt: now });
    tx.update(doc(ownerDb, `groups/${groupId}/members/${owner}`), { role: 'member', updatedAt: now });
  }));

  // Departed creator cannot delete group's invite via stale createdBy
  await assertFails(deleteDoc(ref(owner, `invites/${inviteCode}`)));

  // Active effective leader (admin) CAN delete the invite
  await assertSucceeds(deleteDoc(ref(admin, `invites/${inviteCode}`)));
});

test('[CRITICAL 2] blocks arbitrary UID force-add, forged kick-request creation, and cross-user subcollection injection', async () => {
  const groupId = 'crit2-inject';
  const inviteCode = 'DNK-CRIT02';
  await seedGroup(groupId, { inviteCode });

  // Admin cannot forge a rejected joinRequest (Case 2) for a non-member victim
  await assertFails(setDoc(ref(admin, `groups/${groupId}/joinRequests/${victim}`), {
    id: victim,
    groupId,
    uid: victim,
    displayName: 'Victim',
    status: 'rejected',
    rejectionCount: 2,
    resolvedBy: admin,
    resolvedAt: now,
    updatedAt: now,
  }));

  // Seed a rejected joinRequest for victim (NOT pending)
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), `groups/${groupId}/joinRequests/${victim}`), {
      id: victim,
      groupId,
      uid: victim,
      displayName: 'Victim',
      status: 'rejected',
      rejectionCount: 1,
      inviteCode,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Admin cannot force-add victim when joinRequest is rejected (not pending -> approved)
  const adminDb = db(admin);
  await assertFails(runTransaction(adminDb, async (tx) => {
    const groupRef = doc(adminDb, `groups/${groupId}`);
    const memberRef = doc(adminDb, `groups/${groupId}/members/${victim}`);
    tx.set(memberRef, { uid: victim, displayName: 'Victim', role: 'member', joinedAt: now, inviteCode });
    tx.update(groupRef, {
      memberUids: [owner, admin, member, victim],
      memberCount: 4,
      lastAddedUid: victim,
      updatedAt: now,
    });
  }));

  // Admin cannot inject users/{victim}/user_groups/{groupId} when victim is not in memberUids
  await assertFails(setDoc(ref(admin, `users/${victim}/user_groups/${groupId}`), {
    id: groupId,
    groupId,
    name: 'Injected',
    defaultCurrency: 'TRY',
    createdBy: owner,
  }));

  // Admin cannot inject arbitrary extra fields into users/{member}/user_groups/{groupId}
  await assertFails(setDoc(ref(admin, `users/${member}/user_groups/${groupId}`), {
    id: groupId,
    groupId,
    name: 'Valid Name',
    defaultCurrency: 'TRY',
    createdBy: owner,
    maliciousField: 'x'.repeat(100),
  }));

  // Admin cannot inject arbitrary extra fields into users/{victim}/join_requests/{groupId}
  await assertFails(setDoc(ref(admin, `users/${victim}/join_requests/${groupId}`), {
    groupId,
    uid: victim,
    status: 'rejected',
    updatedAt: now,
    injectedPayload: 'evil',
  }));

  // Valid reject/undo-reject mirror write (with groupId & uid, matching GroupRepository.kt fix) succeeds
  await assertSucceeds(setDoc(ref(admin, `users/${victim}/join_requests/${groupId}`), {
    groupId,
    uid: victim,
    status: 'rejected',
    rejectionCount: 2,
    resolvedAt: now,
    resolvedBy: admin,
    updatedAt: now,
  }, { merge: true }));
});

test('[MAJOR 3] blocks memberUids list-duplicate bypass on self-leave, kick, and approve, and caps at 50', async () => {
  const groupId = 'maj3-dupes';
  const inviteCode = 'DNK-MAJ003';
  await seedGroup(groupId, {
    memberUids: [owner, admin, member, member2],
    roles: { [owner]: 'owner', [admin]: 'admin', [member]: 'member', [member2]: 'member' },
    inviteCode,
  });

  // Self-leave duplicate bypass: member tries to drop member2 and duplicate owner ([owner, owner, admin])
  const memberDb = db(member);
  await assertFails(runTransaction(memberDb, async (tx) => {
    tx.update(doc(memberDb, `groups/${groupId}/members/${member}`), { leftAt: now, updatedAt: now });
    tx.update(doc(memberDb, `groups/${groupId}`), {
      memberUids: [owner, owner, admin],
      memberCount: 3,
      lastRemovedUid: member,
      updatedAt: now,
    });
  }));

  // Kick duplicate bypass: owner tries to kick member2 but duplicates admin while dropping member
  const ownerDb = db(owner);
  await assertFails(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/${groupId}/members/${member2}`), { leftAt: now, updatedAt: now });
    tx.update(doc(ownerDb, `groups/${groupId}`), {
      memberUids: [owner, admin, admin],
      memberCount: 3,
      lastRemovedUid: member2,
      updatedAt: now,
    });
  }));

  // Approve duplicate bypass: create valid pending request for joiner, then try to drop member2 and duplicate owner
  await assertSucceeds(setDoc(ref(joiner, `groups/${groupId}/joinRequests/${joiner}`), {
    id: joiner,
    groupId,
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode,
    createdAt: now,
    updatedAt: now,
    rejectionCount: 0,
  }));
  await assertFails(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/${groupId}/joinRequests/${joiner}`), {
      status: 'approved',
      resolvedAt: now,
      resolvedBy: owner,
      updatedAt: now,
    });
    tx.set(doc(ownerDb, `groups/${groupId}/members/${joiner}`), {
      uid: joiner,
      displayName: 'Joiner',
      role: 'member',
      joinedAt: now,
      inviteCode,
    });
    tx.update(doc(ownerDb, `groups/${groupId}`), {
      memberUids: [owner, owner, admin, member, joiner],
      memberCount: 5,
      lastAddedUid: joiner,
      updatedAt: now,
    });
  }));

  // Max 50 members cap: seed a 50-member group and verify adding 51st fails
  const fullGroup = 'maj3-full50';
  const fiftyUids = [owner, ...Array.from({ length: 49 }, (_, i) => `u-pad-${i}`)];
  await seedGroup(fullGroup, {
    memberUids: fiftyUids,
    roles: { [owner]: 'owner' },
    inviteCode: 'DNK-FULL50',
  });
  await assertSucceeds(setDoc(ref(joiner, `groups/${fullGroup}/joinRequests/${joiner}`), {
    id: joiner,
    groupId: fullGroup,
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode: 'DNK-FULL50',
    createdAt: now,
    updatedAt: now,
    rejectionCount: 0,
  }));
  await assertFails(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/${fullGroup}/joinRequests/${joiner}`), {
      status: 'approved',
      resolvedAt: now,
      resolvedBy: owner,
      updatedAt: now,
    });
    tx.set(doc(ownerDb, `groups/${fullGroup}/members/${joiner}`), {
      uid: joiner,
      displayName: 'Joiner',
      role: 'member',
      joinedAt: now,
      inviteCode: 'DNK-FULL50',
    });
    tx.update(doc(ownerDb, `groups/${fullGroup}`), {
      memberUids: [...fiftyUids, joiner],
      memberCount: 51,
      lastAddedUid: joiner,
      updatedAt: now,
    });
  }));
});

test('[MAJOR 4] blocks 3-rejection anti-spam bypasses (negative/non-zero create, omit on resubmit, delete after resubmit)', async () => {
  const groupId = 'maj4-antispam';
  const inviteCode = 'DNK-MAJ004';
  await seedGroup(groupId, { inviteCode });
  const reqPath = `groups/${groupId}/joinRequests/${joiner}`;

  // Cannot create with negative or non-zero rejectionCount
  await assertFails(setDoc(ref(joiner, reqPath), {
    id: joiner,
    groupId,
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode,
    createdAt: now,
    updatedAt: now,
    rejectionCount: -5,
  }));

  // Cannot create with extra unauthorized fields
  await assertFails(setDoc(ref(joiner, reqPath), {
    id: joiner,
    groupId,
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode,
    createdAt: now,
    updatedAt: now,
    rejectionCount: 0,
    extraField: 'nope',
  }));

  // Valid create succeeds
  await assertSucceeds(setDoc(ref(joiner, reqPath), {
    id: joiner,
    groupId,
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode,
    createdAt: now,
    updatedAt: now,
    rejectionCount: 0,
  }));

  // Owner rejects -> rejectionCount == 1
  await assertSucceeds(updateDoc(ref(owner, reqPath), {
    status: 'rejected',
    rejectionCount: 1,
    resolvedAt: now,
    resolvedBy: owner,
    updatedAt: now,
  }));

  // Resubmit trying to delete/omit rejectionCount fails
  await assertFails(updateDoc(ref(joiner, reqPath), {
    status: 'pending',
    inviteCode,
    rejectionCount: deleteField(),
    resolvedAt: deleteField(),
    resolvedBy: deleteField(),
    updatedAt: now,
  }));

  // Resubmit trying to alter displayName fails (affectedKeys allowlist)
  await assertFails(updateDoc(ref(joiner, reqPath), {
    status: 'pending',
    inviteCode,
    displayName: 'Renamed',
    resolvedAt: deleteField(),
    resolvedBy: deleteField(),
    updatedAt: now,
  }));

  // Valid resubmit preserves rejectionCount == 1
  await assertSucceeds(updateDoc(ref(joiner, reqPath), {
    status: 'pending',
    inviteCode,
    resolvedAt: deleteField(),
    resolvedBy: deleteField(),
    updatedAt: now,
  }));

  // Deleting own pending request when rejectionCount > 0 is FORBIDDEN (closes delete-after-resubmit bypass!)
  await assertFails(deleteDoc(ref(joiner, reqPath)));
});

test('[MAJOR 5] former admin can rejoin as member (role reset), and deleted users are blocked everywhere', async () => {
  const groupId = 'maj5-rejoin-admin';
  const inviteCode = 'DNK-MAJ005';
  await seedGroup(groupId, { inviteCode });

  // Admin soft-leaves
  const adminDb = db(admin);
  const leaveBatch = writeBatch(adminDb);
  leaveBatch.update(doc(adminDb, `groups/${groupId}/members/${admin}`), { leftAt: now, updatedAt: now });
  leaveBatch.delete(doc(adminDb, `users/${admin}/user_groups/${groupId}`));
  leaveBatch.update(doc(adminDb, `groups/${groupId}`), {
    memberUids: [owner, member],
    memberCount: 2,
    lastRemovedUid: admin,
    updatedAt: now,
  });
  await assertSucceeds(leaveBatch.commit());

  // Former admin requests to rejoin
  await assertSucceeds(setDoc(ref(admin, `groups/${groupId}/joinRequests/${admin}`), {
    id: admin,
    groupId,
    uid: admin,
    displayName: 'Former Admin',
    status: 'pending',
    inviteCode,
    createdAt: now,
    updatedAt: now,
    rejectionCount: 0,
  }));

  // Reactivating former admin with role 'admin' fails
  const ownerDb = db(owner);
  await assertFails(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/${groupId}/joinRequests/${admin}`), {
      status: 'approved',
      resolvedAt: now,
      resolvedBy: owner,
      updatedAt: now,
    });
    tx.update(doc(ownerDb, `groups/${groupId}/members/${admin}`), {
      leftAt: deleteField(),
      displayName: 'Former Admin',
      inviteCode,
      role: 'admin',
      updatedAt: now,
    });
    tx.update(doc(ownerDb, `groups/${groupId}`), {
      memberUids: [owner, member, admin],
      memberCount: 3,
      lastAddedUid: admin,
      updatedAt: now,
    });
  }));

  // Reactivating former admin with role 'member' succeeds!
  await assertSucceeds(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/${groupId}/joinRequests/${admin}`), {
      status: 'approved',
      resolvedAt: now,
      resolvedBy: owner,
      updatedAt: now,
    });
    tx.update(doc(ownerDb, `groups/${groupId}/members/${admin}`), {
      leftAt: deleteField(),
      displayName: 'Former Admin',
      inviteCode,
      role: 'member',
      updatedAt: now,
    });
    tx.update(doc(ownerDb, `groups/${groupId}`), {
      memberUids: [owner, member, admin],
      memberCount: 3,
      lastAddedUid: admin,
      updatedAt: now,
    });
  }));
  const rejoinedDoc = await assertSucceeds(getDoc(ref(admin, `groups/${groupId}/members/${admin}`)));
  assert.equal(rejoinedDoc.data().role, 'member');

  // Soft-deleted user (status == 'deleted') is blocked from creating groups or reading invites
  await assertFails(getDoc(ref(deletedUser, `invites/${inviteCode}`)));
  await assertFails(setDoc(ref(deletedUser, 'groups/deleted-user-group'), {
    id: 'deleted-user-group',
    name: 'Nope',
    defaultCurrency: 'TRY',
    inviteCode: 'DNK-DEL001',
    createdBy: deletedUser,
    createdAt: now,
    updatedAt: now,
    memberCount: 1,
    memberUids: [deletedUser],
    active: true,
  }));
});

test('[MODERATE] schema hardening across groups, expenses, settlements, invites, and deletion_requests', async () => {
  const groupId = 'mod-schema';
  const inviteCode = 'DNK-MOD001';
  await seedGroup(groupId, { inviteCode });

  // Groups create: rejects invalid currency and unknown fields
  await assertFails(setDoc(ref(owner, 'groups/bad-curr'), {
    id: 'bad-curr',
    name: 'Bad Curr',
    defaultCurrency: 'try',
    inviteCode: 'DNK-BAD001',
    createdBy: owner,
    createdAt: now,
    updatedAt: now,
    memberCount: 1,
    memberUids: [owner],
    active: true,
  }));
  await assertFails(setDoc(ref(owner, 'groups/extra-key'), {
    id: 'extra-key',
    name: 'Extra Key',
    defaultCurrency: 'TRY',
    inviteCode: 'DNK-BAD002',
    createdBy: owner,
    createdAt: now,
    updatedAt: now,
    memberCount: 1,
    memberUids: [owner],
    active: true,
    unexpected: true,
  }));

  // Expenses: rejects totalMinor > 1000000000000 and unknown fields
  const baseExpense = {
    id: 'exp-1',
    groupId,
    title: 'Dinner',
    category: 'food',
    currency: 'TRY',
    totalMinor: 1000,
    date: now,
    splitMethod: 'equal',
    payers: { [owner]: 1000 },
    participants: [owner],
    splits: { [owner]: 1000 },
    createdBy: owner,
    createdAt: now,
    updatedAt: now,
  };
  await assertFails(setDoc(ref(owner, `groups/${groupId}/expenses/exp-huge`), {
    ...baseExpense,
    id: 'exp-huge',
    totalMinor: 1000000000001,
    payers: { [owner]: 1000000000001 },
    splits: { [owner]: 1000000000001 },
  }));
  await assertFails(setDoc(ref(owner, `groups/${groupId}/expenses/exp-extra`), {
    ...baseExpense,
    id: 'exp-extra',
    injected: 'bad',
  }));
  await assertSucceeds(setDoc(ref(owner, `groups/${groupId}/expenses/exp-1`), baseExpense));

  // Settlements: rejects amountMinor > 1000000000000 and unknown fields
  await assertFails(setDoc(ref(owner, `groups/${groupId}/settlements/set-huge`), {
    id: 'set-huge',
    groupId,
    fromUid: owner,
    toUid: member,
    amountMinor: 1000000000001,
    currency: 'TRY',
    settledAt: now,
    createdBy: owner,
  }));
  await assertFails(setDoc(ref(owner, `groups/${groupId}/settlements/set-extra`), {
    id: 'set-extra',
    groupId,
    fromUid: owner,
    toUid: member,
    amountMinor: 500,
    currency: 'TRY',
    settledAt: now,
    createdBy: owner,
    extra: 'bad',
  }));

  // Invites update: forbids overwriting createdBy and forbids non-bool active
  await assertFails(updateDoc(ref(admin, `invites/${inviteCode}`), { createdBy: admin }));
  await assertFails(updateDoc(ref(admin, `invites/${inviteCode}`), { active: 'yes' }));
  await assertSucceeds(updateDoc(ref(admin, `invites/${inviteCode}`), { groupName: 'Renamed', active: false }));

  // deletion_requests: requires requestId == auth.uid, email_verified == true, and strict schema
  const unverifiedDb = db(owner, { email: 'owner@example.com', email_verified: false });
  const verifiedDb = db(owner, { email: 'owner@example.com', email_verified: true });

  // Fails when email_verified is false
  await assertFails(setDoc(doc(unverifiedDb, `deletion_requests/${owner}`), {
    requestId: owner,
    uid: owner,
    email: 'owner@example.com',
    accountType: 'google',
    status: 'pending',
    createdAt: now,
  }));

  // Fails when requestId != auth.uid (prevents unbounded doc spam)
  await assertFails(setDoc(doc(verifiedDb, 'deletion_requests/REQ-DENK-20261220-ABCDEF'), {
    requestId: 'REQ-DENK-20261220-ABCDEF',
    uid: owner,
    email: 'owner@example.com',
    accountType: 'google',
    status: 'pending',
    createdAt: now,
  }));

  // Fails when extra field is included
  await assertFails(setDoc(doc(verifiedDb, `deletion_requests/${owner}`), {
    requestId: owner,
    uid: owner,
    email: 'owner@example.com',
    accountType: 'google',
    status: 'pending',
    createdAt: now,
    extra: 'nope',
  }));

  // Succeeds with valid verified token and requestId == auth.uid
  await assertSucceeds(setDoc(doc(verifiedDb, `deletion_requests/${owner}`), {
    requestId: owner,
    uid: owner,
    email: 'owner@example.com',
    accountType: 'google',
    reason: 'finished',
    status: 'pending',
    createdAt: now,
  }));
});

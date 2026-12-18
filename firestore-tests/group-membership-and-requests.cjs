const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { after, before, test } = require('node:test');
const assert = require('node:assert/strict');
const { initializeTestEnvironment, assertFails, assertSucceeds } = require('@firebase/rules-unit-testing');
const {
  collection,
  deleteDoc,
  deleteField,
  doc,
  getDoc,
  getDocs,
  increment,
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

const owner = 'u-owner';
const admin = 'u-admin';
const admin2 = 'u-admin-2';
const member = 'u-member';
const joiner = 'u-joiner';
const joiner2 = 'u-joiner-2';
const now = Timestamp.now();

let env;
const db = (uid) => env.authenticatedContext(uid).firestore();
const ref = (uidOrDb, path) => doc(typeof uidOrDb === 'string' ? db(uidOrDb) : uidOrDb, path);

async function seedGroup(groupId, {
  createdBy = owner,
  memberUids = [owner, admin, member],
  roles = { [owner]: 'owner', [admin]: 'admin', [member]: 'member' },
  inviteCode = `DNK-${groupId.toUpperCase().slice(0, 6)}`,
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
    for (const uid of [owner, admin, admin2, member, joiner, joiner2]) {
      await setDoc(doc(firestore, 'users', uid), { uid });
    }
  });
});

after(async () => {
  if (env) await env.cleanup();
});

test('join request creation succeeds for valid invite and rejects invalid, inactive, member, or forged status', async () => {
  await seedGroup('jr-create', { inviteCode: 'DNK-JR0001' });
  await seedGroup('jr-inactive', { inviteCode: 'DNK-INACT1', inviteActive: false });

  // Forged approved status fails
  await assertFails(setDoc(ref(joiner, 'groups/jr-create/joinRequests/' + joiner), {
    id: joiner,
    groupId: 'jr-create',
    uid: joiner,
    displayName: 'Joiner',
    status: 'approved',
    inviteCode: 'DNK-JR0001',
    createdAt: now,
    updatedAt: now,
  }));

  // Inactive invite fails
  await assertFails(setDoc(ref(joiner, 'groups/jr-inactive/joinRequests/' + joiner), {
    id: joiner,
    groupId: 'jr-inactive',
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode: 'DNK-INACT1',
    createdAt: now,
    updatedAt: now,
  }));

  // Non-existent invite fails
  await assertFails(setDoc(ref(joiner, 'groups/jr-create/joinRequests/' + joiner), {
    id: joiner,
    groupId: 'jr-create',
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode: 'DNK-NOPE99',
    createdAt: now,
    updatedAt: now,
  }));

  // Already a member fails
  await assertFails(setDoc(ref(member, 'groups/jr-create/joinRequests/' + member), {
    id: member,
    groupId: 'jr-create',
    uid: member,
    displayName: 'Member',
    status: 'pending',
    inviteCode: 'DNK-JR0001',
    createdAt: now,
    updatedAt: now,
  }));

  // Valid pending request succeeds
  await assertSucceeds(setDoc(ref(joiner, 'groups/jr-create/joinRequests/' + joiner), {
    id: joiner,
    groupId: 'jr-create',
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode: 'DNK-JR0001',
    createdAt: now,
    updatedAt: now,
    rejectionCount: 0,
  }));
});

test('join request listing & atomic approval: ordinary member blocked, admin/creator succeeds, and joiner gains read access', async () => {
  await seedGroup('jr-approve', { inviteCode: 'DNK-APPR01' });

  await assertSucceeds(setDoc(ref(joiner, 'groups/jr-approve/joinRequests/' + joiner), {
    id: joiner,
    groupId: 'jr-approve',
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode: 'DNK-APPR01',
    createdAt: now,
    updatedAt: now,
    rejectionCount: 0,
  }));

  // Ordinary member cannot list joinRequests
  await assertFails(getDocs(collection(db(member), 'groups/jr-approve/joinRequests')));
  // Admin can list joinRequests
  await assertSucceeds(getDocs(collection(db(admin), 'groups/jr-approve/joinRequests')));
  // Joiner cannot read group before approval
  await assertFails(getDoc(ref(joiner, 'groups/jr-approve')));

  // Approving with forged role 'admin' fails
  const adminDb = db(admin);
  await assertFails(runTransaction(adminDb, async (tx) => {
    const groupRef = doc(adminDb, 'groups/jr-approve');
    const reqRef = doc(adminDb, 'groups/jr-approve/joinRequests/' + joiner);
    const memberRef = doc(adminDb, 'groups/jr-approve/members/' + joiner);
    const groupSnap = await tx.get(groupRef);
    const updatedUids = [...groupSnap.data().memberUids, joiner];
    tx.update(reqRef, { status: 'approved', resolvedAt: now, resolvedBy: admin, updatedAt: now });
    tx.set(memberRef, { uid: joiner, displayName: 'Joiner', role: 'admin', joinedAt: now, inviteCode: 'DNK-APPR01' });
    tx.update(groupRef, { memberUids: updatedUids, memberCount: updatedUids.length, lastAddedUid: joiner, updatedAt: now });
  }));

  // Atomic approval as admin with role 'member' succeeds
  await assertSucceeds(runTransaction(adminDb, async (tx) => {
    const groupRef = doc(adminDb, 'groups/jr-approve');
    const reqRef = doc(adminDb, 'groups/jr-approve/joinRequests/' + joiner);
    const memberRef = doc(adminDb, 'groups/jr-approve/members/' + joiner);
    const userGroupRef = doc(adminDb, `users/${joiner}/user_groups/jr-approve`);
    const userReqRef = doc(adminDb, `users/${joiner}/join_requests/jr-approve`);
    const groupSnap = await tx.get(groupRef);
    const groupData = groupSnap.data();
    const updatedUids = [...groupData.memberUids, joiner];

    tx.update(reqRef, { status: 'approved', resolvedAt: now, resolvedBy: admin, updatedAt: now });
    tx.set(memberRef, { uid: joiner, displayName: 'Joiner', role: 'member', joinedAt: now, inviteCode: 'DNK-APPR01' });
    tx.update(groupRef, { memberUids: updatedUids, memberCount: updatedUids.length, lastAddedUid: joiner, updatedAt: now });
    tx.set(userGroupRef, { ...groupData, id: 'jr-approve', groupId: 'jr-approve', memberUids: updatedUids, memberCount: updatedUids.length, updatedAt: now, joinedAt: now });
    tx.set(userReqRef, { id: joiner, uid: joiner, groupId: 'jr-approve', status: 'approved', resolvedAt: now, resolvedBy: admin, updatedAt: now }, { merge: true });
  }));

  // Joiner can immediately read group and members
  await assertSucceeds(getDoc(ref(joiner, 'groups/jr-approve')));
  await assertSucceeds(getDocs(collection(db(joiner), 'groups/jr-approve/members')));
});

test('rejection, undo-reject, re-submit, 3-rejection limit, and cancel pending request', async () => {
  await seedGroup('jr-reject', { inviteCode: 'DNK-REJ001' });

  const reqPath = 'groups/jr-reject/joinRequests/' + joiner;
  await assertSucceeds(setDoc(ref(joiner, reqPath), {
    id: joiner,
    groupId: 'jr-reject',
    uid: joiner,
    displayName: 'Joiner',
    status: 'pending',
    inviteCode: 'DNK-REJ001',
    createdAt: now,
    updatedAt: now,
    rejectionCount: 0,
  }));

  // 1. Creator rejects (rejectionCount -> 1)
  await assertSucceeds(updateDoc(ref(owner, reqPath), {
    status: 'rejected',
    rejectionCount: increment(1),
    resolvedAt: now,
    resolvedBy: owner,
    updatedAt: now,
  }));

  // 2. Creator undoes rejection (status -> pending, rejectionCount -> 0)
  await assertSucceeds(updateDoc(ref(owner, reqPath), {
    status: 'pending',
    rejectionCount: increment(-1),
    resolvedAt: deleteField(),
    resolvedBy: deleteField(),
    updatedAt: now,
  }));

  // 3. Re-reject (rejectionCount -> 1)
  await assertSucceeds(updateDoc(ref(owner, reqPath), {
    status: 'rejected',
    rejectionCount: increment(1),
    resolvedAt: now,
    resolvedBy: owner,
    updatedAt: now,
  }));

  // Requester cannot delete a rejected request to bypass the limit
  await assertFails(deleteDoc(ref(joiner, reqPath)));

  // Requester cannot lower rejectionCount when re-submitting
  await assertFails(updateDoc(ref(joiner, reqPath), {
    status: 'pending',
    rejectionCount: 0,
    resolvedAt: deleteField(),
    resolvedBy: deleteField(),
    updatedAt: now,
  }));

  // Requester re-submits preserving rejectionCount == 1
  await assertSucceeds(updateDoc(ref(joiner, reqPath), {
    status: 'pending',
    inviteCode: 'DNK-REJ001',
    resolvedAt: deleteField(),
    resolvedBy: deleteField(),
    updatedAt: now,
  }));

  // Reach rejectionCount == 3
  for (let i = 0; i < 2; i += 1) {
    await assertSucceeds(updateDoc(ref(owner, reqPath), {
      status: 'rejected',
      rejectionCount: increment(1),
      resolvedAt: now,
      resolvedBy: owner,
      updatedAt: now,
    }));
    if (i === 0) {
      await assertSucceeds(updateDoc(ref(joiner, reqPath), {
        status: 'pending',
        inviteCode: 'DNK-REJ001',
        resolvedAt: deleteField(),
        resolvedBy: deleteField(),
        updatedAt: now,
      }));
    }
  }

  // Re-submitting at rejectionCount == 3 is blocked
  await assertFails(updateDoc(ref(joiner, reqPath), {
    status: 'pending',
    inviteCode: 'DNK-REJ001',
    resolvedAt: deleteField(),
    resolvedBy: deleteField(),
    updatedAt: now,
  }));

  // Another user can create & cancel own pending request
  const req2Path = 'groups/jr-reject/joinRequests/' + joiner2;
  await assertSucceeds(setDoc(ref(joiner2, req2Path), {
    id: joiner2,
    groupId: 'jr-reject',
    uid: joiner2,
    displayName: 'Joiner 2',
    status: 'pending',
    inviteCode: 'DNK-REJ001',
    createdAt: now,
    updatedAt: now,
  }));
  await assertSucceeds(deleteDoc(ref(joiner2, req2Path)));
});

test('kick member: creator can kick admin/member, admin can kick member only, kicked user loses read access', async () => {
  await seedGroup('jr-kick', {
    memberUids: [owner, admin, admin2, member],
    roles: { [owner]: 'owner', [admin]: 'admin', [admin2]: 'admin', [member]: 'member' },
  });

  const kickUser = async (actor, target) => {
    const actorDb = db(actor);
    const batch = writeBatch(actorDb);
    batch.update(doc(actorDb, `groups/jr-kick/members/${target}`), { leftAt: now, updatedAt: now });
    batch.delete(doc(actorDb, `users/${target}/user_groups/jr-kick`));
    const groupSnap = await getDoc(doc(actorDb, 'groups/jr-kick'));
    const nextUids = groupSnap.data().memberUids.filter((u) => u !== target);
    batch.update(doc(actorDb, 'groups/jr-kick'), {
      memberUids: nextUids,
      memberCount: nextUids.length,
      lastRemovedUid: target,
      updatedAt: now,
    });
    batch.set(doc(actorDb, `groups/jr-kick/joinRequests/${target}`), {
      id: target,
      groupId: 'jr-kick',
      uid: target,
      displayName: target,
      status: 'rejected',
      rejectionCount: 2,
      resolvedBy: actor,
      resolvedAt: now,
      updatedAt: now,
    }, { merge: true });
    await batch.commit();
  };

  // Ordinary member cannot kick
  await assertFails(kickUser(member, admin2));
  // Admin cannot kick owner or another admin
  await assertFails(kickUser(admin, owner));
  await assertFails(kickUser(admin, admin2));

  // Admin can kick regular member
  await assertSucceeds(kickUser(admin, member));
  // Kicked member immediately loses access
  await assertFails(getDoc(ref(member, 'groups/jr-kick')));
  await assertFails(getDocs(collection(db(member), 'groups/jr-kick/members')));

  // Creator can kick admin2
  await assertSucceeds(kickUser(owner, admin2));
  await assertFails(getDoc(ref(admin2, 'groups/jr-kick')));
});

test('soft-left member re-join preserves joinedAt and role while clearing leftAt', async () => {
  await seedGroup('jr-rejoin', { inviteCode: 'DNK-REJN01' });

  // Member self-leaves first
  const memberDb = db(member);
  const leaveBatch = writeBatch(memberDb);
  leaveBatch.update(doc(memberDb, `groups/jr-rejoin/members/${member}`), { leftAt: now, updatedAt: now });
  leaveBatch.delete(doc(memberDb, `users/${member}/user_groups/jr-rejoin`));
  leaveBatch.update(doc(memberDb, 'groups/jr-rejoin'), {
    memberUids: [owner, admin],
    memberCount: 2,
    lastRemovedUid: member,
    updatedAt: now,
  });
  await assertSucceeds(leaveBatch.commit());

  // Former member submits a new join request
  await assertSucceeds(setDoc(ref(member, `groups/jr-rejoin/joinRequests/${member}`), {
    id: member,
    groupId: 'jr-rejoin',
    uid: member,
    displayName: 'Member Returns',
    status: 'pending',
    inviteCode: 'DNK-REJN01',
    createdAt: now,
    updatedAt: now,
  }));

  // Attempting to alter role during reactivation fails
  const ownerDb = db(owner);
  await assertFails(runTransaction(ownerDb, async (tx) => {
    const groupRef = doc(ownerDb, 'groups/jr-rejoin');
    const memberRef = doc(ownerDb, `groups/jr-rejoin/members/${member}`);
    const reqRef = doc(ownerDb, `groups/jr-rejoin/joinRequests/${member}`);
    tx.update(reqRef, { status: 'approved', resolvedAt: now, resolvedBy: owner, updatedAt: now });
    tx.update(memberRef, { leftAt: deleteField(), displayName: 'Member Returns', role: 'admin', inviteCode: 'DNK-REJN01', updatedAt: now });
    tx.update(groupRef, { memberUids: [owner, admin, member], memberCount: 3, lastAddedUid: member, updatedAt: now });
  }));

  // Valid reactivation clearing leftAt succeeds
  await assertSucceeds(runTransaction(ownerDb, async (tx) => {
    const groupRef = doc(ownerDb, 'groups/jr-rejoin');
    const memberRef = doc(ownerDb, `groups/jr-rejoin/members/${member}`);
    const reqRef = doc(ownerDb, `groups/jr-rejoin/joinRequests/${member}`);
    tx.update(reqRef, { status: 'approved', resolvedAt: now, resolvedBy: owner, updatedAt: now });
    tx.update(memberRef, { leftAt: deleteField(), displayName: 'Member Returns', inviteCode: 'DNK-REJN01', updatedAt: now });
    tx.update(groupRef, { memberUids: [owner, admin, member], memberCount: 3, lastAddedUid: member, updatedAt: now });
  }));

  await assertSucceeds(getDoc(ref(member, 'groups/jr-rejoin')));
});

test('self-leave: member can leave; creator requires active successorAdminUid', async () => {
  await seedGroup('jr-leave', {
    memberUids: [owner, admin, member],
    roles: { [owner]: 'owner', [admin]: 'admin', [member]: 'member' },
  });

  // Creator cannot self-leave without successorAdminUid
  const ownerDb = db(owner);
  await assertFails(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/jr-leave/members/${owner}`), { leftAt: now, updatedAt: now });
    tx.update(doc(ownerDb, 'groups/jr-leave'), {
      memberUids: [admin, member],
      memberCount: 2,
      lastRemovedUid: owner,
      updatedAt: now,
    });
  }));

  // Creator cannot specify a non-admin as successorAdminUid
  await assertFails(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/jr-leave/members/${owner}`), { leftAt: now, updatedAt: now });
    tx.update(doc(ownerDb, 'groups/jr-leave'), {
      memberUids: [admin, member],
      memberCount: 2,
      lastRemovedUid: owner,
      successorAdminUid: member,
      updatedAt: now,
    });
  }));

  // Creator can self-leave when specifying an active admin as successorAdminUid
  await assertSucceeds(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, `groups/jr-leave/members/${owner}`), { leftAt: now, updatedAt: now });
    tx.delete(doc(ownerDb, `users/${owner}/user_groups/jr-leave`));
    tx.update(doc(ownerDb, 'groups/jr-leave'), {
      memberUids: [admin, member],
      memberCount: 2,
      lastRemovedUid: owner,
      successorAdminUid: admin,
      updatedAt: now,
    });
  }));
});

test('ownership transfer & role changes enforce owner and effective leader rules', async () => {
  await seedGroup('jr-roles', {
    memberUids: [owner, admin, member],
    roles: { [owner]: 'owner', [admin]: 'admin', [member]: 'member' },
  });

  // Regular member cannot promote self; non-leader admin cannot promote while creator is active
  await assertFails(updateDoc(ref(member, `groups/jr-roles/members/${member}`), { role: 'admin', updatedAt: now }));
  await assertFails(updateDoc(ref(admin, `groups/jr-roles/members/${member}`), { role: 'admin', updatedAt: now }));

  // Owner can promote member -> admin and demote admin -> member
  await assertSucceeds(updateDoc(ref(owner, `groups/jr-roles/members/${member}`), { role: 'admin', updatedAt: now }));
  await assertSucceeds(updateDoc(ref(owner, `groups/jr-roles/members/${member}`), { role: 'member', updatedAt: now }));

  // Non-owner cannot transfer ownership
  const adminDb = db(admin);
  await assertFails(runTransaction(adminDb, async (tx) => {
    tx.update(doc(adminDb, 'groups/jr-roles'), { createdBy: admin, updatedAt: now });
    tx.update(doc(adminDb, `groups/jr-roles/members/${admin}`), { role: 'owner', updatedAt: now });
    tx.update(doc(adminDb, `groups/jr-roles/members/${owner}`), { role: 'member', updatedAt: now });
  }));

  // Owner can atomically transfer ownership to admin
  const ownerDb = db(owner);
  await assertSucceeds(runTransaction(ownerDb, async (tx) => {
    tx.update(doc(ownerDb, 'groups/jr-roles'), { createdBy: admin, updatedAt: now });
    tx.update(doc(ownerDb, `groups/jr-roles/members/${admin}`), { role: 'owner', updatedAt: now });
    tx.update(doc(ownerDb, `groups/jr-roles/members/${owner}`), { role: 'member', updatedAt: now });
  }));

  const updatedGroup = await assertSucceeds(getDoc(ref(admin, 'groups/jr-roles')));
  assert.equal(updatedGroup.data().createdBy, admin);
});

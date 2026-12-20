const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { after, before, test } = require('node:test');
const assert = require('node:assert/strict');
const { isDeepStrictEqual } = require('node:util');
const { initializeTestEnvironment, assertFails, assertSucceeds } = require('@firebase/rules-unit-testing');
const { deleteDoc, doc, getDoc, getDocFromServer, runTransaction, setDoc, updateDoc, writeBatch, Timestamp } = require('firebase/firestore');

const projectId = 'demo-denk-guest';
const host = process.env.FIRESTORE_EMULATOR_HOST;
if (!/^127\.0\.0\.1:\d+$/.test(host ?? '')) {
  throw new Error('Start a loopback Firestore emulator for demo-denk-guest before running this suite.');
}

const guest = 'guest:12345678-0000-4000-8000-000000000001';
const second = 'guest:12345678-0000-4000-8000-000000000002';
const owner = 'denk-owner';
const admin = 'denk-admin';
const member = 'denk-member';
const outsider = 'denk-outsider';
const rosterPath = 'groups/group-a/guests/roster';
const now = Timestamp.now();
let env;
const ref = (uid, path) => doc(env.authenticatedContext(uid).firestore(), path);
const roster = (names, changedId = guest, archived = []) => ({ names, archived, changedId });

function expense(id, uid = guest, actor = member, groupId = 'group-a') {
  return {
    id, groupId, title: 'Coffee', category: 'food', currency: 'TRY', totalMinor: 10001,
    date: now, splitMethod: 'equal', payers: { [uid]: 10001 },
    participants: [actor, uid], splits: { [actor]: 5001, [uid]: 5000 },
    createdBy: actor, createdAt: now, updatedAt: now,
  };
}

function settlement(id, actor = member, from = member, to = guest) {
  return {
    id, groupId: 'group-a', fromUid: from, toUid: to,
    amountMinor: 5001, currency: 'TRY', settledAt: now, createdBy: actor,
  };
}

before(async () => {
  env = await initializeTestEnvironment({
    projectId,
    firestore: { rules: readFileSync(join(__dirname, '..', 'firestore.rules'), 'utf8') },
  });
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (context) => {
    const firestore = context.firestore();
    for (const uid of [owner, admin, member, outsider, guest]) {
      await setDoc(doc(firestore, 'users', uid), { uid });
    }
    for (const groupId of ['group-a', 'legacy', 'forged-membership', 'race', 'restore', 'capacity', 'withdrawal', 'old-client', 'cleanup']) {
      await setDoc(doc(firestore, 'groups', groupId), {
        id: groupId, name: 'Denk', createdBy: owner,
        memberUids: groupId === 'forged-membership' ? [owner, admin, member, guest] : [owner, admin, member],
        memberCount: 3, createdAt: now, updatedAt: now, defaultCurrency: 'TRY',
      });
      for (const [uid, role] of [[owner, 'owner'], [admin, 'admin'], [member, 'member']]) {
        await setDoc(doc(firestore, 'groups', groupId, 'members', uid), { uid, role, joinedAt: now, displayName: uid });
      }
    }
    await setDoc(doc(firestore, 'groups', 'forged-membership', 'members', guest), { uid: guest, role: 'admin' });
  });
});
after(async () => { if (env) await env.cleanup(); });

test('owner can add the first guest; invalid names and ordinary members are rejected', async () => {
  await assertFails(setDoc(ref(member, rosterPath), roster({ [guest]: 'Ada' })));
  await assertFails(setDoc(ref(owner, rosterPath), roster({ [guest]: '   ' })));
  await assertFails(setDoc(ref(owner, rosterPath), roster({ [guest]: 'x'.repeat(61) })));
  await assertFails(setDoc(ref(owner, rosterPath), roster({ [member]: 'Ada' }, member)));
  await assertSucceeds(setDoc(ref(owner, rosterPath), roster({ [guest]: 'Ada' })));
});

test('member can see guests and an unrelated user or a guest identity cannot access the group', async () => {
  assert.equal((await assertSucceeds(getDoc(ref(member, rosterPath)))).data().names[guest], 'Ada');
  await assertFails(getDoc(ref(outsider, rosterPath)));
  await assertFails(getDoc(ref(guest, rosterPath)));
  await assertFails(getDoc(ref(guest, 'groups/group-a')));
  await assertFails(getDoc(ref(guest, 'groups/forged-membership')));
  await assertFails(setDoc(ref(guest, 'groups/forged-membership/guests/roster'), roster({ [guest]: 'Forged admin' })));
  await assertFails(updateDoc(ref(guest, rosterPath), { names: { [guest]: 'Eve' } }));
});

test('active admin can add and rename exactly one guest, ordinary member cannot', async () => {
  await assertFails(setDoc(ref(member, rosterPath), roster({ [guest]: 'Changed' })));
  await assertFails(setDoc(ref(admin, rosterPath), roster({ [guest]: 'Changed', [second]: 'Ece' }, second)));
  await assertSucceeds(setDoc(ref(admin, rosterPath), roster({ [guest]: 'Ada', [second]: 'Ece' }, second)));
  await assertSucceeds(setDoc(ref(admin, rosterPath), roster({ [guest]: 'Ada Yılmaz', [second]: 'Ece' })));
});

test('expense accepts a guest payer and allocation but requires an authenticated actor and known IDs', async () => {
  await assertSucceeds(setDoc(ref(member, 'groups/group-a/expenses/with-guest'), expense('with-guest')));
  await assertFails(setDoc(ref(member, 'groups/group-a/expenses/forged'), expense('forged', second, guest)));
  await assertFails(setDoc(ref(member, 'groups/group-a/expenses/unknown'), expense('unknown', guest.replace(/1$/, '9'))));
  await assertFails(setDoc(ref(outsider, 'groups/group-a/expenses/outsider'), expense('outsider', guest, outsider)));
  await assertFails(setDoc(ref(member, 'groups/legacy/expenses/other-group'), expense('other-group', guest, member, 'legacy')));
});

test('20 guest participants and five guest payers fit one financial write', async () => {
  const ids = Array.from({ length: 20 }, (_, index) =>
    'guest:23456789-0000-4000-8000-' + String(index).padStart(12, '0')
  );
  await env.withSecurityRulesDisabled(async (context) => {
    const names = Object.fromEntries(ids.map((id) => [id, 'Guest']));
    await setDoc(doc(context.firestore(), 'groups/legacy/guests/roster'), roster(names, ids[0]));
  });
  const amounts = Object.fromEntries(ids.map((id) => [id, 5]));
  const value = {
    ...expense('twenty', ids[0], member, 'legacy'),
    totalMinor: 100, payers: Object.fromEntries(ids.slice(0, 5).map((id) => [id, 20])),
    participants: ids, splits: amounts,
  };
  await assertSucceeds(setDoc(ref(member, 'groups/legacy/expenses/twenty'), value));
  await assertSucceeds(updateDoc(ref(member, 'groups/legacy/expenses/twenty'), { title: 'Updated twenty-person split' }));
  await assertFails(updateDoc(ref(member, 'groups/legacy/expenses/twenty'), {
    payers: Object.fromEntries(ids.slice(0, 6).map((id, i) => [id, i === 5 ? 15 : 17])),
  }));
  await assertFails(updateDoc(ref(member, 'groups/legacy/expenses/twenty'), {
    payers: { ...value.payers, [ids[0]]: 19.5, [ids[1]]: 20.5 },
  }));
  await assertFails(updateDoc(ref(member, 'groups/legacy/expenses/twenty'), {
    payers: { ...value.payers, [ids[0]]: 19 },
  }));
  await assertFails(updateDoc(ref(member, 'groups/legacy/expenses/twenty'), {
    splits: { ...amounts, [ids[19]]: 6 },
  }));
  await assertFails(updateDoc(ref(member, 'groups/legacy/expenses/twenty'), {
    splits: { ...amounts, [ids[18]]: 5.5, [ids[19]]: 4.5 },
  }));
  await env.withSecurityRulesDisabled(async (context) => {
    await deleteDoc(doc(context.firestore(), 'groups/legacy/guests/roster'));
  });
});

test('archive keeps history and settlement eligibility but prevents new expenses', async () => {
  await assertFails(setDoc(ref(member, rosterPath), roster({ [guest]: 'Ada Yılmaz', [second]: 'Ece' }, guest, [guest])));
  await assertSucceeds(setDoc(ref(admin, rosterPath), roster({ [guest]: 'Ada Yılmaz', [second]: 'Ece' }, guest, [guest])));
  await assertFails(setDoc(ref(admin, rosterPath), roster({ [guest]: 'Ada Yılmaz', [second]: 'Ece' }, second)));
  await assertFails(setDoc(ref(admin, rosterPath), roster({ [guest]: 'Renamed', [second]: 'Ece' }, guest, [guest])));
  await assertFails(setDoc(ref(member, 'groups/group-a/expenses/new'), expense('new')));
  await assertSucceeds(updateDoc(ref(member, 'groups/group-a/expenses/with-guest'), { title: 'Reviewed' }));
  await assertSucceeds(setDoc(ref(member, 'groups/group-a/settlements/settled'), settlement('settled')));
  await assertFails(setDoc(ref(member, 'groups/group-a/settlements/unknown'), settlement('unknown', member, member, guest.replace(/1$/, '9'))));
});

test('restore removes exactly one archived ID and preserves persisted names and ledger records', async () => {
  const group = 'groups/restore';
  const path = group + '/guests/roster';
  const active = 'guest:12345678-0000-4000-8000-000000000003';
  const names = { [guest]: 'Ada', [second]: 'Ece', [active]: 'Deniz' };
  const archived = roster(names, second, [guest, second]);
  const restored = roster(names, guest, [second]);
  const historyPath = group + '/expenses/restore-history';
  const settlementPath = group + '/settlements/restore-settlement';
  const formerAdmin = 'former-restore-admin';

  await assertSucceeds(setDoc(ref(owner, path), roster({ [guest]: 'Ada' })));
  await assertSucceeds(setDoc(ref(admin, path), roster({ [guest]: 'Ada', [second]: 'Ece' }, second)));
  await assertSucceeds(setDoc(ref(member, historyPath), expense('restore-history', guest, member, 'restore')));
  await assertSucceeds(setDoc(ref(member, settlementPath), { ...settlement('restore-settlement'), groupId: 'restore' }));
  await assertSucceeds(setDoc(ref(admin, path), roster(names, active)));
  await assertSucceeds(setDoc(ref(owner, path), roster(names, guest, [guest])));
  await assertSucceeds(setDoc(ref(owner, path), archived));

  await env.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await updateDoc(doc(db, group), { memberUids: [owner, admin, member, formerAdmin], memberCount: 4 });
    await setDoc(doc(db, group + '/members/' + formerAdmin), { uid: formerAdmin, role: 'admin', leftAt: now });
    await setDoc(doc(db, 'groups/restore-private'), {
      id: 'restore-private', name: 'Private', createdBy: outsider, memberUids: [outsider], memberCount: 1,
      createdAt: now, updatedAt: now, defaultCurrency: 'TRY',
    });
    await setDoc(doc(db, 'groups/restore-private/members/' + outsider), { uid: outsider, role: 'owner', joinedAt: now });
    await setDoc(doc(db, 'groups/restore-private/guests/roster'), archived);
  });

  const expenseBefore = (await getDocFromServer(ref(member, historyPath))).data();
  const settlementBefore = (await getDocFromServer(ref(member, settlementPath))).data();
  for (const uid of [member, outsider, formerAdmin, guest]) {
    await assertFails(setDoc(ref(uid, path), restored));
  }
  await assertFails(setDoc(doc(env.unauthenticatedContext().firestore(), path), restored));
  await assertFails(setDoc(ref(admin, 'groups/restore-private/guests/roster'), restored));
  for (const invalid of [
    roster(names, second, [second]),
    roster(names, active, [second]),
    roster(names, guest, []),
    roster(names, guest, [active]),
    roster(names, guest, [second, second]),
    roster({ ...names, [guest]: 'Renamed at restore' }, guest, [second]),
    roster({ ...names, [second]: 'Other guest renamed' }, guest, [second]),
    roster({ [guest]: 'Ada', [active]: 'Deniz' }, guest, [second]),
    { ...restored, role: 'admin' },
    { ...restored, archived: { [second]: true } },
  ]) {
    await assertFails(setDoc(ref(admin, path), invalid));
  }
  for (const [target, update] of [
    [group + '/members/' + admin, { role: 'owner' }],
    [historyPath, { totalMinor: -1 }],
    [settlementPath, { amountMinor: -1 }],
  ]) {
    const db = env.authenticatedContext(admin).firestore();
    const mixed = writeBatch(db);
    mixed.set(doc(db, path), restored);
    mixed.update(doc(db, target), update);
    await assertFails(mixed.commit());
  }
  assert.deepEqual((await getDocFromServer(ref(member, path))).data(), archived);
  await assertFails(setDoc(ref(member, group + '/expenses/pre-restore'), expense('pre-restore', guest, member, 'restore')));

  const adminDb = env.authenticatedContext(admin).firestore();
  await assertSucceeds(runTransaction(adminDb, async (transaction) => {
    const rosterRef = doc(adminDb, path);
    const current = (await transaction.get(rosterRef)).data();
    transaction.set(rosterRef, { ...current, archived: current.archived.filter(id => id !== guest), changedId: guest });
  }));
  assert.deepEqual((await getDocFromServer(ref(member, path))).data(), restored);
  assert.deepEqual((await getDocFromServer(ref(member, historyPath))).data(), expenseBefore);
  assert.deepEqual((await getDocFromServer(ref(member, settlementPath))).data(), settlementBefore);
  await assertSucceeds(setDoc(ref(member, group + '/expenses/post-restore'), expense('post-restore', guest, member, 'restore')));
  await assertFails(setDoc(ref(member, group + '/expenses/still-archived'), expense('still-archived', second, member, 'restore')));

  await assertSucceeds(setDoc(ref(owner, path), roster(names, second)));
  assert.deepEqual((await getDocFromServer(ref(member, path))).data(), roster(names, second));
});

test('archive races retain allowed history and prevent adding an archived guest in a new role', async () => {
  const path = 'groups/race/guests/roster';
  await assertSucceeds(setDoc(ref(owner, path), roster({ [guest]: 'Ada' })));
  const expensePath = 'groups/race/expenses/paid-by-guest';
  const value = {
    ...expense('paid-by-guest', guest, member, 'race'),
    participants: [member], splits: { [member]: 10001 },
  };
  await assertSucceeds(setDoc(ref(member, expensePath), value));
  const splitPath = 'groups/race/expenses/split-to-guest';
  await assertSucceeds(setDoc(ref(member, splitPath), {
    ...value, id: 'split-to-guest', payers: { [member]: 10001 },
    participants: [guest], splits: { [guest]: 10001 },
  }));
  await assertSucceeds(setDoc(ref(owner, path), roster({ [guest]: 'Ada' }, guest, [guest])));
  await assertSucceeds(updateDoc(ref(member, expensePath), { title: 'Retains historical payer' }));
  await assertSucceeds(updateDoc(ref(member, splitPath), { title: 'Retains historical share' }));
  await assertFails(updateDoc(ref(member, splitPath), { payers: { [guest]: 10001 } }));
  await assertFails(updateDoc(ref(member, expensePath), {
    participants: [member, guest], splits: { [member]: 5001, [guest]: 5000 },
  }));
  await assertFails(setDoc(ref(member, 'groups/race/expenses/after-archive'), {
    ...value, id: 'after-archive',
  }));
  await assertSucceeds(setDoc(ref(member, 'groups/race/settlements/after-archive'), {
    ...settlement('after-archive'), groupId: 'race',
  }));
});

test('an authorized member can leave and loses access while legacy expense references survive', async () => {
  const group = 'groups/withdrawal';
  await assertSucceeds(setDoc(ref(owner, group + '/guests/roster'), roster({ [guest]: 'Ada' })));
  await assertSucceeds(setDoc(ref(member, group + '/expenses/before-leaving'), expense('before-leaving', guest, member, 'withdrawal')));
  const db = env.authenticatedContext(member).firestore();
  const leave = writeBatch(db);
  leave.update(doc(db, group), { memberUids: [owner, admin], memberCount: 2, lastRemovedUid: member, updatedAt: now });
  leave.update(doc(db, group + '/members/' + member), { leftAt: now, updatedAt: now });
  await assertSucceeds(leave.commit());
  await assertFails(getDoc(ref(member, group + '/guests/roster')));
  await assertFails(getDoc(ref(member, group + '/expenses/before-leaving')));
  await assertFails(setDoc(ref(owner, group + '/expenses/after-leaving'), expense('after-leaving', member, owner, 'withdrawal')));
  await assertSucceeds(updateDoc(ref(owner, group + '/expenses/before-leaving'), { title: 'History still readable and editable' }));
});

test('guest capacity stops at 200 and a group id with orphaned guest data cannot be recreated', async () => {
  const ids = Array.from({ length: 199 }, (_, index) =>
    'guest:33456789-0000-4000-8000-' + String(index).padStart(12, '0')
  );
  const names = Object.fromEntries(ids.map((id) => [id, 'Guest']));
  const path = 'groups/capacity/guests/roster';
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), path), roster(names, ids[0]));
  });
  await assertSucceeds(setDoc(ref(owner, path), roster({ ...names, [guest]: 'Ada' })));
  await assertFails(setDoc(ref(owner, path), roster({ ...names, [guest]: 'Ada', [second]: 'Ece' }, second)));

  const oldPath = 'groups/old-client';
  await assertSucceeds(setDoc(ref(owner, oldPath + '/guests/roster'), roster({ [guest]: 'Ada' })));
  // Current rules still admit the old client's group-only delete, which leaves an inaccessible roster.
  await assertSucceeds(deleteDoc(ref(owner, oldPath)));
  await assertFails(getDoc(ref(owner, oldPath + '/guests/roster')));
  const makeGroup = id => ({
    id, name: 'New group', createdBy: owner, defaultCurrency: 'TRY', inviteCode: 'ABCDEF',
    memberUids: [owner], memberCount: 1, active: true, createdAt: now, updatedAt: now,
  });
  await assertFails(setDoc(ref(owner, oldPath), makeGroup('old-client')));
  const freshPath = 'groups/cleanup';
  await assertSucceeds(setDoc(ref(owner, freshPath + '/guests/roster'), roster({ [guest]: 'Ada' })));
  const db = env.authenticatedContext(owner).firestore();
  const cleanup = writeBatch(db);
  cleanup.delete(doc(db, freshPath + '/guests/roster'));
  cleanup.delete(doc(db, freshPath));
  await assertSucceeds(cleanup.commit());
  await assertSucceeds(setDoc(ref(owner, freshPath), makeGroup('cleanup')));
});

test('rename and invite mirror update atomically for admin, and a regular member is denied', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'invites/DENK06'), {
      inviteCode: 'DENK06', groupId: 'legacy', groupName: 'Denk', createdBy: owner, createdAt: now, active: true,
    });
  });
  async function rename(uid, name) {
    const db = env.authenticatedContext(uid).firestore();
    const batch = writeBatch(db);
    batch.update(doc(db, 'groups/legacy'), { name, updatedAt: now });
    batch.update(doc(db, 'invites/DENK06'), { groupName: name });
    return batch.commit();
  }
  await assertFails(rename(member, 'Denied'));
  assert.equal((await getDoc(ref(member, 'invites/DENK06'))).data().groupName, 'Denk');
  await assertSucceeds(rename(admin, 'Synchronized'));
  assert.equal((await getDoc(ref(member, 'groups/legacy'))).data().name, 'Synchronized');
  assert.equal((await getDoc(ref(member, 'invites/DENK06'))).data().groupName, 'Synchronized');
});

test('receipt transaction retries a matching payload and keeps collisions and unauthorized writes out', async () => {
  const payload = expense('receipt-retry', owner, member, 'legacy');
  async function createIfAbsentOrMatches(uid, candidate) {
    const db = env.authenticatedContext(uid).firestore();
    return runTransaction(db, async tx => {
      const target = doc(db, 'groups/legacy/expenses/' + candidate.id);
      const current = await tx.get(target);
      if (current.exists()) return isDeepStrictEqual(current.data(), candidate);
      tx.set(target, candidate);
      return true;
    });
  }
  assert.equal(await createIfAbsentOrMatches(member, payload), true);
  assert.equal(await createIfAbsentOrMatches(member, payload), true);
  assert.equal(await createIfAbsentOrMatches(member, { ...payload, title: 'Different data' }), false);
  await assertFails(createIfAbsentOrMatches(outsider, payload));
  await assertFails(createIfAbsentOrMatches(member, { ...payload, id: 'forged-owner', createdBy: owner }));
  await assertFails(updateDoc(ref(member, 'groups/legacy/expenses/receipt-retry'), { createdAt: Timestamp.fromMillis(1) }));
  assert.deepEqual((await getDoc(ref(member, 'groups/legacy/expenses/receipt-retry'))).data(), payload);
});

test('legacy groups and DENK-04 group rename retain rules; whole-group deletion cleans guests', async () => {
  await assertSucceeds(setDoc(ref(member, 'groups/legacy/expenses/no-guest'), expense('no-guest', owner, member, 'legacy')));
  await assertFails(updateDoc(ref(member, 'groups/group-a'), { name: 'Bad rename' }));
  await assertSucceeds(updateDoc(ref(admin, 'groups/group-a'), { name: 'New name' }));
  const firestore = env.authenticatedContext(owner).firestore();
  const partial = writeBatch(firestore);
  partial.delete(doc(firestore, rosterPath));
  await assertFails(partial.commit());
  const final = writeBatch(firestore);
  final.delete(doc(firestore, rosterPath));
  final.delete(doc(firestore, 'groups/group-a'));
  await assertSucceeds(final.commit());
});

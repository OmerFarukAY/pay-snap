const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { after, before, test } = require('node:test');
const assert = require('node:assert/strict');
const { initializeTestEnvironment, assertFails, assertSucceeds } = require('@firebase/rules-unit-testing');
const { deleteDoc, doc, getDoc, setDoc, updateDoc, writeBatch, Timestamp } = require('firebase/firestore');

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
    for (const groupId of ['group-a', 'legacy', 'forged-membership']) {
      await setDoc(doc(firestore, 'groups', groupId), {
        id: groupId, name: 'Denk', createdBy: owner,
        memberUids: groupId === 'forged-membership' ? [owner, admin, member, guest] : [owner, admin, member],
        memberCount: 3, createdAt: now, updatedAt: now, defaultCurrency: 'TRY',
      });
      for (const [uid, role] of [[owner, 'owner'], [admin, 'admin'], [member, 'member']]) {
        await setDoc(doc(firestore, 'groups', groupId, 'members', uid), { uid, role });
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
  await assertFails(setDoc(ref(admin, rosterPath), roster({ [guest]: 'Ada Yılmaz', [second]: 'Ece' })));
  await assertFails(setDoc(ref(member, 'groups/group-a/expenses/new'), expense('new')));
  await assertSucceeds(updateDoc(ref(member, 'groups/group-a/expenses/with-guest'), { title: 'Reviewed' }));
  await assertSucceeds(setDoc(ref(member, 'groups/group-a/settlements/settled'), settlement('settled')));
  await assertFails(setDoc(ref(member, 'groups/group-a/settlements/unknown'), settlement('unknown', member, member, guest.replace(/1$/, '9'))));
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

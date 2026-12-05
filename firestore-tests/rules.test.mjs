import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { readFileSync } from 'fs';
import { doc, getDoc, setDoc, updateDoc, deleteDoc, writeBatch, collection, query, where, getDocs, arrayUnion, serverTimestamp, Timestamp } from 'firebase/firestore';

const env = await initializeTestEnvironment({ projectId: 'nam-test', firestore: { rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8'), host: '127.0.0.1', port: 8080 } });
const him = env.authenticatedContext('him').firestore();
const her = env.authenticatedContext('her').firestore();
const other = env.authenticatedContext('other').firestore();
const anon = env.unauthenticatedContext().firestore();
let ok = 0, bad = 0;
async function t(name, p) { try { await p; ok++; console.log('PASS', name); } catch (e) { bad++; console.log('FAIL', name, e.message); } }
const future = Timestamp.fromDate(new Date(Date.now() + 86400000));
const past = Timestamp.fromDate(new Date(Date.now() - 1000));

async function makeSpace(db, uid, cid, code, exp = future) {
  const b = writeBatch(db);
  b.set(doc(db, 'couples', cid), { members: [uid], owner: uid, names: { [uid]: 'D' }, code, createdAt: serverTimestamp() });
  b.set(doc(db, 'invites', code), { coupleId: cid, owner: uid, expires: exp });
  return b.commit();
}
async function joinSpace(db, uid, cid, code) {
  const b = writeBatch(db);
  b.update(doc(db, 'couples', cid), { members: arrayUnion(uid), ['names.' + uid]: 'N', joinCode: code });
  b.delete(doc(db, 'invites', code));
  return b.commit();
}

await t('own user doc', assertSucceeds(setDoc(doc(him, 'users/him'), { role: 'him' })));
await t('not others user doc', assertFails(getDoc(doc(her, 'users/him'))));
await t('anon cannot create space', assertFails(makeSpace(anon, 'x', 'c0', 'AAAA0000')));
await t('him creates space A', assertSucceeds(makeSpace(him, 'him', 'cA', 'CODEAAAA')));
await t('cannot create space for someone else', assertFails(setDoc(doc(her, 'couples/cX'), { members: ['him'], owner: 'him' })));
await t('cannot create space with two members', assertFails(setDoc(doc(her, 'couples/cY'), { members: ['her', 'him'], owner: 'her' })));
await t('cannot overwrite an existing invite', assertFails(setDoc(doc(other, 'invites/CODEAAAA'), { coupleId: 'cZ', owner: 'other', expires: future })));
await t('cannot list invites', assertFails(getDocs(collection(other, 'invites'))));
await t('her cannot read space before joining', assertFails(getDoc(doc(her, 'couples/cA'))));
await t('join with wrong code fails', assertFails(joinSpace(her, 'her', 'cA', 'WRONGCOD')));
await t('her joins A with code', assertSucceeds(joinSpace(her, 'her', 'cA', 'CODEAAAA')));
await t('her reads A', assertSucceeds(getDoc(doc(her, 'couples/cA'))));
await t('her writes shared data in A', assertSucceeds(setDoc(doc(her, 'couples/cA/days/2026-12-01'), { json: '{}', by: 'her' })));
await t('him reads shared data in A', assertSucceeds(getDoc(doc(him, 'couples/cA/days/2026-12-01'))));
await t('other cannot read A data', assertFails(getDoc(doc(other, 'couples/cA/days/2026-12-01'))));
await t('other cannot write A data', assertFails(setDoc(doc(other, 'couples/cA/intimacy/x'), { json: '{}' })));
await t('third person cannot join full space', assertFails(updateDoc(doc(other, 'couples/cA'), { members: arrayUnion('other'), joinCode: 'CODEAAAA' })));
await t('member cannot add members', assertFails(updateDoc(doc(him, 'couples/cA'), { members: arrayUnion('other') })));
await t('member can rename self', assertSucceeds(updateDoc(doc(her, 'couples/cA'), { 'names.her': 'Her new' })));
// second partner
await t('him creates space B', assertSucceeds(makeSpace(him, 'him', 'cB', 'CODEBBBB')));
await t('other joins B', assertSucceeds(joinSpace(other, 'other', 'cB', 'CODEBBBB')));
await t('her cannot read B', assertFails(getDoc(doc(her, 'couples/cB'))));
await t('her cannot read B data', assertFails(getDocs(collection(her, 'couples/cB/intimacy'))));
await t('her query sees only her spaces', assertSucceeds(getDocs(query(collection(her, 'couples'), where('members', 'array-contains', 'her')))));
await t('her cannot query all spaces', assertFails(getDocs(collection(her, 'couples'))));
await t('him query sees both', getDocs(query(collection(him, 'couples'), where('members', 'array-contains', 'him'))).then(s => { if (s.size !== 2) throw new Error('size ' + s.size); }));
// expired code
await t('space C with expired code', assertSucceeds(makeSpace(him, 'him', 'cC', 'CODECCCC', past)));
await t('cannot join with expired code', assertFails(joinSpace(her, 'her', 'cC', 'CODECCCC')));
await t('owner deletes own invite', assertSucceeds(deleteDoc(doc(him, 'invites/CODECCCC'))));
// unlink
await t('her cannot delete B', assertFails(deleteDoc(doc(her, 'couples/cB'))));
await t('him unlinks B', assertSucceeds(deleteDoc(doc(him, 'couples/cB'))));
await t('other loses access to B data after unlink', assertFails(getDoc(doc(other, 'couples/cB/days/x'))));
console.log(`\n${ok} passed, ${bad} failed`);
await env.cleanup();
process.exit(bad ? 1 : 0);

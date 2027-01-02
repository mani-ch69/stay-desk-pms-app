import { FIREBASE_CONFIG } from '../utils/config.js';
import { userIdToAuthEmail } from '../utils/helpers.js';

let auth = null;
let db = null;

export function ensureFirebase() {
    if (!firebase.apps.length) {
        firebase.initializeApp(FIREBASE_CONFIG);
    }
    if (!auth) auth = firebase.auth();
    if (!db) db = firebase.database();
    return { auth, db };
}

/**
 * Special User ID + Password Login ONLY (Google Sign-In intentionally disabled).
 * Plain User IDs like "hq-admin" map to "hq-admin@cms.staydesk.in" in Firebase Auth.
 */
export async function signInWithSpecialId(userId, password) {
    const { auth: a } = ensureFirebase();
    const email = userIdToAuthEmail(userId);
    if (!email) throw new Error('Please enter a valid User ID.');
    if (!password) throw new Error('Please enter your password.');
    await a.setPersistence(firebase.auth.Auth.Persistence.LOCAL);
    return a.signInWithEmailAndPassword(email, password);
}

export async function signOutCms() {
    const { auth: a } = ensureFirebase();
    return a.signOut();
}

export function onAuthChanged(cb) {
    const { auth: a } = ensureFirebase();
    return a.onAuthStateChanged(cb);
}

export async function resolveCmsAccess(user) {
    const { db: d } = ensureFirebase();
    const [superSnap, staffSnap] = await Promise.all([
        d.ref(`superAdmins/${user.uid}`).once('value'),
        d.ref(`cms/staff/${user.uid}`).once('value')
    ]);
    const isSuperAdmin = superSnap.val() === true;
    const staff = staffSnap.val() || null;
    const allowed = isSuperAdmin || (staff && staff.status === 'ACTIVE');
    return { allowed, isSuperAdmin, staff };
}

export function subscribePath(path, onVal, onErr) {
    const { db: d } = ensureFirebase();
    const ref = d.ref(path);
    const handler = snap => onVal(snap.val() || {});
    ref.on('value', handler, onErr);
    return () => ref.off('value', handler);
}

export function getDb() {
    return ensureFirebase().db;
}

export async function writeAudit({ actor, action, target, reason = '', before = null, after = null }) {
    const { db: d } = ensureFirebase();
    const ref = d.ref('cms/audit_logs').push();
    await ref.set({
        id: ref.key,
        actor: String(actor || 'CMS'),
        action: String(action || 'UPDATED'),
        target: String(target || ''),
        reason: String(reason || ''),
        before,
        after,
        timestamp: Date.now()
    });
}

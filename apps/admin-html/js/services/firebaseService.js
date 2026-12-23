import { FIREBASE_CONFIG, HOTEL_ID } from '../utils/config.js?v=rates-suite-39';

// Initialize Firebase Realtime Database and Auth
try {
    if (!firebase.apps.length) {
        firebase.initializeApp(FIREBASE_CONFIG);
    }
} catch (e) {
    console.error("Firebase Init Error:", e);
}

export const db = firebase.database();
export const auth = firebase.auth();
export const getStorage = () => firebase.storage();

export const googleProvider = new firebase.auth.GoogleAuthProvider();

export const signInWithGoogle = () => {
    // DO NOT await setPersistence here to prevent popup blocking.
    // Setting persistence asynchronously before popup breaks the user gesture.
    auth.setPersistence(firebase.auth.Auth.Persistence.LOCAL).catch(e => {
        console.warn('Set persistence failed:', e);
    });
    return auth.signInWithPopup(googleProvider);
};

export const createEmailAccount = async (email, password) => {
    try {
        await auth.setPersistence(firebase.auth.Auth.Persistence.LOCAL);
    } catch (e) {
        console.warn('Set persistence failed:', e);
    }
    return auth.createUserWithEmailAndPassword(email, password);
};

export const signInWithEmail = async (email, password) => {
    try {
        await auth.setPersistence(firebase.auth.Auth.Persistence.LOCAL);
    } catch (e) {
        console.warn('Set persistence failed:', e);
    }
    return auth.signInWithEmailAndPassword(email, password);
};

export const signOut = () => auth.signOut();
export const sendPasswordReset = email => auth.sendPasswordResetEmail(email);

export { HOTEL_ID };

const ACTIVE_HOTEL_STORAGE_KEY = 'staydesk_active_hotel_id';
let activeHotelId = (() => {
    try {
        return localStorage.getItem(ACTIVE_HOTEL_STORAGE_KEY)?.trim() || null;
    } catch (_) {
        return null;
    }
})();

export const setActiveHotelId = (hotelId, persist = false) => {
    const clean = typeof hotelId === 'string' ? hotelId.trim() : '';
    activeHotelId = clean || null;
    if (persist) {
        try {
            if (activeHotelId) localStorage.setItem(ACTIVE_HOTEL_STORAGE_KEY, activeHotelId);
            else localStorage.removeItem(ACTIVE_HOTEL_STORAGE_KEY);
        } catch (_) {
            // ignore storage quota/privacy errors
        }
    }
};

export const resolveOrGenerateHotelId = (existingHotelId, uid = '', email = '') => {
    const cleanExisting = typeof existingHotelId === 'string' ? existingHotelId.trim() : '';
    if (cleanExisting && cleanExisting !== 'hotel_default') return cleanExisting;
    const cleanUid = String(uid || '').trim().replace(/[^A-Za-z0-9_-]/g, '');
    if (cleanUid) return `hotel_${cleanUid.slice(0, 16)}`;
    const cleanEmail = String(email || '').trim().toLowerCase().replace(/[^a-z0-9]/g, '_').replace(/^_+|_+$/g, '');
    if (cleanEmail) return `hotel_${cleanEmail.slice(0, 24)}`;
    return HOTEL_ID || 'gh_69587157';
};

export const getHotelId = () => {
    const urlParams = new URLSearchParams(window.location.search);
    return urlParams.get('hotel')?.trim() || activeHotelId || HOTEL_ID;
};

export const signInAnonymously = () => {
    return new Promise((resolve, reject) => {
        auth.onAuthStateChanged(user => {
            if (user) {
                resolve(user);
            } else {
                auth.signInAnonymously()
                    .then(({ user }) => resolve(user))
                    .catch(reject);
            }
        });
    });
};

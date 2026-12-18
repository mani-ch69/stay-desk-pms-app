import { FIREBASE_CONFIG, HOTEL_ID } from '../utils/config.js';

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

export const signInWithGoogle = async () => {
    try {
        await auth.setPersistence(firebase.auth.Auth.Persistence.LOCAL);
    } catch (e) {
        console.warn('Set persistence failed:', e);
    }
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

let activeHotelId = null;

export const setActiveHotelId = hotelId => {
    const clean = typeof hotelId === 'string' ? hotelId.trim() : '';
    activeHotelId = clean || null;
};

export const resolveOrGenerateHotelId = (existingHotelId, uid = '', email = '') => {
    const cleanExisting = typeof existingHotelId === 'string' ? existingHotelId.trim() : '';
    if (cleanExisting) return cleanExisting;
    const cleanUid = String(uid || '').trim().replace(/[^A-Za-z0-9_-]/g, '');
    if (cleanUid) return `hotel_${cleanUid.slice(0, 16)}`;
    const cleanEmail = String(email || '').trim().toLowerCase().replace(/[^a-z0-9]/g, '_').replace(/^_+|_+$/g, '');
    if (cleanEmail) return `hotel_${cleanEmail.slice(0, 24)}`;
    return 'hotel_default';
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

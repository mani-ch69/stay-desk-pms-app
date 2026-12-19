import { FIREBASE_CONFIG, HOTEL_ID } from '../utils/config.js?v=rates-suite-27';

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
    if (cleanExisting && cleanExisting !== 'hotel_default') return cleanExisting;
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

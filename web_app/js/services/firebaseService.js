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

export const signInWithGoogle = () => {
    const provider = new firebase.auth.GoogleAuthProvider();
    provider.setCustomParameters({ prompt: 'select_account' });
    return auth
        .setPersistence(firebase.auth.Auth.Persistence.LOCAL)
        .then(() => auth.signInWithPopup(provider));
};

export const createEmailAccount = (email, password) => auth
    .setPersistence(firebase.auth.Auth.Persistence.LOCAL)
    .then(() => auth.createUserWithEmailAndPassword(email, password));

export const signInWithEmail = (email, password) => auth
    .setPersistence(firebase.auth.Auth.Persistence.LOCAL)
    .then(() => auth.signInWithEmailAndPassword(email, password));

export const signOut = () => auth.signOut();

export const getHotelId = () => {
    const urlParams = new URLSearchParams(window.location.search);
    return urlParams.get('hotel') || HOTEL_ID;
};

export const signInAnonymously = () => {
    return new Promise((resolve, reject) => {
        let unsubscribe = () => {};
        unsubscribe = auth.onAuthStateChanged(user => {
            unsubscribe();
            if (user) {
                resolve(user);
                return;
            }
            auth.signInAnonymously().then(({ user: anonymousUser }) => resolve(anonymousUser), reject);
        }, error => {
            unsubscribe();
            reject(error);
        });
    });
};

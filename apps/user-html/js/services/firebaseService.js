import { FIREBASE_CONFIG, HOTEL_ID } from '../utils/config.js';

// Initialize Firebase Auth and callable Functions
try {
    if (!firebase.apps.length) {
        firebase.initializeApp(FIREBASE_CONFIG);
    }
} catch (e) {
    console.error("Firebase Init Error:", e);
}

export const auth = firebase.auth();
export const database = firebase.database();
export const functions = firebase.app().functions('asia-southeast1');
export const getStorage = () => firebase.storage();

const callGuestFunction = name => data =>
    functions.httpsCallable(name)(data).then(result => result.data);

export const getGuestSiteData = callGuestFunction('getGuestSiteData');
export const checkGuestAvailability = callGuestFunction('checkGuestAvailability');
export const createGuestBooking = callGuestFunction('createGuestBooking');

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

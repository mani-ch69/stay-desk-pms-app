import { auth, db, getHotelId, createEmailAccount, signInWithEmail, signInWithGoogle, signOut } from './services/firebaseService.js?v=20261202-email-auth';
import {
    renderDashboardStats,
    renderDashBookings,
    renderReservationsTable,
    renderGuestLedger,
    renderRoomDetails,
    renderPmsGrid
} from './components/adminUI.js?v=20261203';

let allRooms = [];
let allBookings = [];
let pmsStartDate = new Date();
let activeFirebaseUserId = null;
let verifiedFirebaseUserId = null;
let phoneVerificationUserId = null;
let phoneVerificationAttempt = 0;
let phoneConfirmationResult = null;
let recaptchaVerifier = null;
let resendCountdownInterval = null;
let pendingPhoneNumber = null;
let pendingPhoneIsRegistered = false;
let hotelSetupUserId = null;
let hotelSetupRequestInProgress = false;
let hotelSetupComplete = false;
let hotelSetupDetails = {};
let hotelSetupExistingRoomCount = 0;
let hotelSetupAttempt = 0;
const activeRealtimeListeners = [];

window.onload = () => {
    console.log("Stay Desk Admin Portal Initializing...");

    // Set Hotel ID display
    const hotelId = getHotelId();
    const idEl = document.getElementById('display-hotel-id');
    if (idEl) idEl.innerText = `ID: ${hotelId}`;

    // Initialize Flatpickr if present
    if (window.flatpickr) {
        flatpickr("#mb-check-in", {
            dateFormat: "Y-m-d",
            defaultDate: "today",
            onChange: calculateBookingTotal
        });
        flatpickr("#mb-check-out", {
            dateFormat: "Y-m-d",
            defaultDate: new Date().setDate(new Date().getDate() + 1),
            onChange: calculateBookingTotal
        });
        flatpickr("#dash-current-date", { dateFormat: "d F Y, l", defaultDate: "today" });
    }

    bindGlobalFunctions();

    auth.onAuthStateChanged(user => {
        const isAdminUser = Boolean(user && !user.isAnonymous &&
            user.providerData.some(provider => ['google.com', 'password'].includes(provider.providerId)));
        const header = document.querySelector('.header-main');
        const main = document.querySelector('main.container');
        const authRequiredView = document.getElementById('auth-required-view');
        const phoneVerificationView = document.getElementById('phone-verification-view');
        const hotelSetupView = document.getElementById('hotel-setup-view');

        updateProfileMenu(isAdminUser ? user : null);

        if (!isAdminUser) {
            phoneVerificationAttempt += 1;
            phoneVerificationUserId = null;
            verifiedFirebaseUserId = null;
            resetPhoneVerification();
            resetHotelSetupState();
            document.body.classList.remove('dashboard-theme-active');
            if (activeFirebaseUserId) {
                stopRealtimeSync();
                activeFirebaseUserId = null;
            }
            header?.classList.add('hidden');
            main?.classList.add('hidden');
            phoneVerificationView?.classList.add('hidden');
            hotelSetupView?.classList.add('hidden');
            authRequiredView?.classList.remove('hidden');
            return;
        }

        authRequiredView?.classList.add('hidden');
        if (verifiedFirebaseUserId === user.uid || user.phoneNumber) {
            verifiedFirebaseUserId = user.uid;
            if (hotelSetupUserId && hotelSetupUserId !== user.uid) resetHotelSetupState();
            void continueAfterPhoneVerification(user);
            return;
        }
        document.body.classList.remove('dashboard-theme-active');
        if (activeFirebaseUserId && activeFirebaseUserId !== user.uid) {
            stopRealtimeSync();
            activeFirebaseUserId = null;
        }
        header?.classList.add('hidden');
        main?.classList.add('hidden');
        hotelSetupView?.classList.add('hidden');
        phoneVerificationView?.classList.remove('hidden');
        if (phoneVerificationUserId !== user.uid) {
            resetPhoneVerification();
            phoneVerificationUserId = user.uid;
            const attempt = ++phoneVerificationAttempt;
            beginPhoneVerification(user, attempt);
        }
    }, error => {
        console.error("Firebase Auth State Error:", error);
        showProfileAuthMessage(`Unable to check sign-in status: ${error.message}`);
    });
};

function resetHotelSetupState() {
    hotelSetupAttempt += 1;
    hotelSetupUserId = null;
    hotelSetupRequestInProgress = false;
    hotelSetupComplete = false;
    hotelSetupDetails = {};
    hotelSetupExistingRoomCount = 0;
}

async function continueAfterPhoneVerification(user) {
    if (activeFirebaseUserId === user.uid) {
        showDashboardForUser(user);
        return;
    }
    if (hotelSetupUserId === user.uid) {
        if (hotelSetupRequestInProgress) return;
        if (hotelSetupComplete) showDashboardForUser(user);
        else showHotelSetupForm(user, hotelSetupDetails);
        return;
    }

    if (activeFirebaseUserId) {
        stopRealtimeSync();
        activeFirebaseUserId = null;
    }

    const attempt = ++hotelSetupAttempt;
    hotelSetupUserId = user.uid;
    hotelSetupRequestInProgress = true;
    document.querySelector('.header-main')?.classList.add('hidden');
    document.querySelector('main.container')?.classList.add('hidden');
    document.getElementById('auth-required-view')?.classList.add('hidden');
    document.getElementById('phone-verification-view')?.classList.add('hidden');
    document.getElementById('hotel-setup-view')?.classList.remove('hidden');
    document.getElementById('hotel-setup-form')?.classList.add('hidden');
    document.getElementById('hotel-setup-loading')?.classList.remove('hidden');
    document.getElementById('hotel-setup-retry')?.classList.add('hidden');
    setHotelSetupStatus('Checking your hotel setup…');
    setHotelSetupError('');

    const hotelId = getHotelId();
    try {
        const [detailsSnapshot, roomsSnapshot] = await Promise.all([
            db.ref(`hotels/${hotelId}/business_details`).once('value'),
            db.ref(`hotels/${hotelId}/rooms`).once('value')
        ]);
        if (attempt !== hotelSetupAttempt || auth.currentUser?.uid !== user.uid) return;

        hotelSetupDetails = detailsSnapshot.val() || {};
        const rooms = roomsSnapshot.val() || {};
        hotelSetupExistingRoomCount = Object.keys(rooms).length;
        hotelSetupComplete = hotelSetupDetails.isSetupComplete === true;
        hotelSetupRequestInProgress = false;

        if (hotelSetupComplete) showDashboardForUser(user);
        else showHotelSetupForm(user, hotelSetupDetails);
    } catch (error) {
        if (attempt !== hotelSetupAttempt) return;
        console.error('Hotel setup check failed:', error);
        hotelSetupRequestInProgress = false;
        document.getElementById('hotel-setup-loading')?.classList.add('hidden');
        document.getElementById('hotel-setup-form')?.classList.add('hidden');
        document.getElementById('hotel-setup-retry')?.classList.remove('hidden');
        setHotelSetupStatus('Unable to check hotel setup.');
        setHotelSetupError(`Could not load hotel setup: ${error.message}`);
    }
}

function showHotelSetupForm(user, details) {
    const setupView = document.getElementById('hotel-setup-view');
    if (!setupView) return;
    document.querySelector('.header-main')?.classList.add('hidden');
    document.querySelector('main.container')?.classList.add('hidden');
    document.getElementById('phone-verification-view')?.classList.add('hidden');
    document.getElementById('auth-required-view')?.classList.add('hidden');
    setupView.classList.remove('hidden');
    document.getElementById('hotel-setup-loading')?.classList.add('hidden');
    document.getElementById('hotel-setup-form')?.classList.remove('hidden');
    document.getElementById('hotel-setup-retry')?.classList.add('hidden');
    setHotelSetupStatus('Add your property details and room count to continue.');

    document.getElementById('setup-hotel-name').value = details.hotelName || '';
    document.getElementById('setup-owner-name').value = details.ownerName || user.displayName || '';
    document.getElementById('setup-phone').value =
        normalizeIndianPhone(user.phoneNumber)?.local || normalizeIndianPhone(details.phone)?.local || '';
    document.getElementById('setup-email').value = details.email || user.email || '';
    document.getElementById('setup-address').value = details.address || '';
    document.getElementById('setup-city').value = details.city || '';
    document.getElementById('setup-state').value = details.state || '';
    document.getElementById('setup-pin-code').value = details.pinCode || '';
    document.getElementById('setup-property-type').value = details.hotelType || 'Hotel';
    document.getElementById('setup-room-count').value =
        details.totalRooms || hotelSetupExistingRoomCount || 5;
    setHotelSetupError('');
}

function showDashboardForUser(user) {
    document.getElementById('auth-required-view')?.classList.add('hidden');
    document.getElementById('phone-verification-view')?.classList.add('hidden');
    document.getElementById('hotel-setup-view')?.classList.add('hidden');
    document.querySelector('.header-main')?.classList.remove('hidden');
    document.querySelector('main.container')?.classList.remove('hidden');
    document.body.classList.toggle(
        'dashboard-theme-active',
        !document.getElementById('tab-dashboard')?.classList.contains('hidden')
    );
    if (activeFirebaseUserId !== user.uid) {
        stopRealtimeSync();
        activeFirebaseUserId = user.uid;
        startRealtimeSync();
    }
}

function setHotelSetupStatus(message) {
    const element = document.getElementById('hotel-setup-status');
    if (element) element.textContent = message;
}

function setHotelSetupError(message) {
    const element = document.getElementById('hotel-setup-error');
    if (element) element.textContent = message;
}

async function saveHotelSetup(event) {
    event.preventDefault();
    setHotelSetupError('');

    const user = auth.currentUser;
    if (!user || user.uid !== hotelSetupUserId || (!user.phoneNumber && verifiedFirebaseUserId !== user.uid)) {
        setHotelSetupError('Your verified sign-in session expired. Please sign in again.');
        return;
    }

    const hotelName = document.getElementById('setup-hotel-name').value.trim();
    const ownerName = document.getElementById('setup-owner-name').value.trim();
    const phone = normalizeIndianPhone(document.getElementById('setup-phone').value);
    const email = document.getElementById('setup-email').value.trim();
    const address = document.getElementById('setup-address').value.trim();
    const city = document.getElementById('setup-city').value.trim();
    const state = document.getElementById('setup-state').value.trim();
    const pinCode = document.getElementById('setup-pin-code').value.trim();
    const hotelType = document.getElementById('setup-property-type').value;
    const totalRooms = Number(document.getElementById('setup-room-count').value);

    if (!hotelName || !ownerName || !phone || !email || !address || !city || !state ||
        !/^\d{6}$/.test(pinCode) || !hotelType || !Number.isInteger(totalRooms) ||
        totalRooms < 1 || totalRooms > 500) {
        setHotelSetupError('Please complete all fields. Enter a valid Indian phone, 6-digit PIN code, and 1–500 rooms.');
        return;
    }

    const saveButton = document.getElementById('save-hotel-setup');
    if (saveButton) saveButton.disabled = true;
    setHotelSetupStatus('Saving hotel setup…');

    const hotelId = getHotelId();
    try {
        const roomsSnapshot = await db.ref(`hotels/${hotelId}/rooms`).once('value');
        if (auth.currentUser?.uid !== user.uid || hotelSetupUserId !== user.uid) {
            throw new Error('Your sign-in session changed. Please sign in again.');
        }

        const existingRooms = roomsSnapshot.val() || {};
        const updates = {
            [`hotels/${hotelId}/business_details/hotelName`]: hotelName,
            [`hotels/${hotelId}/business_details/ownerName`]: ownerName,
            [`hotels/${hotelId}/business_details/hotelType`]: hotelType,
            [`hotels/${hotelId}/business_details/address`]: address,
            [`hotels/${hotelId}/business_details/city`]: city,
            [`hotels/${hotelId}/business_details/state`]: state,
            [`hotels/${hotelId}/business_details/pinCode`]: pinCode,
            [`hotels/${hotelId}/business_details/phone`]: phone.local,
            [`hotels/${hotelId}/business_details/email`]: email,
            [`hotels/${hotelId}/business_details/totalRooms`]: totalRooms,
            [`hotels/${hotelId}/business_details/isSetupComplete`]: true
        };

        for (let index = 0; index < totalRooms; index += 1) {
            const roomNumber = String(101 + index);
            if (Object.prototype.hasOwnProperty.call(existingRooms, roomNumber)) continue;
            updates[`hotels/${hotelId}/rooms/${roomNumber}`] = {
                roomNumber,
                roomType: `Room ${roomNumber}`,
                totalUnits: 1,
                hotelId,
                isAvailable: true,
                maxGuests: 4,
                maxAdults: 2,
                maxChildren: 2
            };
        }

        await db.ref().update(updates);
        hotelSetupDetails = { ...hotelSetupDetails, isSetupComplete: true, hotelName, totalRooms };
        hotelSetupComplete = true;
        setHotelSetupStatus('Setup complete. Opening your dashboard…');
        showDashboardForUser(user);
    } catch (error) {
        console.error('Hotel setup save failed:', error);
        setHotelSetupStatus('Hotel setup could not be saved.');
        setHotelSetupError(`Could not save hotel setup: ${error.message}`);
    } finally {
        if (saveButton) saveButton.disabled = false;
    }
}

function updateProfileMenu(user) {
    const nameElement = document.getElementById('profile-display-name');
    const emailElement = document.getElementById('profile-email');
    const avatarElement = document.getElementById('profile-avatar');
    const signInButton = document.getElementById('google-sign-in');
    const signOutButton = document.getElementById('google-sign-out');

    if (nameElement) nameElement.textContent = user ? (user.displayName || 'Stay Desk account') : 'Not signed in';
    if (emailElement) emailElement.textContent = user ? (user.email || 'Signed in') : 'Sign in to connect your account';
    if (signInButton) signInButton.classList.toggle('hidden', Boolean(user));
    if (signOutButton) signOutButton.classList.toggle('hidden', !user);

    if (avatarElement) {
        avatarElement.textContent = '';
        if (user?.photoURL) {
            const image = document.createElement('img');
            image.src = user.photoURL;
            image.alt = '';
            avatarElement.appendChild(image);
        } else if (user) {
            const initials = (user.displayName || user.email || 'G')
                .trim()
                .split(/\s+/)
                .slice(0, 2)
                .map(part => part.charAt(0))
                .join('')
                .toUpperCase();
            avatarElement.textContent = initials || 'G';
        } else {
            avatarElement.innerHTML = '<svg viewBox="0 0 24 24"><circle cx="12" cy="8" r="4"></circle><path d="M4 21a8 8 0 0 1 16 0"></path></svg>';
        }
    }
}

function showProfileAuthMessage(message) {
    ['profile-auth-message', 'auth-page-message'].forEach(id => {
        const element = document.getElementById(id);
        if (element) element.textContent = message;
    });
}

async function beginPhoneVerification(user, attempt) {
    setPhoneVerificationError('');
    setPhoneVerificationStep('loading');
    setPhoneVerificationStatus('Checking for a registered mobile number…');
    document.getElementById('retry-phone-lookup')?.classList.add('hidden');

    try {
        const adminProfile = await findAdminProfile(user);
        if (attempt !== phoneVerificationAttempt || auth.currentUser?.uid !== user.uid) return;

        const registeredPhone = adminProfile?.phone ? normalizeIndianPhone(adminProfile.phone) : null;
        if (adminProfile?.phone && !registeredPhone) {
            throw new Error('The registered mobile number is not a valid Indian phone number. Please update it in your admin profile.');
        }

        if (registeredPhone) {
            pendingPhoneIsRegistered = true;
            await preparePhoneCaptcha(registeredPhone, attempt);
            return;
        }

        pendingPhoneIsRegistered = false;
        setPhoneVerificationStatus('No mobile number is registered. Enter your number to verify it and save it to your admin profile.');
        setPhoneVerificationStep('phone');
    } catch (error) {
        if (attempt !== phoneVerificationAttempt) return;
        console.error('Phone verification setup failed:', error);
        setPhoneVerificationStatus('Unable to load your registered mobile number.');
        setPhoneVerificationError(error.message || 'Please try again.');
        document.getElementById('retry-phone-lookup')?.classList.remove('hidden');
    }
}

async function findAdminProfile(user) {
    const uidSnapshot = await db.ref(`admins/${user.uid}`).once('value');
    const uidProfile = uidSnapshot.val();
    if (uidProfile?.phone) return uidProfile;
    if (!user.email) return uidProfile;

    const emailSnapshot = await db.ref('admins')
        .orderByChild('email')
        .equalTo(user.email)
        .limitToFirst(1)
        .once('value');
    if (!emailSnapshot.exists()) return uidProfile;

    let emailProfile = null;
    emailSnapshot.forEach(child => {
        emailProfile = child.val();
        return true;
    });
    return emailProfile || uidProfile;
}

function normalizeIndianPhone(value) {
    let digits = String(value || '').replace(/\D/g, '');
    if (digits.startsWith('0091')) digits = digits.slice(2);
    if (digits.length === 12 && digits.startsWith('91')) digits = digits.slice(2);
    if (!/^[6-9]\d{9}$/.test(digits)) return null;
    return { local: digits, e164: `+91${digits}` };
}

function maskIndianPhone(localNumber) {
    return `+91 ${localNumber.slice(0, 2)}••••••${localNumber.slice(-2)}`;
}

function setPhoneVerificationStep(step) {
    document.getElementById('phone-verification-loading')?.classList.toggle('hidden', step !== 'loading');
    document.getElementById('phone-entry-form')?.classList.toggle('hidden', step !== 'phone');
    document.getElementById('phone-captcha-form')?.classList.toggle('hidden', step !== 'captcha');
    document.getElementById('otp-entry-form')?.classList.toggle('hidden', step !== 'otp');
}

function setPhoneVerificationStatus(message) {
    const element = document.getElementById('phone-verification-status');
    if (element) element.textContent = message;
}

function setPhoneVerificationError(message) {
    const element = document.getElementById('phone-verification-error');
    if (element) element.textContent = message;
}

function createRecaptchaVerifier() {
    if (recaptchaVerifier) recaptchaVerifier.clear();
    recaptchaVerifier = new firebase.auth.RecaptchaVerifier('phone-recaptcha-container', {
        size: 'normal'
    });
    return recaptchaVerifier;
}

async function preparePhoneCaptcha(phone, attempt = phoneVerificationAttempt, preserveMessage = false) {
    pendingPhoneNumber = phone;
    phoneConfirmationResult = null;
    if (!preserveMessage) {
        setPhoneVerificationError('');
        setPhoneVerificationStatus(`Verify to receive an OTP at ${maskIndianPhone(phone.local)}.`);
    }
    const destination = document.getElementById('phone-otp-destination');
    if (destination) destination.textContent = maskIndianPhone(phone.local);
    setPhoneVerificationStep('captcha');
    document.getElementById('retry-phone-captcha')?.classList.add('hidden');

    try {
        const verifier = createRecaptchaVerifier();
        await verifier.render();
        if (attempt !== phoneVerificationAttempt || auth.currentUser?.uid !== phoneVerificationUserId) {
            verifier.clear();
            if (recaptchaVerifier === verifier) recaptchaVerifier = null;
        }
    } catch (error) {
        if (attempt !== phoneVerificationAttempt) return;
        console.error('Phone reCAPTCHA setup failed:', error);
        if (recaptchaVerifier) recaptchaVerifier.clear();
        recaptchaVerifier = null;
        setPhoneVerificationStatus('Unable to load CAPTCHA. Please try again.');
        setPhoneVerificationError(`Could not load CAPTCHA: ${error.message}`);
        document.getElementById('retry-phone-captcha')?.classList.remove('hidden');
    }
}

async function sendPhoneOtp(attempt = phoneVerificationAttempt) {
    const phone = pendingPhoneNumber;
    if (!phone || !recaptchaVerifier) {
        setPhoneVerificationError('Complete the CAPTCHA before requesting an OTP.');
        return;
    }
    phoneConfirmationResult = null;
    setPhoneVerificationError('');
    document.getElementById('send-phone-code')?.setAttribute('disabled', 'disabled');
    document.getElementById('resend-phone-code')?.setAttribute('disabled', 'disabled');
    setPhoneVerificationStatus(`Sending OTP to ${maskIndianPhone(phone.local)}…`);

    try {
        phoneConfirmationResult = await auth.signInWithPhoneNumber(phone.e164, recaptchaVerifier);
        if (attempt !== phoneVerificationAttempt || auth.currentUser?.uid !== phoneVerificationUserId) return;

        setPhoneVerificationStatus('Enter the 6-digit code sent to your mobile number.');
        recaptchaVerifier.clear();
        recaptchaVerifier = null;
        setPhoneVerificationStep('otp');
        clearOtpInputs();
        startResendCountdown();
        document.getElementById('otp-digit-1')?.focus();
    } catch (error) {
        if (attempt !== phoneVerificationAttempt) return;
        console.error('Phone OTP send failed:', error);
        setPhoneVerificationStatus('OTP could not be sent. Check your connection and try again.');
        const guidance = error.code === 'auth/operation-not-allowed'
            ? ' Enable India (+91) in Firebase Authentication settings under SMS region policy.'
            : '';
        setPhoneVerificationError(`Could not send OTP: ${error.message}${guidance}`);
        if (recaptchaVerifier) recaptchaVerifier.clear();
        recaptchaVerifier = null;
        await preparePhoneCaptcha(phone, attempt, true);
    } finally {
        document.getElementById('send-phone-code')?.removeAttribute('disabled');
        document.getElementById('resend-phone-code')?.removeAttribute('disabled');
    }
}

function startResendCountdown() {
    clearInterval(resendCountdownInterval);
    let secondsRemaining = 10;
    const countdown = document.getElementById('phone-resend-countdown');
    const resendButton = document.getElementById('resend-phone-code');
    resendButton?.classList.add('hidden');
    if (countdown) {
        countdown.classList.remove('hidden');
        countdown.textContent = `Resend code in ${secondsRemaining}s`;
    }

    resendCountdownInterval = setInterval(() => {
        secondsRemaining -= 1;
        if (secondsRemaining <= 0) {
            clearInterval(resendCountdownInterval);
            resendCountdownInterval = null;
            countdown?.classList.add('hidden');
            resendButton?.classList.remove('hidden');
            return;
        }
        if (countdown) countdown.textContent = `Resend code in ${secondsRemaining}s`;
    }, 1000);
}

function clearOtpInputs() {
    document.querySelectorAll('.otp-digit').forEach(input => {
        input.value = '';
    });
}

function resetPhoneVerification() {
    clearInterval(resendCountdownInterval);
    resendCountdownInterval = null;
    if (recaptchaVerifier) {
        recaptchaVerifier.clear();
        recaptchaVerifier = null;
    }
    phoneConfirmationResult = null;
    pendingPhoneNumber = null;
    pendingPhoneIsRegistered = false;
    clearOtpInputs();
}

async function submitPhoneNumber() {
    setPhoneVerificationError('');
    const phone = normalizeIndianPhone(document.getElementById('phone-number-input')?.value);
    if (!phone) {
        setPhoneVerificationError('Enter a valid 10-digit Indian mobile number.');
        return;
    }
    pendingPhoneIsRegistered = false;
    await preparePhoneCaptcha(phone);
}

async function verifyPhoneOtp() {
    setPhoneVerificationError('');
    const code = Array.from(document.querySelectorAll('.otp-digit'))
        .map(input => input.value)
        .join('');
    if (!/^\d{6}$/.test(code)) {
        setPhoneVerificationError('Enter the complete 6-digit OTP.');
        return;
    }
    if (!phoneConfirmationResult || !pendingPhoneNumber) {
        setPhoneVerificationError('Request a new OTP before verifying.');
        return;
    }

    const verifyButton = document.getElementById('verify-phone-code');
    if (verifyButton) verifyButton.disabled = true;
    try {
        const user = auth.currentUser;
        if (!user || user.uid !== phoneVerificationUserId) {
            throw new Error('Your Google sign-in session has expired. Please sign in again.');
        }
        const credential = firebase.auth.PhoneAuthProvider.credential(
            phoneConfirmationResult.verificationId,
            code
        );
        if (user.phoneNumber === pendingPhoneNumber.e164) {
            await user.reauthenticateWithCredential(credential);
        } else {
            await user.linkWithCredential(credential);
        }

        if (!pendingPhoneIsRegistered) {
            await db.ref(`admins/${user.uid}`).update({
                id: user.uid,
                name: user.displayName || 'Stay Desk Admin',
                email: user.email || '',
                phone: pendingPhoneNumber.local,
                photo: user.photoURL || '',
                role: 'ADMIN'
            });
        }

        verifiedFirebaseUserId = user.uid;
        phoneVerificationUserId = user.uid;
        await continueAfterPhoneVerification(user);
    } catch (error) {
        console.error('Phone OTP verification failed:', error);
        setPhoneVerificationError(`Verification failed: ${error.message}`);
        clearOtpInputs();
        document.getElementById('otp-digit-1')?.focus();
    } finally {
        if (verifyButton) verifyButton.disabled = false;
    }
}

function bindOtpInputs() {
    const inputs = Array.from(document.querySelectorAll('.otp-digit'));
    inputs.forEach((input, index) => {
        input.addEventListener('input', () => {
            const enteredDigits = input.value.replace(/\D/g, '');
            if (enteredDigits.length > 1) {
                enteredDigits.slice(0, inputs.length - index).split('').forEach((digit, offset) => {
                    inputs[index + offset].value = digit;
                });
                inputs[Math.min(index + enteredDigits.length, inputs.length) - 1].focus();
                return;
            }
            input.value = enteredDigits;
            if (input.value && index < inputs.length - 1) inputs[index + 1].focus();
        });
        input.addEventListener('keydown', event => {
            if (event.key === 'Backspace' && !input.value && index > 0) inputs[index - 1].focus();
        });
        input.addEventListener('paste', event => {
            const pasted = event.clipboardData?.getData('text') || '';
            const digits = pasted.replace(/\D/g, '').slice(0, inputs.length);
            if (!digits) return;
            event.preventDefault();
            inputs.forEach((digitInput, digitIndex) => {
                digitInput.value = digits[digitIndex] || '';
            });
            inputs[Math.min(digits.length, inputs.length) - 1].focus();
        });
    });
}

function startRealtimeSync() {
    const hotelId = getHotelId();
    console.log("Starting Realtime Sync for Hotel:", hotelId);

    // Business Details
    watchRealtime(db.ref(`hotels/${hotelId}/business_details`), snap => {
        const d = snap.val() || { hotelName: "Stay Desk", address: "Varanasi" };
        const nameEl = document.getElementById('header-hotel-name');
        if (nameEl) nameEl.innerText = d.hotelName || "Stay Desk";
        const welcomeEl = document.getElementById('welcome-text');
        if (welcomeEl) welcomeEl.innerText = `Good Morning, ${d.hotelName || 'Manager'}`;
    });

    // Rooms
    watchRealtime(db.ref(`hotels/${hotelId}/rooms`), snap => {
        allRooms = [];
        if (snap.exists()) {
            snap.forEach(c => allRooms.push(c.val()));
        }

        renderRoomDetails(allRooms, document.getElementById('room-details-container'));
        renderPmsGrid(document.getElementById('pms-timeline-content'), allRooms, allBookings, pmsStartDate);
        renderDashboardStats(allBookings, allRooms);
        populateRoomSelectModal();
    });

    // Bookings
    watchRealtime(db.ref(`hotels/${hotelId}/bookings`), snap => {
        allBookings = [];
        if (snap.exists()) {
            snap.forEach(c => allBookings.push(c.val()));
        }

        renderDashboardStats(allBookings, allRooms);
        renderDashBookings(document.getElementById('dash-recent-bookings'), allBookings);
        renderReservationsTable(document.getElementById('reservations-table-body'), allBookings);
        renderGuestLedger(allBookings);
        renderPmsGrid(document.getElementById('pms-timeline-content'), allRooms, allBookings, pmsStartDate);
    });
}

function watchRealtime(reference, callback) {
    reference.on('value', callback);
    activeRealtimeListeners.push({ reference, callback });
}

function stopRealtimeSync() {
    activeRealtimeListeners.forEach(({ reference, callback }) => {
        reference.off('value', callback);
    });
    activeRealtimeListeners.length = 0;
    allRooms = [];
    allBookings = [];
    renderDashboardStats(allBookings, allRooms);
    renderRoomDetails(allRooms, document.getElementById('room-details-container'));
    renderDashBookings(document.getElementById('dash-recent-bookings'), allBookings);
    renderReservationsTable(document.getElementById('reservations-table-body'), allBookings);
    renderGuestLedger(allBookings);
    renderPmsGrid(document.getElementById('pms-timeline-content'), allRooms, allBookings, pmsStartDate);
}

function populateRoomSelectModal() {
    const select = document.getElementById('mb-room-type');
    if (!select) return;

    select.innerHTML = '<option value="">Select Room Type</option>';
    if (allRooms.length === 0) {
        select.innerHTML += '<option value="Deluxe Room" data-rent="1500">Deluxe Room (₹1500)</option>';
        select.innerHTML += '<option value="Executive Suite" data-rent="2500">Executive Suite (₹2500)</option>';
        return;
    }

    allRooms.forEach(r => {
        const name = r.roomType || r.roomNumber;
        const price = r.basePrice || r.price || 1500;
        select.innerHTML += `<option value="${name}" data-rent="${price}">${name} (#${r.roomNumber || ''} - ₹${price})</option>`;
    });

    select.onchange = () => {
        const selected = select.options[select.selectedIndex];
        if (selected && selected.dataset.rent) {
            document.getElementById('mb-rent').value = selected.dataset.rent;
            calculateBookingTotal();
        }
    };
}

function calculateBookingTotal() {
    const checkInVal = document.getElementById('mb-check-in')?.value;
    const checkOutVal = document.getElementById('mb-check-out')?.value;

    let nights = 1;
    if (checkInVal && checkOutVal) {
        const d1 = new Date(checkInVal).getTime();
        const d2 = new Date(checkOutVal).getTime();
        const diff = Math.max(1, Math.round((d2 - d1) / 86400000));
        nights = isNaN(diff) ? 1 : diff;
    }

    const nightsEl = document.getElementById('mb-nights');
    if (nightsEl) nightsEl.value = nights;

    const rent = parseFloat(document.getElementById('mb-rent')?.value || 0);
    const discount = parseFloat(document.getElementById('mb-discount')?.value || 0);

    let subtotal = rent * nights;
    let finalTotal = Math.max(0, subtotal - (subtotal * (discount / 100)));

    const totalEl = document.getElementById('mb-total');
    if (totalEl) totalEl.value = Math.round(finalTotal);

    const fullPay = document.getElementById('mb-full-pay')?.checked;
    const advanceEl = document.getElementById('mb-advance');
    if (fullPay && advanceEl) {
        advanceEl.value = Math.round(finalTotal);
    }

    const advance = parseFloat(advanceEl?.value || 0);
    const remaining = Math.max(0, finalTotal - advance);

    const remEl = document.getElementById('mb-remaining');
    if (remEl) remEl.value = Math.round(remaining);
}

function bindGlobalFunctions() {
    bindOtpInputs();
    window.switchAuthMode = mode => {
        const isSignup = mode === 'signup';
        document.getElementById('auth-login-panel')?.classList.toggle('hidden', isSignup);
        document.getElementById('auth-signup-panel')?.classList.toggle('hidden', !isSignup);
        const title = document.getElementById('auth-required-title');
        const description = document.getElementById('auth-required-description');
        if (title) title.textContent = isSignup ? 'Create your Stay Desk account' : 'Log in to Stay Desk';
        if (description) {
            description.textContent = isSignup
                ? 'Create an account with your email and password, or continue with Google.'
                : 'Log in with your email and password, or continue with Google.';
        }
        showProfileAuthMessage('');
    };
    window.loginWithEmail = async event => {
        event.preventDefault();
        const form = event.currentTarget;
        const submitButton = form.querySelector('button[type="submit"]');
        if (submitButton) submitButton.disabled = true;
        showProfileAuthMessage('Logging in…');

        try {
            const email = document.getElementById('login-email').value.trim();
            const password = document.getElementById('login-password').value;
            await signInWithEmail(email, password);
            showProfileAuthMessage('');
        } catch (error) {
            console.error('Email Sign-In Error:', error);
            showProfileAuthMessage(`Email login failed: ${error.message}`);
        } finally {
            if (submitButton) submitButton.disabled = false;
        }
    };
    window.createAccountWithEmail = async event => {
        event.preventDefault();
        const form = event.currentTarget;
        const submitButton = form.querySelector('button[type="submit"]');
        const password = document.getElementById('signup-password').value;
        const confirmPassword = document.getElementById('signup-confirm-password').value;
        if (password !== confirmPassword) {
            showProfileAuthMessage('Passwords do not match.');
            return;
        }
        if (password.length < 6) {
            showProfileAuthMessage('Password must be at least 6 characters.');
            return;
        }

        if (submitButton) submitButton.disabled = true;
        showProfileAuthMessage('Creating your account…');
        try {
            const email = document.getElementById('signup-email').value.trim();
            await createEmailAccount(email, password);
            showProfileAuthMessage('');
        } catch (error) {
            console.error('Email Account Creation Error:', error);
            showProfileAuthMessage(`Account creation failed: ${error.message}`);
        } finally {
            if (submitButton) submitButton.disabled = false;
        }
    };
    window.submitPhoneNumber = submitPhoneNumber;
    window.sendPhoneOtp = sendPhoneOtp;
    window.verifyPhoneOtp = verifyPhoneOtp;
    window.saveHotelSetup = saveHotelSetup;
    window.retryHotelSetupCheck = () => {
        const user = auth.currentUser;
        if (!user) return;
        resetHotelSetupState();
        void continueAfterPhoneVerification(user);
    };
    window.retryPhoneLookup = () => {
        const user = auth.currentUser;
        if (!user) return;
        const attempt = ++phoneVerificationAttempt;
        beginPhoneVerification(user, attempt);
    };
    window.retryPhoneOtp = () => {
        if (pendingPhoneNumber) preparePhoneCaptcha(pendingPhoneNumber);
    };
    window.resendPhoneOtp = () => {
        if (pendingPhoneNumber) preparePhoneCaptcha(pendingPhoneNumber);
    };

    window.toggleProfileMenu = event => {
        event.stopPropagation();
        const menu = document.getElementById('profile-dropdown');
        const trigger = document.getElementById('profile-menu-trigger');
        if (!menu || !trigger) return;

        const isOpening = menu.classList.contains('hidden');
        menu.classList.toggle('hidden', !isOpening);
        trigger.setAttribute('aria-expanded', String(isOpening));
    };

    window.loginWithGoogle = async () => {
        showProfileAuthMessage('Connecting to Google…');
        const signInButton = document.getElementById('google-sign-in');
        if (signInButton) signInButton.disabled = true;

        try {
            await signInWithGoogle();
            showProfileAuthMessage('');
            document.getElementById('profile-dropdown')?.classList.add('hidden');
            document.getElementById('profile-menu-trigger')?.setAttribute('aria-expanded', 'false');
        } catch (error) {
            console.error("Google Sign-In Error:", error);
            showProfileAuthMessage(`Google sign-in failed: ${error.message}`);
        } finally {
            if (signInButton) signInButton.disabled = false;
        }
    };

    window.logoutFromApp = async () => {
        try {
            await signOut();
            showProfileAuthMessage('');
            document.getElementById('profile-dropdown')?.classList.add('hidden');
            document.getElementById('profile-menu-trigger')?.setAttribute('aria-expanded', 'false');
        } catch (error) {
            console.error("Firebase Sign-Out Error:", error);
            showProfileAuthMessage(`Sign out failed: ${error.message}`);
        }
    };

    document.addEventListener('click', () => {
        document.getElementById('profile-dropdown')?.classList.add('hidden');
        document.getElementById('profile-menu-trigger')?.setAttribute('aria-expanded', 'false');
    });

    window.switchTab = (tabId) => {
        document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
        const target = document.getElementById(`tab-${tabId}`);
        if (target) target.classList.remove('hidden');
        document.body.classList.toggle(
            'dashboard-theme-active',
            tabId === 'dashboard' && !document.querySelector('main.container')?.classList.contains('hidden')
        );

        document.querySelectorAll('.nav-item').forEach(i => i.classList.remove('active'));
        if (window.event && window.event.currentTarget) {
            window.event.currentTarget.classList.add('active');
        }
    };

    window.filterGuestLedger = () => {
        const search = document.getElementById('guest-ledger-search');
        const status = document.getElementById('guest-ledger-status');
        renderGuestLedger(allBookings, search?.value || '', status?.value || 'ALL');
    };

    document.getElementById('guest-ledger-table-body')?.addEventListener('click', event => {
        const button = event.target.closest('button[data-ledger-action]');
        if (!button) return;

        const bookingId = button.dataset.bookingId;
        if (!bookingId) return;

        if (button.dataset.ledgerAction === 'check-in') {
            window.updateBookingStatus(bookingId, 'CHECKED_IN');
        } else if (button.dataset.ledgerAction === 'check-out') {
            window.updateBookingStatus(bookingId, 'COMPLETED');
        } else if (button.dataset.ledgerAction === 'cancel') {
            window.deleteBooking(bookingId);
        }
    });

    window.switchSubTab = (subId) => {
        document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
        const parentTab = document.getElementById('tab-property-detail');
        if (parentTab) parentTab.classList.remove('hidden');
        document.body.classList.remove('dashboard-theme-active');

        document.querySelectorAll('.sub-pane').forEach(p => p.classList.add('hidden'));
        const target = document.getElementById(`sub-${subId}`);
        if (target) target.classList.remove('hidden');
    };

    window.toggleDropdown = (event, type) => {
        event.stopPropagation();
        const navItem = event.currentTarget;
        const isOpen = navItem.classList.contains('open');
        document.querySelectorAll('.nav-item').forEach(i => i.classList.remove('open'));
        if (!isOpen) navItem.classList.add('open');
    };

    window.openManualBooking = () => {
        populateRoomSelectModal();
        calculateBookingTotal();
        document.getElementById('manual-booking-modal').classList.remove('hidden');
    };

    window.closeManualBooking = () => {
        document.getElementById('manual-booking-modal').classList.add('hidden');
    };

    window.calculateBookingTotal = calculateBookingTotal;

    window.toggleFullPay = () => {
        calculateBookingTotal();
    };

    window.submitManualBooking = () => {
        const guestName = document.getElementById('mb-guest-name')?.value.trim();
        const guestContact = document.getElementById('mb-guest-contact')?.value.trim();
        const roomType = document.getElementById('mb-room-type')?.value;
        const checkInVal = document.getElementById('mb-check-in')?.value;
        const checkOutVal = document.getElementById('mb-check-out')?.value;

        if (!guestName) {
            alert("Please enter guest name.");
            return;
        }

        const hotelId = getHotelId();
        const bookingId = "bk_" + Date.now();
        const bookingNum = Math.floor(1000000000 + Math.random() * 9000000000).toString();

        const checkInDate = checkInVal ? new Date(checkInVal).getTime() : Date.now();
        const checkOutDate = checkOutVal ? new Date(checkOutVal).getTime() : Date.now() + 86400000;

        const rent = parseFloat(document.getElementById('mb-rent')?.value || 0);
        const total = parseFloat(document.getElementById('mb-total')?.value || 0);
        const advance = parseFloat(document.getElementById('mb-advance')?.value || 0);

        const newBooking = {
            id: bookingId,
            bookingNumber: bookingNum,
            hotelId: hotelId,
            roomNumber: roomType || "101",
            roomType: roomType || "Deluxe Room",
            roomQuantity: 1,
            guestName: guestName,
            guestPhone: guestContact || "",
            checkInDate: checkInDate,
            checkOutDate: checkOutDate,
            roomRent: rent,
            totalAmount: total,
            advancePaid: advance,
            paymentMode: "Cash",
            numberOfGuests: parseInt(document.getElementById('mb-adults')?.value || 2),
            status: "BOOKED",
            bookingAgent: "Manual Admin Portal",
            discount: parseFloat(document.getElementById('mb-discount')?.value || 0),
            isFullPay: advance >= total,
            timestamp: Date.now()
        };

        db.ref(`hotels/${hotelId}/bookings/${bookingId}`).set(newBooking, (err) => {
            if (err) {
                alert("Error saving booking: " + err.message);
            } else {
                alert("Booking Created Successfully! ID: " + bookingNum);
                window.closeManualBooking();
            }
        });
    };

    window.updateBookingStatus = (id, newStatus) => {
        const hotelId = getHotelId();
        db.ref(`hotels/${hotelId}/bookings/${id}/status`).set(newStatus);
    };

    window.deleteBooking = (id) => {
        if (confirm("Are you sure you want to cancel this booking?")) {
            const hotelId = getHotelId();
            db.ref(`hotels/${hotelId}/bookings/${id}`).remove();
        }
    };

    window.openAddRoomModal = () => {
        const container = document.getElementById('add-room-form-container');
        if (container) {
            container.innerHTML = `
                <div class="form-group" style="margin-bottom: 12px;">
                    <label style="font-weight: bold; display: block; margin-bottom: 4px;">Room Type / Name</label>
                    <input type="text" id="new-room-type" class="form-input-text" placeholder="E.g. Deluxe Room" style="width:100%; padding: 8px; border: 1px solid #CCC; border-radius: 4px;">
                </div>
                <div class="form-group" style="margin-bottom: 12px;">
                    <label style="font-weight: bold; display: block; margin-bottom: 4px;">Room Number / Identifier</label>
                    <input type="text" id="new-room-number" class="form-input-text" placeholder="E.g. 101" style="width:100%; padding: 8px; border: 1px solid #CCC; border-radius: 4px;">
                </div>
                <div class="form-row-flex" style="display:flex; gap:10px; margin-bottom: 12px;">
                    <div style="flex:1;">
                        <label style="font-weight: bold; display: block; margin-bottom: 4px;">Base Price (₹)</label>
                        <input type="number" id="new-room-price" class="form-input-text" value="2000" style="width:100%; padding: 8px; border: 1px solid #CCC; border-radius: 4px;">
                    </div>
                    <div style="flex:1;">
                        <label style="font-weight: bold; display: block; margin-bottom: 4px;">Total Units</label>
                        <input type="number" id="new-room-units" class="form-input-text" value="5" style="width:100%; padding: 8px; border: 1px solid #CCC; border-radius: 4px;">
                    </div>
                </div>
                <div class="form-group" style="margin-bottom: 12px;">
                    <label style="font-weight: bold; display: block; margin-bottom: 4px;">Image URL (Optional)</label>
                    <input type="text" id="new-room-img" class="form-input-text" placeholder="https://..." style="width:100%; padding: 8px; border: 1px solid #CCC; border-radius: 4px;">
                </div>
            `;
        }
        document.getElementById('add-room-modal').classList.remove('hidden');
    };

    window.closeAddRoomModal = () => {
        document.getElementById('add-room-modal').classList.add('hidden');
    };

    window.saveNewRoom = () => {
        const roomType = document.getElementById('new-room-type')?.value.trim() || 'Standard Room';
        const roomNum = document.getElementById('new-room-number')?.value.trim() || roomType.replace(/\s+/g, '_');
        const price = parseFloat(document.getElementById('new-room-price')?.value || 2000);
        const units = parseInt(document.getElementById('new-room-units')?.value || 1);
        const img = document.getElementById('new-room-img')?.value.trim() || '';

        const hotelId = getHotelId();
        const roomObj = {
            roomNumber: roomNum,
            roomType: roomType,
            basePrice: price,
            totalUnits: units,
            hotelId: hotelId,
            imageUrl: img,
            isAvailable: true,
            maxGuests: 4,
            maxAdults: 2,
            maxChildren: 2
        };

        db.ref(`hotels/${hotelId}/rooms/${roomNum}`).set(roomObj, (err) => {
            if (err) {
                alert("Error saving room: " + err.message);
            } else {
                alert("Room Saved Successfully!");
                window.closeAddRoomModal();
            }
        });
    };

    window.toggleRoomAvailability = (roomNumber) => {
        const hotelId = getHotelId();
        const room = allRooms.find(r => r.roomNumber === roomNumber);
        if (room) {
            db.ref(`hotels/${hotelId}/rooms/${roomNumber}/isAvailable`).set(!room.isAvailable);
        }
    };

    window.deleteRoom = (roomNumber) => {
        if (confirm(`Delete room type #${roomNumber}?`)) {
            const hotelId = getHotelId();
            db.ref(`hotels/${hotelId}/rooms/${roomNumber}`).remove();
        }
    };

    window.viewLiveWebsite = () => {
        const hotelId = getHotelId();
        window.open(`user.html?hotel=${hotelId}`, '_blank');
    };

    window.pmsShift = (days) => {
        pmsStartDate = new Date(pmsStartDate.getTime() + days * 86400000);
        renderPmsGrid(document.getElementById('pms-timeline-content'), allRooms, allBookings, pmsStartDate);
    };

    window.pmsToday = () => {
        pmsStartDate = new Date();
        renderPmsGrid(document.getElementById('pms-timeline-content'), allRooms, allBookings, pmsStartDate);
    };

    window.toggleMoreFilters = () => {
        const panel = document.getElementById('filters-expanded-panel');
        if (panel) panel.classList.toggle('hidden');
    };
}

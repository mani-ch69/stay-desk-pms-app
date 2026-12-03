import { auth, db, getHotelId, getStorage, createEmailAccount, signInWithEmail, signInWithGoogle, signOut } from './services/firebaseService.js?v=property-photo-upload';
import {
    renderDashboardStats,
    renderDashBookings,
    renderReservationsTable,
    renderGuestLedger,
    renderRoomDetails,
    renderPmsGrid
} from './components/adminUI.js?v=room-details-v2';
import {
    DEFAULT_TAX_SETTINGS,
    calculateBookingAmounts,
    normalizeTaxSettings
} from './utils/taxUtils.js?v=tax-settings';
import { ROOM_AMENITIES, normalizeRoomAmenities } from './utils/roomAmenities.js?v=room-amenities';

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
let hotelSetupSkipped = false;
let hotelSetupDetails = {};
let hotelSetupExistingRoomCount = 0;
let hotelSetupAttempt = 0;
let currentTaxSettings = { ...DEFAULT_TAX_SETTINGS };
let currentGstNumber = '';
let taxSettingsLoaded = false;
let taxSettingsFormDirty = false;
let currentRoomAmenities = normalizeRoomAmenities();
let roomAmenitiesDirty = false;
let roomAmenitiesLoaded = false;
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
    hotelSetupSkipped = false;
    hotelSetupDetails = {};
    hotelSetupExistingRoomCount = 0;
    currentTaxSettings = { ...DEFAULT_TAX_SETTINGS };
    currentGstNumber = '';
    taxSettingsLoaded = false;
    taxSettingsFormDirty = false;
    currentRoomAmenities = normalizeRoomAmenities();
    roomAmenitiesDirty = false;
    roomAmenitiesLoaded = false;
    document.getElementById('save-room-amenities')?.setAttribute('disabled', '');
    setRoomAmenitiesStatus('');
}

async function continueAfterPhoneVerification(user) {
    if (activeFirebaseUserId === user.uid) {
        showDashboardForUser(user);
        return;
    }
    if (hotelSetupUserId === user.uid) {
        if (hotelSetupRequestInProgress) return;
        if (hotelSetupComplete || hotelSetupSkipped) showDashboardForUser(user);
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
        hotelSetupSkipped = hotelSetupDetails.isSetupSkipped === true;
        hotelSetupRequestInProgress = false;

        if (hotelSetupComplete || hotelSetupSkipped) showDashboardForUser(user);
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
    document.getElementById('skip-hotel-setup')?.classList.toggle('hidden', hotelSetupComplete);
    document.querySelector('.hotel-setup-skip-hint')?.classList.toggle('hidden', hotelSetupComplete);
    setHotelSetupStatus(
        hotelSetupComplete
            ? 'Update your property details and room count.'
            : hotelSetupSkipped
                ? 'Finish setting up your property whenever you are ready.'
                : 'Add your property details and room count to continue.'
    );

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
    setDashboardDateTime();
    document.body.classList.toggle(
        'dashboard-theme-active',
        !document.getElementById('tab-dashboard')?.classList.contains('hidden')
    );
    applyTaxSettingsFromDetails(hotelSetupDetails);
    updatePropertySetupCard();
    if (activeFirebaseUserId !== user.uid) {
        stopRealtimeSync();
        activeFirebaseUserId = user.uid;
        startRealtimeSync();
    }
}

function setDashboardDateTime() {
    const display = document.getElementById('dash-current-date');
    if (!display) return;

    const now = new Date();
    display.dateTime = now.toISOString();
    display.textContent = new Intl.DateTimeFormat('en-IN', {
        weekday: 'long',
        day: 'numeric',
        month: 'long',
        year: 'numeric',
        hour: 'numeric',
        minute: '2-digit',
        hour12: true
    }).format(now);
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
            [`hotels/${hotelId}/business_details/isSetupComplete`]: true,
            [`hotels/${hotelId}/business_details/isSetupSkipped`]: false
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
        hotelSetupDetails = {
            ...hotelSetupDetails,
            isSetupComplete: true,
            isSetupSkipped: false,
            hotelName,
            ownerName,
            hotelType,
            address,
            city,
            state,
            pinCode,
            phone: phone.local,
            email,
            totalRooms
        };
        hotelSetupComplete = true;
        hotelSetupSkipped = false;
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

async function skipHotelSetup() {
    const user = auth.currentUser;
    if (!user || user.uid !== hotelSetupUserId || (!user.phoneNumber && verifiedFirebaseUserId !== user.uid)) {
        setHotelSetupError('Your verified sign-in session expired. Please sign in again.');
        return;
    }

    const skipButton = document.getElementById('skip-hotel-setup');
    if (skipButton) skipButton.disabled = true;
    setHotelSetupStatus('Skipping setup for now…');
    setHotelSetupError('');

    try {
        const hotelId = getHotelId();
        await db.ref(`hotels/${hotelId}/business_details`).update({ isSetupSkipped: true });
        if (auth.currentUser?.uid !== user.uid || hotelSetupUserId !== user.uid) return;

        hotelSetupDetails = { ...hotelSetupDetails, isSetupSkipped: true };
        hotelSetupSkipped = true;
        showDashboardForUser(user);
    } catch (error) {
        console.error('Skipping hotel setup failed:', error);
        setHotelSetupStatus('Hotel setup could not be skipped.');
        setHotelSetupError(`Could not skip hotel setup: ${error.message}`);
    } finally {
        if (skipButton) skipButton.disabled = false;
    }
}

function openHotelSetupFromProperty() {
    const user = auth.currentUser;
    if (!user || user.uid !== hotelSetupUserId || (!user.phoneNumber && verifiedFirebaseUserId !== user.uid)) {
        showProfileAuthMessage('Your verified sign-in session expired. Please sign in again.');
        return;
    }
    showHotelSetupForm(user, hotelSetupDetails);
}

function updatePropertySetupCard() {
    const isComplete = hotelSetupDetails.isSetupComplete === true;
    const status = document.getElementById('property-setup-status');
    const action = document.getElementById('property-setup-action');
    if (status) {
        status.textContent = isComplete
            ? 'Property setup is complete. You can update these details here anytime.'
            : 'Property setup is not complete. You can finish it now or come back later.';
    }
    if (action) action.textContent = isComplete ? 'Edit property setup' : 'Complete property setup';
}

function setTaxSettingsStatus(message) {
    const status = document.getElementById('tax-settings-status');
    if (status) status.textContent = message;
}

function setTaxSettingsError(message) {
    const error = document.getElementById('tax-settings-error');
    if (error) error.textContent = message;
}

function applyTaxSettingsFromDetails(details = {}) {
    try {
        currentTaxSettings = normalizeTaxSettings(details);
        currentGstNumber = details.gstNumber || '';
        taxSettingsLoaded = true;
        if (!taxSettingsFormDirty) {
            const gstinInput = document.getElementById('tax-gstin');
            const chargeInput = document.getElementById('tax-other-charge-percent');
            const priceInput = document.getElementById('tax-price-inclusion');
            if (gstinInput) gstinInput.value = currentGstNumber;
            if (chargeInput) chargeInput.value = currentTaxSettings.otherChargePercent;
            if (priceInput) priceInput.value = currentTaxSettings.priceIncludesTax ? 'included' : 'exclusive';
        }
        setTaxSettingsError('');
        calculateBookingTotal();
        return true;
    } catch (error) {
        console.error('Tax settings load failed:', error);
        taxSettingsLoaded = false;
        setTaxSettingsStatus('Tax settings could not be loaded.');
        setTaxSettingsError(error.message);
        return false;
    }
}

async function loadCurrentTaxSettings() {
    const hotelId = getHotelId();
    const snapshot = await db.ref(`hotels/${hotelId}/business_details`).once('value');
    const details = snapshot.val() || {};
    if (!applyTaxSettingsFromDetails(details)) {
        throw new Error('Review the saved tax settings before creating a booking.');
    }
    return currentTaxSettings;
}

async function saveTaxSettings(event) {
    event.preventDefault();
    setTaxSettingsError('');

    const user = auth.currentUser;
    if (!user || user.uid !== hotelSetupUserId || (!user.phoneNumber && verifiedFirebaseUserId !== user.uid)) {
        setTaxSettingsError('Your verified sign-in session expired. Please sign in again.');
        return;
    }

    const gstNumber = document.getElementById('tax-gstin').value.trim().toUpperCase();
    const otherChargePercent = Number(document.getElementById('tax-other-charge-percent').value);
    const priceMode = document.getElementById('tax-price-inclusion').value;
    if (gstNumber && !/^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][A-Z0-9]Z[A-Z0-9]$/.test(gstNumber)) {
        setTaxSettingsError('Enter a valid 15-character GSTIN, or leave the field blank.');
        return;
    }
    if (!Number.isFinite(otherChargePercent) || otherChargePercent < 0 || otherChargePercent > 100) {
        setTaxSettingsError('Other charge must be between 0 and 100 percent.');
        return;
    }
    if (!['included', 'exclusive'].includes(priceMode)) {
        setTaxSettingsError('Choose whether room prices include GST.');
        return;
    }

    const saveButton = document.getElementById('save-tax-settings');
    if (saveButton) saveButton.disabled = true;
    setTaxSettingsStatus('Saving tax settings…');

    const hotelId = getHotelId();
    const taxSettings = {
        priceIncludesTax: priceMode === 'included',
        otherChargePercent
    };
    try {
        await db.ref().update({
            [`hotels/${hotelId}/business_details/gstNumber`]: gstNumber,
            [`hotels/${hotelId}/business_details/taxSettings/priceIncludesTax`]: taxSettings.priceIncludesTax,
            [`hotels/${hotelId}/business_details/taxSettings/otherChargePercent`]: taxSettings.otherChargePercent
        });
        hotelSetupDetails = { ...hotelSetupDetails, gstNumber, taxSettings };
        taxSettingsFormDirty = false;
        applyTaxSettingsFromDetails(hotelSetupDetails);
        setTaxSettingsStatus('Tax settings saved and will apply to new bookings.');
    } catch (error) {
        console.error('Saving tax settings failed:', error);
        setTaxSettingsStatus('Tax settings could not be saved.');
        setTaxSettingsError(`Could not save tax settings: ${error.message}`);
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
        hotelSetupDetails = { ...hotelSetupDetails, ...d };
        hotelSetupComplete = d.isSetupComplete === true;
        hotelSetupSkipped = d.isSetupSkipped === true;
        applyTaxSettingsFromDetails(d);
        if (!roomAmenitiesDirty) renderRoomAmenities(d.roomAmenities);
        roomAmenitiesLoaded = true;
        const saveAmenitiesButton = document.getElementById('save-room-amenities');
        if (saveAmenitiesButton) saveAmenitiesButton.disabled = false;
        const nameEl = document.getElementById('header-hotel-name');
        if (nameEl) nameEl.innerText = d.hotelName || "Stay Desk";
        const welcomeEl = document.getElementById('welcome-text');
        if (welcomeEl) welcomeEl.innerText = `Good Morning, ${d.hotelName || 'Manager'}`;
        updatePropertySetupCard();
    }, error => {
        console.error('Property settings read failed:', error);
        setRoomAmenitiesStatus(`Could not load saved room amenities: ${error.message}`, true);
    });

    watchRealtime(db.ref(`hotels/${hotelId}/property_photos/main_gallery`), renderPropertyPhotos, error => {
        console.error('Property photo gallery read failed:', error);
        setPropertyPhotoStatus(`Could not load property photos: ${error.message}`, true);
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

function watchRealtime(reference, callback, cancelCallback) {
    reference.on('value', callback, cancelCallback);
    activeRealtimeListeners.push({ reference, callback });
}

function renderPropertyPhotos(snapshot) {
    const gallery = document.getElementById('main-gallery-grid');
    if (!gallery) return;

    gallery.replaceChildren();
    if (!snapshot.exists()) {
        const emptyState = document.createElement('p');
        emptyState.className = 'gallery-empty-state';
        emptyState.textContent = 'No property photos uploaded yet.';
        gallery.appendChild(emptyState);
        return;
    }

    let renderedPhotoCount = 0;
    snapshot.forEach(photoSnapshot => {
        const photo = photoSnapshot.val();
        if (!photo || typeof photo.downloadURL !== 'string' || typeof photo.storagePath !== 'string') return;

        let imageUrl;
        try {
            imageUrl = new URL(photo.downloadURL);
        } catch {
            console.error('Skipping property photo with an invalid download URL:', photoSnapshot.key);
            return;
        }
        if (imageUrl.protocol !== 'https:') {
            console.error('Skipping property photo with an unsupported download URL:', photoSnapshot.key);
            return;
        }

        const box = document.createElement('div');
        box.className = 'photo-box';
        const image = document.createElement('img');
        image.src = imageUrl.href;
        image.alt = photo.name || 'Property photo';
        image.loading = 'lazy';

        const removeButton = document.createElement('button');
        removeButton.className = 'photo-remove-btn';
        removeButton.type = 'button';
        removeButton.textContent = 'Remove';
        removeButton.setAttribute('aria-label', `Remove ${photo.name || 'property photo'}`);
        removeButton.addEventListener('click', () => {
            void removePropertyPhoto(photoSnapshot.key, photo.storagePath, removeButton);
        });

        box.append(image, removeButton);
        gallery.appendChild(box);
        renderedPhotoCount += 1;
    });

    if (renderedPhotoCount === 0) {
        const emptyState = document.createElement('p');
        emptyState.className = 'gallery-empty-state';
        emptyState.textContent = 'No valid property photos found.';
        gallery.appendChild(emptyState);
    }
}

function renderRoomAmenities(savedAmenities) {
    const container = document.getElementById('amenities-list');
    if (!container) return;

    currentRoomAmenities = normalizeRoomAmenities(savedAmenities);
    container.replaceChildren();

    ROOM_AMENITIES.forEach(amenity => {
        const row = document.createElement('div');
        row.className = 'amenity-item';
        row.dataset.amenityId = amenity.id;

        const name = document.createElement('span');
        name.className = 'amenity-name';
        name.textContent = `${amenity.icon} ${amenity.label}`;

        const options = document.createElement('div');
        options.className = 'segmented-control';
        options.setAttribute('role', 'group');
        options.setAttribute('aria-label', `${amenity.label} in rooms`);

        [
            { value: 'yes', label: 'Yes' },
            { value: 'no', label: 'No' }
        ].forEach(option => {
            const button = document.createElement('button');
            const isSelected = currentRoomAmenities[amenity.id] === (option.value === 'yes');
            button.className = `seg-btn${isSelected ? ' active' : ''}`;
            button.type = 'button';
            button.dataset.amenityValue = option.value;
            button.textContent = option.label;
            button.setAttribute('aria-pressed', String(isSelected));
            options.appendChild(button);
        });

        row.append(name, options);
        container.appendChild(row);
    });
}

function setRoomAmenitiesStatus(message, isError = false) {
    const status = document.getElementById('room-amenities-status');
    if (!status) return;
    status.textContent = message;
    status.classList.toggle('is-error', isError);
}

async function saveRoomAmenities() {
    if (!roomAmenitiesLoaded) {
        setRoomAmenitiesStatus('Room amenities are still loading. Please wait before saving.', true);
        return;
    }

    const user = auth.currentUser;
    if (!user || user.uid !== hotelSetupUserId || (!user.phoneNumber && verifiedFirebaseUserId !== user.uid)) {
        setRoomAmenitiesStatus('Your verified sign-in session expired. Please sign in again.', true);
        return;
    }

    const saveButton = document.getElementById('save-room-amenities');
    if (saveButton) saveButton.disabled = true;
    setRoomAmenitiesStatus('Saving room amenities…');

    try {
        const amenitiesToSave = { ...currentRoomAmenities };
        await db.ref(`hotels/${getHotelId()}/business_details/roomAmenities`).set(amenitiesToSave);
        roomAmenitiesDirty = ROOM_AMENITIES.some(amenity =>
            currentRoomAmenities[amenity.id] !== amenitiesToSave[amenity.id]
        );
        setRoomAmenitiesStatus(
            roomAmenitiesDirty
                ? 'Saved. You have additional unsaved changes.'
                : 'Room amenities saved and updated on the guest website.'
        );
    } catch (error) {
        console.error('Saving room amenities failed:', error);
        setRoomAmenitiesStatus(`Room amenities could not be saved: ${error.message}`, true);
    } finally {
        if (saveButton) saveButton.disabled = false;
    }
}

function setPropertyPhotoStatus(message, isError = false) {
    const status = document.getElementById('property-photo-status');
    if (!status) return;
    status.textContent = message;
    status.classList.toggle('is-error', isError);
}

function getVerifiedPhotoUploadUser() {
    const user = auth.currentUser;
    if (!user || user.uid !== hotelSetupUserId || (!user.phoneNumber && verifiedFirebaseUserId !== user.uid)) {
        setPropertyPhotoStatus('Your verified sign-in session expired. Please sign in again.', true);
        return null;
    }
    return user;
}

function openPropertyPhotoPicker() {
    if (!getVerifiedPhotoUploadUser()) return;
    document.getElementById('property-photo-input')?.click();
}

async function uploadPropertyPhotos(event) {
    const input = event.currentTarget;
    const files = Array.from(input.files || []);
    if (files.length === 0) return;

    const user = getVerifiedPhotoUploadUser();
    if (!user) {
        input.value = '';
        return;
    }

    if (files.length > 10) {
        setPropertyPhotoStatus('Choose no more than 10 photos at a time.', true);
        input.value = '';
        return;
    }

    const maxFileSize = 10 * 1024 * 1024;
    const allowedTypes = new Set(['image/jpeg', 'image/png', 'image/webp']);
    const invalidFile = files.find(file => !allowedTypes.has(file.type) || file.size <= 0 || file.size > maxFileSize);
    if (invalidFile) {
        setPropertyPhotoStatus(
            `${invalidFile.name} is not a supported image or exceeds the 10 MB limit.`,
            true
        );
        input.value = '';
        return;
    }

    const uploadButton = document.getElementById('property-photo-picker');
    if (uploadButton) uploadButton.disabled = true;
    input.disabled = true;

    const hotelId = getHotelId();
    const galleryRef = db.ref(`hotels/${hotelId}/property_photos/main_gallery`);
    try {
        const storage = getStorage();
        for (const [index, file] of files.entries()) {
            setPropertyPhotoStatus(`Uploading photo ${index + 1} of ${files.length}: ${file.name} (0%)`);
            const photoRef = galleryRef.push();
            const extension = file.type === 'image/jpeg' ? 'jpg' : file.type.split('/')[1];
            const storagePath = `hotels/${hotelId}/property/main-gallery/${photoRef.key}.${extension}`;
            const storageRef = storage.ref(storagePath);
            const uploadTask = storageRef.put(file, { contentType: file.type });

            try {
                await new Promise((resolve, reject) => {
                    uploadTask.on(
                        'state_changed',
                        snapshot => {
                            const percent = Math.round(snapshot.bytesTransferred / snapshot.totalBytes * 100);
                            setPropertyPhotoStatus(
                                `Uploading photo ${index + 1} of ${files.length}: ${file.name} (${percent}%)`
                            );
                        },
                        reject,
                        resolve
                    );
                });

                const downloadURL = await uploadTask.snapshot.ref.getDownloadURL();
                await photoRef.set({
                    name: file.name,
                    downloadURL,
                    storagePath,
                    contentType: file.type,
                    size: file.size,
                    uploadedAt: Date.now(),
                    uploadedBy: user.uid
                });
            } catch (error) {
                try {
                    await storageRef.delete();
                } catch (cleanupError) {
                    if (cleanupError.code !== 'storage/object-not-found') {
                        console.error('Uploaded property photo cleanup failed:', cleanupError);
                    }
                }
                throw error;
            }
        }

        setPropertyPhotoStatus(`${files.length} photo${files.length === 1 ? '' : 's'} uploaded successfully.`);
    } catch (error) {
        console.error('Property photo upload failed:', error);
        setPropertyPhotoStatus(`Photo upload failed: ${error.message}`, true);
    } finally {
        input.value = '';
        input.disabled = false;
        if (uploadButton) uploadButton.disabled = false;
    }
}

async function removePropertyPhoto(photoId, storagePath, removeButton) {
    if (!getVerifiedPhotoUploadUser()) return;
    if (!confirm('Remove this property photo?')) return;

    const hotelId = getHotelId();
    if (!storagePath.startsWith(`hotels/${hotelId}/property/main-gallery/`)) {
        setPropertyPhotoStatus('This photo is not stored in this property gallery.', true);
        return;
    }

    if (removeButton) removeButton.disabled = true;
    try {
        const storageRef = getStorage().ref(storagePath);
        try {
            await storageRef.delete();
        } catch (error) {
            if (error.code !== 'storage/object-not-found') throw error;
        }
        await db.ref(`hotels/${hotelId}/property_photos/main_gallery/${photoId}`).remove();
        setPropertyPhotoStatus('Property photo removed.');
    } catch (error) {
        console.error('Property photo removal failed:', error);
        setPropertyPhotoStatus(`Photo could not be removed: ${error.message}`, true);
    } finally {
        if (removeButton) removeButton.disabled = false;
    }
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

    const rent = Number(document.getElementById('mb-rent')?.value);
    const discount = Number(document.getElementById('mb-discount')?.value);
    const totalEl = document.getElementById('mb-total');
    const breakdownEl = document.getElementById('mb-tax-breakdown');
    const confirmButton = document.getElementById('mb-confirm-booking');
    if (!Number.isFinite(rent) || rent < 0 || !Number.isFinite(discount) || discount < 0 || discount > 100) {
        if (totalEl) totalEl.value = '';
        if (breakdownEl) breakdownEl.textContent = 'Enter a valid room rent and discount (0–100%).';
        if (confirmButton) confirmButton.disabled = true;
        return null;
    }

    let amounts;
    try {
        amounts = calculateBookingAmounts({
            roomRent: rent,
            nights,
            discountPercent: discount,
            taxSettings: currentTaxSettings
        });
    } catch (error) {
        console.error('Booking amount calculation failed:', error);
        if (totalEl) totalEl.value = '';
        if (breakdownEl) breakdownEl.textContent = `Unable to calculate booking total: ${error.message}`;
        if (confirmButton) confirmButton.disabled = true;
        return null;
    }

    if (totalEl) totalEl.value = String(amounts.totalAmount);
    const formatCurrency = amount => `₹${Number(amount).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
    if (breakdownEl) {
        const taxMode = amounts.priceIncludesTax ? 'included' : 'added';
        const otherChargeText = amounts.otherChargePercent > 0
            ? `Other charge ${amounts.otherChargePercent}%: ${formatCurrency(amounts.otherChargeAmount)}.`
            : 'No other charge.';
        const itcText = amounts.itcEligible ? 'ITC available.' : 'ITC not available.';
        breakdownEl.textContent =
            `${amounts.gstRate}% GST ${taxMode} (${formatCurrency(amounts.gstAmount)}). ${otherChargeText} ${itcText}`;
        if (!taxSettingsLoaded) breakdownEl.textContent = `Loading saved tax settings. ${breakdownEl.textContent}`;
    }
    if (confirmButton) confirmButton.disabled = !taxSettingsLoaded;

    const fullPay = document.getElementById('mb-full-pay')?.checked;
    const advanceEl = document.getElementById('mb-advance');
    if (fullPay && advanceEl) {
        advanceEl.value = String(amounts.totalAmount);
    }

    const advance = Number(advanceEl?.value || 0);
    const remaining = Math.max(0, amounts.totalAmount - advance);

    const remEl = document.getElementById('mb-remaining');
    if (remEl) remEl.value = String(Math.round((remaining + Number.EPSILON) * 100) / 100);
    return amounts;
}

function setRoomFormStatus(message, isError = false) {
    const status = document.getElementById('room-form-status');
    if (!status) return;
    status.textContent = message;
    status.classList.toggle('is-error', isError);
}

function getVerifiedRoomPhotoUploadUser() {
    const user = auth.currentUser;
    if (!user || user.uid !== hotelSetupUserId || (!user.phoneNumber && verifiedFirebaseUserId !== user.uid)) {
        setRoomFormStatus('Your verified sign-in session expired. Please sign in again.', true);
        return null;
    }
    return user;
}

async function uploadRoomPhoto(file, roomNumber) {
    const hotelId = getHotelId();
    const imageId = db.ref(`hotels/${hotelId}/room_images`).push().key;
    if (!imageId) throw new Error('Could not create an image identifier.');

    const extension = file.type === 'image/jpeg' ? 'jpg' : file.type.split('/')[1];
    const storagePath = `hotels/${hotelId}/rooms/${roomNumber}/${imageId}.${extension}`;
    const storageRef = getStorage().ref(storagePath);
    const uploadTask = storageRef.put(file, { contentType: file.type });

    try {
        await new Promise((resolve, reject) => {
            uploadTask.on(
                'state_changed',
                snapshot => {
                    const percent = Math.round(snapshot.bytesTransferred / snapshot.totalBytes * 100);
                    setRoomFormStatus(`Uploading room photo (${percent}%)…`);
                },
                reject,
                resolve
            );
        });

        return {
            downloadURL: await uploadTask.snapshot.ref.getDownloadURL(),
            storagePath,
            storageRef
        };
    } catch (error) {
        try {
            await storageRef.delete();
        } catch (cleanupError) {
            if (cleanupError.code !== 'storage/object-not-found') {
                console.error('Failed room photo cleanup after upload error:', cleanupError);
            }
        }
        throw error;
    }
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
    window.saveTaxSettings = saveTaxSettings;
    window.skipHotelSetup = skipHotelSetup;
    window.retryHotelSetupCheck = () => {
        const user = auth.currentUser;
        if (!user) return;
        resetHotelSetupState();
        void continueAfterPhoneVerification(user);
    };
    window.openHotelSetupFromProperty = openHotelSetupFromProperty;
    window.openPropertyPhotoPicker = openPropertyPhotoPicker;
    window.uploadPropertyPhotos = uploadPropertyPhotos;
    document.getElementById('amenities-list')?.addEventListener('click', event => {
        const button = event.target.closest('button[data-amenity-value]');
        const row = button?.closest('[data-amenity-id]');
        if (!button || !row || !ROOM_AMENITIES.some(amenity => amenity.id === row.dataset.amenityId)) return;

        const amenityId = row.dataset.amenityId;
        currentRoomAmenities[amenityId] = button.dataset.amenityValue === 'yes';
        row.querySelectorAll('button[data-amenity-value]').forEach(option => {
            const isSelected = currentRoomAmenities[amenityId] === (option.dataset.amenityValue === 'yes');
            option.classList.toggle('active', isSelected);
            option.setAttribute('aria-pressed', String(isSelected));
        });
        roomAmenitiesDirty = true;
        setRoomAmenitiesStatus('You have unsaved changes. Save to apply these amenities.');
    });
    document.getElementById('save-room-amenities')?.addEventListener('click', () => {
        void saveRoomAmenities();
    });
    document.getElementById('tax-settings-form')?.addEventListener('input', () => {
        taxSettingsFormDirty = true;
    });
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

    window.submitManualBooking = async () => {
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
        const confirmButton = document.getElementById('mb-confirm-booking');
        if (confirmButton) confirmButton.disabled = true;
        try {
            await loadCurrentTaxSettings();
            const amounts = calculateBookingTotal();
            if (!amounts) throw new Error('Review the room rent and discount before saving.');

            const bookingId = `bk_${Date.now()}`;
            const bookingNum = Math.floor(1000000000 + Math.random() * 9000000000).toString();
            const checkInDate = checkInVal ? new Date(checkInVal).getTime() : Date.now();
            const checkOutDate = checkOutVal ? new Date(checkOutVal).getTime() : Date.now() + 86400000;
            const rent = Number(document.getElementById('mb-rent')?.value || 0);
            const advance = Number(document.getElementById('mb-advance')?.value || 0);
            const discount = Number(document.getElementById('mb-discount')?.value || 0);

            const newBooking = {
                id: bookingId,
                bookingNumber: bookingNum,
                hotelId,
                roomNumber: roomType || '101',
                roomType: roomType || 'Deluxe Room',
                roomQuantity: 1,
                guestName,
                guestPhone: guestContact || '',
                checkInDate,
                checkOutDate,
                roomRent: rent,
                roomSubtotal: amounts.roomSubtotal,
                discount,
                discountAmount: amounts.discountAmount,
                otherChargePercent: amounts.otherChargePercent,
                otherChargeAmount: amounts.otherChargeAmount,
                taxableAmount: amounts.taxableAmount,
                gstRate: amounts.gstRate,
                gstAmount: amounts.gstAmount,
                priceIncludesTax: amounts.priceIncludesTax,
                itcEligible: amounts.itcEligible,
                gstNumber: currentGstNumber,
                totalAmount: amounts.totalAmount,
                advancePaid: advance,
                paymentMode: 'Cash',
                numberOfGuests: parseInt(document.getElementById('mb-adults')?.value || 2),
                status: 'BOOKED',
                bookingAgent: 'Manual Admin Portal',
                isFullPay: advance >= amounts.totalAmount,
                timestamp: Date.now()
            };

            await db.ref(`hotels/${hotelId}/bookings/${bookingId}`).set(newBooking);
            alert(`Booking Created Successfully! ID: ${bookingNum}`);
            window.closeManualBooking();
        } catch (error) {
            console.error('Manual booking save failed:', error);
            alert(`Booking could not be saved: ${error.message}`);
        } finally {
            if (confirmButton) confirmButton.disabled = !taxSettingsLoaded;
        }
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
                <div class="room-form-grid">
                    <div class="form-group">
                        <label for="new-room-type">Room Type / Name</label>
                        <input type="text" id="new-room-type" class="form-input-text" placeholder="E.g. Deluxe Room" required>
                    </div>
                    <div class="form-group">
                        <label for="new-room-number">Room Number / Identifier</label>
                        <input type="text" id="new-room-number" class="form-input-text" placeholder="E.g. 101" required>
                    </div>
                    <div class="form-group">
                        <label for="new-room-price">Base Price (₹ per night)</label>
                        <input type="number" id="new-room-price" class="form-input-text" value="2000" min="0" step="0.01" required>
                    </div>
                    <div class="form-group">
                        <label for="new-room-units">Total Units</label>
                        <input type="number" id="new-room-units" class="form-input-text" value="1" min="1" step="1" required>
                    </div>
                    <div class="form-group">
                        <label for="new-room-bed-type">Bed Type</label>
                        <input type="text" id="new-room-bed-type" class="form-input-text" value="King Bed" placeholder="E.g. 1 King Bed" required>
                    </div>
                    <div class="form-group">
                        <label for="new-room-size">Room Size (sq. ft.)</label>
                        <input type="number" id="new-room-size" class="form-input-text" value="250" min="1" step="0.1" required>
                    </div>
                    <div class="form-group">
                        <label for="new-room-max-guests">Maximum Guests</label>
                        <input type="number" id="new-room-max-guests" class="form-input-text" value="4" min="1" step="1" required>
                    </div>
                    <div class="form-group">
                        <label for="new-room-photo">Room Photo (JPG, PNG or WebP; up to 10 MB)</label>
                        <input type="file" id="new-room-photo" class="form-input-text" accept="image/jpeg,image/png,image/webp">
                    </div>
                    <div class="form-group room-form-grid-full">
                        <label for="new-room-img">Image URL (Optional alternative)</label>
                        <input type="url" id="new-room-img" class="form-input-text" placeholder="https://...">
                        <small class="room-form-help">An uploaded photo takes precedence over this URL.</small>
                    </div>
                    <fieldset class="room-specific-amenities room-form-grid-full">
                        <legend>Room Amenities</legend>
                        <p>Choose amenities for this room. Property-wide selections are preselected as a starting point.</p>
                        <div class="room-specific-amenity-grid">
                            ${ROOM_AMENITIES.map(amenity => `
                                <label class="room-specific-amenity">
                                    <input type="checkbox" id="new-room-amenity-${amenity.id}" ${currentRoomAmenities[amenity.id] ? 'checked' : ''}>
                                    <span>${amenity.icon} ${amenity.label}</span>
                                </label>
                            `).join('')}
                        </div>
                    </fieldset>
                </div>
                <p id="room-form-status" class="room-form-status" role="status" aria-live="polite"></p>
            `;

            document.getElementById('new-room-photo')?.addEventListener('change', event => {
                const file = event.currentTarget.files?.[0];
                setRoomFormStatus(file ? `Selected photo: ${file.name}. It will upload when you save.` : '');
            });
        }
        document.getElementById('add-room-modal').classList.remove('hidden');
    };

    window.closeAddRoomModal = () => {
        document.getElementById('add-room-modal').classList.add('hidden');
    };

    window.saveNewRoom = async () => {
        const roomType = document.getElementById('new-room-type')?.value.trim() || '';
        const roomNum = document.getElementById('new-room-number')?.value.trim() || '';
        const priceValue = document.getElementById('new-room-price')?.value ?? '';
        const price = Number(priceValue);
        const units = Number(document.getElementById('new-room-units')?.value);
        const bedType = document.getElementById('new-room-bed-type')?.value.trim() || '';
        const roomSize = Number(document.getElementById('new-room-size')?.value);
        const maxGuests = Number(document.getElementById('new-room-max-guests')?.value);
        const imageUrl = document.getElementById('new-room-img')?.value.trim() || '';
        const imageFile = document.getElementById('new-room-photo')?.files?.[0] || null;

        if (!roomType || !roomNum || !bedType) {
            setRoomFormStatus('Enter a room name, room number, and bed type.', true);
            return;
        }
        if (!/^[A-Za-z0-9 _-]+$/.test(roomNum)) {
            setRoomFormStatus('Use only letters, numbers, spaces, hyphens, and underscores for the room number.', true);
            return;
        }
        if (allRooms.some(room => String(room.roomNumber) === roomNum)) {
            setRoomFormStatus(`Room number ${roomNum} already exists. Choose a different identifier.`, true);
            return;
        }
        if (priceValue === '' || !Number.isFinite(price) || price < 0 || !Number.isInteger(units) || units < 1 ||
            !Number.isFinite(roomSize) || roomSize <= 0 || !Number.isInteger(maxGuests) || maxGuests < 1) {
            setRoomFormStatus('Enter a valid price, units, room size, and guest capacity.', true);
            return;
        }
        if (imageUrl) {
            try {
                if (new URL(imageUrl).protocol !== 'https:') throw new Error('Use an HTTPS image URL.');
            } catch (error) {
                setRoomFormStatus(`Enter a valid HTTPS image URL: ${error.message}`, true);
                return;
            }
        }
        if (imageFile && (!['image/jpeg', 'image/png', 'image/webp'].includes(imageFile.type) ||
            imageFile.size <= 0 || imageFile.size > 10 * 1024 * 1024)) {
            setRoomFormStatus('Choose a JPG, PNG, or WebP image smaller than 10 MB.', true);
            return;
        }

        const user = imageFile ? getVerifiedRoomPhotoUploadUser() : null;
        if (imageFile && !user) return;

        const saveButton = document.getElementById('save-new-room-button');
        const closeButton = document.getElementById('close-add-room-modal');
        if (saveButton) saveButton.disabled = true;
        if (closeButton) closeButton.disabled = true;

        let uploadedPhoto = null;
        const hotelId = getHotelId();
        const amenities = normalizeRoomAmenities(Object.fromEntries(
            ROOM_AMENITIES.map(amenity => [
                amenity.id,
                document.getElementById(`new-room-amenity-${amenity.id}`)?.checked === true
            ])
        ));

        try {
            if (imageFile) uploadedPhoto = await uploadRoomPhoto(imageFile, roomNum);
            const roomObj = {
                roomNumber: roomNum,
                roomType,
                basePrice: price,
                totalUnits: units,
                hotelId,
                imageUrl: uploadedPhoto?.downloadURL || imageUrl,
                ...(uploadedPhoto ? { imageStoragePath: uploadedPhoto.storagePath } : {}),
                isAvailable: true,
                maxGuests,
                bedType,
                roomSize,
                amenities
            };

            setRoomFormStatus('Saving room details…');
            await db.ref(`hotels/${hotelId}/rooms/${roomNum}`).set(roomObj);
            setRoomFormStatus('Room details saved successfully.');
            window.closeAddRoomModal();
        } catch (error) {
            console.error('Room details save failed:', error);
            let cleanupFailed = false;
            if (uploadedPhoto) {
                try {
                    await uploadedPhoto.storageRef.delete();
                } catch (cleanupError) {
                    cleanupFailed = true;
                    console.error('Uploaded room photo cleanup failed:', cleanupError);
                }
            }
            setRoomFormStatus(
                `Room could not be saved: ${error.message}${cleanupFailed ? ' Uploaded photo cleanup also failed; contact support.' : ''}`,
                true
            );
        } finally {
            if (saveButton) saveButton.disabled = false;
            if (closeButton) closeButton.disabled = false;
        }
    };

    window.toggleRoomAvailability = (roomNumber) => {
        const hotelId = getHotelId();
        const room = allRooms.find(r => r.roomNumber === roomNumber);
        if (room) {
            db.ref(`hotels/${hotelId}/rooms/${roomNumber}/isAvailable`).set(!room.isAvailable);
        }
    };

    window.deleteRoom = async roomNumber => {
        if (!confirm(`Delete room type #${roomNumber}?`)) return;

        const hotelId = getHotelId();
        const room = allRooms.find(item => item.roomNumber === roomNumber);
        try {
            await db.ref(`hotels/${hotelId}/rooms/${roomNumber}`).remove();
            if (room?.imageStoragePath) {
                const expectedPrefix = `hotels/${hotelId}/rooms/${roomNumber}/`;
                if (!room.imageStoragePath.startsWith(expectedPrefix)) {
                    throw new Error('Room was deleted, but its photo path was not valid for this room.');
                }
                try {
                    await getStorage().ref(room.imageStoragePath).delete();
                } catch (error) {
                    if (error.code !== 'storage/object-not-found') {
                        throw new Error(`Room was deleted, but its photo could not be removed: ${error.message}`);
                    }
                }
            }
        } catch (error) {
            console.error('Room deletion failed:', error);
            alert(error.message);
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

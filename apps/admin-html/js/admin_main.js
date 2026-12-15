import {
    auth,
    db,
    getHotelId,
    setActiveHotelId,
    resolveOrGenerateHotelId,
    getStorage,
    createEmailAccount,
    signInWithEmail,
    signInWithGoogle,
    signOut
} from './services/firebaseService.js?v=apk-redesign-1';
import {
    renderDashboardStats,
    renderDashBookings,
    renderReservationsTable,
    renderGuestLedger,
    renderRoomDetails,
    renderPmsGrid
} from './components/adminUI.js?v=apk-redesign-1';
import {
    DEFAULT_TAX_SETTINGS,
    calculateBookingAmounts,
    normalizeTaxSettings
} from './utils/taxUtils.js?v=service-charge-label';
import { ROOM_AMENITIES, normalizeRoomAmenities } from './utils/roomAmenities.js?v=room-amenities';
import { bookingsFromValue, getRoomAvailableUnits } from './utils/availabilityUtils.js?v=category-inventory';

let allRooms = [];
let allBookings = [];
let allNotifications = [];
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
let hotelSetupAttempt = 0;
let currentTaxSettings = { ...DEFAULT_TAX_SETTINGS };
let currentGstNumber = '';
let taxSettingsLoaded = false;
let taxSettingsFormDirty = false;
let currentRoomAmenities = normalizeRoomAmenities();
let roomAmenitiesDirty = false;
let roomAmenitiesLoaded = false;
let currentAdminProfile = null;
let currentLoginName = 'Admin';
let dashboardStayFilter = 'ALL';
let globalSearchQuery = '';
const activeRealtimeListeners = [];

function resolveLoginName(user, adminProfile = null, details = {}) {
    const profileName = String(adminProfile?.name || '').trim();
    const isGenericProfileName = !profileName || /^(admin|stay desk admin)$/i.test(profileName);
    if (!isGenericProfileName) return profileName;
    const displayName = String(user?.displayName || '').trim();
    if (displayName) return displayName;
    const ownerName = String(details?.ownerName || '').trim();
    if (ownerName) return ownerName;
    const emailPrefix = String(user?.email || '').split('@')[0]?.trim();
    if (emailPrefix) return emailPrefix;
    return profileName || 'Admin';
}

function updateHeaderIdentity(user, loginName = currentLoginName, hotelId = getHotelId(), details = hotelSetupDetails) {
    currentLoginName = loginName || 'Admin';
    const nameEl = document.getElementById('header-hotel-name');
    const idEl = document.getElementById('display-hotel-id');
    const profileHotelEl = document.getElementById('profile-hotel-id');
    const welcomeEl = document.getElementById('welcome-text');
    const welcomeSubEl = document.getElementById('welcome-property-sub');
    const moreNameEl = document.getElementById('more-profile-name');
    const moreEmailEl = document.getElementById('more-profile-email');
    const moreHotelEl = document.getElementById('more-profile-hotel-id');
    const moreAvatarEl = document.getElementById('more-profile-avatar');
    const moreGuestLinkEl = document.getElementById('more-guest-link-preview');
    const profileTabNameEl = document.getElementById('profile-tab-name');
    const profileTabEmailEl = document.getElementById('profile-tab-email');
    const profileTabHotelEl = document.getElementById('profile-tab-hotel-id');

    const safeHotelId = hotelId || '—';
    const hotelLabel = String(details?.hotelName || '').trim();

    if (nameEl) {
        nameEl.textContent = user ? currentLoginName : 'Admin';
        nameEl.title = hotelLabel && hotelLabel !== currentLoginName ? `${currentLoginName} · ${hotelLabel}` : currentLoginName;
    }
    if (idEl) idEl.textContent = user ? `ID: ${safeHotelId}` : 'ID: —';
    if (profileHotelEl) profileHotelEl.textContent = user ? `ID: ${safeHotelId}` : 'ID: —';
    if (welcomeEl) welcomeEl.textContent = user ? `Good Morning, ${currentLoginName}` : 'Good Morning';
    if (welcomeSubEl) {
        welcomeSubEl.textContent = hotelLabel
            ? `${hotelLabel} (${safeHotelId}) — Live property overview`
            : "Here's what's happening at your property today.";
    }
    if (moreNameEl) moreNameEl.textContent = user ? currentLoginName : 'Admin';
    if (moreEmailEl) moreEmailEl.textContent = user ? (user.email || user.phoneNumber || 'Signed in') : '—';
    if (moreHotelEl) moreHotelEl.textContent = user ? `ID: ${safeHotelId}` : 'ID: —';
    if (profileTabNameEl) profileTabNameEl.textContent = user ? currentLoginName : '—';
    if (profileTabEmailEl) profileTabEmailEl.textContent = user ? (user.email || user.phoneNumber || '—') : '—';
    if (profileTabHotelEl) profileTabHotelEl.textContent = user ? safeHotelId : '—';
    if (moreGuestLinkEl) {
        moreGuestLinkEl.textContent = user
            ? `https://stay-desk-pms-app.onrender.com/?hotel=${safeHotelId}`
            : 'Share direct booking link with guests';
    }
    if (moreAvatarEl) {
        moreAvatarEl.textContent = '';
        if (user?.photoURL) {
            const img = document.createElement('img');
            img.src = user.photoURL;
            img.alt = currentLoginName;
            moreAvatarEl.appendChild(img);
        } else {
            moreAvatarEl.textContent = (currentLoginName || 'A').charAt(0).toUpperCase();
        }
    }
}

async function resolveAdminSession(user) {
    const profile = await findAdminProfile(user);
    currentAdminProfile = profile || null;
    const urlHotel = new URLSearchParams(window.location.search).get('hotel')?.trim();
    const hotelId = urlHotel || resolveOrGenerateHotelId(profile?.hotelId, user.uid, user.email || '');
    setActiveHotelId(hotelId);

    const loginName = resolveLoginName(user, profile, hotelSetupDetails);
    updateHeaderIdentity(user, loginName, hotelId, hotelSetupDetails);

    // Sync admin record and hotel link (mirroring Admin APK AuthRepository)
    try {
        const adminUpdates = {};
        if (!profile?.id) adminUpdates.id = user.uid;
        if (!profile?.hotelId && !urlHotel) adminUpdates.hotelId = hotelId;
        if (!profile?.name && loginName) adminUpdates.name = loginName;
        if (!profile?.email && user.email) adminUpdates.email = user.email;
        if (!profile?.photo && user.photoURL) adminUpdates.photo = user.photoURL;
        if (!profile?.role) adminUpdates.role = 'ADMIN';
        if (Object.keys(adminUpdates).length > 0) {
            await db.ref(`admins/${user.uid}`).update(adminUpdates);
            currentAdminProfile = { ...(profile || {}), ...adminUpdates };
        }
        await db.ref(`hotels/${hotelId}`).update({
            hotelId,
            adminUid: user.uid,
            adminName: loginName,
            adminEmail: user.email || '',
            updatedAt: Date.now()
        });
    } catch (err) {
        console.warn('Could not sync admin hotel metadata:', err);
    }

    return { profile: currentAdminProfile, hotelId, loginName };
}

window.onload = () => {
    console.log("Stay Desk Admin Portal Initializing...");

    // Initialize Flatpickr if present
    if (window.flatpickr) {
        flatpickr("#mb-check-in", {
            dateFormat: "Y-m-d",
            defaultDate: "today",
            onChange: () => {
                refreshManualRoomAvailability();
                calculateBookingTotal();
            }
        });
        flatpickr("#mb-check-out", {
            dateFormat: "Y-m-d",
            defaultDate: new Date().setDate(new Date().getDate() + 1),
            onChange: () => {
                refreshManualRoomAvailability();
                calculateBookingTotal();
            }
        });
        flatpickr("#res-from-date", {
            dateFormat: "Y-m-d",
            onChange: () => applyReservationFilters()
        });
        flatpickr("#res-to-date", {
            dateFormat: "Y-m-d",
            onChange: () => applyReservationFilters()
        });
    }

    bindGlobalFunctions();

    auth.onAuthStateChanged(user => {
        const isAdminUser = Boolean(user && !user.isAnonymous &&
            user.providerData.some(provider => ['google.com', 'password'].includes(provider.providerId)));
        const header = document.querySelector('.header-main');
        const main = document.querySelector('main.container');
        const bottomNav = document.getElementById('mobile-bottom-nav');
        const authRequiredView = document.getElementById('auth-required-view');
        const phoneVerificationView = document.getElementById('phone-verification-view');
        const hotelSetupView = document.getElementById('hotel-setup-view');

        updateProfileMenu(isAdminUser ? user : null);

        if (!isAdminUser) {
            phoneVerificationAttempt += 1;
            phoneVerificationUserId = null;
            verifiedFirebaseUserId = null;
            currentAdminProfile = null;
            currentLoginName = 'Admin';
            setActiveHotelId(null);
            updateHeaderIdentity(null, 'Admin', '—', {});
            resetPhoneVerification();
            resetHotelSetupState();
            document.body.classList.remove('dashboard-theme-active', 'apk-shell-active');
            if (activeFirebaseUserId) {
                stopRealtimeSync();
                activeFirebaseUserId = null;
            }
            header?.classList.add('hidden');
            main?.classList.add('hidden');
            bottomNav?.classList.add('hidden');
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
        document.body.classList.remove('dashboard-theme-active', 'apk-shell-active');
        if (activeFirebaseUserId && activeFirebaseUserId !== user.uid) {
            stopRealtimeSync();
            activeFirebaseUserId = null;
        }
        header?.classList.add('hidden');
        main?.classList.add('hidden');
        bottomNav?.classList.add('hidden');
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
    document.getElementById('mobile-bottom-nav')?.classList.add('hidden');
    document.getElementById('auth-required-view')?.classList.add('hidden');
    document.getElementById('phone-verification-view')?.classList.add('hidden');
    document.getElementById('hotel-setup-view')?.classList.remove('hidden');
    document.getElementById('hotel-setup-form')?.classList.add('hidden');
    document.getElementById('hotel-setup-loading')?.classList.remove('hidden');
    document.getElementById('hotel-setup-retry')?.classList.add('hidden');
    setHotelSetupStatus('Checking your hotel setup…');
    setHotelSetupError('');

    try {
        const { hotelId } = await resolveAdminSession(user);
        if (attempt !== hotelSetupAttempt || auth.currentUser?.uid !== user.uid) return;

        const detailsSnapshot = await db.ref(`hotels/${hotelId}/business_details`).once('value');
        if (attempt !== hotelSetupAttempt || auth.currentUser?.uid !== user.uid) return;

        hotelSetupDetails = detailsSnapshot.val() || {};
        hotelSetupComplete = hotelSetupDetails.isSetupComplete === true;
        hotelSetupSkipped = hotelSetupDetails.isSetupSkipped === true;
        hotelSetupRequestInProgress = false;

        const resolvedName = resolveLoginName(user, currentAdminProfile, hotelSetupDetails);
        updateHeaderIdentity(user, resolvedName, hotelId, hotelSetupDetails);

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
    document.getElementById('mobile-bottom-nav')?.classList.add('hidden');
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
            ? 'Update your property details.'
            : hotelSetupSkipped
                ? 'Finish setting up your property whenever you are ready.'
                : 'Add your property details to continue.'
    );

    document.getElementById('setup-hotel-name').value = details.hotelName || '';
    document.getElementById('setup-owner-name').value = details.ownerName || user.displayName || currentLoginName || '';
    document.getElementById('setup-phone').value =
        normalizeIndianPhone(user.phoneNumber)?.local || normalizeIndianPhone(details.phone)?.local || '';
    document.getElementById('setup-email').value = details.email || user.email || '';
    document.getElementById('setup-address').value = details.address || '';
    document.getElementById('setup-city').value = details.city || '';
    document.getElementById('setup-state').value = details.state || '';
    document.getElementById('setup-pin-code').value = details.pinCode || '';
    document.getElementById('setup-property-type').value = details.hotelType || 'Hotel';
    setHotelSetupError('');
}

function showDashboardForUser(user) {
    document.getElementById('auth-required-view')?.classList.add('hidden');
    document.getElementById('phone-verification-view')?.classList.add('hidden');
    document.getElementById('hotel-setup-view')?.classList.add('hidden');
    document.querySelector('.header-main')?.classList.remove('hidden');
    document.querySelector('main.container')?.classList.remove('hidden');
    document.getElementById('mobile-bottom-nav')?.classList.remove('hidden');
    setDashboardDateTime();
    document.body.classList.add('apk-shell-active');
    document.body.classList.toggle(
        'dashboard-theme-active',
        !document.getElementById('tab-dashboard')?.classList.contains('hidden')
    );
    const hotelId = getHotelId();
    const loginName = resolveLoginName(user, currentAdminProfile, hotelSetupDetails);
    updateHeaderIdentity(user, loginName, hotelId, hotelSetupDetails);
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
    if (!hotelName || !ownerName || !phone || !email || !address || !city || !state ||
        !/^\d{6}$/.test(pinCode) || !hotelType) {
        setHotelSetupError('Please complete all fields with a valid Indian phone and 6-digit PIN code.');
        return;
    }

    const saveButton = document.getElementById('save-hotel-setup');
    if (saveButton) saveButton.disabled = true;
    setHotelSetupStatus('Saving hotel setup…');

    const hotelId = getHotelId();
    try {
        if (auth.currentUser?.uid !== user.uid || hotelSetupUserId !== user.uid) {
            throw new Error('Your sign-in session changed. Please sign in again.');
        }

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
            [`hotels/${hotelId}/business_details/isSetupComplete`]: true,
            [`hotels/${hotelId}/business_details/isSetupSkipped`]: false
        };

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
            email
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
        setTaxSettingsError('Service charge must be between 0 and 100 percent.');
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

    const resolvedName = user ? resolveLoginName(user, currentAdminProfile, hotelSetupDetails) : '';
    if (nameElement) nameElement.textContent = user ? resolvedName : 'Not signed in';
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

function updateGeneralInfoPanel(d, hotelId) {
    const isOpen = d?.isPropertyOpen !== false && d?.propertyOpen !== false;
    const livePill = document.getElementById('header-live-pill');
    const liveLabel = document.getElementById('header-live-label');
    if (livePill) {
        livePill.classList.toggle('is-live', isOpen);
        livePill.classList.toggle('is-closed', !isOpen);
    }
    if (liveLabel) liveLabel.textContent = isOpen ? 'LIVE' : 'CLOSED';

    const giName = document.getElementById('gi-hotel-name');
    const giAddr = document.getElementById('gi-hotel-address');
    const giContact = document.getElementById('gi-hotel-contact');
    const giId = document.getElementById('gi-hotel-id');
    const giBadge = document.getElementById('gi-property-status-badge');
    const giToggleBtn = document.getElementById('gi-toggle-status-btn');

    if (giName) giName.textContent = d?.hotelName || currentLoginName || 'Not set';
    const addressParts = [d?.address, d?.city, d?.state, d?.pinCode].filter(Boolean);
    if (giAddr) giAddr.textContent = addressParts.length > 0 ? addressParts.join(', ') : 'Address not added yet';
    const contactParts = [d?.phone ? `+91 ${d.phone}` : '', d?.email || ''].filter(Boolean);
    if (giContact) giContact.textContent = contactParts.length > 0 ? contactParts.join(' · ') : 'Not set';
    if (giId) giId.textContent = hotelId || getHotelId();

    if (giBadge) {
        giBadge.textContent = isOpen ? 'Open/Bookable' : 'Closed Temporarily';
        giBadge.classList.toggle('status-green', isOpen);
        giBadge.classList.toggle('status-red', !isOpen);
    }
    if (giToggleBtn) {
        giToggleBtn.textContent = isOpen ? 'Close temporarily' : 'Reopen property';
    }
}

function renderNotificationsPanel(notifications) {
    const container = document.getElementById('notifications-list-container');
    const badge = document.getElementById('unread-notifications-badge');
    const unreadCount = notifications.filter(n => !n.isRead && !n.read).length;

    if (badge) {
        badge.textContent = unreadCount > 99 ? '99+' : String(unreadCount);
        badge.classList.toggle('hidden', unreadCount === 0);
    }

    if (!container) return;
    if (notifications.length === 0) {
        container.innerHTML = `<div class="apk-glass-panel" style="padding:28px; text-align:center; color:var(--text-muted);">No notifications yet.</div>`;
        return;
    }

    const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));
    container.innerHTML = notifications.map(n => {
        const unread = !n.isRead && !n.read;
        const ts = n.timestamp ? new Date(Number(n.timestamp)).toLocaleString('en-IN', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' }) : '';
        return `
            <article class="apk-notif-card${unread ? ' is-unread' : ''}" onclick="markNotificationAsRead('${esc(n.id || '')}')">
                <div class="apk-notif-dot${unread ? ' is-active' : ''}"></div>
                <div class="apk-notif-body">
                    <div class="apk-notif-top">
                        <strong>${esc(n.title || 'Booking Alert')}</strong>
                        <small>${esc(ts)}</small>
                    </div>
                    <p>${esc(n.message || n.body || '')}</p>
                </div>
            </article>
        `;
    }).join('');
}

function renderDashboardFeed() {
    const cardsEl = document.getElementById('dash-recent-bookings-cards');
    const titleEl = document.getElementById('dash-bookings-title');
    const filterPill = document.getElementById('dash-bookings-filter-pill');
    const actionBtn = document.getElementById('dash-bookings-action-btn');

    const filterLabels = {
        CHECK_IN: "Today's Check-ins",
        STAYOVER: "Today's Stayovers",
        CHECK_OUT: "Today's Check-outs"
    };
    if (titleEl) titleEl.textContent = filterLabels[dashboardStayFilter] || 'Recent Bookings';
    if (filterPill) {
        filterPill.textContent = dashboardStayFilter === 'ALL' ? '' : (filterLabels[dashboardStayFilter] || '');
        filterPill.classList.toggle('hidden', dashboardStayFilter === 'ALL');
    }
    if (actionBtn) actionBtn.textContent = dashboardStayFilter === 'ALL' ? 'View All' : 'Show All';

    document.querySelectorAll('.apk-metric-tile[data-stay-filter]').forEach(btn => {
        btn.classList.toggle('is-selected', btn.dataset.stayFilter === dashboardStayFilter);
    });

    renderDashBookings(cardsEl, allBookings, allRooms, dashboardStayFilter, globalSearchQuery);
}

function startRealtimeSync() {
    const hotelId = getHotelId();
    console.log("Starting Realtime Sync for Hotel:", hotelId);

    // Business Details
    watchRealtime(db.ref(`hotels/${hotelId}/business_details`), snap => {
        const d = snap.val() || {};
        hotelSetupDetails = { ...hotelSetupDetails, ...d };
        hotelSetupComplete = d.isSetupComplete === true;
        hotelSetupSkipped = d.isSetupSkipped === true;
        applyTaxSettingsFromDetails(d);
        if (!roomAmenitiesDirty) renderRoomAmenities(d.roomAmenities);
        roomAmenitiesLoaded = true;
        const saveAmenitiesButton = document.getElementById('save-room-amenities');
        if (saveAmenitiesButton) saveAmenitiesButton.disabled = false;

        const user = auth.currentUser;
        const loginName = resolveLoginName(user, currentAdminProfile, hotelSetupDetails);
        updateHeaderIdentity(user, loginName, hotelId, hotelSetupDetails);
        updateGeneralInfoPanel(hotelSetupDetails, hotelId);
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
            snap.forEach(c => allRooms.push({ ...c.val(), roomCategoryId: c.val().roomCategoryId || c.key }));
        }

        renderRoomDetails(allRooms, document.getElementById('room-details-container'));
        renderPmsGrid(document.getElementById('pms-timeline-content'), allRooms, allBookings, pmsStartDate);
        renderDashboardStats(allBookings, allRooms);
        renderDashboardFeed();
        populateRoomSelectModal();
    });

    // Bookings
    watchRealtime(db.ref(`hotels/${hotelId}/bookings`), snap => {
        allBookings = [];
        if (snap.exists()) {
            snap.forEach(c => allBookings.push({ ...c.val(), id: c.val().id || c.key }));
        }

        populateRoomSelectModal();
        renderDashboardStats(allBookings, allRooms);
        renderDashboardFeed();
        applyReservationFilters();
        filterGuestLedger();
        renderPmsGrid(document.getElementById('pms-timeline-content'), allRooms, allBookings, pmsStartDate);
    });

    // Notifications
    watchRealtime(db.ref(`hotels/${hotelId}/notifications`), snap => {
        allNotifications = [];
        if (snap.exists()) {
            snap.forEach(c => allNotifications.push({ ...c.val(), id: c.val().id || c.key }));
        }
        allNotifications.sort((a, b) => (Number(b.timestamp) || 0) - (Number(a.timestamp) || 0));
        renderNotificationsPanel(allNotifications);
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
    allNotifications = [];
    renderDashboardStats(allBookings, allRooms);
    renderRoomDetails(allRooms, document.getElementById('room-details-container'));
    renderDashboardFeed();
    renderNotificationsPanel(allNotifications);
    renderReservationsTable(document.getElementById('reservations-table-body'), allBookings);
    renderGuestLedger(allBookings);
    renderPmsGrid(document.getElementById('pms-timeline-content'), allRooms, allBookings, pmsStartDate);
}

function getManualStayRange() {
    const checkInTime = Date.parse(document.getElementById('mb-check-in')?.value || '');
    const checkOutTime = Date.parse(document.getElementById('mb-check-out')?.value || '');
    return Number.isFinite(checkInTime) && Number.isFinite(checkOutTime) && checkOutTime > checkInTime
        ? { checkInTime, checkOutTime }
        : null;
}

function getRoomCategoryId(room) {
    return String(room.roomCategoryId || room.roomNumber || '');
}

function populateRoomSelectModal() {
    const select = document.getElementById('mb-room-type');
    if (!select) return;

    const selectedCategoryId = select.value;
    select.replaceChildren(new Option('Select room category', ''));
    const stay = getManualStayRange();
    allRooms.forEach(r => {
        const categoryId = getRoomCategoryId(r);
        const name = r.roomType || 'Standard Room';
        const priceValue = r.basePrice ?? r.price;
        const price = Number(priceValue);
        const hasPrice = priceValue !== undefined && priceValue !== null && priceValue !== '' &&
            Number.isFinite(price) && price >= 0;
        const availableUnits = stay
            ? getRoomAvailableUnits(r, allBookings, stay.checkInTime, stay.checkOutTime)
            : Math.max(0, Number(r.totalUnits) || 1);
        const option = new Option(
            `${name} · ${availableUnits} of ${Number(r.totalUnits) || 1} available${hasPrice ? ` · ₹${price}/night` : ' · Price not set'}`,
            categoryId
        );
        option.dataset.rent = hasPrice ? String(price) : '';
        option.dataset.available = String(availableUnits);
        option.disabled = availableUnits < 1;
        select.add(option);
    });

    if ([...select.options].some(option => option.value === selectedCategoryId)) {
        select.value = selectedCategoryId;
    }

    select.onchange = () => {
        const selected = select.options[select.selectedIndex];
        if (selected?.dataset.rent) {
            document.getElementById('mb-rent').value = selected.dataset.rent;
        }
        updateManualRoomQuantityOptions();
        calculateBookingTotal();
    };
    updateManualRoomQuantityOptions();
}

function refreshManualRoomAvailability() {
    populateRoomSelectModal();
}

function updateManualRoomQuantityOptions() {
    const categorySelect = document.getElementById('mb-room-type');
    const quantitySelect = document.getElementById('mb-room-quantity');
    if (!categorySelect || !quantitySelect) return;
    const availableUnits = Number(categorySelect.options[categorySelect.selectedIndex]?.dataset.available) || 0;
    const previousQuantity = Number(quantitySelect.value) || 1;
    quantitySelect.replaceChildren(new Option('Select rooms', ''));
    for (let quantity = 1; quantity <= Math.min(availableUnits, 50); quantity += 1) {
        quantitySelect.add(new Option(String(quantity), String(quantity)));
    }
    if (quantitySelect.options.length > 1) {
        quantitySelect.value = String(Math.min(previousQuantity, quantitySelect.options.length - 1));
    }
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
    const roomQuantity = Number(document.getElementById('mb-room-quantity')?.value);
    const totalEl = document.getElementById('mb-total');
    const breakdownEl = document.getElementById('mb-tax-breakdown');
    const confirmButton = document.getElementById('mb-confirm-booking');
    if (!document.getElementById('mb-room-type')?.value ||
        !Number.isInteger(roomQuantity) || roomQuantity < 1 ||
        !Number.isFinite(rent) || rent < 0 || !Number.isFinite(discount) || discount < 0 || discount > 100) {
        if (totalEl) totalEl.value = '';
        if (breakdownEl) breakdownEl.textContent = 'Select a room category and quantity, then enter a valid room rent and discount (0–100%).';
        if (confirmButton) confirmButton.disabled = true;
        return null;
    }

    let amounts;
    try {
        amounts = calculateBookingAmounts({
            roomRent: rent,
            nights,
            roomQuantity,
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
        const serviceChargeText = amounts.otherChargePercent > 0
            ? `Service charge ${amounts.otherChargePercent}%: ${formatCurrency(amounts.otherChargeAmount)}.`
            : 'No service charge.';
        const itcText = amounts.itcEligible ? 'ITC available.' : 'ITC not available.';
        breakdownEl.textContent =
            `${amounts.gstRate}% GST ${taxMode} (${formatCurrency(amounts.gstAmount)}). ${serviceChargeText} ${itcText}`;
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

function makeRoomCategoryId(roomType) {
    const normalized = roomType.trim().toLowerCase();
    const slug = normalized.replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 60) || 'room';
    const hash = [...normalized].reduce((value, character) =>
        (value * 31 + character.charCodeAt(0)) >>> 0, 0
    ).toString(36);
    return `category-${slug}-${hash}`;
}

function getVerifiedRoomPhotoUploadUser() {
    const user = auth.currentUser;
    if (!user || user.uid !== hotelSetupUserId || (!user.phoneNumber && verifiedFirebaseUserId !== user.uid)) {
        setRoomFormStatus('Your verified sign-in session expired. Please sign in again.', true);
        return null;
    }
    return user;
}

async function uploadRoomPhoto(file, roomCategoryId) {
    const hotelId = getHotelId();
    const imageId = db.ref(`hotels/${hotelId}/room_images`).push().key;
    if (!imageId) throw new Error('Could not create an image identifier.');

    const extension = file.type === 'image/jpeg' ? 'jpg' : file.type.split('/')[1];
    const storagePath = `hotels/${hotelId}/rooms/${roomCategoryId}/${imageId}.${extension}`;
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
        const name = document.getElementById('signup-name')?.value.trim() || '';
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
            const cred = await createEmailAccount(email, password);
            if (cred?.user && name) {
                try {
                    await cred.user.updateProfile({ displayName: name });
                } catch (_) { /* optional */ }
                const resolvedId = resolveOrGenerateHotelId(null, cred.user.uid, email);
                await db.ref(`admins/${cred.user.uid}`).update({
                    id: cred.user.uid,
                    name,
                    email,
                    hotelId: resolvedId,
                    role: 'ADMIN'
                });
            }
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
        document.querySelectorAll('.nav-item').forEach(i => i.classList.remove('open', 'show-dropdown'));
    });

    window.switchTab = (tabId) => {
        document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
        const target = document.getElementById(`tab-${tabId}`);
        if (target) target.classList.remove('hidden');
        document.body.classList.toggle(
            'dashboard-theme-active',
            tabId === 'dashboard' && !document.querySelector('main.container')?.classList.contains('hidden')
        );

        document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
        document.querySelectorAll(`[data-nav="${tabId}"]`).forEach(i => i.classList.add('active'));
        document.querySelectorAll('.nav-item').forEach(i => i.classList.remove('open', 'show-dropdown'));
    };

    window.toggleDashboardStayFilter = (filterKey) => {
        dashboardStayFilter = dashboardStayFilter === filterKey ? 'ALL' : filterKey;
        renderDashboardFeed();
    };

    window.handleDashboardBookingsAction = () => {
        if (dashboardStayFilter !== 'ALL') {
            dashboardStayFilter = 'ALL';
            renderDashboardFeed();
        } else {
            window.switchTab('reservations');
        }
    };

    window.handleGlobalSearch = (query) => {
        globalSearchQuery = String(query || '').trim();
        renderDashboardFeed();
        const resSearch = document.getElementById('res-search-input');
        if (resSearch && resSearch.value !== globalSearchQuery) resSearch.value = globalSearchQuery;
        applyReservationFilters();
        const ledgerSearch = document.getElementById('guest-ledger-search');
        if (ledgerSearch && ledgerSearch.value !== globalSearchQuery) ledgerSearch.value = globalSearchQuery;
        window.filterGuestLedger();
    };

    window.applyReservationFilters = () => {
        const search = document.getElementById('res-search-input')?.value || globalSearchQuery || '';
        const status = document.getElementById('res-status-select')?.value || 'ALL';
        const dateField = document.getElementById('res-date-type')?.value || 'checkInDate';
        const fromStr = document.getElementById('res-from-date')?.value;
        const toStr = document.getElementById('res-to-date')?.value;
        const fromMs = fromStr ? Date.parse(fromStr) : 0;
        const toMs = toStr ? (Date.parse(toStr) + 86399999) : 0;
        renderReservationsTable(
            document.getElementById('reservations-table-body'),
            allBookings,
            search,
            status,
            { dateField, fromMs, toMs }
        );
    };

    window.clearReservationFilters = () => {
        const search = document.getElementById('res-search-input');
        const status = document.getElementById('res-status-select');
        const from = document.getElementById('res-from-date');
        const to = document.getElementById('res-to-date');
        if (search) search.value = '';
        if (status) status.value = 'ALL';
        if (from) from.value = '';
        if (to) to.value = '';
        globalSearchQuery = '';
        const globalInput = document.getElementById('global-search-input');
        if (globalInput) globalInput.value = '';
        applyReservationFilters();
        renderDashboardFeed();
    };

    window.togglePropertyOpenStatus = async () => {
        const hotelId = getHotelId();
        const currentlyOpen = hotelSetupDetails?.isPropertyOpen !== false && hotelSetupDetails?.propertyOpen !== false;
        const nextOpen = !currentlyOpen;
        try {
            await db.ref(`hotels/${hotelId}/business_details`).update({
                isPropertyOpen: nextOpen
            });
        } catch (err) {
            alert(`Could not update property status: ${err.message}`);
        }
    };

    window.markNotificationAsRead = async (notifId) => {
        if (!notifId) return;
        const hotelId = getHotelId();
        try {
            await db.ref(`hotels/${hotelId}/notifications/${notifId}`).update({ isRead: true });
        } catch (_) { /* ignore */ }
    };

    window.markAllNotificationsAsRead = async () => {
        const hotelId = getHotelId();
        const updates = {};
        allNotifications.forEach(n => {
            if (n.id && !n.isRead && !n.read) {
                updates[`hotels/${hotelId}/notifications/${n.id}/isRead`] = true;
            }
        });
        if (Object.keys(updates).length > 0) {
            await db.ref().update(updates);
        }
    };

    window.copyGuestPortalLink = async () => {
        const hotelId = getHotelId();
        const url = `https://stay-desk-pms-app.onrender.com/?hotel=${encodeURIComponent(hotelId)}`;
        try {
            await navigator.clipboard.writeText(url);
            alert(`Guest booking link copied:\n${url}`);
        } catch {
            prompt('Copy your Guest Booking Link:', url);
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

        document.querySelectorAll('.property-sub-tabs .sub-tab').forEach(btn => {
            btn.classList.toggle('active', btn.dataset.subtab === subId);
        });
        document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
        const navKey = subId === 'room-details' ? 'rooms' : 'property-detail';
        document.querySelectorAll(`[data-nav="${navKey}"]`).forEach(i => i.classList.add('active'));
    };

    window.toggleDropdown = (event, type) => {
        event.stopPropagation();
        const navItem = event.currentTarget;
        const isOpen = navItem.classList.contains('open');
        document.querySelectorAll('.nav-item').forEach(i => i.classList.remove('open', 'show-dropdown'));
        if (!isOpen) navItem.classList.add('open', 'show-dropdown');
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
        const roomCategoryId = document.getElementById('mb-room-type')?.value;
        const roomQuantity = Number(document.getElementById('mb-room-quantity')?.value);
        const adults = Number(document.getElementById('mb-adults')?.value);
        const children = Number(document.getElementById('mb-children')?.value);
        const checkInVal = document.getElementById('mb-check-in')?.value;
        const checkOutVal = document.getElementById('mb-check-out')?.value;

        if (!guestName) {
            alert("Please enter guest name.");
            return;
        }
        const selectedRoom = allRooms.find(room => getRoomCategoryId(room) === roomCategoryId);
        const checkInDate = Date.parse(checkInVal || '');
        const checkOutDate = Date.parse(checkOutVal || '');
        if (!selectedRoom || !Number.isInteger(roomQuantity) || roomQuantity < 1 ||
            !Number.isFinite(checkInDate) || !Number.isFinite(checkOutDate) || checkOutDate <= checkInDate) {
            alert('Select a room category, available room quantity, and valid stay dates.');
            return;
        }
        if (!Number.isInteger(adults) || adults < 1 || !Number.isInteger(children) || children < 0 ||
            adults > Number(selectedRoom.maxAdults || selectedRoom.maxGuests || 2) * roomQuantity ||
            children > Number(selectedRoom.maxChildren || 0) * roomQuantity) {
            alert('Guest count exceeds the selected room capacity.');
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
            const checkInTimestamp = new Date(checkInVal).getTime();
            const checkOutTimestamp = new Date(checkOutVal).getTime();
            const rent = Number(document.getElementById('mb-rent')?.value || 0);
            const advance = Number(document.getElementById('mb-advance')?.value || 0);
            const discount = Number(document.getElementById('mb-discount')?.value || 0);

            const newBooking = {
                id: bookingId,
                bookingNumber: bookingNum,
                hotelId,
                roomCategoryId,
                roomType: selectedRoom.roomType || 'Standard Room',
                roomQuantity,
                guestName,
                guestPhone: guestContact || '',
                checkInDate: checkInTimestamp,
                checkOutDate: checkOutTimestamp,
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
                numberOfGuests: adults + children,
                numberOfAdults: adults,
                numberOfChildren: children,
                status: 'BOOKED',
                bookingAgent: 'Manual Admin Portal',
                isFullPay: advance >= amounts.totalAmount,
                timestamp: Date.now()
            };

            const roomSnapshot = await db.ref(`hotels/${hotelId}/rooms/${roomCategoryId}`).once('value');
            const currentRoom = roomSnapshot.val();
            if (!currentRoom || currentRoom.isAvailable === false) {
                throw new Error('This room category is no longer available.');
            }
            const bookingsRef = db.ref(`hotels/${hotelId}/bookings`);
            const transaction = await bookingsRef.transaction(current => {
                const availableUnits = getRoomAvailableUnits(
                    currentRoom,
                    bookingsFromValue(current),
                    checkInTimestamp,
                    checkOutTimestamp
                );
                if (availableUnits < roomQuantity) return;
                return { ...(current || {}), [bookingId]: newBooking };
            });
            if (!transaction.committed) {
                throw new Error('Not enough rooms are available for those dates. Please choose another quantity or date.');
            }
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
                <section class="room-form-section">
                    <h3>Room Category</h3>
                    <div class="room-form-grid">
                        <div class="form-group">
                            <label for="new-room-type">Room type</label>
                            <select id="new-room-type" class="form-select" required>
                                <option value="">Please select</option>
                                <option>Single Room</option>
                                <option>Double Room</option>
                                <option>Twin Room</option>
                                <option>Deluxe Room</option>
                                <option>Family Room</option>
                                <option>Suite</option>
                                <option value="custom">Other room type</option>
                            </select>
                            <input type="text" id="new-room-custom-type" class="form-input-text room-custom-type hidden" maxlength="60" placeholder="Enter room type">
                        </div>
                        <div class="form-group">
                            <label for="new-room-units">Number of rooms in this category</label>
                            <select id="new-room-units" class="form-select" required>
                                ${Array.from({ length: 50 }, (_, index) => `<option value="${index + 1}" ${index === 0 ? 'selected' : ''}>${index + 1}</option>`).join('')}
                            </select>
                        </div>
                    </div>
                </section>

                <section class="room-form-section">
                    <h3>Bed options</h3>
                    <div id="room-bed-arrangements">
                        <div class="room-bed-row">
                            <div class="form-group">
                                <label>Bed arrangement</label>
                                <select class="form-select room-bed-type" required>
                                    <option value="">Please select</option>
                                    <option>Single bed</option>
                                    <option>Twin beds</option>
                                    <option>Double bed</option>
                                    <option>Queen bed</option>
                                    <option>King bed</option>
                                    <option>Bunk beds</option>
                                    <option>Sofa bed</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label>Number of beds</label>
                                <select class="form-select room-bed-count">
                                    ${Array.from({ length: 10 }, (_, index) => `<option value="${index + 1}" ${index === 0 ? 'selected' : ''}>${index + 1}</option>`).join('')}
                                </select>
                            </div>
                        </div>
                    </div>
                    <button type="button" class="btn btn-outline btn-sm" id="add-room-bed">+ Add another bed</button>
                </section>

                <section class="room-form-section">
                    <h3>Guest capacity</h3>
                    <div class="room-form-grid">
                        <div class="form-group">
                            <label for="new-room-max-adults">Maximum number of adults (per room)</label>
                            <select id="new-room-max-adults" class="form-select" required>
                                ${Array.from({ length: 20 }, (_, index) => `<option value="${index + 1}" ${index === 1 ? 'selected' : ''}>${index + 1}</option>`).join('')}
                            </select>
                        </div>
                        <div class="form-group">
                            <label for="new-room-max-children">Maximum number of children (per room)</label>
                            <select id="new-room-max-children" class="form-select" required>
                                ${Array.from({ length: 21 }, (_, index) => `<option value="${index}" ${index === 0 ? 'selected' : ''}>${index}</option>`).join('')}
                            </select>
                        </div>
                        <div class="form-group room-form-grid-full">
                            <label for="new-room-size">Room size (sq. ft.)</label>
                            <input type="number" id="new-room-size" class="form-input-text" value="250" min="1" step="0.1" required>
                        </div>
                    </div>
                </section>

                <section class="room-form-section">
                    <h3>Bathroom options</h3>
                    <div class="room-form-grid">
                        <div class="form-group">
                            <label for="new-room-bathrooms">Number of bathrooms (per room)</label>
                            <select id="new-room-bathrooms" class="form-select" required>
                                ${Array.from({ length: 11 }, (_, index) => `<option value="${index}" ${index === 1 ? 'selected' : ''}>${index}</option>`).join('')}
                            </select>
                        </div>
                        <fieldset class="form-group room-private-bathroom">
                            <legend>Is the bathroom private?</legend>
                            <label><input type="radio" name="room-bathroom-private" value="yes" required> Yes</label>
                            <label><input type="radio" name="room-bathroom-private" value="no" required> No</label>
                        </fieldset>
                    </div>
                </section>

                <section class="room-form-section">
                    <h3>Photos and amenities</h3>
                    <div class="room-form-grid">
                        <div class="form-group room-form-grid-full">
                            <label for="new-room-photo">Room photo (JPG, PNG or WebP; up to 10 MB)</label>
                            <input type="file" id="new-room-photo" class="form-input-text" accept="image/jpeg,image/png,image/webp">
                        </div>
                        <div class="form-group room-form-grid-full">
                            <label for="new-room-img">Image URL (optional alternative)</label>
                            <input type="url" id="new-room-img" class="form-input-text" placeholder="https://...">
                            <small class="room-form-help">An uploaded photo takes precedence over this URL.</small>
                        </div>
                        <fieldset class="room-specific-amenities room-form-grid-full">
                            <legend>Room amenities</legend>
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
                </section>
                <p id="room-form-status" class="room-form-status" role="status" aria-live="polite"></p>
            `;

            const typeSelect = document.getElementById('new-room-type');
            const existingTypes = [...new Set(allRooms.map(room => room.roomType).filter(Boolean))];
            existingTypes.forEach(roomType => {
                if (![...typeSelect.options].some(option => option.value === roomType)) {
                    typeSelect.add(new Option(roomType, roomType), typeSelect.options.length - 1);
                }
            });
            typeSelect.addEventListener('change', () => {
                const customType = document.getElementById('new-room-custom-type');
                customType.classList.toggle('hidden', typeSelect.value !== 'custom');
                if (typeSelect.value !== 'custom') customType.value = '';
            });
            document.getElementById('add-room-bed')?.addEventListener('click', () => {
                const row = document.createElement('div');
                row.className = 'room-bed-row';
                row.innerHTML = `
                    <div class="form-group">
                        <label>Bed arrangement</label>
                        <select class="form-select room-bed-type" required>
                            <option value="">Please select</option>
                            <option>Single bed</option>
                            <option>Twin beds</option>
                            <option>Double bed</option>
                            <option>Queen bed</option>
                            <option>King bed</option>
                            <option>Bunk beds</option>
                            <option>Sofa bed</option>
                        </select>
                    </div>
                    <div class="form-group">
                        <label>Number of beds</label>
                        <select class="form-select room-bed-count">
                            ${Array.from({ length: 10 }, (_, index) => `<option value="${index + 1}">${index + 1}</option>`).join('')}
                        </select>
                    </div>
                    <button type="button" class="btn btn-danger btn-sm room-bed-remove" aria-label="Remove bed arrangement">Remove</button>
                `;
                row.querySelector('.room-bed-remove').addEventListener('click', () => row.remove());
                document.getElementById('room-bed-arrangements').append(row);
            });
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
        const typeChoice = document.getElementById('new-room-type')?.value || '';
        const roomType = typeChoice === 'custom'
            ? document.getElementById('new-room-custom-type')?.value.trim() || ''
            : typeChoice;
        const units = Number(document.getElementById('new-room-units')?.value);
        const bedArrangements = [...document.querySelectorAll('#room-bed-arrangements .room-bed-row')]
            .map(row => ({
                type: row.querySelector('.room-bed-type')?.value || '',
                count: Number(row.querySelector('.room-bed-count')?.value)
            }));
        const maxAdults = Number(document.getElementById('new-room-max-adults')?.value);
        const maxChildren = Number(document.getElementById('new-room-max-children')?.value);
        const numberOfBathrooms = Number(document.getElementById('new-room-bathrooms')?.value);
        const bathroomPrivate = document.querySelector('input[name="room-bathroom-private"]:checked')?.value === 'yes';
        const roomSize = Number(document.getElementById('new-room-size')?.value);
        const imageUrl = document.getElementById('new-room-img')?.value.trim() || '';
        const imageFile = document.getElementById('new-room-photo')?.files?.[0] || null;

        if (!roomType || roomType.length > 60) {
            setRoomFormStatus('Select or enter a valid room category.', true);
            return;
        }
        if (!Number.isInteger(units) || units < 1 ||
            !Number.isFinite(roomSize) || roomSize <= 0 ||
            !Number.isInteger(maxAdults) || maxAdults < 1 ||
            !Number.isInteger(maxChildren) || maxChildren < 0 ||
            !Number.isInteger(numberOfBathrooms) || numberOfBathrooms < 0 ||
            bedArrangements.length === 0 || bedArrangements.some(bed => !bed.type || !Number.isInteger(bed.count) || bed.count < 1) ||
            !document.querySelector('input[name="room-bathroom-private"]:checked')) {
            setRoomFormStatus('Complete the room quantity, bed arrangement, guest capacity, room size, and bathroom options.', true);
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

        const existingRoom = allRooms.find(room =>
            String(room.roomType || '').trim().toLowerCase() === roomType.toLowerCase()
        );
        const roomCategoryId = existingRoom ? getRoomCategoryId(existingRoom) : makeRoomCategoryId(roomType);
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
            if (imageFile) uploadedPhoto = await uploadRoomPhoto(imageFile, roomCategoryId);
            const bedType = bedArrangements.map(bed => `${bed.count} x ${bed.type}`).join(' + ');
            const roomObj = {
                roomCategoryId,
                roomType,
                totalUnits: units,
                hotelId,
                imageUrl: uploadedPhoto?.downloadURL || imageUrl || existingRoom?.imageUrl || '',
                ...(uploadedPhoto
                    ? { imageStoragePath: uploadedPhoto.storagePath }
                    : existingRoom?.imageStoragePath
                        ? { imageStoragePath: existingRoom.imageStoragePath }
                        : {}),
                isAvailable: existingRoom?.isAvailable !== false,
                maxAdults,
                maxChildren,
                maxGuests: maxAdults + maxChildren,
                bedType,
                bedArrangements,
                numberOfBeds: bedArrangements.reduce((total, bed) => total + bed.count, 0),
                numberOfBathrooms,
                bathroomPrivate,
                roomSize,
                amenities
            };

            setRoomFormStatus('Saving room details…');
            await db.ref(`hotels/${hotelId}/rooms/${roomCategoryId}`).set(roomObj);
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

    window.toggleRoomAvailability = (roomCategoryId) => {
        const hotelId = getHotelId();
        const room = allRooms.find(r => getRoomCategoryId(r) === roomCategoryId);
        if (room) {
            db.ref(`hotels/${hotelId}/rooms/${roomCategoryId}/isAvailable`).set(!room.isAvailable);
        }
    };

    window.deleteRoom = async roomCategoryId => {
        const room = allRooms.find(item => getRoomCategoryId(item) === roomCategoryId);
        if (!confirm(`Delete ${room?.roomType || 'this room category'}?`)) return;

        const hotelId = getHotelId();
        try {
            await db.ref(`hotels/${hotelId}/rooms/${roomCategoryId}`).remove();
            if (room?.imageStoragePath) {
                const expectedPrefix = `hotels/${hotelId}/rooms/${roomCategoryId}/`;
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
        window.open(`https://stay-desk-pms-app.onrender.com/?hotel=${encodeURIComponent(hotelId)}`, '_blank');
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

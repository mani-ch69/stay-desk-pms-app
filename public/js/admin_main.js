import {
    auth,
    db,
    HOTEL_ID,
    getHotelId,
    setActiveHotelId,
    resolveOrGenerateHotelId,
    getStorage,
    createEmailAccount,
    signInWithEmail,
    signInWithGoogle,
    signInAnonymously,
    sendPasswordReset,
    signOut
} from './services/firebaseService.js?v=rates-suite-39';
import {
    renderDashboardStats,
    renderDashBookings,
    renderReservationsTable,
    renderGuestLedger,
    renderRoomDetails,
    getNoShowEligibility
} from './components/adminUI.js?v=rates-suite-48';
import {
    DEFAULT_TAX_SETTINGS,
    calculateBookingAmounts,
    normalizeTaxSettings
} from './utils/taxUtils.js?v=rates-suite-35';
import { ROOM_AMENITIES, normalizeRoomAmenities } from './utils/roomAmenities.js?v=room-amenities';
import { bookingsFromValue, getRoomAvailableUnits, getBlockingBookingsForRoom, isBookingInactive } from './utils/availabilityUtils.js?v=rates-suite-43';
import { createRatesAvailabilityController } from './components/ratesAvailability.js?v=rates-suite-43';

let allRooms = [];
let allBookings = [];
let allNotifications = [];
let allReviews = [];
let allInboxMessages = [];
let channelManagerConfig = {};
let propertyConfigData = {};
let calendarDatesConfig = {};
let financeRange = 'This Month';
let calBaseMonth = new Date(new Date().getFullYear(), new Date().getMonth(), 1);
let calSelectedStart = '';
let calSelectedEnd = '';
let activeRatesTool = 'calendar';
let ratesAvailabilityController = null;
let mbRentManuallyEdited = false;
let mbDateRangePicker = null;
let editingBookingId = null;
let editingBookingReturnTab = 'reservations';
let financeCustomQrDraft = null;
let financeCustomQrDirty = false;
let financeLastQrDataUrl = '';
let activeBookingActionId = null;
let editingRoomCategoryId = null;
let activeFirebaseUserId = null;
let activeSyncedHotelId = null;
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
const QR_SESSION_STORAGE_KEY = 'staydesk_qr_session';
let activeQrSessionId = null;
let activeQrRef = null;
let activeQrCallback = null;
let qrLoginInProgress = false;

function getStoredQrSession() {
    try {
        const raw = localStorage.getItem(QR_SESSION_STORAGE_KEY);
        if (!raw) return null;
        const parsed = JSON.parse(raw);
        return parsed && typeof parsed.hotelId === 'string' && parsed.hotelId.trim() ? parsed : null;
    } catch (_) {
        return null;
    }
}

function setStoredQrSession(sessionObj) {
    try {
        if (!sessionObj) localStorage.removeItem(QR_SESSION_STORAGE_KEY);
        else localStorage.setItem(QR_SESSION_STORAGE_KEY, JSON.stringify(sessionObj));
    } catch (_) { /* ignore */ }
}

function stopQrLoginListener() {
    if (activeQrRef && activeQrCallback) {
        activeQrRef.off('value', activeQrCallback);
    }
    activeQrRef = null;
    activeQrCallback = null;
}

function setQrLoginStatus(message) {
    const el = document.getElementById('auth-qr-status');
    if (el) el.textContent = message;
}

function renderQrCodeIntoBox(qrText) {
    const box = document.getElementById('auth-qr-box');
    if (!box) return;
    box.replaceChildren();

    if (typeof window.qrcode === 'function') {
        try {
            const qr = window.qrcode(0, 'M');
            qr.addData(qrText);
            qr.make();
            box.innerHTML = qr.createImgTag(5, 2);
            const img = box.querySelector('img');
            if (img) {
                img.style.width = '180px';
                img.style.height = '180px';
                img.style.borderRadius = '8px';
            }
            return;
        } catch (err) {
            console.warn('Local QR render error:', err);
        }
    }

    const img = document.createElement('img');
    img.alt = 'Scan QR code with StayDesk Admin App';
    img.style.width = '180px';
    img.style.height = '180px';
    img.src = `https://api.qrserver.com/v1/create-qr-code/?size=200x200&data=${encodeURIComponent(qrText)}`;
    box.appendChild(img);
}

function isQrBridgeEmail(email) {
    return String(email || '').trim().toLowerCase().endsWith('@staydesk-qr.local');
}

function isQrLinkedUser(user) {
    return Boolean(user && (user.isAnonymous || isQrBridgeEmail(user.email)));
}

function getVisibleAdminEmail(user, adminProfile = null, qrSession = getStoredQrSession()) {
    if (qrSession?.adminEmail) return qrSession.adminEmail;
    if (adminProfile?.email && !isQrBridgeEmail(adminProfile.email)) return adminProfile.email;
    if (user?.email && !isQrBridgeEmail(user.email)) return user.email;
    return user?.phoneNumber || 'QR Linked';
}

function startQrLoginSession() {
    stopQrLoginListener();
    return;
    qrLoginInProgress = false;

    const sessionId = `qr_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 10)}`;
    activeQrSessionId = sessionId;
    const baseOrigin = window.location.origin && window.location.origin.startsWith('http')
        ? window.location.origin
        : 'https://stay-desk-pms-app.onrender.com';
    const qrPayloadUrl = `${baseOrigin}/?session=${encodeURIComponent(sessionId)}`;

    renderQrCodeIntoBox(qrPayloadUrl);
    setQrLoginStatus('Waiting for StayDesk Admin App scan…');

    const sessionRef = db.ref(`web_sessions/${sessionId}`);
    const listener = async snapshot => {
        const val = snapshot.val();
        if (!val || val.authenticated !== true || !val.hotelId || qrLoginInProgress) return;

        qrLoginInProgress = true;
        stopQrLoginListener();
        const linkedHotelId = String(val.hotelId).trim();
        const linkedEmail = String(val.adminEmail || '').trim();
        const linkedName = String(val.adminName || 'Admin').trim();

        setQrLoginStatus(`Linked as ${linkedName}! Opening dashboard…`);
        setStoredQrSession({
            sessionId,
            hotelId: linkedHotelId,
            adminEmail: linkedEmail,
            adminName: linkedName,
            timestamp: Number(val.timestamp) || Date.now()
        });

        try {
            let qrUser = auth.currentUser;
            if (!qrUser || !qrUser.isAnonymous) {
                qrUser = await signInAnonymously();
            }
            if (linkedName && qrUser?.updateProfile) {
                await qrUser.updateProfile({ displayName: linkedName }).catch(() => {});
            }
            await db.ref(`admins/${qrUser.uid}`).update({
                id: qrUser.uid,
                hotelId: linkedHotelId,
                name: linkedName,
                email: linkedEmail,
                role: 'ADMIN',
                loginType: 'qr_scan',
                qrSessionId: sessionId,
                linkedAt: Date.now()
            });
            showProfileAuthMessage('');
            if (auth.currentUser?.uid === qrUser.uid && hotelSetupUserId !== qrUser.uid) {
                void continueAfterPhoneVerification(qrUser);
            }
        } catch (err) {
            console.error('QR login sign-in failed:', err);
            setStoredQrSession(null);
            qrLoginInProgress = false;
            const msg = formatAuthErrorMessage(err);
            setQrLoginStatus(`QR login failed: ${msg}`);
            showProfileAuthMessage(`QR login failed: ${msg}`, true);
        }
    };

    activeQrRef = sessionRef;
    activeQrCallback = listener;
    sessionRef.on('value', listener, err => {
        console.error('QR session listener error:', err);
        setQrLoginStatus(`Connection error: ${err.message}`);
    });
}

function resolveLoginName(user, adminProfile = null) {
    const profileName = String(adminProfile?.name || '').trim();
    const isGenericProfileName = !profileName || /^(admin|stay desk admin)$/i.test(profileName);
    if (!isGenericProfileName) return profileName;
    const displayName = String(user?.displayName || '').trim();
    if (displayName) return displayName;
    const visibleEmail = getVisibleAdminEmail(user, adminProfile);
    const emailPrefix = String(visibleEmail || '').split('@')[0]?.trim();
    if (emailPrefix && emailPrefix !== 'QR Linked') return emailPrefix;
    return profileName || 'Admin';
}

function updateHeaderIdentity(user, loginName = currentLoginName, hotelId = getHotelId(), details = hotelSetupDetails) {
    currentLoginName = loginName || 'Admin';
    const nameEl = document.getElementById('header-hotel-name');
    const idEl = document.getElementById('display-hotel-id');
    const profileHotelEl = document.getElementById('profile-hotel-id');
    const profileTabNameEl = document.getElementById('profile-tab-name');
    const profileTabEmailEl = document.getElementById('profile-tab-email');
    const profileTabHotelEl = document.getElementById('profile-tab-hotel-id');

    const safeHotelId = hotelId || '—';
    const hotelLabel = String(details?.hotelName || '').trim();
    const resolvedEmail = user ? getVisibleAdminEmail(user, currentAdminProfile) : '—';

    if (nameEl) {
        nameEl.textContent = user ? currentLoginName : 'Admin';
        nameEl.title = hotelLabel ? `${currentLoginName} · ${hotelLabel}` : currentLoginName;
    }
    if (idEl) idEl.textContent = `ID: ${safeHotelId}`;
    if (profileHotelEl) profileHotelEl.textContent = `ID: ${safeHotelId}`;
    if (profileTabNameEl) profileTabNameEl.textContent = user ? currentLoginName : 'Admin';
    if (profileTabEmailEl) profileTabEmailEl.textContent = resolvedEmail;
    if (profileTabHotelEl) profileTabHotelEl.textContent = safeHotelId;

    const pfSummaryName = document.getElementById('pf-summary-name');
    const pfSummaryEmail = document.getElementById('pf-summary-email');
    const pfSummaryHotel = document.getElementById('pf-summary-hotel-id');
    const pfHotelInput = document.getElementById('pf-hotel-id');
    const pfEmailInput = document.getElementById('pf-email');
    const pfPropertyInput = document.getElementById('pf-property-name');
    if (pfSummaryName) pfSummaryName.textContent = user ? currentLoginName : 'Admin';
    if (pfSummaryEmail) pfSummaryEmail.textContent = resolvedEmail;
    if (pfSummaryHotel) pfSummaryHotel.textContent = `ID: ${safeHotelId}`;
    if (pfHotelInput) pfHotelInput.value = safeHotelId;
    if (pfEmailInput) pfEmailInput.value = resolvedEmail;
    if (pfPropertyInput) pfPropertyInput.value = hotelLabel || 'Not set';
}

async function resolveAdminSession(user) {
    if (!user) return { profile: null, hotelId: HOTEL_ID || 'gh_69587157', loginName: 'Admin' };
    let profile = null;
    try {
        profile = await findAdminProfile(user);
    } catch (e) {
        console.warn('findAdminProfile warning:', e);
    }
    currentAdminProfile = profile || null;
    const qrSession = isQrLinkedUser(user) ? getStoredQrSession() : null;
    const urlHotel = new URLSearchParams(window.location.search).get('hotel')?.trim();
    const visibleEmail = getVisibleAdminEmail(user, profile, qrSession);

    let hotelId = qrSession?.hotelId || resolveOrGenerateHotelId(profile?.hotelId, user.uid, visibleEmail);

    // If an account was previously given the shared default gh_69587157 by the old bug,
    // keep gh_69587157 only for its original owner and give other accounts their own unique ID.
    if (!qrSession?.hotelId && hotelId === HOTEL_ID) {
        try {
            const emailLower = String(visibleEmail || user.email || '').trim().toLowerCase();
            const ownerSnap = await db.ref(`hotels/${HOTEL_ID}/business_details/email`).once('value');
            const ownerEmail = String(ownerSnap.val() || '').trim().toLowerCase();
            if (ownerEmail && emailLower && emailLower !== 'qr linked' && ownerEmail !== emailLower) {
                hotelId = resolveOrGenerateHotelId(null, user.uid, emailLower);
            }
        } catch (_) {
            // keep resolved hotelId if lookup fails
        }
    }

    setActiveHotelId(hotelId, true);
    const loginName = resolveLoginName(user, profile);
    updateHeaderIdentity(user, loginName, hotelId, hotelSetupDetails);
    updateProfileMenu(user);

    try {
        const adminUpdates = {};
        if (!profile?.id) adminUpdates.id = user.uid;
        if (profile?.hotelId !== hotelId) adminUpdates.hotelId = hotelId;
        if (!profile?.name && loginName) adminUpdates.name = loginName;
        if (!profile?.email && visibleEmail && visibleEmail !== 'QR Linked') {
            adminUpdates.email = visibleEmail;
        }
        if (!profile?.photo && user.photoURL) adminUpdates.photo = user.photoURL;
        if (!profile?.role) adminUpdates.role = 'ADMIN';
        if (Object.keys(adminUpdates).length > 0) {
            await db.ref(`admins/${user.uid}`).update(adminUpdates).catch(() => {});
            currentAdminProfile = { ...(profile || {}), ...adminUpdates };
        }
        await db.ref(`hotels/${hotelId}`).update({
            hotelId,
            updatedAt: Date.now()
        }).catch(() => {});
    } catch (err) {
        console.warn('Could not sync admin hotel metadata:', err);
    }

    return { profile: currentAdminProfile, hotelId, loginName };
}

function showAuthRequiredView(message = '', isError = false) {
    stopRealtimeSync();
    activeFirebaseUserId = null;
    activeSyncedHotelId = null;
    currentAdminProfile = null;
    resetHotelSetupState();
    setActiveHotelId(null, true);
    document.querySelector('.header-main')?.classList.add('hidden');
    document.querySelector('main.container')?.classList.add('hidden');
    document.getElementById('mobile-bottom-nav')?.classList.add('hidden');
    document.getElementById('hotel-setup-view')?.classList.add('hidden');
    document.getElementById('auth-required-view')?.classList.remove('hidden');
    document.body.classList.remove('apk-shell-active', 'dashboard-theme-active');
    updateProfileMenu(null);
    if (message) {
        showProfileAuthMessage(message, isError);
    }
}

function initializeDirectAdminAccess(user = null) {
    if (!user) {
        showAuthRequiredView();
        return;
    }
    void continueAfterPhoneVerification(user);
}

window.onload = () => {
    console.log("Stay Desk Admin Portal Initializing...");

    if (window.flatpickr) {
        const today = new Date();
        today.setHours(0, 0, 0, 0);
        const tomorrow = new Date(today.getFullYear(), today.getMonth(), today.getDate() + 1);
        const ciHidden = document.getElementById('mb-check-in');
        const coHidden = document.getElementById('mb-check-out');
        if (ciHidden) ciHidden.value = formatDateKeyLocal(today);
        if (coHidden) coHidden.value = formatDateKeyLocal(tomorrow);

        mbDateRangePicker = flatpickr("#mb-date-range", {
            mode: "range",
            dateFormat: "Y-m-d",
            minDate: "today",
            defaultDate: [today, tomorrow],
            locale: { rangeSeparator: " to " },
            onChange: (selectedDates) => {
                const ciEl = document.getElementById('mb-check-in');
                const coEl = document.getElementById('mb-check-out');
                if (selectedDates.length === 2) {
                    if (ciEl) ciEl.value = formatDateKeyLocal(selectedDates[0]);
                    if (coEl) coEl.value = formatDateKeyLocal(selectedDates[1]);
                    mbRentManuallyEdited = false;
                    refreshManualRoomAvailability();
                    calculateBookingTotal();
                } else if (selectedDates.length === 1) {
                    if (ciEl) ciEl.value = formatDateKeyLocal(selectedDates[0]);
                    if (coEl) coEl.value = '';
                    calculateBookingTotal();
                } else {
                    if (ciEl) ciEl.value = '';
                    if (coEl) coEl.value = '';
                    calculateBookingTotal();
                }
            }
        });
        flatpickr("#cal-edit-start", {
            dateFormat: "Y-m-d",
            minDate: "today"
        });
        flatpickr("#cal-edit-end", {
            dateFormat: "Y-m-d",
            minDate: "today"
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
        if (user) {
            void continueAfterPhoneVerification(user);
        } else {
            showAuthRequiredView();
        }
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
    if (!user) return;
    if (activeFirebaseUserId === user.uid) {
        showDashboardForUser(user);
        return;
    }

    if (activeFirebaseUserId) {
        stopRealtimeSync();
        activeFirebaseUserId = null;
    }

    const attempt = ++hotelSetupAttempt;
    hotelSetupUserId = user.uid;
    hotelSetupRequestInProgress = true;

    try {
        const { hotelId } = await resolveAdminSession(user);
        if (attempt !== hotelSetupAttempt || auth.currentUser?.uid !== user.uid) return;

        try {
            const detailsSnapshot = await db.ref(`hotels/${hotelId}/business_details`).once('value');
            hotelSetupDetails = detailsSnapshot.val() || {};
        } catch (e) {
            console.warn('Load business details warning:', e);
            hotelSetupDetails = {};
        }

        hotelSetupComplete = hotelSetupDetails.isSetupComplete === true;
        hotelSetupSkipped = hotelSetupDetails.isSetupSkipped === true;
        hotelSetupRequestInProgress = false;

        const resolvedName = resolveLoginName(user, currentAdminProfile, hotelSetupDetails);
        updateHeaderIdentity(user, resolvedName, hotelId, hotelSetupDetails);

        showDashboardForUser(user);
    } catch (error) {
        console.error('Login session resolution failed:', error);
        hotelSetupRequestInProgress = false;
        showDashboardForUser(user);
    }
}

function showHotelSetupForm(user, details) {
    const setupView = document.getElementById('hotel-setup-view');
    if (!setupView) return;
    document.querySelector('.header-main')?.classList.add('hidden');
    document.querySelector('main.container')?.classList.add('hidden');
    document.getElementById('mobile-bottom-nav')?.classList.add('hidden');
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
    document.getElementById('setup-owner-name').value = details.ownerName || '';
    document.getElementById('setup-phone').value =
        normalizeIndianPhone(details.phone)?.local || '';
    document.getElementById('setup-email').value = details.email || '';
    document.getElementById('setup-address').value = details.address || '';
    document.getElementById('setup-city').value = details.city || '';
    document.getElementById('setup-state').value = details.state || '';
    document.getElementById('setup-pin-code').value = details.pinCode || '';
    document.getElementById('setup-property-type').value = details.hotelType || 'Hotel';
    setHotelSetupError('');
}

function showDashboardForUser(user) {
    document.getElementById('auth-required-view')?.classList.add('hidden');
    document.getElementById('hotel-setup-view')?.classList.add('hidden');
    document.querySelector('.header-main')?.classList.remove('hidden');
    document.querySelector('main.container')?.classList.remove('hidden');
    document.getElementById('mobile-bottom-nav')?.classList.remove('hidden');

    const activeTab = document.querySelector('.nav-item.active')?.dataset?.nav || 'dashboard';
    window.switchTab(activeTab === 'pms-grid' ? 'pms-grid' : (activeTab || 'dashboard'));

    setDashboardDateTime();
    document.body.classList.add('apk-shell-active', 'dashboard-theme-active');

    const hotelId = getHotelId();
    const loginName = resolveLoginName(user, currentAdminProfile, hotelSetupDetails);
    updateHeaderIdentity(user, loginName, hotelId, hotelSetupDetails);
    applyTaxSettingsFromDetails(hotelSetupDetails);
    updatePropertySetupCard();

    if (activeFirebaseUserId !== user.uid || activeSyncedHotelId !== hotelId) {
        stopRealtimeSync();
        activeFirebaseUserId = user.uid;
        activeSyncedHotelId = hotelId;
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
    if (!user || user.uid !== hotelSetupUserId) {
        setHotelSetupError('Your sign-in session expired. Please sign in again.');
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
    if (!user || user.uid !== hotelSetupUserId) {
        setHotelSetupError('Your sign-in session expired. Please sign in again.');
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
    if (!user || user.uid !== hotelSetupUserId) {
        showProfileAuthMessage('Your sign-in session expired. Please sign in again.');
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
            if (priceInput) priceInput.value = 'included';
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
    if (!user || user.uid !== hotelSetupUserId) {
        setTaxSettingsError('Your sign-in session expired. Please sign in again.');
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
        priceIncludesTax: true,
        otherChargePercent
    };
    try {
        await db.ref().update({
            [`hotels/${hotelId}/business_details/gstNumber`]: gstNumber,
            [`hotels/${hotelId}/business_details/taxSettings/priceIncludesTax`]: true,
            [`hotels/${hotelId}/business_details/taxSettings/otherChargePercent`]: taxSettings.otherChargePercent
        });
        hotelSetupDetails = { ...hotelSetupDetails, gstNumber, taxSettings };
        taxSettingsFormDirty = false;
        applyTaxSettingsFromDetails(hotelSetupDetails);
        setTaxSettingsStatus('Tax settings saved. GST is included in total bill amount.');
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
    const signOutButton = document.getElementById('google-sign-out');
    const menuLinks = document.getElementById('profile-menu-links');

    const resolvedName = user ? resolveLoginName(user, currentAdminProfile, hotelSetupDetails) : '';
    const resolvedEmail = user ? getVisibleAdminEmail(user, currentAdminProfile) : 'Sign in to connect your account';
    const signInButton = document.getElementById('profile-sign-in');
    if (nameElement) nameElement.textContent = user ? resolvedName : 'Not signed in';
    if (emailElement) emailElement.textContent = resolvedEmail;
    if (signOutButton) signOutButton.classList.toggle('hidden', !user);
    if (signInButton) signInButton.classList.toggle('hidden', Boolean(user));
    if (menuLinks) menuLinks.classList.toggle('hidden', !user);

    const fillAvatar = el => {
        if (!el) return;
        el.textContent = '';
        if (user?.photoURL) {
            const image = document.createElement('img');
            image.src = user.photoURL;
            image.alt = '';
            el.appendChild(image);
        } else if (user) {
            const initials = (resolvedName || resolvedEmail || 'G')
                .trim()
                .split(/\s+/)
                .slice(0, 2)
                .map(part => part.charAt(0))
                .join('')
                .toUpperCase();
            el.textContent = initials || 'G';
        } else {
            el.innerHTML = '<svg viewBox="0 0 24 24"><circle cx="12" cy="8" r="4"></circle><path d="M4 21a8 8 0 0 1 16 0"></path></svg>';
        }
    };
    fillAvatar(avatarElement);
    fillAvatar(document.getElementById('pf-avatar'));
}

function formatAuthErrorMessage(error) {
    if (!error) return '';
    const code = String(error.code || '');
    const message = String(error.message || error);

    switch (code) {
        case 'auth/invalid-credential':
        case 'auth/user-not-found':
        case 'auth/wrong-password':
            return 'Invalid email or password. Please check your credentials or click "Create account" below.';
        case 'auth/email-already-in-use':
            return 'An account with this email address already exists. Click "Log in" to sign in.';
        case 'auth/invalid-email':
            return 'Please enter a valid email address.';
        case 'auth/weak-password':
            return 'Password is too weak. Please enter at least 6 characters.';
        case 'auth/popup-closed-by-user':
            return 'Google sign-in popup was closed before completing. Please try again.';
        case 'auth/popup-blocked':
            return 'Browser blocked the Google sign-in popup. Please allow popups for this site and try again.';
        case 'auth/unauthorized-domain':
            return 'This website domain is not authorized in Firebase Auth → Settings → Authorized domains.';
        case 'auth/operation-not-allowed':
            return 'This sign-in method is disabled in Firebase Console → Authentication → Sign-in method.';
        case 'auth/api-key-not-valid.-please-pass-a-valid-api-key.':
        case 'auth/invalid-api-key':
            return 'Firebase API key is invalid. Please check your web config.';
        case 'auth/network-request-failed':
            return 'Network connection error. Please check your internet connection.';
        case 'auth/too-many-requests':
            return 'Access temporarily paused due to multiple failed attempts. Please try again in a few minutes.';
        default:
            return message.replace(/^Firebase:\s*/i, '').replace(/^Error:\s*/i, '');
    }
}

function showProfileAuthMessage(message, isError = false) {
    ['profile-auth-message', 'auth-page-message'].forEach(id => {
        const element = document.getElementById(id);
        if (element) {
            element.textContent = message || '';
            if (message) {
                element.classList.remove('hidden');
                element.style.display = 'block';
                if (isError) {
                    element.style.background = '#fee2e2';
                    element.style.color = '#991b1b';
                    element.style.border = '1px solid #fca5a5';
                    element.style.padding = '10px 14px';
                    element.style.borderRadius = '8px';
                    element.style.fontWeight = '600';
                    element.style.fontSize = '0.82rem';
                    element.style.marginTop = '12px';
                    element.style.marginBottom = '12px';
                } else {
                    element.style.background = 'transparent';
                    element.style.color = '#2563eb';
                    element.style.border = 'none';
                    element.style.padding = '0';
                    element.style.fontWeight = '500';
                    element.style.marginTop = '12px';
                    element.style.marginBottom = '12px';
                }
            } else {
                element.classList.add('hidden');
                element.style.display = 'none';
            }
        }
    });
}

async function findAdminProfile(user) {
    if (!user || !user.uid) return null;
    let uidProfile = null;
    try {
        const uidSnapshot = await db.ref(`admins/${user.uid}`).once('value');
        uidProfile = uidSnapshot.val();
    } catch (err) {
        console.warn('Read admin profile by UID failed:', err);
    }

    if (isQrLinkedUser(user)) {
        const qrSession = getStoredQrSession();
        return qrSession
            ? {
                ...(uidProfile || {}),
                id: user.uid,
                hotelId: qrSession.hotelId,
                name: qrSession.adminName || uidProfile?.name || 'Admin',
                email: qrSession.adminEmail || uidProfile?.email || ''
            }
            : uidProfile;
    }
    // Always trust this UID's own valid hotelId first (matches Android APK AuthRepository).
    // Previously requiring `uidProfile.phone` caused Email/Password accounts without a phone
    // to fall through to an arbitrary email query and pick a different UID's hotelId.
    const ownHotelId = typeof uidProfile?.hotelId === 'string' ? uidProfile.hotelId.trim() : '';
    if (ownHotelId && ownHotelId.toLowerCase() !== 'hotel_default') {
        return uidProfile;
    }
    if (!user.email) return uidProfile;

    try {
        const emailSnapshot = await db.ref('admins')
            .orderByChild('email')
            .equalTo(user.email)
            .limitToFirst(1)
            .once('value');
        if (emailSnapshot && emailSnapshot.exists()) {
            let emailProfile = null;
            emailSnapshot.forEach(child => {
                emailProfile = child.val();
                return true;
            });
            if (emailProfile && emailProfile.hotelId && emailProfile.hotelId !== 'hotel_default') {
                return { ...(uidProfile || {}), ...emailProfile, id: user.uid };
            }
        }
    } catch (err) {
        console.warn('Read admin profile by email query failed:', err);
    }

    return uidProfile;
}

function normalizeIndianPhone(value) {
    let digits = String(value || '').replace(/\D/g, '');
    if (digits.startsWith('0091')) digits = digits.slice(2);
    if (digits.length === 12 && digits.startsWith('91')) digits = digits.slice(2);
    if (!/^[6-9]\d{9}$/.test(digits)) return null;
    return { local: digits, e164: `+91${digits}` };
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

    if (giName) giName.textContent = d?.hotelName || 'Not set';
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
    const setBadge = document.getElementById('set-property-status-badge');
    const setToggleBtn = document.getElementById('set-toggle-status-btn');
    if (setBadge) {
        setBadge.textContent = isOpen ? 'Open/Bookable' : 'Closed Temporarily';
        setBadge.classList.toggle('status-green', isOpen);
        setBadge.classList.toggle('status-red', !isOpen);
    }
    if (setToggleBtn) {
        setToggleBtn.textContent = isOpen ? 'Close temporarily' : 'Reopen property';
    }
}

function renderNotificationsPanel(notifications) {
    const container = document.getElementById('notifications-list-container');
    const badge = document.getElementById('unread-notifications-badge');
    const inboxBadge = document.getElementById('inbox-nav-badge');
    const unreadCount = notifications.filter(n => !n.isRead && !n.read).length;

    if (badge) {
        badge.textContent = unreadCount > 99 ? '99+' : String(unreadCount);
        badge.classList.toggle('hidden', unreadCount === 0);
    }
    if (inboxBadge) {
        inboxBadge.textContent = unreadCount > 99 ? '99+' : String(unreadCount);
        inboxBadge.classList.toggle('hidden', unreadCount === 0);
    }

    const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));
    const cardsMarkup = notifications.length === 0
        ? `<div class="apk-glass-panel" style="padding:28px; text-align:center; color:var(--text-muted);">No notifications yet.</div>`
        : notifications.map(n => {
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

    if (container) container.innerHTML = cardsMarkup;
    renderInboxPanel();
}

function renderInboxPanel() {
    const container = document.getElementById('inbox-list-container');
    if (!container) return;
    const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

    const combined = [
        ...allInboxMessages.map(m => ({
            id: m.id || '',
            title: m.guestName ? `Message from ${m.guestName}` : (m.title || 'Guest Message'),
            message: m.message || m.text || m.body || '',
            timestamp: Number(m.timestamp) || 0,
            unread: !m.isRead && !m.read,
            isMessage: true
        })),
        ...allNotifications.map(n => ({
            id: n.id || '',
            title: n.title || 'Reservation Alert',
            message: n.message || n.body || '',
            timestamp: Number(n.timestamp) || 0,
            unread: !n.isRead && !n.read,
            isMessage: false
        }))
    ].sort((a, b) => b.timestamp - a.timestamp);

    if (combined.length === 0) {
        container.innerHTML = `<div class="apk-glass-panel" style="padding:28px; text-align:center; color:var(--text-muted);">No messages or alerts yet.</div>`;
        return;
    }

    container.innerHTML = combined.map(item => {
        const ts = item.timestamp ? new Date(item.timestamp).toLocaleString('en-IN', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' }) : '';
        const clickHandler = !item.isMessage && item.id ? `onclick="markNotificationAsRead('${esc(item.id)}')"` : '';
        return `
            <article class="apk-notif-card${item.unread ? ' is-unread' : ''}" ${clickHandler}>
                <div class="apk-notif-dot${item.unread ? ' is-active' : ''}"></div>
                <div class="apk-notif-body">
                    <div class="apk-notif-top">
                        <strong>${esc(item.title)}</strong>
                        <small>${esc(ts)}</small>
                    </div>
                    <p>${esc(item.message)}</p>
                </div>
            </article>
        `;
    }).join('');
}

function renderReviewsPanel(reviews) {
    const container = document.getElementById('reviews-list-container');
    const avgEl = document.getElementById('reviews-avg-rating');
    const totalEl = document.getElementById('reviews-total-count');
    const fiveEl = document.getElementById('reviews-five-star-count');

    const total = reviews.length;
    const sum = reviews.reduce((acc, r) => acc + (Number(r.rating) || 0), 0);
    const fiveStars = reviews.filter(r => Math.round(Number(r.rating) || 0) >= 5).length;
    if (avgEl) avgEl.textContent = total > 0 ? `${(sum / total).toFixed(1)} / 5` : '—';
    if (totalEl) totalEl.textContent = String(total);
    if (fiveEl) fiveEl.textContent = String(fiveStars);

    if (!container) return;
    if (total === 0) {
        container.innerHTML = `<div class="apk-glass-panel" style="padding:28px; text-align:center; color:var(--text-muted);">No guest reviews submitted yet.</div>`;
        return;
    }

    const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));
    container.innerHTML = reviews.map(r => {
        const rating = Math.max(1, Math.min(5, Math.round(Number(r.rating) || 5)));
        const stars = '★'.repeat(rating) + '☆'.repeat(5 - rating);
        const ts = r.timestamp ? new Date(Number(r.timestamp)).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' }) : '';
        return `
            <article class="apk-notif-card">
                <div class="apk-notif-body">
                    <div class="apk-notif-top">
                        <strong>${esc(r.guestName || 'Guest')} · <span style="color:#F59E0B;">${stars}</span></strong>
                        <small>${esc(ts)}</small>
                    </div>
                    <p>${esc(r.comment || r.review || 'No comment provided.')}</p>
                </div>
            </article>
        `;
    }).join('');
}

function renderFinanceTab() {
    const tbody = document.getElementById('finance-transactions-body');
    const now = new Date();
    const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const startOfMonth = new Date(now.getFullYear(), now.getMonth(), 1).getTime();
    const start30Days = startOfToday - (30 * 86400000);

    const filtered = (allBookings || []).filter(b => {
        const status = String(b.status || 'BOOKED').toUpperCase();
        if (status === 'CANCELLED' || status === 'CANCELED' || status === 'NO_SHOW') return false;
        const ts = Number(b.checkInDate) || Number(b.timestamp) || 0;
        if (financeRange === 'Today') return ts >= startOfToday;
        if (financeRange === 'This Month') return ts >= startOfMonth;
        if (financeRange === 'Last 30 Days') return ts >= start30Days;
        return true;
    }).sort((a, b) => (Number(b.timestamp) || 0) - (Number(a.timestamp) || 0));

    let totalRevenue = 0;
    let totalCollected = 0;
    let totalPending = 0;
    let totalGst = 0;

    filtered.forEach(b => {
        const nights = b.checkInDate && b.checkOutDate
            ? Math.max(1, Math.round((Number(b.checkOutDate) - Number(b.checkInDate)) / 86400000))
            : 1;
        const rent = Number(b.roomRent) || 0;
        const qty = Math.max(1, Number(b.roomQuantity) || 1);
        const subtotal = rent * nights * qty;
        const total = Number(b.totalAmount) > 0 ? Number(b.totalAmount) : Math.max(0, subtotal - (Number(b.discount) || 0));
        // Effective 22 Sep 2025: per room, per night slab (<=7500 -> 5%, >7500 -> 18%), inclusive in total
        const perNightRent = rent > 0 ? rent : (total / Math.max(1, nights * qty));
        const gstRatePct = perNightRent <= 7500 ? 5 : 18;
        const gstVal = Number(b.gstAmount) > 0
            ? Number(b.gstAmount)
            : (total * gstRatePct) / (100 + gstRatePct);
        const paid = Number(b.advancePaid) || 0;
        totalRevenue += total;
        totalCollected += paid;
        totalPending += Math.max(0, total - paid);
        totalGst += gstVal;
    });

    const fmt = v => `₹ ${Math.round(v).toLocaleString('en-IN')}`;
    const setText = (id, text) => {
        const el = document.getElementById(id);
        if (el) el.textContent = text;
    };
    setText('finance-total-revenue', fmt(totalRevenue));
    setText('finance-total-collected', fmt(totalCollected));
    setText('finance-total-pending', fmt(totalPending));
    setText('finance-total-gst', fmt(totalGst));

    document.querySelectorAll('.finance-range-btn').forEach(btn => {
        const active = btn.dataset.range === financeRange;
        btn.classList.toggle('btn-primary', active);
        btn.classList.toggle('is-active', active);
        btn.classList.toggle('btn-outline', !active);
    });

    if (!tbody) return;
    if (filtered.length === 0) {
        tbody.innerHTML = `<tr><td colspan="8" class="ledger-empty-state">No transactions found for ${financeRange}.</td></tr>`;
        return;
    }

    const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));
    tbody.innerHTML = filtered.map(b => {
        const total = Number(b.totalAmount) || 0;
        const paid = Number(b.advancePaid) || 0;
        const due = Math.max(0, total - paid);
        const dateStr = b.checkInDate ? new Date(Number(b.checkInDate)).toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' }) : '—';
        const bid = esc(b.id || '');
        return `
            <tr>
                <td><span class="booking-ref-row"><b>#${esc(b.bookingNumber || (b.id ? b.id.slice(-8) : '—'))}</b><button type="button" class="booking-edit-icon-btn" title="Edit booking" aria-label="Edit booking" onclick="window.openEditBooking('${bid}')"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 20h9"></path><path d="M16.5 3.5a2.12 2.12 0 1 1 3 3L7 19l-4 1 1-4Z"></path></svg></button></span></td>
                <td><strong>${esc(b.guestName || 'Guest')}</strong><br><small class="ledger-muted">${esc(b.guestPhone || '')}</small></td>
                <td>${esc(b.roomType || b.roomCategoryId || 'Room')}</td>
                <td>${esc(dateStr)}</td>
                <td><strong>₹${Math.round(total).toLocaleString('en-IN')}</strong></td>
                <td class="ledger-paid">₹${Math.round(paid).toLocaleString('en-IN')}</td>
                <td class="${due > 0 ? 'ledger-due' : 'ledger-paid'}">₹${Math.round(due).toLocaleString('en-IN')}</td>
                <td><span class="ledger-status ${due <= 0 ? 'ledger-status-confirmed' : 'ledger-status-pending'}">${due <= 0 ? 'Settled' : 'Pending'}</span></td>
            </tr>
        `;
    }).join('');
    safeRun('renderReportsTab', () => renderReportsTab());
}

// ==========================================
// REPORTS & ANALYTICS TAB CONTROLLER
// ==========================================
let reportsRange = 'This Month';
let activeReportsSubTab = 'sales';

window.setReportsRange = (range) => {
    reportsRange = range || 'This Month';
    renderReportsTab();
};

window.switchReportsSubTab = (subTabId = 'sales') => {
    activeReportsSubTab = subTabId || 'sales';
    document.querySelectorAll('.reports-sub-pane').forEach(p => p.classList.add('hidden'));
    document.getElementById(`sub-reports-${activeReportsSubTab}`)?.classList.remove('hidden');
    document.querySelectorAll('.reports-nav-tabs .sub-tab').forEach(btn => {
        btn.classList.toggle('active', btn.dataset.reportsSubtab === activeReportsSubTab);
    });
    renderReportsTab();
};

function renderReportsTab() {
    const now = new Date();
    const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const startOfMonth = new Date(now.getFullYear(), now.getMonth(), 1).getTime();
    const start30Days = startOfToday - (30 * 86400000);

    const filtered = (allBookings || []).filter(b => {
        const status = String(b.status || 'BOOKED').toUpperCase();
        if (status === 'CANCELLED' || status === 'CANCELED' || status === 'NO_SHOW') return false;
        const ts = Number(b.checkInDate) || Number(b.timestamp) || 0;
        if (reportsRange === 'Today') return ts >= startOfToday;
        if (reportsRange === 'This Month') return ts >= startOfMonth;
        if (reportsRange === 'Last 30 Days') return ts >= start30Days;
        return true;
    }).sort((a, b) => (Number(b.timestamp) || 0) - (Number(a.timestamp) || 0));

    let totalRevenue = 0;
    let totalCollected = 0;
    let totalPending = 0;
    let totalGst = 0;
    let totalNightsBooked = 0;

    let gst5Count = 0, gst5Turnover = 0, gst5Amount = 0;
    let gst18Count = 0, gst18Turnover = 0, gst18Amount = 0;

    const paymentCounts = {};
    const paymentTotals = {};
    const roomPerformance = {};

    filtered.forEach(b => {
        const nights = b.checkInDate && b.checkOutDate
            ? Math.max(1, Math.round((Number(b.checkOutDate) - Number(b.checkInDate)) / 86400000))
            : 1;
        const rent = Number(b.roomRent) || 0;
        const qty = Math.max(1, Number(b.roomQuantity) || 1);
        const subtotal = rent * nights * qty;
        const total = Number(b.totalAmount) > 0 ? Number(b.totalAmount) : Math.max(0, subtotal - (Number(b.discount) || 0));
        const perNightRent = rent > 0 ? rent : (total / Math.max(1, nights * qty));
        const gstRatePct = perNightRent <= 7500 ? 5 : 18;
        const gstVal = Number(b.gstAmount) > 0
            ? Number(b.gstAmount)
            : (total * gstRatePct) / (100 + gstRatePct);
        const paid = Number(b.advancePaid) || 0;

        totalRevenue += total;
        totalCollected += paid;
        totalPending += Math.max(0, total - paid);
        totalGst += gstVal;
        totalNightsBooked += (nights * qty);

        if (gstRatePct === 5) {
            gst5Count++;
            gst5Turnover += (total - gstVal);
            gst5Amount += gstVal;
        } else {
            gst18Count++;
            gst18Turnover += (total - gstVal);
            gst18Amount += gstVal;
        }

        const mode = String(b.paymentMode || b.source || b.channel || 'Direct / Cash').trim();
        paymentCounts[mode] = (paymentCounts[mode] || 0) + 1;
        paymentTotals[mode] = (paymentTotals[mode] || 0) + paid;

        const rmType = b.roomType || b.roomCategoryId || 'Standard Room';
        if (!roomPerformance[rmType]) {
            roomPerformance[rmType] = { count: 0, nights: 0, revenue: 0 };
        }
        roomPerformance[rmType].count += qty;
        roomPerformance[rmType].nights += (nights * qty);
        roomPerformance[rmType].revenue += total;
    });

    const fmt = v => `₹ ${Math.round(v).toLocaleString('en-IN')}`;
    const setText = (id, text) => {
        const el = document.getElementById(id);
        if (el) el.textContent = text;
    };

    const totalRoomsCount = (propertyConfigData?.rooms ? Object.keys(propertyConfigData.rooms).length : 0) || 5;
    let daysInRange = 1;
    if (reportsRange === 'This Month') daysInRange = now.getDate();
    else if (reportsRange === 'Last 30 Days') daysInRange = 30;
    else if (reportsRange === 'All Time') daysInRange = 90;

    const availableRoomNights = totalRoomsCount * daysInRange;
    const occupancyRate = availableRoomNights > 0 ? Math.min(100, Math.round((totalNightsBooked / availableRoomNights) * 100)) : 0;
    const adr = totalNightsBooked > 0 ? totalRevenue / totalNightsBooked : 0;
    const revPar = availableRoomNights > 0 ? totalRevenue / availableRoomNights : 0;

    setText('rep-total-revenue', fmt(totalRevenue));
    setText('rep-occupancy-rate', `${occupancyRate}%`);
    setText('rep-booked-nights-label', `${totalNightsBooked} room-nights booked`);
    setText('rep-adr', fmt(adr));
    setText('rep-revpar', fmt(revPar));
    setText('rep-total-gst', fmt(totalGst));
    setText('rep-sales-count-label', `${filtered.length} Bookings (${reportsRange})`);

    document.querySelectorAll('.reports-range-btn').forEach(btn => {
        const active = btn.dataset.range === reportsRange;
        btn.classList.toggle('btn-primary', active);
        btn.classList.toggle('is-active', active);
        btn.classList.toggle('btn-outline', !active);
    });

    const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

    const salesTbody = document.getElementById('reports-sales-tbody');
    if (salesTbody) {
        if (filtered.length === 0) {
            salesTbody.innerHTML = `<tr><td colspan="11" class="ledger-empty-state">No sales transactions found for ${reportsRange}.</td></tr>`;
        } else {
            salesTbody.innerHTML = filtered.map(b => {
                const total = Number(b.totalAmount) || 0;
                const paid = Number(b.advancePaid) || 0;
                const due = Math.max(0, total - paid);
                const nights = b.checkInDate && b.checkOutDate
                    ? Math.max(1, Math.round((Number(b.checkOutDate) - Number(b.checkInDate)) / 86400000))
                    : 1;
                const rent = Number(b.roomRent) || 0;
                const perNightRent = rent > 0 ? rent : (total / Math.max(1, nights));
                const gstRatePct = perNightRent <= 7500 ? 5 : 18;
                const gstVal = Number(b.gstAmount) > 0 ? Number(b.gstAmount) : (total * gstRatePct) / (100 + gstRatePct);
                const ciStr = b.checkInDate ? new Date(Number(b.checkInDate)).toLocaleDateString('en-GB', { day: '2-digit', month: 'short' }) : '—';
                const coStr = b.checkOutDate ? new Date(Number(b.checkOutDate)).toLocaleDateString('en-GB', { day: '2-digit', month: 'short' }) : '—';

                return `
                    <tr>
                        <td><b>#${esc(b.bookingNumber || (b.id ? b.id.slice(-8) : '—'))}</b></td>
                        <td><strong>${esc(b.guestName || 'Guest')}</strong></td>
                        <td>${esc(b.roomType || b.roomCategoryId || 'Room')}</td>
                        <td>${esc(ciStr)}</td>
                        <td>${esc(coStr)}</td>
                        <td>${nights} night(s)</td>
                        <td>₹${Math.round(total - gstVal).toLocaleString('en-IN')}</td>
                        <td>₹${Math.round(gstVal).toLocaleString('en-IN')} (${gstRatePct}%)</td>
                        <td><strong>₹${Math.round(total).toLocaleString('en-IN')}</strong></td>
                        <td class="ledger-paid">₹${Math.round(paid).toLocaleString('en-IN')}</td>
                        <td><span class="ledger-status ${due <= 0 ? 'ledger-status-confirmed' : 'ledger-status-pending'}">${due <= 0 ? 'Settled' : 'Pending'}</span></td>
                    </tr>
                `;
            }).join('');
        }
    }

    const occTbody = document.getElementById('reports-occupancy-tbody');
    if (occTbody) {
        const roomKeys = Object.keys(roomPerformance);
        if (roomKeys.length === 0) {
            occTbody.innerHTML = `<tr><td colspan="7" class="ledger-empty-state">No occupancy statistics recorded for ${reportsRange}.</td></tr>`;
        } else {
            occTbody.innerHTML = roomKeys.map(rk => {
                const perf = roomPerformance[rk];
                const catNightsAvail = daysInRange * Math.max(1, Math.round(totalRoomsCount / Math.max(1, roomKeys.length)));
                const catOccPct = Math.min(100, Math.round((perf.nights / catNightsAvail) * 100));
                const catAdr = perf.nights > 0 ? perf.revenue / perf.nights : 0;
                return `
                    <tr>
                        <td><strong>${esc(rk)}</strong></td>
                        <td>${perf.count} units</td>
                        <td>${perf.nights} room-nights</td>
                        <td>${catNightsAvail} room-nights</td>
                        <td><strong style="color:${catOccPct >= 50 ? '#10B981' : '#F59E0B'}">${catOccPct}%</strong></td>
                        <td>₹${Math.round(perf.revenue).toLocaleString('en-IN')}</td>
                        <td>₹${Math.round(catAdr).toLocaleString('en-IN')}</td>
                    </tr>
                `;
            }).join('');
        }
    }

    const gstTbody = document.getElementById('reports-gst-tbody');
    if (gstTbody) {
        gstTbody.innerHTML = `
            <tr>
                <td><strong>5% GST Slab</strong></td>
                <td>Up to ₹ 7,500 / room / night</td>
                <td>${gst5Count} bookings</td>
                <td>₹ ${Math.round(gst5Turnover).toLocaleString('en-IN')}</td>
                <td><strong>₹ ${Math.round(gst5Amount).toLocaleString('en-IN')}</strong></td>
                <td><span class="ledger-status ledger-status-pending">No ITC Eligible</span></td>
            </tr>
            <tr>
                <td><strong>18% GST Slab</strong></td>
                <td>Above ₹ 7,500 / room / night</td>
                <td>${gst18Count} bookings</td>
                <td>₹ ${Math.round(gst18Turnover).toLocaleString('en-IN')}</td>
                <td><strong>₹ ${Math.round(gst18Amount).toLocaleString('en-IN')}</strong></td>
                <td><span class="ledger-status ledger-status-confirmed">ITC Available</span></td>
            </tr>
        `;
    }

    const payTbody = document.getElementById('reports-payment-tbody');
    if (payTbody) {
        const modes = Object.keys(paymentTotals);
        if (modes.length === 0) {
            payTbody.innerHTML = `<tr><td colspan="4" class="ledger-empty-state">No payment transactions recorded for ${reportsRange}.</td></tr>`;
        } else {
            payTbody.innerHTML = modes.map(m => {
                const count = paymentCounts[m] || 0;
                const total = paymentTotals[m] || 0;
                const pct = totalCollected > 0 ? Math.round((total / totalCollected) * 100) : 0;
                return `
                    <tr>
                        <td><strong>${esc(m)}</strong></td>
                        <td>${count} payments</td>
                        <td><strong>₹ ${Math.round(total).toLocaleString('en-IN')}</strong></td>
                        <td>${pct}% of total collections</td>
                    </tr>
                `;
            }).join('');
        }
    }
}

window.exportReportsCSV = () => {
    const now = new Date().toLocaleDateString('en-GB');
    let csv = `STAYDESK FINANCIAL & OCCUPANCY REPORT (${reportsRange})\n`;
    csv += `Generated Date,${now}\n\n`;

    const revenueEl = document.getElementById('rep-total-revenue')?.textContent || '0';
    const occEl = document.getElementById('rep-occupancy-rate')?.textContent || '0%';
    const adrEl = document.getElementById('rep-adr')?.textContent || '0';
    const gstEl = document.getElementById('rep-total-gst')?.textContent || '0';

    csv += `Total Revenue,${revenueEl.replace(/,/g, '')}\n`;
    csv += `Occupancy Rate,${occEl}\n`;
    csv += `Average Daily Rate (ADR),${adrEl.replace(/,/g, '')}\n`;
    csv += `Total GST Tax,${gstEl.replace(/,/g, '')}\n\n`;

    csv += `Booking Ref,Guest Name,Room Type,Check In,Check Out,Nights,Amount,Paid,Status\n`;

    const startOfToday = new Date().setHours(0,0,0,0);
    const startOfMonth = new Date(new Date().getFullYear(), new Date().getMonth(), 1).getTime();
    const start30Days = startOfToday - (30 * 86400000);

    const filtered = (allBookings || []).filter(b => {
        const status = String(b.status || 'BOOKED').toUpperCase();
        if (status === 'CANCELLED' || status === 'CANCELED' || status === 'NO_SHOW') return false;
        const ts = Number(b.checkInDate) || Number(b.timestamp) || 0;
        if (reportsRange === 'Today') return ts >= startOfToday;
        if (reportsRange === 'This Month') return ts >= startOfMonth;
        if (reportsRange === 'Last 30 Days') return ts >= start30Days;
        return true;
    });

    filtered.forEach(b => {
        const ref = b.bookingNumber || (b.id ? b.id.slice(-8) : '');
        const name = (b.guestName || 'Guest').replace(/,/g, ' ');
        const room = (b.roomType || b.roomCategoryId || 'Room').replace(/,/g, ' ');
        const ci = b.checkInDate ? new Date(Number(b.checkInDate)).toLocaleDateString('en-GB') : '';
        const co = b.checkOutDate ? new Date(Number(b.checkOutDate)).toLocaleDateString('en-GB') : '';
        const nights = b.checkInDate && b.checkOutDate ? Math.max(1, Math.round((Number(b.checkOutDate) - Number(b.checkInDate)) / 86400000)) : 1;
        const amt = Number(b.totalAmount) || 0;
        const paid = Number(b.advancePaid) || 0;
        const status = (amt - paid) <= 0 ? 'Settled' : 'Pending';

        csv += `"#${ref}","${name}","${room}","${ci}","${co}",${nights},${amt},${paid},"${status}"\n`;
    });

    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.setAttribute('download', `StayDesk_Report_${reportsRange.replace(/ /g, '_')}.csv`);
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
};

window.printReports = () => {
    window.print();
};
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

function formatDateKeyLocal(dateObj) {
    const y = dateObj.getFullYear();
    const m = String(dateObj.getMonth() + 1).padStart(2, '0');
    const d = String(dateObj.getDate()).padStart(2, '0');
    return `${y}-${m}-${d}`;
}

function parseDateKeyLocal(key) {
    const parts = String(key || '').split('-').map(Number);
    if (parts.length !== 3 || parts.some(n => !Number.isFinite(n))) return null;
    return new Date(parts[0], parts[1] - 1, parts[2]);
}

function getDefaultRoomBasePrice() {
    const pricedRoom = (allRooms || []).find(r => Number(r.basePrice ?? r.price) > 0);
    return pricedRoom ? Number(pricedRoom.basePrice ?? pricedRoom.price) : 1500;
}

function getTotalInventoryUnits() {
    const sum = (allRooms || []).reduce((acc, r) => acc + Math.max(1, Number(r.totalUnits) || 1), 0);
    return Math.max(1, sum);
}

function ensureCalendarSelectionDefaults() {
    const todayKey = formatDateKeyLocal(new Date());
    if (!calSelectedStart || calSelectedStart < todayKey) {
        calSelectedStart = todayKey;
    }
    if (!calSelectedEnd || calSelectedEnd < todayKey) {
        calSelectedEnd = calSelectedStart;
    }
}

function populateCalendarMonthSelect() {
    const select = document.getElementById('cal-month-select');
    if (!select) return;

    const currentVal = `${calBaseMonth.getFullYear()}-${String(calBaseMonth.getMonth() + 1).padStart(2, '0')}`;
    const startYear = calBaseMonth.getFullYear();
    const startMonth = calBaseMonth.getMonth();
    const options = [];
    for (let offset = -3; offset <= 11; offset++) {
        const d = new Date(startYear, startMonth + offset, 1);
        const val = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
        const label = d.toLocaleDateString('en-US', { month: 'long', year: 'numeric' });
        options.push(`<option value="${val}" ${val === currentVal ? 'selected' : ''}>${label}</option>`);
    }
    select.innerHTML = options.join('');
}

function populateCalendarRoomsToSellOptions(maxUnits) {
    const select = document.getElementById('cal-edit-rooms-to-sell');
    if (!select) return;
    const prev = select.value;
    const opts = [`<option value="">All (${maxUnits} rooms)</option>`];
    for (let i = 0; i <= maxUnits; i++) {
        opts.push(`<option value="${i}">${i} ${i === 1 ? 'option' : 'options'} to sell</option>`);
    }
    select.innerHTML = opts.join('');
    if ([...select.options].some(o => o.value === prev)) select.value = prev;
}

function syncCalendarEditorFromSelection() {
    ensureCalendarSelectionDefaults();
    const startKey = calSelectedStart <= calSelectedEnd ? calSelectedStart : calSelectedEnd;
    const endKey = calSelectedStart <= calSelectedEnd ? calSelectedEnd : calSelectedStart;

    const startInput = document.getElementById('cal-edit-start');
    const endInput = document.getElementById('cal-edit-end');
    if (startInput) startInput.value = startKey;
    if (endInput) endInput.value = endKey;

    const startDate = parseDateKeyLocal(startKey);
    const endDate = parseDateKeyLocal(endKey);
    const dayCount = (startDate && endDate)
        ? Math.max(1, Math.round((endDate.getTime() - startDate.getTime()) / 86400000) + 1)
        : 1;

    const countEl = document.getElementById('cal-selected-count');
    if (countEl) countEl.textContent = dayCount === 1 ? '1 date selected' : `${dayCount} dates selected`;

    const summaryEl = document.getElementById('cal-edit-summary');
    if (summaryEl && startDate && endDate) {
        const fmt = d => d.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
        summaryEl.textContent = dayCount === 1
            ? `Changes will be made to the following date: ${fmt(startDate)}`
            : `Changes will be made to ${dayCount} dates: ${fmt(startDate)} – ${fmt(endDate)}`;
    }

    const totalUnits = getTotalInventoryUnits();
    populateCalendarRoomsToSellOptions(totalUnits);

    const cfg = calendarDatesConfig?.[startKey] || {};
    const isOpen = cfg.isOpen !== false;
    const price = Number(cfg.basePrice) > 0 ? Number(cfg.basePrice) : getDefaultRoomBasePrice();
    const roomsToSell = cfg.roomsToSell !== undefined && cfg.roomsToSell !== null ? String(cfg.roomsToSell) : '';

    document.querySelectorAll('input[name="cal-open-status"]').forEach(r => {
        r.checked = (r.value === 'open') === isOpen;
    });
    document.querySelectorAll('input[name="cal-rate-status"]').forEach(r => {
        r.checked = (r.value === 'open') === isOpen;
    });

    const sellSelect = document.getElementById('cal-edit-rooms-to-sell');
    if (sellSelect) sellSelect.value = roomsToSell;

    const priceInput = document.getElementById('cal-edit-price');
    const earlyInput = document.getElementById('cal-edit-early-price');
    if (priceInput) priceInput.value = String(Math.round(price));
    if (earlyInput) earlyInput.value = String(Math.round(price * 0.9 * 10) / 10);
}

function renderMonthlyCalendar() {
    ensureCalendarSelectionDefaults();
    populateCalendarMonthSelect();
    const container = document.getElementById('cal-monthly-container');
    if (!container) return;

    const totalUnits = getTotalInventoryUnits();
    const defaultPrice = getDefaultRoomBasePrice();
    const startKey = calSelectedStart <= calSelectedEnd ? calSelectedStart : calSelectedEnd;
    const endKey = calSelectedStart <= calSelectedEnd ? calSelectedEnd : calSelectedStart;

    const activeBookings = (allBookings || []).filter(b => {
        if (b?.isCancelled === true || b?.isCanceled === true || Number(b?.cancelledAt) > 0) return false;
        const st = String(b.status ?? 'BOOKED').trim().toUpperCase();
        return !['CANCELLED', 'CANCELED', 'CANCEL', 'NO_SHOW', 'NOSHOW', 'DELETED', 'REMOVED', 'COMPLETED', 'CHECKED_OUT'].includes(st);
    }).map(b => {
        const inMs = Number(b.checkInDate) || 0;
        const outMs = Number(b.checkOutDate) || 0;
        const inKey = inMs ? formatDateKeyLocal(new Date(inMs)) : '';
        const outKey = outMs ? formatDateKeyLocal(new Date(outMs)) : '';
        return {
            inKey,
            outKey: outKey && outKey > inKey ? outKey : inKey,
            singleDay: !outKey || outKey <= inKey,
            qty: Math.max(1, Number(b.roomQuantity) || 1)
        };
    }).filter(b => b.inKey);

    const getBookingsOnDateKey = (dateKey, nextDateKey) => {
        let bookingCount = 0;
        let roomsBooked = 0;
        let hasPrevOverlap = false;
        let hasNextOverlap = false;
        activeBookings.forEach(b => {
            const occupied = b.singleDay
                ? b.inKey === dateKey
                : (b.inKey <= dateKey && dateKey < b.outKey);
            if (occupied) {
                bookingCount += 1;
                roomsBooked += b.qty;
                if (b.inKey < dateKey) hasPrevOverlap = true;
                if (!b.singleDay && b.outKey > nextDateKey) hasNextOverlap = true;
            }
        });
        return { bookingCount, roomsBooked, hasPrevOverlap, hasNextOverlap };
    };

    const monthsHtml = [];
    for (let mOffset = 0; mOffset < 3; mOffset++) {
        const monthDate = new Date(calBaseMonth.getFullYear(), calBaseMonth.getMonth() + mOffset, 1);
        const year = monthDate.getFullYear();
        const month = monthDate.getMonth();
        const monthTitle = monthDate.toLocaleDateString('en-US', { month: 'long', year: 'numeric' });
        const firstDayOfWeek = monthDate.getDay();
        const daysInMonth = new Date(year, month + 1, 0).getDate();

        const cells = [];
        for (let blank = 0; blank < firstDayOfWeek; blank++) {
            cells.push(`<div class="cal-day-cell is-empty"></div>`);
        }

        const todayLocal = new Date();
        todayLocal.setHours(0, 0, 0, 0);
        const todayKey = formatDateKeyLocal(todayLocal);

        for (let dayNum = 1; dayNum <= daysInMonth; dayNum++) {
            const d = new Date(year, month, dayNum);
            const key = formatDateKeyLocal(d);
            const isPast = key < todayKey;

            if (isPast) {
                cells.push(`
                    <div class="cal-day-cell is-empty is-past" data-date-key="${key}">
                        <div class="cal-day-top">
                            <span class="cal-day-num">${dayNum}</span>
                        </div>
                    </div>
                `);
                continue;
            }

            const cfg = calendarDatesConfig?.[key] || {};
            const isOpen = cfg.isOpen !== false;
            const dayPrice = Number(cfg.basePrice) > 0 ? Number(cfg.basePrice) : defaultPrice;
            const configuredLimit = cfg.roomsToSell !== undefined && cfg.roomsToSell !== null && cfg.roomsToSell !== ''
                ? Math.max(0, Number(cfg.roomsToSell))
                : totalUnits;

            const nextDay = new Date(year, month, dayNum + 1);
            const nextKey = formatDateKeyLocal(nextDay);
            const { bookingCount, roomsBooked, hasPrevOverlap, hasNextOverlap } = getBookingsOnDateKey(key, nextKey);
            const leftToSell = Math.max(0, configuredLimit - roomsBooked);
            const isSoldOut = isOpen && leftToSell <= 0;
            const isSelected = key >= startKey && key <= endKey;
            const isRangeStart = key === startKey;
            const isRangeEnd = key === endKey;

            const stateClass = !isOpen ? 'is-closed' : isSoldOut ? 'is-sold-out' : 'is-open';
            const statusText = !isOpen ? 'Closed' : isSoldOut ? 'Sold out' : `${leftToSell} left to sell`;

            const bookingBar = bookingCount > 0
                ? `<div class="cal-booking-pill${hasPrevOverlap ? ' cont-left' : ''}${hasNextOverlap ? ' cont-right' : ''}">${bookingCount} ${bookingCount === 1 ? 'booking' : 'bookings'}</div>`
                : '';

            const handlesHtml = isSelected
                ? `${isRangeStart ? '<span class="cal-sel-handle is-left"></span>' : ''}${isRangeEnd ? '<span class="cal-sel-handle is-right"></span>' : ''}`
                : '';

            cells.push(`
                <div class="cal-day-cell ${stateClass}${isSelected ? ' is-selected' : ''}" data-date-key="${key}" onclick="selectCalendarDate('${key}', event.shiftKey)">
                    ${handlesHtml}
                    <div class="cal-day-top">
                        <span class="cal-day-num">${dayNum}</span>
                    </div>
                    ${bookingBar}
                    <div class="cal-day-status">${statusText}</div>
                    ${isOpen ? `<div class="cal-day-price">₹ ${Math.round(dayPrice).toLocaleString('en-IN')} <span>⌄</span></div>` : ''}
                </div>
            `);
        }

        const totalCells = firstDayOfWeek + daysInMonth;
        const trailing = (7 - (totalCells % 7)) % 7;
        for (let t = 0; t < trailing; t++) {
            cells.push(`<div class="cal-day-cell is-empty"></div>`);
        }

        monthsHtml.push(`
            <div class="cal-month-block">
                ${mOffset > 0 ? `<h3 class="cal-month-heading">${monthTitle}</h3>` : ''}
                <div class="cal-weekdays">
                    <span>Sun</span><span>Mon</span><span>Tue</span><span>Wed</span><span>Thu</span><span>Fri</span><span>Sat</span>
                </div>
                <div class="cal-days-grid">
                    ${cells.join('')}
                </div>
            </div>
        `);
    }

    container.innerHTML = monthsHtml.join('');
    syncCalendarEditorFromSelection();
}

const OTA_CHANNELS = [
    { key: 'booking_com', name: 'Booking.com', badge: 'B.', color: '#003580', desc: 'Sync rates, availability & reservations' },
    { key: 'makemytrip', name: 'MakeMyTrip', badge: 'MMT', color: '#E11D48', desc: 'Indian domestic OTA distribution' },
    { key: 'goibibo', name: 'Goibibo', badge: 'go', color: '#EA580C', desc: 'Instant inventory & booking sync' },
    { key: 'agoda', name: 'Agoda', badge: 'ag', color: '#0F766E', desc: 'International & Asia travel channel' },
    { key: 'airbnb', name: 'Airbnb', badge: 'Ab', color: '#FF385C', desc: 'iCal calendar & homestay listing sync' },
    { key: 'expedia', name: 'Expedia', badge: 'Ex', color: '#1E3A8A', desc: 'Global hotel distribution network' }
];

const ICAL_EXPORT_ENDPOINT = 'https://asia-southeast1-stay-desk-pms-app.cloudfunctions.net/exportIcal';
const ICAL_SYNC_ENDPOINT = 'https://asia-southeast1-stay-desk-pms-app.cloudfunctions.net/syncNow';
const ROOM_ICAL_CHANNELS = [
    { key: 'airbnb', label: 'Airbnb', color: '#FF5A5F' },
    { key: 'bookingCom', label: 'Booking.com', color: '#003580' },
    { key: 'agoda', label: 'Agoda', color: '#5392F9' },
    { key: 'googleCalendar', label: 'Google Calendar', color: '#0F9D58' },
    { key: 'makeMyTrip', label: 'MakeMyTrip', color: '#E7352B' },
    { key: 'other', label: 'Other (.ics)', color: '#64748B' }
];
let icalTokenInitInProgress = false;

function generateIcalToken() {
    const bytes = new Uint8Array(16);
    if (window.crypto?.getRandomValues) {
        window.crypto.getRandomValues(bytes);
    } else {
        for (let i = 0; i < bytes.length; i++) bytes[i] = Math.floor(Math.random() * 256);
    }
    return [...bytes].map(b => b.toString(16).padStart(2, '0')).join('');
}

async function ensureIcalExportToken(forceRegenerate = false) {
    const hotelId = getHotelId();
    if (!hotelId) return '';
    if (!forceRegenerate && channelManagerConfig?.icalExportToken) {
        return String(channelManagerConfig.icalExportToken);
    }
    if (icalTokenInitInProgress && !forceRegenerate) return String(channelManagerConfig?.icalExportToken || '');
    icalTokenInitInProgress = true;
    try {
        const newToken = generateIcalToken();
        await db.ref(`hotels/${hotelId}/channel_manager/icalExportToken`).set(newToken);
        channelManagerConfig = { ...(channelManagerConfig || {}), icalExportToken: newToken };
        return newToken;
    } catch (err) {
        console.warn('Could not persist iCal export token:', err);
        return String(channelManagerConfig?.icalExportToken || '');
    } finally {
        icalTokenInitInProgress = false;
    }
}

function getIcalExportUrl(roomCategoryId = '') {
    const hotelId = getHotelId();
    const token = String(channelManagerConfig?.icalExportToken || '').trim();
    if (!hotelId || !token) return '';
    const params = new URLSearchParams({ hotel: hotelId, token });
    if (roomCategoryId) params.set('room', roomCategoryId);
    return `${ICAL_EXPORT_ENDPOINT}?${params.toString()}`;
}

function escapeIcalText(value) {
    return String(value ?? '')
        .replace(/\\/g, '\\\\')
        .replace(/\r?\n/g, '\\n')
        .replace(/,/g, '\\,')
        .replace(/;/g, '\\;');
}

function addDaysToDateKey(dateKey, days) {
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(dateKey || ''));
    if (!m) return '';
    const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]) + days);
    return formatDateKeyLocal(d);
}

function getIcalEventsForRoom(roomFilterId = '') {
    const norm = v => String(v ?? '').trim().toLowerCase().replace(/^room\s*#?\s*/i, '').replace(/\s+/g, ' ');
    const normFilter = norm(roomFilterId);
    const matchingRoom = normFilter
        ? allRooms.find(r => norm(getRoomCategoryId(r)) === normFilter || norm(r.roomType) === normFilter)
        : null;
    const calDates = calendarDatesConfig || {};
    const events = [];
    let bookingCount = 0;
    let closedCount = 0;

    (allBookings || []).forEach(b => {
        if (b?.isCancelled === true || b?.isCanceled === true || Number(b?.cancelledAt) > 0) return;
        // Loop prevention: do not export bookings imported from external iCal channels
        if (b?.isExternalSync === true) return;
        const st = String(b?.status || 'BOOKED').trim().toUpperCase();
        if (['CANCELLED', 'CANCELED', 'CANCEL', 'NO_SHOW', 'NOSHOW', 'DELETED', 'REMOVED'].includes(st)) return;

        if (normFilter) {
            const catMatch = norm(b.roomCategoryId) === normFilter;
            const numMatch = norm(b.roomNumber) === normFilter;
            const typeMatch = matchingRoom && norm(b.roomType) === norm(matchingRoom.roomType);
            if (!catMatch && !numMatch && !typeMatch) return;
        }
        const ciMs = Number(b.checkInDate);
        const coMs = Number(b.checkOutDate);
        if (!Number.isFinite(ciMs) || !Number.isFinite(coMs) || coMs <= ciMs) return;

        const startKey = formatDateKeyLocal(new Date(ciMs));
        let endKey = formatDateKeyLocal(new Date(coMs));
        if (endKey <= startKey) endKey = addDaysToDateKey(startKey, 1);
        bookingCount += 1;
        events.push({
            uid: `${b.id || b.bookingNumber || Date.now()}@staydesk.local`,
            start: startKey.replace(/-/g, ''),
            end: endKey.replace(/-/g, ''),
            summary: normFilter ? 'Reserved' : `Reserved - ${b.roomType || b.roomCategoryId || 'Room'}`,
            description: `StayDesk Reservation${b.bookingNumber ? ` #${b.bookingNumber}` : ''}`
        });
    });

    Object.entries(calDates).forEach(([dateKey, dayEntry]) => {
        if (!/^\d{4}-\d{2}-\d{2}$/.test(dateKey) || !dayEntry || typeof dayEntry !== 'object') return;
        const roomKeys = normFilter
            ? Object.keys(dayEntry).filter(k => norm(k) === normFilter)
            : Object.keys(dayEntry);
        roomKeys.forEach(rk => {
            const state = dayEntry[rk];
            const isClosed = state && (state.isClosed === true || state.open === false || state.status === 'closed' || (state.roomsToSell !== undefined && Number(state.roomsToSell) <= 0));
            if (!isClosed) return;
            const nextKey = addDaysToDateKey(dateKey, 1);
            closedCount += 1;
            events.push({
                uid: `closed-${getHotelId()}-${rk}-${dateKey}@staydesk.local`,
                start: dateKey.replace(/-/g, ''),
                end: nextKey.replace(/-/g, ''),
                summary: 'Not available (Closed)',
                description: 'Blocked in StayDesk Calendar'
            });
        });
    });

    return { events, bookingCount, closedCount, matchingRoom };
}

function buildIcalString(roomFilterId = '') {
    const { events, matchingRoom } = getIcalEventsForRoom(roomFilterId);
    const hotelName = hotelSetupDetails?.hotelName || 'StayDesk Property';
    const calName = matchingRoom ? `${hotelName} - ${matchingRoom.roomType || roomFilterId}` : `${hotelName} - Availability`;
    const dtStamp = new Date().toISOString().replace(/[-:]/g, '').replace(/\.\d{3}Z$/, 'Z');
    const lines = [
        'BEGIN:VCALENDAR',
        'VERSION:2.0',
        'PRODID:-//StayDesk PMS//iCal Export//EN',
        'CALSCALE:GREGORIAN',
        'METHOD:PUBLISH',
        `X-WR-CALNAME:${escapeIcalText(calName)}`,
        'X-WR-TIMEZONE:Asia/Kolkata'
    ];
    events.forEach(ev => {
        lines.push(
            'BEGIN:VEVENT',
            `UID:${escapeIcalText(ev.uid)}`,
            `DTSTAMP:${dtStamp}`,
            `DTSTART;VALUE=DATE:${ev.start}`,
            `DTEND;VALUE=DATE:${ev.end}`,
            `SUMMARY:${escapeIcalText(ev.summary)}`,
            `DESCRIPTION:${escapeIcalText(ev.description)}`,
            'STATUS:CONFIRMED',
            'TRANSP:OPAQUE',
            'END:VEVENT'
        );
    });
    lines.push('END:VCALENDAR', '');
    return lines.join('\r\n');
}

function renderIcalExportSection() {
    const allInput = document.getElementById('cm-ical-export-all');
    const tbody = document.getElementById('cm-ical-export-rooms-body');
    const hotelId = getHotelId();
    const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

    if (hotelId && !channelManagerConfig?.icalExportToken && auth.currentUser) {
        void ensureIcalExportToken(false).then(tok => {
            if (tok) renderIcalExportSection();
        });
    }

    const allUrl = getIcalExportUrl('');
    if (allInput) {
        allInput.value = allUrl || (hotelId ? 'Sign in to generate your private iCal link' : '—');
    }

    const syncStatusEl = document.getElementById('cm-ical-sync-status');
    const syncMeta = channelManagerConfig?.icalSyncMeta;
    if (syncStatusEl) {
        if (syncMeta?.lastSyncedAt) {
            const when = new Date(Number(syncMeta.lastSyncedAt)).toLocaleString('en-IN', {
                day: '2-digit',
                month: 'short',
                hour: '2-digit',
                minute: '2-digit'
            });
            const errSuffix = Array.isArray(syncMeta.errors) && syncMeta.errors.length > 0
                ? ` · ${syncMeta.errors.length} error(s)`
                : '';
            syncStatusEl.textContent = `Last auto/manual sync: ${when} · ${syncMeta.feedsFetched || 0} feed(s) · +${syncMeta.added || 0} added, ${syncMeta.updated || 0} updated, ${syncMeta.cancelled || 0} cancelled${errSuffix}`;
            syncStatusEl.classList.toggle('is-error', syncMeta.lastStatus === 'partial_error');
        } else {
            syncStatusEl.textContent = 'Auto-sync runs every 30 minutes once Cloud Functions are deployed.';
            syncStatusEl.classList.remove('is-error');
        }
    }

    if (tbody) {
        if (allRooms.length === 0) {
            tbody.innerHTML = `<tr><td colspan="4" class="ledger-empty-state">Add rooms to generate per-room iCal export links.</td></tr>`;
        } else {
            tbody.innerHTML = allRooms.map(r => {
                const catId = getRoomCategoryId(r);
                const catEsc = esc(catId);
                const url = getIcalExportUrl(catId);
                const { bookingCount, closedCount } = getIcalEventsForRoom(catId);
                return `
                    <tr>
                        <td><strong>${esc(r.roomType || 'Standard Room')}</strong></td>
                        <td><small style="color:#475569;">${bookingCount} booking${bookingCount === 1 ? '' : 's'} · ${closedCount} blocked</small></td>
                        <td><input type="text" class="form-input-text cm-ical-url-input cm-ical-url-input-sm" readonly value="${esc(url || 'Generating...')}"></td>
                        <td>
                            <div style="display:flex; gap:6px; flex-wrap:wrap;">
                                <button type="button" class="btn btn-outline btn-sm" onclick="copyIcalExportUrl('${catEsc}')">Copy</button>
                                <button type="button" class="btn btn-primary btn-sm" onclick="downloadIcalExport('${catEsc}')">Download .ics</button>
                            </div>
                        </td>
                    </tr>
                `;
            }).join('');
        }
    }

    const importsContainer = document.getElementById('cm-room-ical-imports-container');
    if (importsContainer) {
        if (allRooms.length === 0) {
            importsContainer.innerHTML = `<div class="ledger-empty-state">Add rooms to configure inbound iCal URLs.</div>`;
        } else {
            importsContainer.innerHTML = allRooms.map(r => {
                const catId = getRoomCategoryId(r);
                const catEsc = esc(catId);
                const safeDomId = String(catId).replace(/[^A-Za-z0-9_-]/g, '_');
                const extUrls = (r.externalIcalUrls && typeof r.externalIcalUrls === 'object') ? r.externalIcalUrls : {};
                const configuredRows = Object.entries(extUrls)
                    .filter(([, u]) => typeof u === 'string' && u.trim())
                    .map(([chKey, u]) => {
                        const meta = ROOM_ICAL_CHANNELS.find(c => c.key === chKey) || { key: chKey, label: chKey, color: '#64748B' };
                        return `
                            <div style="display:flex; align-items:center; gap:8px; flex-wrap:wrap; padding:6px 10px; border-radius:8px; background:rgba(241,245,249,0.75); border:1px solid rgba(148,163,184,0.22);">
                                <span style="display:inline-flex; align-items:center; padding:2px 8px; border-radius:999px; font-size:0.75rem; font-weight:700; color:#fff; background:${meta.color};">${esc(meta.label)}</span>
                                <input id="cm-room-ical-${safeDomId}-${esc(chKey)}" type="url" class="form-input-text cm-ical-url-input cm-ical-url-input-sm" style="flex:1; min-width:200px;" value="${esc(u)}" placeholder="https://...">
                                <button type="button" class="btn btn-outline btn-sm" onclick="saveRoomExternalIcalUrl('${catEsc}', '${esc(chKey)}', 'cm-room-ical-${safeDomId}-${esc(chKey)}')">Update</button>
                                <button type="button" class="btn btn-outline btn-sm" style="color:#b91c1c; border-color:#fecaca;" onclick="deleteRoomExternalIcalUrl('${catEsc}', '${esc(chKey)}')">Delete</button>
                            </div>
                        `;
                    }).join('');

                const channelOpts = ROOM_ICAL_CHANNELS.map(c => `<option value="${esc(c.key)}">${esc(c.label)}</option>`).join('');
                const roomLabel = r.roomNumber ? `Room ${r.roomNumber} · ${r.roomType || 'Standard Room'}` : (r.roomType || catId);
                return `
                    <div class="apk-glass-panel" style="padding:12px 14px; border-radius:12px;">
                        <div style="display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:8px; margin-bottom:8px;">
                            <strong>${esc(roomLabel)}</strong>
                            <button type="button" class="btn btn-outline btn-sm" onclick="triggerIcalSyncNow('${catEsc}')">↻ Sync Room</button>
                        </div>
                        <div style="display:grid; gap:6px; margin-bottom:10px;">
                            ${configuredRows || '<small style="color:var(--text-muted);">No external iCal links added for this room yet.</small>'}
                        </div>
                        <div style="display:flex; gap:8px; flex-wrap:wrap; align-items:center;">
                            <select id="cm-add-ch-${safeDomId}" class="form-input-text" style="width:auto; min-width:155px;">
                                ${channelOpts}
                            </select>
                            <input id="cm-add-url-${safeDomId}" type="url" class="form-input-text" style="flex:1; min-width:220px;" placeholder="Paste .ics calendar URL from OTA...">
                            <button type="button" class="btn btn-primary btn-sm" onclick="addRoomExternalIcalUrl('${catEsc}', 'cm-add-ch-${safeDomId}', 'cm-add-url-${safeDomId}')">+ Add Link</button>
                        </div>
                    </div>
                `;
            }).join('');
        }
    }
}

function renderChannelManager() {
    renderIcalExportSection();
    const grid = document.getElementById('channel-manager-grid');
    const connectedEl = document.getElementById('cm-connected-count');
    const roomsCountEl = document.getElementById('cm-rooms-count');
    const hotelIdEl = document.getElementById('cm-hotel-id');
    const mappingBody = document.getElementById('cm-room-mapping-body');

    const hotelId = getHotelId();
    const channels = channelManagerConfig?.channels || {};
    const connectedCount = OTA_CHANNELS.filter(ch => channels[ch.key]?.connected === true).length;

    if (connectedEl) connectedEl.textContent = String(connectedCount);
    if (roomsCountEl) roomsCountEl.textContent = String(allRooms.length);
    if (hotelIdEl) hotelIdEl.textContent = hotelId || '—';

    const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

    if (grid) {
        grid.innerHTML = OTA_CHANNELS.map(ch => {
            const cfg = channels[ch.key] || {};
            const isConnected = cfg.connected === true;
            const extId = esc(cfg.propertyId || '');
            const icalUrl = esc(cfg.icalUrl || '');
            const updatedStr = cfg.updatedAt
                ? `Updated ${new Date(Number(cfg.updatedAt)).toLocaleDateString('en-GB', { day: '2-digit', month: 'short' })}`
                : 'Not configured';

            return `
                <article class="channel-card apk-glass-panel">
                    <div class="channel-card-top">
                        <div class="channel-brand">
                            <span class="channel-logo" style="background:${ch.color};">${esc(ch.badge)}</span>
                            <div>
                                <h3>${esc(ch.name)}</h3>
                                <small>${esc(ch.desc)}</small>
                            </div>
                        </div>
                        <span class="status-badge-v2 ${isConnected ? 'status-green' : 'status-gray'}">${isConnected ? 'Connected' : 'Disconnected'}</span>
                    </div>
                    <div class="channel-card-fields">
                        <div class="form-group" style="margin-bottom: 10px;">
                            <label for="cm-id-${ch.key}">${esc(ch.name)} Property / Hotel ID</label>
                            <input id="cm-id-${ch.key}" type="text" class="form-input-text" value="${extId}" placeholder="Enter OTA Property ID">
                        </div>
                        <div class="form-group" style="margin-bottom: 0;">
                            <label for="cm-ical-${ch.key}">Import iCal URL (from ${esc(ch.name)})</label>
                            <input id="cm-ical-${ch.key}" type="url" class="form-input-text" value="${icalUrl}" placeholder="https://...">
                        </div>
                    </div>
                    <div class="channel-card-actions">
                        <small style="color:var(--text-muted);">${esc(updatedStr)}</small>
                        <div style="display:flex; gap:8px;">
                            <button type="button" class="btn btn-outline btn-sm" onclick="toggleChannelConnection('${ch.key}')">${isConnected ? 'Disconnect' : 'Connect'}</button>
                            <button type="button" class="btn btn-primary btn-sm" onclick="saveChannelConfig('${ch.key}')">Save</button>
                        </div>
                    </div>
                </article>
            `;
        }).join('');
    }

    if (mappingBody) {
        if (allRooms.length === 0) {
            mappingBody.innerHTML = `<tr><td colspan="4" class="ledger-empty-state">No rooms configured yet.</td></tr>`;
        } else {
            mappingBody.innerHTML = allRooms.map(r => {
                const available = r.isAvailable !== false;
                const price = Number(r.basePrice ?? r.price);
                const priceText = Number.isFinite(price) && price > 0 ? `₹${price.toLocaleString('en-IN')}` : 'Not set';
                return `
                    <tr>
                        <td><strong>${esc(r.roomType || 'Standard Room')}</strong></td>
                        <td>${Number(r.totalUnits) || 1} rooms</td>
                        <td>${priceText}</td>
                        <td><span class="ledger-status ${available ? 'ledger-status-confirmed' : 'ledger-status-cancelled'}">${available ? 'Open on Channels' : 'Closed'}</span></td>
                    </tr>
                `;
            }).join('');
        }
    }
}

async function seedDefaultHotelDataIfEmpty(hotelId) {
    if (!hotelId) return;
    try {
        const roomsRef = db.ref(`hotels/${hotelId}/rooms`);
        const roomsSnap = await roomsRef.once('value');
        if (!roomsSnap.exists() || !roomsSnap.val() || Object.keys(roomsSnap.val() || {}).length === 0) {
            console.log(`Seeding default rooms and details for hotel ${hotelId}...`);
            const defaultRooms = {
                'cat_deluxe_01': {
                    roomCategoryId: 'cat_deluxe_01',
                    roomType: 'Deluxe Room',
                    roomNumber: '101',
                    totalUnits: 5,
                    basePrice: 1500,
                    price: 1500,
                    maxAdults: 2,
                    maxChildren: 1,
                    maxGuests: 3,
                    isAvailable: true,
                    amenities: ['AC', 'Free Wi-Fi', 'TV', 'Bathroom', 'Housekeeping']
                },
                'cat_suite_02': {
                    roomCategoryId: 'cat_suite_02',
                    roomType: 'Executive Suite',
                    roomNumber: '201',
                    totalUnits: 3,
                    basePrice: 2500,
                    price: 2500,
                    maxAdults: 3,
                    maxChildren: 2,
                    maxGuests: 5,
                    isAvailable: true,
                    amenities: ['AC', 'Free Wi-Fi', 'Smart TV', 'Balcony', 'King Bed', 'Room Service']
                },
                'cat_family_03': {
                    roomCategoryId: 'cat_family_03',
                    roomType: 'Family Room',
                    roomNumber: '301',
                    totalUnits: 2,
                    basePrice: 3500,
                    price: 3500,
                    maxAdults: 4,
                    maxChildren: 2,
                    maxGuests: 6,
                    isAvailable: true,
                    amenities: ['AC', 'Free Wi-Fi', 'TV', '2 Double Beds', 'Breakfast Included']
                }
            };

            const activeUser = auth.currentUser;
            const isPrimaryDefaultHotel = hotelId === HOTEL_ID;
            const userLabel = activeUser?.displayName || currentLoginName || 'Admin';
            const userEmail = activeUser?.email || (isPrimaryDefaultHotel ? 'gangahomestays0@gmail.com' : '');
            const defaultDetails = {
                hotelId,
                hotelName: isPrimaryDefaultHotel ? 'Ganga Homestays' : `${userLabel} Property`,
                ownerName: userLabel,
                hotelType: 'Hotel',
                address: isPrimaryDefaultHotel ? 'Main Road, Varanasi' : '',
                city: isPrimaryDefaultHotel ? 'Varanasi' : '',
                state: isPrimaryDefaultHotel ? 'Uttar Pradesh' : '',
                pinCode: isPrimaryDefaultHotel ? '221001' : '',
                phone: '',
                email: userEmail,
                isSetupComplete: true,
                isPropertyOpen: true,
                gstNumber: '',
                updatedAt: Date.now()
            };

            const updates = {};
            updates[`hotels/${hotelId}/business_details`] = defaultDetails;
            updates[`hotels/${hotelId}/rooms`] = defaultRooms;
            await db.ref().update(updates);
            console.log(`Successfully seeded default data for hotel ${hotelId}!`);
        }
    } catch (err) {
        console.warn('Seed default hotel data warning:', err);
    }
}

function startRealtimeSync() {
    const hotelId = getHotelId();
    console.log("Starting Realtime Sync for Hotel:", hotelId);
    void seedDefaultHotelDataIfEmpty(hotelId);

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
        const nextRooms = [];
        if (snap.exists()) {
            snap.forEach(c => {
                const raw = c.val() || {};
                const key = String(c.key || '').trim();
                if (!key) return;
                nextRooms.push({
                    ...raw,
                    roomCategoryId: raw.roomCategoryId || raw.roomNumber || key,
                    roomNumber: raw.roomNumber || raw.roomCategoryId || key,
                    roomType: raw.roomType || `Room ${raw.roomNumber || key}`,
                    basePrice: Number(raw.basePrice ?? raw.price ?? 1500),
                    totalUnits: Math.max(1, Number(raw.totalUnits) || 1),
                    isAvailable: raw.isAvailable !== false
                });
            });
        }
        allRooms = nextRooms;

        // Always update Room Details immediately first so no secondary widget error can hide rooms
        try {
            renderRoomDetails(allRooms, document.getElementById('room-details-container'));
        } catch (err) {
            console.error('renderRoomDetails failed:', err);
        }

        // Re-link any APK bookings missing roomCategoryId once rooms load
        if (allBookings.length > 0 && allRooms.length > 0) {
            try {
                allBookings = allBookings.map(b => normalizeIncomingBooking(b));
            } catch (err) {
                console.warn('Re-link bookings warning:', err);
            }
        }

        const safeRun = (label, fn) => {
            try { fn(); } catch (err) { console.error(`${label} failed:`, err); }
        };
        safeRun('renderMonthlyCalendar', () => renderMonthlyCalendar());
        safeRun('renderDashboardStats', () => renderDashboardStats(allBookings, allRooms));
        safeRun('renderDashboardFeed', () => renderDashboardFeed());
        safeRun('renderChannelManager', () => renderChannelManager());
        safeRun('syncRatesToolsUI', () => syncRatesToolsUI());
        safeRun('populateRoomSelectModal', () => populateRoomSelectModal());
        safeRun('applyReservationFilters', () => applyReservationFilters());
        safeRun('filterGuestLedger', () => filterGuestLedger());
    }, error => {
        console.error('Rooms realtime sync failed:', error);
        setRoomFormStatus(`Could not sync rooms: ${error.message}`, true);
    });

    function normalizeIncomingBooking(val, fallbackKey = '') {
        const matchedRoom = allRooms.find(r =>
            (val.roomCategoryId && (r.roomCategoryId === val.roomCategoryId || r.roomNumber === val.roomCategoryId)) ||
            (val.roomNumber && (r.roomNumber === val.roomNumber || r.roomCategoryId === val.roomNumber)) ||
            (val.roomType && String(r.roomType || '').toLowerCase() === String(val.roomType || '').toLowerCase())
        );
        const resolvedCategoryId = val.roomCategoryId || matchedRoom?.roomCategoryId || val.roomNumber || '';
        const resolvedRoomType = val.roomType || matchedRoom?.roomType || (val.roomNumber ? `Room ${val.roomNumber}` : 'Standard Room');
        const resolvedStatus = String(val.status || 'BOOKED').toUpperCase();
        const checkIn = Number(val.checkInDate) || Date.parse(val.checkInDate || '') || 0;
        const checkOut = Number(val.checkOutDate) || Date.parse(val.checkOutDate || '') || 0;
        const ts = Number(val.timestamp) || Date.parse(val.timestamp || '') || Date.now();
        return {
            ...val,
            id: val.id || fallbackKey,
            roomCategoryId: resolvedCategoryId,
            roomType: resolvedRoomType,
            roomQuantity: Math.max(1, Number(val.roomQuantity) || 1),
            checkInDate: Number.isFinite(checkIn) ? checkIn : 0,
            checkOutDate: Number.isFinite(checkOut) ? checkOut : 0,
            totalAmount: Number(val.totalAmount) || 0,
            advancePaid: Number(val.advancePaid) || 0,
            status: resolvedStatus,
            timestamp: Number.isFinite(ts) ? ts : Date.now()
        };
    }

    // Bookings
    watchRealtime(db.ref(`hotels/${hotelId}/bookings`), snap => {
        allBookings = [];
        if (snap.exists()) {
            snap.forEach(c => {
                const val = c.val();
                if (val && typeof val === 'object') {
                    allBookings.push(normalizeIncomingBooking(val, c.key));
                }
            });
        }

        const safeRun = (label, fn) => {
            try { fn(); } catch (err) { console.error(`Bookings sync step failed (${label}):`, err); }
        };
        safeRun('applyReservationFilters', () => applyReservationFilters());
        safeRun('filterGuestLedger', () => filterGuestLedger());
        safeRun('renderDashboardStats', () => renderDashboardStats(allBookings, allRooms));
        safeRun('renderDashboardFeed', () => renderDashboardFeed());
        safeRun('populateRoomSelectModal', () => populateRoomSelectModal(mbRentManuallyEdited));
        safeRun('calculateBookingTotal', () => calculateBookingTotal());
        safeRun('renderFinanceTab', () => renderFinanceTab());
        safeRun('renderMonthlyCalendar', () => renderMonthlyCalendar());
        safeRun('syncRatesToolsUI', () => syncRatesToolsUI());
        if (activeBookingActionId) safeRun('refreshBookingActionsModal', () => window.refreshBookingActionsModal?.());
    }, error => {
        console.error('Bookings realtime read failed:', error);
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

    // Guest Messages (Inbox)
    watchRealtime(db.ref(`hotels/${hotelId}/messages`), snap => {
        allInboxMessages = [];
        if (snap.exists()) {
            snap.forEach(c => allInboxMessages.push({ ...c.val(), id: c.val().id || c.key }));
        }
        renderInboxPanel();
    });

    // Guest Reviews
    watchRealtime(db.ref(`hotels/${hotelId}/reviews`), snap => {
        allReviews = [];
        if (snap.exists()) {
            snap.forEach(c => allReviews.push({ ...c.val(), id: c.val().id || c.key }));
        }
        allReviews.sort((a, b) => (Number(b.timestamp) || 0) - (Number(a.timestamp) || 0));
        renderReviewsPanel(allReviews);
    });

    // Channel Manager
    watchRealtime(db.ref(`hotels/${hotelId}/channel_manager`), snap => {
        channelManagerConfig = snap.val() || {};
        renderChannelManager();
    });

    // Property Config (Calendar Dates, Rate Plans, Value Adds, Restrictions & Discounts - Synced with Admin APK)
    watchRealtime(db.ref(`hotels/${hotelId}/property_config`), snap => {
        propertyConfigData = snap.val() || {};
        calendarDatesConfig = propertyConfigData.calendarDates || {};
        renderMonthlyCalendar();
        syncRatesToolsUI();
        renderSettingsSection();
        renderFinanceSettingsSection();
        populateRoomSelectModal(mbRentManuallyEdited);
        calculateBookingTotal();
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
    if (!user || user.uid !== hotelSetupUserId) {
        setRoomAmenitiesStatus('Your sign-in session expired. Please sign in again.', true);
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
    if (!user || user.uid !== hotelSetupUserId) {
        setPropertyPhotoStatus('Your sign-in session expired. Please sign in again.', true);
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
    allReviews = [];
    allInboxMessages = [];
    channelManagerConfig = {};
    propertyConfigData = {};
    calendarDatesConfig = {};
    renderDashboardStats(allBookings, allRooms);
    renderRoomDetails(allRooms, document.getElementById('room-details-container'));
    renderDashboardFeed();
    renderNotificationsPanel(allNotifications);
    renderReviewsPanel(allReviews);
    renderFinanceTab();
    renderChannelManager();
    renderAgentsTab();
    renderMonthlyCalendar();
    syncRatesToolsUI();
    renderReservationsTable(document.getElementById('reservations-table-body'), allBookings);
    renderGuestLedger(allBookings);
}

const DEFAULT_RATE_PLANS = [
    { id: 'standard', name: 'Standard Rate', discountPct: 0, minNights: 1, refundable: true, isActive: true, isDefault: true },
    { id: 'non_refundable', name: 'Non-refundable Rate', discountPct: 10, minNights: 1, refundable: false, isActive: true },
    { id: 'early_booker', name: 'Early Booker Rate Plan (15+ days)', discountPct: 10, minNights: 1, refundable: true, isActive: true },
    { id: 'weekly_stay', name: 'Weekly Stay Rate (7+ nights)', discountPct: 15, minNights: 7, refundable: true, isActive: false }
];

const DEFAULT_VALUE_ADDS = [
    { id: 'wifi_welcome', title: 'Complimentary Wi-Fi & Welcome Drink', description: 'Included for all guests', price: 0, isActive: true },
    { id: 'breakfast', title: 'Breakfast Included', description: 'Daily breakfast per guest', price: 250, isActive: false },
    { id: 'early_checkin', title: 'Early Check-in / Late Check-out', description: 'Subject to room availability', price: 500, isActive: false }
];

const DEFAULT_AGENTS = [
    { id: 'ag_direct', name: 'Direct / Walk-in', category: 'Direct / Walk-in', phone: '—', email: '—', commission: '0%', isActive: true, isDefault: true },
    { id: 'ag_website', name: 'Website', category: 'Direct / Walk-in', phone: '—', email: '—', commission: '0%', isActive: true, isDefault: true },
    { id: 'ag_booking', name: 'Booking.com', category: 'OTA', phone: '1800-123-4567', email: 'support@booking.com', commission: '15%', isActive: true },
    { id: 'ag_agoda', name: 'Agoda', category: 'OTA', phone: '1800-987-6543', email: 'partner@agoda.com', commission: '15%', isActive: true },
    { id: 'ag_mmt', name: 'MakeMyTrip', category: 'OTA', phone: '+91 124 4628747', email: 'hotels@makemytrip.com', commission: '18%', isActive: true },
    { id: 'ag_goibibo', name: 'Goibibo', category: 'OTA', phone: '+91 124 6280400', email: 'partners@goibibo.com', commission: '18%', isActive: true },
    { id: 'ag_expedia', name: 'Expedia', category: 'OTA', phone: '1800-108-3600', email: 'lodging@expedia.com', commission: '15%', isActive: true }
];

function configToArray(raw, fallback) {
    if (Array.isArray(raw) && raw.length > 0) return raw.filter(Boolean);
    if (raw && typeof raw === 'object') {
        const list = Object.values(raw).filter(Boolean);
        if (list.length > 0) return list;
    }
    return fallback.map(item => ({ ...item }));
}

function getActiveAgentsList() {
    return configToArray(propertyConfigData?.agents, DEFAULT_AGENTS);
}

function renderAgentsTab() {
    const tableBody = document.getElementById('agents-table-body');
    const totalCountEl = document.getElementById('agents-total-count');
    const otaCountEl = document.getElementById('agents-ota-count');
    const bookingsCountEl = document.getElementById('agents-bookings-count');
    const commissionTotalEl = document.getElementById('agents-commission-total');

    if (!tableBody) return;

    const agents = getActiveAgentsList();
    const searchQuery = (document.getElementById('agent-search-input')?.value || '').toLowerCase().trim();

    const filteredAgents = searchQuery
        ? agents.filter(a => (a.name || '').toLowerCase().includes(searchQuery) || (a.phone || '').toLowerCase().includes(searchQuery))
        : agents;

    let totalAgentBookings = 0;
    let totalCommissionAmount = 0;
    let otaCount = 0;

    agents.forEach(a => {
        if (a.category === 'OTA' && a.isActive !== false) otaCount++;
    });

    const rows = filteredAgents.map((agent, idx) => {
        const agentBookings = (allBookings || []).filter(b => {
            const agentName = (b.bookingSource || b.bookingAgent || '').toLowerCase();
            const targetName = (agent.name || '').toLowerCase();
            return agentName.includes(targetName) || targetName.includes(agentName);
        });

        const bookingsCount = agentBookings.length;
        const totalRevenue = agentBookings.reduce((sum, b) => sum + (Number(b.totalAmount) || 0), 0);
        totalAgentBookings += bookingsCount;

        let commVal = 0;
        const commStr = String(agent.commission || '0');
        if (commStr.includes('%')) {
            const pct = Number(commStr.replace('%', '')) || 0;
            commVal = (totalRevenue * pct) / 100;
        } else {
            const fixed = Number(commStr.replace('₹', '').replace(',', '')) || 0;
            commVal = fixed * bookingsCount;
        }
        totalCommissionAmount += commVal;

        const isDefault = agent.isDefault === true || idx <= 1;

        return `
            <tr>
                <td><strong>${agent.name || 'Unnamed Agent'}</strong></td>
                <td><span class="badge" style="background:#f1f5f9; color:#334155; padding:3px 10px; border-radius:12px; font-weight:600; font-size:0.75rem;">${agent.category || 'Travel Agent'}</span></td>
                <td>${agent.phone || '—'}</td>
                <td><strong style="color:#2563eb;">${agent.commission || '0%'}</strong></td>
                <td><strong>${bookingsCount}</strong> booking(s)</td>
                <td>₹ ${totalRevenue.toLocaleString('en-IN')}</td>
                <td>
                    <span class="badge" style="background:${agent.isActive !== false ? '#dcfce7' : '#f3f4f6'}; color:${agent.isActive !== false ? '#166534' : '#6b7280'}; padding:3px 10px; border-radius:12px; font-weight:700; font-size:0.75rem;">
                        ${agent.isActive !== false ? 'Active' : 'Inactive'}
                    </span>
                </td>
                <td>
                    ${isDefault ? '<span style="color:#94a3b8; font-size:0.75rem;">System Channel</span>' : `
                        <button type="button" class="btn btn-outline btn-sm" style="color:#dc2626; border-color:#fca5a5; padding:2px 8px; font-size:0.75rem;" onclick="removeAgentPartner(${idx})">Remove</button>
                    `}
                </td>
            </tr>
        `;
    });

    tableBody.innerHTML = rows.length > 0 ? rows.join('') : `<tr><td colspan="8" class="ledger-empty-state">No matching agents found.</td></tr>`;

    if (totalCountEl) totalCountEl.textContent = String(agents.length);
    if (otaCountEl) otaCountEl.textContent = String(otaCount);
    if (bookingsCountEl) bookingsCountEl.textContent = String(totalAgentBookings);
    if (commissionTotalEl) commissionTotalEl.textContent = `₹ ${Math.round(totalCommissionAmount).toLocaleString('en-IN')}`;
}

function getActiveRatePlansList() {
    let list = configToArray(propertyConfigData?.ratePlans, DEFAULT_RATE_PLANS);
    const stdIdx = list.findIndex(p => p && (p.id === 'standard' || p.isDefault === true || (p.name && p.name.toLowerCase().includes('standard'))));
    if (stdIdx === -1) {
        list.unshift({ id: 'standard', name: 'Standard Rate', discountPct: 0, minNights: 1, refundable: true, isActive: true, isDefault: true });
    } else if (stdIdx > 0) {
        const [std] = list.splice(stdIdx, 1);
        std.isDefault = true;
        std.isActive = true;
        std.discountPct = 0;
        list.unshift(std);
    } else {
        list[0].isDefault = true;
        list[0].isActive = true;
        list[0].discountPct = 0;
    }
    return list;
}

function getActiveValueAddsList() {
    return configToArray(propertyConfigData?.valueAdds, DEFAULT_VALUE_ADDS);
}

function renderRatePlansEditor() {
    const container = document.getElementById('rate-plans-list');
    if (!container) return;
    const plans = getActiveRatePlansList();
    container.replaceChildren();

    plans.forEach((plan, idx) => {
        const isStandard = (idx === 0 || plan.id === 'standard' || plan.isDefault === true);
        const card = document.createElement('div');
        card.className = 'rates-plan-item';
        if (isStandard) {
            card.style.border = '1.5px solid rgba(14, 165, 233, 0.4)';
            card.style.background = 'rgba(240, 249, 255, 0.85)';
        }

        const head = document.createElement('div');
        head.className = 'rates-plan-item-head';

        const titleBox = document.createElement('div');
        titleBox.style.cssText = 'display:flex;align-items:center;gap:8px;';
        const title = document.createElement('strong');
        title.textContent = plan.name || `Plan ${idx + 1}`;
        titleBox.appendChild(title);

        if (isStandard) {
            const badge = document.createElement('span');
            badge.style.cssText = 'background:#0284c7;color:#ffffff;padding:2px 8px;border-radius:12px;font-size:0.7rem;font-weight:700;';
            badge.textContent = 'Default Plan';
            titleBox.appendChild(badge);
        }

        const toggleLabel = document.createElement('label');
        toggleLabel.style.cssText = 'display:inline-flex;align-items:center;gap:6px;font-size:0.78rem;font-weight:700;cursor:pointer;';
        const chk = document.createElement('input');
        chk.type = 'checkbox';
        chk.checked = isStandard ? true : plan.isActive !== false;
        if (isStandard) chk.disabled = true;
        chk.dataset.rpActiveIdx = String(idx);
        toggleLabel.append(chk, document.createTextNode('Active'));

        head.append(titleBox, toggleLabel);

        const meta = document.createElement('div');
        meta.className = 'rates-plan-item-meta';
        meta.textContent = isStandard
            ? 'Flexible cancellation • Base Rate (0% Discount)'
            : `${plan.refundable === false ? 'Non-refundable' : 'Flexible cancellation'} • Min ${Number(plan.minNights) || 1} night(s)`;

        const discRow = document.createElement('div');
        discRow.className = 'form-group';
        discRow.style.marginBottom = '0';
        const lbl = document.createElement('label');
        lbl.textContent = 'Discount vs Standard (%)';
        const inp = document.createElement('input');
        inp.type = 'number';
        inp.min = '0';
        inp.max = '80';
        inp.className = 'form-input-text';
        inp.value = String(isStandard ? 0 : (Number(plan.discountPct) || 0));
        if (isStandard) inp.disabled = true;
        inp.dataset.rpDiscountIdx = String(idx);
        discRow.append(lbl, inp);

        card.append(head, meta, discRow);

        if (!isStandard) {
            const footer = document.createElement('div');
            footer.style.cssText = 'display:flex;justify-content:flex-end;margin-top:6px;';
            const removeBtn = document.createElement('button');
            removeBtn.type = 'button';
            removeBtn.className = 'btn btn-outline btn-sm';
            removeBtn.style.cssText = 'color:#dc2626;border-color:#fca5a5;font-size:0.75rem;padding:2px 10px;';
            removeBtn.textContent = 'Remove';
            removeBtn.onclick = () => window.removeRatePlanItem(idx);
            footer.appendChild(removeBtn);
            card.appendChild(footer);
        }

        container.appendChild(card);
    });
}

function renderValueAddsEditor() {
    const container = document.getElementById('value-adds-list');
    if (!container) return;
    const items = getActiveValueAddsList();
    container.replaceChildren();

    items.forEach((item, idx) => {
        const card = document.createElement('div');
        card.className = 'rates-plan-item';

        const head = document.createElement('div');
        head.className = 'rates-plan-item-head';
        const title = document.createElement('strong');
        title.textContent = item.title || 'Perk';
        const toggleLabel = document.createElement('label');
        toggleLabel.style.cssText = 'display:inline-flex;align-items:center;gap:6px;font-size:0.78rem;font-weight:700;cursor:pointer;';
        const chk = document.createElement('input');
        chk.type = 'checkbox';
        chk.checked = item.isActive === true;
        chk.dataset.vaActiveIdx = String(idx);
        toggleLabel.append(chk, document.createTextNode('Enabled'));
        head.append(title, toggleLabel);

        const meta = document.createElement('div');
        meta.className = 'rates-plan-item-meta';
        const priceNum = Number(item.price) || 0;
        meta.textContent = priceNum <= 0 ? 'Complimentary (₹0)' : `Add-on price: ₹${priceNum.toLocaleString('en-IN')}`;

        const footer = document.createElement('div');
        footer.style.cssText = 'display:flex;justify-content:flex-end;';
        const removeBtn = document.createElement('button');
        removeBtn.type = 'button';
        removeBtn.className = 'btn btn-outline btn-sm';
        removeBtn.textContent = 'Remove';
        removeBtn.onclick = () => window.removeValueAddItem(idx);
        footer.appendChild(removeBtn);

        card.append(head, meta, footer);
        container.appendChild(card);
    });
}

function renderAvailabilityPlannerTable() {
    const headEl = document.getElementById('avail-planner-head');
    const bodyEl = document.getElementById('avail-planner-body');
    if (!headEl || !bodyEl) return;

    const today = new Date();
    today.setHours(0, 0, 0, 0);
    const days = [];
    for (let i = 0; i < 14; i++) {
        const d = new Date(today.getFullYear(), today.getMonth(), today.getDate() + i);
        const nextD = new Date(today.getFullYear(), today.getMonth(), today.getDate() + i + 1);
        days.push({
            key: formatDateKeyLocal(d),
            nextKey: formatDateKeyLocal(nextD),
            label: d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short' })
        });
    }

    const headRow = document.createElement('tr');
    const roomTh = document.createElement('th');
    roomTh.textContent = 'Room Category';
    headRow.appendChild(roomTh);
    days.forEach(day => {
        const th = document.createElement('th');
        th.textContent = day.label;
        headRow.appendChild(th);
    });
    headEl.replaceChildren(headRow);

    bodyEl.replaceChildren();
    if (!allRooms || allRooms.length === 0) {
        const emptyRow = document.createElement('tr');
        const td = document.createElement('td');
        td.colSpan = days.length + 1;
        td.className = 'ledger-empty-state';
        td.textContent = 'No room categories configured yet.';
        emptyRow.appendChild(td);
        bodyEl.appendChild(emptyRow);
        return;
    }

    allRooms.forEach(room => {
        const tr = document.createElement('tr');
        const nameTd = document.createElement('td');
        const strong = document.createElement('strong');
        strong.textContent = room.roomType || 'Standard Room';
        nameTd.appendChild(strong);
        tr.appendChild(nameTd);

        const totalUnits = Math.max(1, Number(room.totalUnits) || 1);
        const catId = String(room.roomCategoryId || room.roomNumber || '');
        days.forEach(day => {
            const cfg = calendarDatesConfig?.[day.key] || {};
            const dayClosed = cfg.isOpen === false || cfg.closedRooms?.[catId] === true;
            const startMs = parseDateKeyLocal(day.key)?.getTime() || 0;
            const endMs = parseDateKeyLocal(day.nextKey)?.getTime() || 0;
            const available = dayClosed
                ? 0
                : Math.max(0, getRoomAvailableUnits(room, allBookings, startMs, endMs));
            const td = document.createElement('td');
            const badge = document.createElement('span');
            badge.className = `ledger-status ${dayClosed || available === 0 ? 'ledger-status-cancelled' : 'ledger-status-confirmed'}`;
            badge.textContent = dayClosed ? 'Closed' : `${available}/${totalUnits}`;
            td.appendChild(badge);
            tr.appendChild(td);
        });
        bodyEl.appendChild(tr);
    });
}

function syncRatesToolsUI() {
    const today = new Date();
    const weekOut = new Date(today.getFullYear(), today.getMonth(), today.getDate() + 7);
    const nextMonthStart = new Date(today.getFullYear(), today.getMonth() + 1, 1);
    const nextMonthWeek = new Date(today.getFullYear(), today.getMonth() + 1, 8);
    const todayKey = formatDateKeyLocal(today);
    const weekKey = formatDateKeyLocal(weekOut);

    const setDefaultVal = (id, val) => {
        const el = document.getElementById(id);
        if (el && !el.value) el.value = val;
    };
    setDefaultVal('ocr-start-date', todayKey);
    setDefaultVal('ocr-end-date', weekKey);
    setDefaultVal('cr-source-start', todayKey);
    setDefaultVal('cr-source-end', weekKey);
    setDefaultVal('cr-target-start', formatDateKeyLocal(nextMonthStart));
    setDefaultVal('cr-target-end', formatDateKeyLocal(nextMonthWeek));

    const ocrRoomSel = document.getElementById('ocr-room-select');
    if (ocrRoomSel) {
        const prev = ocrRoomSel.value || 'ALL';
        ocrRoomSel.replaceChildren(new Option('All rooms', 'ALL'));
        (allRooms || []).forEach(r => {
            const val = String(r.roomCategoryId || r.roomType || '');
            if (val) ocrRoomSel.appendChild(new Option(r.roomType || val, val));
        });
        ocrRoomSel.value = [...ocrRoomSel.options].some(o => o.value === prev) ? prev : 'ALL';
    }

    const drr = propertyConfigData?.dynamicRestrictions || {};
    const assignInput = (id, val) => {
        const el = document.getElementById(id);
        if (el && document.activeElement !== el) el.value = String(val);
    };
    const assignCheck = (id, val) => {
        const el = document.getElementById(id);
        if (el && document.activeElement !== el) el.checked = Boolean(val);
    };

    assignInput('drr-min-stay', drr.minStay ?? 1);
    assignInput('drr-max-stay', drr.maxStay ?? 30);
    assignInput('drr-cutoff-hours', drr.cutoffHours ?? 2);
    assignInput('drr-lead-days', drr.leadDays ?? 0);
    assignCheck('drr-closed-arrival', drr.closedToArrival === true);
    assignCheck('drr-auto-close', drr.autoCloseOnZero !== false);

    const ppg = propertyConfigData?.guestPricing || {};
    assignInput('ppg-two-guests', ppg.twoGuestsPct ?? 25);
    assignInput('ppg-three-guests', ppg.threeGuestsPct ?? 50);
    assignInput('ppg-four-guests', ppg.fourGuestsPct ?? 75);
    assignInput('ppg-extra-bed', ppg.extraAdultFee ?? 500);

    const ctr = propertyConfigData?.countryRates || {};
    assignInput('ctr-market', ctr.market || 'IN');
    assignInput('ctr-discount', ctr.discountPct ?? 10);
    assignCheck('ctr-enabled', ctr.enabled === true);

    const mob = propertyConfigData?.mobileRates || {};
    assignInput('mob-discount', mob.discountPct ?? 10);
    assignInput('mob-min-nights', mob.minNights ?? 1);
    assignCheck('mob-enabled', mob.enabled !== false);

    const pol = propertyConfigData?.propertyPolicies || {};
    assignInput('ch-free-age', pol.minChildAge ?? 6);
    assignInput('ch-paid-percent', pol.childRatePercent ?? 50);
    assignCheck('ch-allow-children', pol.allowChildren !== false);

    renderRatePlansEditor();
    renderValueAddsEditor();
    renderAvailabilityPlannerTable();
    ratesAvailabilityController?.refreshActiveTool(activeRatesTool);
}

async function savePropertyConfigNode(nodeName, payload, statusElId, successMsg) {
    const statusEl = document.getElementById(statusElId);
    if (statusEl) statusEl.textContent = 'Saving…';
    try {
        await db.ref(`hotels/${getHotelId()}/property_config/${nodeName}`).set(payload);
        if (statusEl) statusEl.textContent = successMsg;
    } catch (err) {
        if (statusEl) statusEl.textContent = `Save failed: ${err.message}`;
    }
}

function combineDateAndTimeLocal(dateStr, hhmm = '13:00') {
    if (!dateStr) return NaN;
    const parts = String(dateStr).split('-').map(Number);
    const tParts = String(hhmm || '13:00').split(':').map(Number);
    if (parts.length !== 3 || parts.some(n => !Number.isFinite(n))) return Date.parse(dateStr);
    const hh = Number.isFinite(tParts[0]) ? tParts[0] : 13;
    const mm = Number.isFinite(tParts[1]) ? tParts[1] : 0;
    return new Date(parts[0], parts[1] - 1, parts[2], hh, mm, 0, 0).getTime();
}

function getManualStayRange() {
    const ciVal = document.getElementById('mb-check-in')?.value || '';
    const coVal = document.getElementById('mb-check-out')?.value || '';
    const ciTime = document.getElementById('mb-check-in-time')?.value || '13:00';
    const coTime = document.getElementById('mb-check-out-time')?.value || '11:00';
    const checkInTime = combineDateAndTimeLocal(ciVal, ciTime);
    const checkOutTime = combineDateAndTimeLocal(coVal, coTime);
    return Number.isFinite(checkInTime) && Number.isFinite(checkOutTime) && checkOutTime > checkInTime
        ? { checkInTime, checkOutTime }
        : null;
}

function splitPhoneCountryCode(phoneStr) {
    const raw = String(phoneStr || '').trim();
    const select = document.getElementById('mb-country-code');
    const codes = select
        ? [...select.options].map(o => o.value).filter(Boolean).sort((a, b) => b.length - a.length)
        : ['+91'];
    if (raw.startsWith('+')) {
        for (const code of codes) {
            if (raw.startsWith(code)) {
                return { code, number: raw.slice(code.length).trim() };
            }
        }
    }
    return { code: '+91', number: raw };
}

function setManualBookingModeUI(booking = null) {
    const eyebrowEl = document.getElementById('mb-form-eyebrow');
    const titleEl = document.getElementById('mb-form-title');
    const subtitleEl = document.getElementById('mb-form-subtitle');
    const topBtn = document.getElementById('mb-confirm-booking-top');
    const bottomBtn = document.getElementById('mb-confirm-booking');

    if (booking) {
        const bkLabel = booking.bookingNumber || (booking.id ? String(booking.id).slice(-8) : '');
        if (eyebrowEl) eyebrowEl.textContent = 'EDIT RESERVATION';
        if (titleEl) titleEl.textContent = bkLabel ? `Edit Booking · BK# ${bkLabel}` : 'Edit Booking';
        if (subtitleEl) subtitleEl.textContent = 'Update stay dates, times, guest details, agent commission, or payment breakdown.';
        if (topBtn) topBtn.textContent = 'Save Changes';
        if (bottomBtn) bottomBtn.textContent = 'Save Changes';
        if (mbDateRangePicker) mbDateRangePicker.set('minDate', null);
    } else {
        if (eyebrowEl) eyebrowEl.textContent = 'RESERVATION CREATION';
        if (titleEl) titleEl.textContent = 'New Booking';
        if (subtitleEl) subtitleEl.textContent = 'Enter stay details, guest info, agent commission, and payment breakdown.';
        if (topBtn) topBtn.textContent = 'Confirm Booking';
        if (bottomBtn) bottomBtn.textContent = 'Confirm Booking';
        if (mbDateRangePicker) mbDateRangePicker.set('minDate', 'today');
    }
}

const DEFAULT_PORTAL_SETTINGS = {
    defaultCheckInTime: '13:00',
    defaultCheckOutTime: '11:00',
    defaultCountryCode: '+91',
    defaultBookingSource: 'Direct / Walk-in',
    notifyNewBookings: true,
    notifyCancellations: true
};

function getPortalSettings() {
    const saved = propertyConfigData?.portalSettings || {};
    return {
        defaultCheckInTime: /^\d{2}:\d{2}$/.test(saved.defaultCheckInTime || '') ? saved.defaultCheckInTime : DEFAULT_PORTAL_SETTINGS.defaultCheckInTime,
        defaultCheckOutTime: /^\d{2}:\d{2}$/.test(saved.defaultCheckOutTime || '') ? saved.defaultCheckOutTime : DEFAULT_PORTAL_SETTINGS.defaultCheckOutTime,
        defaultCountryCode: saved.defaultCountryCode || DEFAULT_PORTAL_SETTINGS.defaultCountryCode,
        defaultBookingSource: saved.defaultBookingSource || DEFAULT_PORTAL_SETTINGS.defaultBookingSource,
        notifyNewBookings: saved.notifyNewBookings !== false,
        notifyCancellations: saved.notifyCancellations !== false
    };
}

function renderProfileSection() {
    const user = auth.currentUser;
    const hotelId = getHotelId();
    const resolvedName = user ? resolveLoginName(user, currentAdminProfile, hotelSetupDetails) : 'Admin';
    const resolvedEmail = user ? getVisibleAdminEmail(user, currentAdminProfile) : '—';
    const phone = currentAdminProfile?.phone || hotelSetupDetails?.phone || '';
    const propertyName = hotelSetupDetails?.hotelName || 'Not set';

    const setVal = (id, val) => {
        const el = document.getElementById(id);
        if (el) el.value = val;
    };
    const setText = (id, val) => {
        const el = document.getElementById(id);
        if (el) el.textContent = val;
    };

    setText('pf-summary-name', resolvedName);
    setText('pf-summary-email', resolvedEmail);
    setText('pf-summary-hotel-id', `ID: ${hotelId || '—'}`);
    setVal('pf-display-name', resolvedName === 'Admin' ? '' : resolvedName);
    setVal('pf-phone', phone);
    setVal('pf-email', resolvedEmail);
    setVal('pf-hotel-id', hotelId || '—');
    setVal('pf-property-name', propertyName);
    updateProfileMenu(user);
}

function renderSettingsSection() {
    const settings = getPortalSettings();
    const setVal = (id, val) => {
        const el = document.getElementById(id);
        if (el) el.value = val;
    };
    setVal('set-default-checkin', settings.defaultCheckInTime);
    setVal('set-default-checkout', settings.defaultCheckOutTime);
    setVal('set-default-country-code', settings.defaultCountryCode);
    setVal('set-default-booking-source', settings.defaultBookingSource);

    const nb = document.getElementById('set-notif-bookings');
    const nc = document.getElementById('set-notif-cancels');
    if (nb) nb.checked = settings.notifyNewBookings;
    if (nc) nc.checked = settings.notifyCancellations;

    const nbTabHidden = document.getElementById('tab-new-booking')?.classList.contains('hidden');
    if (nbTabHidden && !editingBookingId) {
        setVal('mb-check-in-time', settings.defaultCheckInTime);
        setVal('mb-check-out-time', settings.defaultCheckOutTime);
        setVal('mb-country-code', settings.defaultCountryCode);
        setVal('mb-booking-source', settings.defaultBookingSource);
    }
}

function getFinanceSettings() {
    const saved = propertyConfigData?.financeSettings || {};
    return {
        accountHolder: String(saved.accountHolder || '').trim(),
        bankName: String(saved.bankName || '').trim(),
        accountNumber: String(saved.accountNumber || '').trim(),
        ifscCode: String(saved.ifscCode || '').trim().toUpperCase(),
        branchName: String(saved.branchName || '').trim(),
        accountType: saved.accountType === 'Savings' ? 'Savings' : 'Current',
        upiId: String(saved.upiId || '').trim(),
        upiName: String(saved.upiName || '').trim(),
        customQrDataUrl: String(saved.customQrDataUrl || ''),
        showOnInvoice: saved.showOnInvoice !== false
    };
}

function buildUpiPayUri(upiId, payeeName = '', amount = 0) {
    const pa = String(upiId || '').trim();
    if (!pa) return '';
    const pn = String(payeeName || hotelSetupDetails?.hotelName || 'StayDesk Property').trim();
    let uri = `upi://pay?pa=${encodeURIComponent(pa)}&pn=${encodeURIComponent(pn)}&cu=INR`;
    const numAmt = Number(amount);
    if (Number.isFinite(numAmt) && numAmt > 0) {
        uri += `&am=${numAmt.toFixed(2)}`;
    }
    return uri;
}

function generateQrDataUrl(text) {
    if (!text || typeof window.qrcode !== 'function') return '';
    try {
        const qr = window.qrcode(0, 'M');
        qr.addData(text);
        qr.make();
        return qr.createDataURL(6, 2);
    } catch (err) {
        console.warn('UPI QR generate error:', err);
        return '';
    }
}

function updateFinanceQrPreview() {
    const box = document.getElementById('fs-qr-preview');
    const payeeEl = document.getElementById('fs-qr-payee-label');
    const idEl = document.getElementById('fs-qr-id-label');
    const badgeEl = document.getElementById('fs-qr-source-badge');
    const removeBtn = document.getElementById('fs-qr-remove-btn');
    const downloadBtn = document.getElementById('fs-qr-download-btn');
    if (!box) return;

    const saved = getFinanceSettings();
    const upiId = (document.getElementById('fs-upi-id')?.value ?? saved.upiId).trim();
    const upiName = (document.getElementById('fs-upi-name')?.value ?? saved.upiName).trim()
        || (document.getElementById('fs-account-holder')?.value ?? saved.accountHolder).trim()
        || hotelSetupDetails?.hotelName
        || 'StayDesk Property';
    const activeCustomQr = financeCustomQrDirty ? (financeCustomQrDraft || '') : saved.customQrDataUrl;

    box.replaceChildren();
    let dataUrl = '';
    if (activeCustomQr) {
        dataUrl = activeCustomQr;
        if (badgeEl) badgeEl.textContent = financeCustomQrDirty ? 'Custom QR (unsaved)' : 'Custom Uploaded QR';
        if (removeBtn) removeBtn.classList.remove('hidden');
    } else if (upiId) {
        dataUrl = generateQrDataUrl(buildUpiPayUri(upiId, upiName));
        if (badgeEl) badgeEl.textContent = 'Auto-generated from UPI ID';
        if (removeBtn) removeBtn.classList.add('hidden');
    } else {
        if (badgeEl) badgeEl.textContent = 'Not set';
        if (removeBtn) removeBtn.classList.add('hidden');
    }

    financeLastQrDataUrl = dataUrl;
    if (dataUrl) {
        const img = document.createElement('img');
        img.src = dataUrl;
        img.alt = 'UPI QR Code';
        box.appendChild(img);
        if (downloadBtn) downloadBtn.classList.remove('hidden');
    } else {
        const empty = document.createElement('div');
        empty.className = 'fs-qr-empty';
        empty.textContent = 'Enter a UPI ID or upload your QR image';
        box.appendChild(empty);
        if (downloadBtn) downloadBtn.classList.add('hidden');
    }

    if (payeeEl) payeeEl.textContent = (activeCustomQr || upiId) ? upiName : 'No UPI QR configured';
    if (idEl) idEl.textContent = upiId || (activeCustomQr ? 'Custom QR image uploaded' : '—');
}

function renderFinanceSettingsSection() {
    const fs = getFinanceSettings();
    const setVal = (id, val) => {
        const el = document.getElementById(id);
        if (el) el.value = val;
    };
    setVal('fs-account-holder', fs.accountHolder);
    setVal('fs-bank-name', fs.bankName);
    setVal('fs-account-number', fs.accountNumber);
    setVal('fs-ifsc-code', fs.ifscCode);
    setVal('fs-branch-name', fs.branchName);
    setVal('fs-account-type', fs.accountType);
    setVal('fs-upi-id', fs.upiId);
    setVal('fs-upi-name', fs.upiName);
    const showEl = document.getElementById('fs-show-on-invoice');
    if (showEl) showEl.checked = fs.showOnInvoice;
    if (!financeCustomQrDirty) {
        financeCustomQrDraft = fs.customQrDataUrl || null;
    }
    updateFinanceQrPreview();
}

function resetManualBookingForm() {
    const settings = getPortalSettings();
    const setVal = (id, val) => {
        const el = document.getElementById(id);
        if (el) el.value = val;
    };
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    const tomorrow = new Date(today.getFullYear(), today.getMonth(), today.getDate() + 1);
    const ciKey = formatDateKeyLocal(today);
    const coKey = formatDateKeyLocal(tomorrow);
    setVal('mb-check-in', ciKey);
    setVal('mb-check-out', coKey);
    if (mbDateRangePicker) {
        mbDateRangePicker.setDate([today, tomorrow], false);
    } else {
        setVal('mb-date-range', `${ciKey} to ${coKey}`);
    }
    setVal('mb-guest-name', '');
    setVal('mb-country-code', settings.defaultCountryCode);
    setVal('mb-guest-contact', '');
    setVal('mb-id-number', '');
    setVal('mb-booking-source', settings.defaultBookingSource);
    setVal('mb-discount', '0');
    setVal('mb-advance', '0');
    setVal('mb-remaining', '0');
    setVal('mb-commission', '0%');
    setVal('mb-check-in-time', settings.defaultCheckInTime);
    setVal('mb-check-out-time', settings.defaultCheckOutTime);
    const fullPay = document.getElementById('mb-full-pay');
    if (fullPay) fullPay.checked = false;
    mbRentManuallyEdited = false;
    const topBtn = document.getElementById('mb-confirm-booking-top');
    const bottomBtn = document.getElementById('mb-confirm-booking');
    if (topBtn) topBtn.disabled = false;
    if (bottomBtn) bottomBtn.disabled = false;
}

function getRoomCategoryId(room) {
    return String(room.roomCategoryId || room.roomNumber || '');
}

function getEffectiveRoomCalendarRate(room, stayRange = null, adults = 1) {
    const roomKey = getRoomCategoryId(room);
    const rawFallback = room.basePrice ?? room.price;
    const fallbackNum = Number(rawFallback);
    const hasFallback = rawFallback !== undefined && rawFallback !== null && rawFallback !== '' &&
        Number.isFinite(fallbackNum) && fallbackNum >= 0;

    // Build stay dates list (checkIn inclusive -> checkOut exclusive)
    const dates = [];
    if (stayRange && stayRange.checkOutTime > stayRange.checkInTime) {
        const ciDate = new Date(stayRange.checkInTime);
        ciDate.setHours(0, 0, 0, 0);
        const coDate = new Date(stayRange.checkOutTime);
        coDate.setHours(0, 0, 0, 0);
        const iter = new Date(ciDate.getTime());
        let guard = 0;
        while (iter.getTime() < coDate.getTime() && guard < 365) {
            dates.push(formatDateKeyLocal(iter));
            iter.setDate(iter.getDate() + 1);
            guard++;
        }
    }
    if (dates.length === 0) {
        dates.push(formatDateKeyLocal(new Date()));
    }

    // Read Pricing per Guest rule for Standard rate of this room (optional adjustment)
    const gpRule = propertyConfigData?.guestPricing?.byRoomRate?.[roomKey]?.['standard'];
    const applyGuestPricing = (base) => {
        if (!gpRule || !Number.isFinite(base)) return base;
        const baseOcc = Math.max(1, Number(gpRule.baseOccupancy) || 1);
        const guestCount = Math.max(1, Number(adults) || 1);
        if (guestCount <= baseOcc) return base;
        const tier = gpRule.tiers?.[guestCount];
        if (!tier || tier.enabled === false) return base;
        const val = Number(tier.value) || 0;
        return tier.unit === '₹' ? base + val : base * (1 + val / 100);
    };

    let sumPrice = 0;
    let validNights = 0;
    let isClosedAnyNight = false;
    let minConfiguredLimit = null;

    dates.forEach(dateKey => {
        const cfg = calendarDatesConfig?.[dateKey] || {};
        if (cfg.isOpen === false || cfg.closedRooms?.[roomKey] === true) {
            isClosedAnyNight = true;
        }
        const limitRaw = cfg.roomsToSellByRoom?.[roomKey] ?? cfg.roomsToSell;
        if (limitRaw !== undefined && limitRaw !== null && limitRaw !== '' && Number.isFinite(Number(limitRaw))) {
            const lim = Math.max(0, Number(limitRaw));
            minConfiguredLimit = minConfiguredLimit === null ? lim : Math.min(minConfiguredLimit, lim);
        }

        const calPriceCandidates = [
            cfg.ratePlanPricesByRoom?.[roomKey]?.['standard'],
            cfg.ratePlanPrices?.['Standard Rate'],
            cfg.ratePlanPrices?.['Standard rate'],
            cfg.basePrice
        ];
        const foundCalPrice = calPriceCandidates.find(v => v !== undefined && v !== null && v !== '' && Number(v) > 0);
        const nightlyBase = foundCalPrice !== undefined ? Number(foundCalPrice) : (hasFallback ? fallbackNum : NaN);
        if (Number.isFinite(nightlyBase) && nightlyBase >= 0) {
            sumPrice += applyGuestPricing(nightlyBase);
            validNights++;
        }
    });

    const avgPrice = validNights > 0
        ? Math.round((sumPrice / validNights) * 100) / 100
        : (hasFallback ? fallbackNum : null);

    return {
        price: avgPrice,
        hasPrice: avgPrice !== null && Number.isFinite(avgPrice) && avgPrice >= 0,
        isClosedAnyNight,
        minConfiguredLimit,
        nightsChecked: dates.length
    };
}

function populateRoomSelectModal(preserveManualRent = false) {
    const select = document.getElementById('mb-room-type');
    if (!select) return;

    const selectedCategoryId = select.value;
    const stay = getManualStayRange();
    const adults = Number(document.getElementById('mb-adults')?.value) || 1;
    select.replaceChildren(new Option('Select room category', ''));

    const editingRecord = editingBookingId ? allBookings.find(b => b.id === editingBookingId) : null;
    const editingIsInactive = editingRecord ? isBookingInactive(editingRecord) : false;
    const bookingsForAvailability = editingBookingId
        ? allBookings.filter(b => b.id !== editingBookingId)
        : allBookings;

    allRooms.forEach(r => {
        const categoryId = getRoomCategoryId(r);
        const name = r.roomType || 'Standard Room';
        const effective = getEffectiveRoomCalendarRate(r, stay, adults);
        const totalUnits = Math.max(0, Number(r.totalUnits) || 1);
        const baseAvail = stay
            ? getRoomAvailableUnits(r, bookingsForAvailability, stay.checkInTime, stay.checkOutTime)
            : totalUnits;
        const limitUnits = effective.minConfiguredLimit !== null ? Math.min(totalUnits, effective.minConfiguredLimit) : totalUnits;
        const availableUnits = effective.isClosedAnyNight ? 0 : Math.min(baseAvail, limitUnits);
        const keepOptionEnabled = Boolean(editingBookingId && (editingIsInactive || categoryId === String(editingRecord?.roomCategoryId || '')));
        const maxSelectable = keepOptionEnabled ? Math.max(availableUnits, Math.max(1, Number(editingRecord?.roomQuantity) || 1)) : availableUnits;
        const priceLabel = effective.hasPrice ? ` · ₹${effective.price.toLocaleString('en-IN')}/night` : ' · Price not set';
        const availLabel = effective.isClosedAnyNight ? 'Closed on selected dates' : `${availableUnits} of ${totalUnits} available`;

        const option = new Option(`${name} · ${availLabel}${priceLabel}`, categoryId);
        option.dataset.rent = effective.hasPrice ? String(effective.price) : '';
        option.dataset.available = String(maxSelectable);
        option.disabled = maxSelectable < 1;
        select.add(option);
    });

    if ([...select.options].some(option => option.value === selectedCategoryId)) {
        select.value = selectedCategoryId;
    }

    // Keep #mb-rent synced with the selected room's live Calendar rate unless manually overridden
    const rentInput = document.getElementById('mb-rent');
    const activeOption = select.options[select.selectedIndex];
    if (rentInput && !preserveManualRent && activeOption?.dataset.rent) {
        rentInput.value = activeOption.dataset.rent;
    }

    select.onchange = () => {
        mbRentManuallyEdited = false;
        const selected = select.options[select.selectedIndex];
        if (selected?.dataset.rent && rentInput) {
            rentInput.value = selected.dataset.rent;
        }
        updateManualRoomQuantityOptions();
        calculateBookingTotal();
    };

    const adultsEl = document.getElementById('mb-adults');
    if (adultsEl && !adultsEl.dataset.raBound) {
        adultsEl.dataset.raBound = '1';
        adultsEl.addEventListener('change', () => {
            mbRentManuallyEdited = false;
            populateRoomSelectModal(false);
            calculateBookingTotal();
        });
    }
    if (rentInput && !rentInput.dataset.raBound) {
        rentInput.dataset.raBound = '1';
        rentInput.addEventListener('input', () => {
            mbRentManuallyEdited = true;
        });
    }

    updateManualRoomQuantityOptions();
}

function refreshManualRoomAvailability() {
    populateRoomSelectModal(mbRentManuallyEdited);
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
        const halfRate = amounts.gstRate / 2;
        const halfAmt = Math.round((amounts.gstAmount / 2) * 100) / 100;
        const serviceChargeText = amounts.otherChargePercent > 0
            ? `Service charge ${amounts.otherChargePercent}%: ${formatCurrency(amounts.otherChargeAmount)}.`
            : '';
        const itcText = amounts.itcEligible ? 'ITC available.' : 'ITC not available.';
        breakdownEl.textContent =
            `Total includes ${amounts.gstRate}% GST (${formatCurrency(amounts.gstAmount)} — CGST ${halfRate}%: ${formatCurrency(halfAmt)} + SGST ${halfRate}%: ${formatCurrency(halfAmt)}). Taxable value: ${formatCurrency(amounts.taxableAmount)}. ${serviceChargeText} ${itcText}`.trim();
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

function bindGlobalFunctions() {
    window.switchAuthMode = () => {
        const title = document.getElementById('auth-required-title');
        const description = document.getElementById('auth-required-description');
        if (title) title.textContent = 'Welcome!';
        if (description) description.textContent = 'Sign in with your Google account to manage your hotel property.';
        showProfileAuthMessage('');
        stopQrLoginListener();
    };

    window.refreshQrLoginSession = () => {
        stopQrLoginListener();
    };

    window.loginWithGoogle = async () => {
        showProfileAuthMessage('Connecting to Google…', false);
        try {
            if (auth.currentUser?.isAnonymous) {
                await auth.signOut().catch(() => {});
            }
            const result = await signInWithGoogle();
            const user = result?.user;
            if (user) {
                let existingHotelId = null;
                try {
                    const snap = await db.ref(`admins/${user.uid}/hotelId`).once('value');
                    existingHotelId = snap.val() || null;
                } catch (_) { /* ignore */ }
                const resolvedId = resolveOrGenerateHotelId(existingHotelId, user.uid, user.email || '');
                const name = user.displayName || user.email?.split('@')[0] || 'Admin';
                await db.ref(`admins/${user.uid}`).update({
                    id: user.uid,
                    name,
                    email: user.email || '',
                    photo: user.photoURL || '',
                    hotelId: resolvedId,
                    role: 'ADMIN',
                    loginType: 'google',
                    lastLoginAt: Date.now()
                });
                showProfileAuthMessage('');
            }
        } catch (error) {
            console.error('Google Sign-In Error:', error);
            showProfileAuthMessage(formatAuthErrorMessage(error), true);
        }
    };

    window.loginWithEmail = async event => {
        event.preventDefault();
        const form = event.currentTarget;
        const submitButton = form.querySelector('button[type="submit"]');
        const email = document.getElementById('login-email')?.value.trim() || '';
        const password = document.getElementById('login-password')?.value || '';

        if (!email || !password) {
            showProfileAuthMessage('Please enter both email and password.', true);
            return;
        }

        if (submitButton) submitButton.disabled = true;
        showProfileAuthMessage('Logging in…', false);

        try {
            if (auth.currentUser?.isAnonymous) {
                await auth.signOut().catch(() => {});
            }
            const cred = await signInWithEmail(email, password);
            const user = cred?.user;
            if (user) {
                let existingHotelId = null;
                let existingName = '';
                try {
                    const snap = await db.ref(`admins/${user.uid}`).once('value');
                    const val = snap.val() || {};
                    existingHotelId = val.hotelId || null;
                    existingName = val.name || '';
                } catch (_) { /* ignore */ }
                const resolvedId = resolveOrGenerateHotelId(existingHotelId, user.uid, user.email || email);
                setActiveHotelId(resolvedId, true);
                const resolvedName = existingName || user.displayName || email.split('@')[0] || 'Admin';
                await db.ref(`admins/${user.uid}`).update({
                    id: user.uid,
                    name: resolvedName,
                    email: user.email || email,
                    hotelId: resolvedId,
                    role: 'ADMIN',
                    loginType: 'email',
                    lastLoginAt: Date.now()
                }).catch(() => {});
                // Force re-sync if hotelId resolved after initial auth listener
                if (activeSyncedHotelId !== resolvedId) {
                    activeFirebaseUserId = null;
                    void continueAfterPhoneVerification(user);
                }
            }
            showProfileAuthMessage('');
        } catch (error) {
            console.error('Email Sign-In Error:', error);
            showProfileAuthMessage(formatAuthErrorMessage(error), true);
        } finally {
            if (submitButton) submitButton.disabled = false;
        }
    };

    window.sendForgotPassword = async () => {
        const email = document.getElementById('login-email')?.value.trim() || '';
        if (!email) {
            showProfileAuthMessage('Please enter your email address first, then click "Forgot password?".', true);
            document.getElementById('login-email')?.focus();
            return;
        }
        try {
            showProfileAuthMessage('Sending password reset email…', false);
            await sendPasswordReset(email);
            showProfileAuthMessage(`Password reset link sent to ${email}. Check your inbox (and spam folder).`, false);
        } catch (error) {
            console.error('Password reset error:', error);
            showProfileAuthMessage(formatAuthErrorMessage(error), true);
        }
    };

    window.togglePasswordVisibility = (inputId, btn) => {
        const input = document.getElementById(inputId);
        if (!input) return;
        const isHidden = input.type === 'password';
        input.type = isHidden ? 'text' : 'password';
        if (btn) {
            btn.textContent = isHidden ? 'Hide' : 'Show';
            btn.setAttribute('aria-label', isHidden ? 'Hide password' : 'Show password');
        }
    };

    window.openLoginView = () => {
        document.getElementById('profile-dropdown')?.classList.add('hidden');
        document.getElementById('profile-menu-trigger')?.setAttribute('aria-expanded', 'false');
        showAuthRequiredView();
        window.switchAuthMode?.('login');
    };

    window.createAccountWithEmail = async event => {
        event.preventDefault();
        const form = event.currentTarget;
        const submitButton = form.querySelector('button[type="submit"]');
        const name = document.getElementById('signup-name')?.value.trim() || '';
        const email = document.getElementById('signup-email')?.value.trim() || '';
        const password = document.getElementById('signup-password')?.value || '';
        const confirmPassword = document.getElementById('signup-confirm-password')?.value || '';

        if (!email || !password) {
            showProfileAuthMessage('Please enter email and password.', true);
            return;
        }
        if (password !== confirmPassword) {
            showProfileAuthMessage('Passwords do not match.', true);
            return;
        }
        if (password.length < 6) {
            showProfileAuthMessage('Password must be at least 6 characters.', true);
            return;
        }

        if (submitButton) submitButton.disabled = true;
        showProfileAuthMessage('Creating your account…', false);
        try {
            if (auth.currentUser?.isAnonymous) {
                await auth.signOut().catch(() => {});
            }
            const cred = await createEmailAccount(email, password);
            if (cred?.user) {
                if (name) {
                    try {
                        await cred.user.updateProfile({ displayName: name });
                    } catch (_) { /* optional */ }
                }
                const resolvedId = resolveOrGenerateHotelId(null, cred.user.uid, email);
                setActiveHotelId(resolvedId, true);
                await db.ref(`admins/${cred.user.uid}`).update({
                    id: cred.user.uid,
                    name: name || email.split('@')[0],
                    email,
                    hotelId: resolvedId,
                    role: 'ADMIN',
                    loginType: 'email',
                    createdAt: Date.now(),
                    lastLoginAt: Date.now()
                });
                if (activeSyncedHotelId !== resolvedId) {
                    activeFirebaseUserId = null;
                    void continueAfterPhoneVerification(cred.user);
                }
            }
            showProfileAuthMessage('');
        } catch (error) {
            console.error('Email Account Creation Error:', error);
            showProfileAuthMessage(formatAuthErrorMessage(error), true);
        } finally {
            if (submitButton) submitButton.disabled = false;
        }
    };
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

    window.toggleProfileMenu = event => {
        event.stopPropagation();
        const menu = document.getElementById('profile-dropdown');
        const trigger = document.getElementById('profile-menu-trigger');
        if (!menu || !trigger) return;

        const isOpening = menu.classList.contains('hidden');
        menu.classList.toggle('hidden', !isOpening);
        trigger.setAttribute('aria-expanded', String(isOpening));
    };

    const closeProfileMenu = () => {
        document.getElementById('profile-dropdown')?.classList.add('hidden');
        document.getElementById('profile-menu-trigger')?.setAttribute('aria-expanded', 'false');
    };

    window.openProfileSection = () => {
        closeProfileMenu();
        renderProfileSection();
        window.switchTab('profile');
    };

    window.openSettingsSection = () => {
        closeProfileMenu();
        renderSettingsSection();
        window.switchTab('settings');
    };

    window.copyProfileHotelId = async () => {
        const hotelId = getHotelId();
        const btn = document.getElementById('pf-copy-id-btn');
        if (!hotelId) return;
        try {
            await navigator.clipboard.writeText(hotelId);
            if (btn) {
                const orig = btn.textContent;
                btn.textContent = 'Copied!';
                setTimeout(() => { btn.textContent = orig; }, 1600);
            }
        } catch (_) {
            alert(`Hotel ID: ${hotelId}`);
        }
    };

    window.saveAccountProfile = async event => {
        event?.preventDefault();
        const user = auth.currentUser;
        const statusEl = document.getElementById('pf-save-status');
        const saveBtn = document.getElementById('pf-save-btn');
        if (!user) {
            if (statusEl) {
                statusEl.textContent = 'Please sign in first.';
                statusEl.classList.add('is-error');
            }
            return;
        }
        const displayName = document.getElementById('pf-display-name')?.value.trim();
        const phone = document.getElementById('pf-phone')?.value.trim() || '';
        if (!displayName) {
            if (statusEl) {
                statusEl.textContent = 'Display name is required.';
                statusEl.classList.add('is-error');
            }
            return;
        }
        if (saveBtn) saveBtn.disabled = true;
        if (statusEl) {
            statusEl.textContent = 'Saving...';
            statusEl.classList.remove('is-error');
        }
        try {
            const updates = {
                name: displayName,
                displayName,
                phone,
                updatedAt: Date.now()
            };
            await db.ref(`admins/${user.uid}`).update(updates);
            currentAdminProfile = { ...(currentAdminProfile || {}), ...updates };
            updateHeaderIdentity(user, displayName, getHotelId(), hotelSetupDetails);
            updateProfileMenu(user);
            renderProfileSection();
            if (statusEl) statusEl.textContent = 'Profile saved successfully.';
        } catch (err) {
            console.error('Profile save failed:', err);
            if (statusEl) {
                statusEl.textContent = `Could not save profile: ${err.message}`;
                statusEl.classList.add('is-error');
            }
        } finally {
            if (saveBtn) saveBtn.disabled = false;
        }
    };

    window.sendProfilePasswordReset = async () => {
        const user = auth.currentUser;
        const statusEl = document.getElementById('pf-security-status');
        const btn = document.getElementById('pf-reset-pw-btn');
        const email = user ? getVisibleAdminEmail(user, currentAdminProfile) : '';
        if (!email || email === '—' || !email.includes('@')) {
            if (statusEl) {
                statusEl.textContent = 'No email address found for this account.';
                statusEl.classList.add('is-error');
            }
            return;
        }
        if (btn) btn.disabled = true;
        if (statusEl) {
            statusEl.textContent = 'Sending reset email...';
            statusEl.classList.remove('is-error');
        }
        try {
            await sendPasswordReset(email);
            if (statusEl) statusEl.textContent = `Password reset link sent to ${email}.`;
        } catch (err) {
            if (statusEl) {
                statusEl.textContent = `Could not send reset email: ${err.message}`;
                statusEl.classList.add('is-error');
            }
        } finally {
            if (btn) btn.disabled = false;
        }
    };

    window.savePortalSettings = async event => {
        event?.preventDefault();
        const hotelId = getHotelId();
        const statusEl = document.getElementById('set-save-status');
        const saveBtn = document.getElementById('set-save-btn');
        if (!hotelId) return;

        const payload = {
            defaultCheckInTime: document.getElementById('set-default-checkin')?.value || '13:00',
            defaultCheckOutTime: document.getElementById('set-default-checkout')?.value || '11:00',
            defaultCountryCode: document.getElementById('set-default-country-code')?.value || '+91',
            defaultBookingSource: document.getElementById('set-default-booking-source')?.value || 'Direct / Walk-in',
            notifyNewBookings: Boolean(document.getElementById('set-notif-bookings')?.checked),
            notifyCancellations: Boolean(document.getElementById('set-notif-cancels')?.checked),
            updatedAt: Date.now()
        };

        if (saveBtn) saveBtn.disabled = true;
        if (statusEl) {
            statusEl.textContent = 'Saving...';
            statusEl.classList.remove('is-error');
        }
        try {
            await db.ref(`hotels/${hotelId}/property_config/portalSettings`).set(payload);
            propertyConfigData = { ...(propertyConfigData || {}), portalSettings: payload };
            if (!editingBookingId) {
                const ciTimeEl = document.getElementById('mb-check-in-time');
                const coTimeEl = document.getElementById('mb-check-out-time');
                const codeEl = document.getElementById('mb-country-code');
                const srcEl = document.getElementById('mb-booking-source');
                if (ciTimeEl) ciTimeEl.value = payload.defaultCheckInTime;
                if (coTimeEl) coTimeEl.value = payload.defaultCheckOutTime;
                if (codeEl) codeEl.value = payload.defaultCountryCode;
                if (srcEl) srcEl.value = payload.defaultBookingSource;
            }
            if (statusEl) statusEl.textContent = 'Settings saved and applied to New Booking defaults.';
        } catch (err) {
            console.error('Portal settings save failed:', err);
            if (statusEl) {
                statusEl.textContent = `Could not save settings: ${err.message}`;
                statusEl.classList.add('is-error');
            }
        } finally {
            if (saveBtn) saveBtn.disabled = false;
        }
    };

    window.logoutFromApp = async () => {
        try {
            stopQrLoginListener();
            setStoredQrSession(null);
            setActiveHotelId(null, true);
            try {
                const url = new URL(window.location.href);
                if (url.searchParams.has('hotel')) {
                    url.searchParams.delete('hotel');
                    window.history.replaceState({}, '', url.toString());
                }
            } catch (_) { /* ignore */ }
            const current = auth.currentUser;
            if (current && isQrBridgeEmail(current.email)) {
                await current.delete().catch(() => signOut());
            } else {
                await signOut();
            }
            document.getElementById('profile-dropdown')?.classList.add('hidden');
            document.getElementById('profile-menu-trigger')?.setAttribute('aria-expanded', 'false');
            showAuthRequiredView();
            window.switchAuthMode?.('login');
        } catch (error) {
            console.error("Firebase Sign-Out Error:", error);
            showProfileAuthMessage(`Sign out failed: ${error.message}`, true);
        }
    };

    document.addEventListener('click', () => {
        document.getElementById('profile-dropdown')?.classList.add('hidden');
        document.getElementById('profile-menu-trigger')?.setAttribute('aria-expanded', 'false');
        document.querySelectorAll('.nav-item').forEach(i => i.classList.remove('open', 'show-dropdown'));
    });

    window.switchFinanceSubTab = (subTabId = 'overview') => {
        document.querySelectorAll('.finance-sub-pane').forEach(p => p.classList.add('hidden'));
        document.getElementById(`sub-finance-${subTabId}`)?.classList.remove('hidden');
        document.querySelectorAll('.finance-sub-tabs .sub-tab').forEach(btn => {
            btn.classList.toggle('active', btn.dataset.financeSubtab === subTabId);
        });
        if (subTabId === 'guest-ledger') {
            const search = document.getElementById('guest-ledger-search');
            const status = document.getElementById('guest-ledger-status');
            renderGuestLedger(allBookings, search?.value || '', status?.value || 'ALL');
        } else if (subTabId === 'settings') {
            renderFinanceSettingsSection();
        } else {
            renderFinanceTab();
        }
    };

    window.updateFinanceQrPreview = updateFinanceQrPreview;

    window.handleFinanceQrUpload = event => {
        const file = event?.target?.files?.[0];
        const statusEl = document.getElementById('fs-save-status');
        if (!file) return;
        if (!file.type.startsWith('image/')) {
            alert('Please select a valid image file (PNG, JPG, WebP).');
            return;
        }
        if (file.size > 5 * 1024 * 1024) {
            alert('Please select an image smaller than 5 MB.');
            return;
        }

        const reader = new FileReader();
        reader.onload = () => {
            const img = new Image();
            img.onload = () => {
                const maxSide = 512;
                const scale = Math.min(1, maxSide / Math.max(img.width, img.height));
                const w = Math.max(1, Math.round(img.width * scale));
                const h = Math.max(1, Math.round(img.height * scale));
                const canvas = document.createElement('canvas');
                canvas.width = w;
                canvas.height = h;
                const ctx = canvas.getContext('2d');
                ctx.fillStyle = '#ffffff';
                ctx.fillRect(0, 0, w, h);
                ctx.drawImage(img, 0, 0, w, h);
                financeCustomQrDraft = canvas.toDataURL('image/png');
                financeCustomQrDirty = true;
                updateFinanceQrPreview();
                if (statusEl) {
                    statusEl.textContent = 'QR image ready. Click Save Finance Settings to save.';
                    statusEl.classList.remove('is-error');
                }
            };
            img.onerror = () => alert('Could not read the selected image.');
            img.src = String(reader.result || '');
        };
        reader.readAsDataURL(file);
        if (event.target) event.target.value = '';
    };

    window.removeFinanceCustomQr = () => {
        financeCustomQrDraft = '';
        financeCustomQrDirty = true;
        updateFinanceQrPreview();
        const statusEl = document.getElementById('fs-save-status');
        if (statusEl) {
            statusEl.textContent = 'Custom QR removed. Click Save Finance Settings to save.';
            statusEl.classList.remove('is-error');
        }
    };

    window.downloadFinanceQr = () => {
        if (!financeLastQrDataUrl) return;
        const a = document.createElement('a');
        a.href = financeLastQrDataUrl;
        a.download = `upi-qr-${getHotelId() || 'hotel'}.png`;
        document.body.appendChild(a);
        a.click();
        a.remove();
    };

    window.saveFinanceSettings = async event => {
        event?.preventDefault();
        const hotelId = getHotelId();
        const statusEl = document.getElementById('fs-save-status');
        const saveBtn = document.getElementById('fs-save-btn');
        if (!hotelId) return;

        const saved = getFinanceSettings();
        const customQrDataUrl = financeCustomQrDirty ? (financeCustomQrDraft || '') : saved.customQrDataUrl;
        const payload = {
            accountHolder: document.getElementById('fs-account-holder')?.value.trim() || '',
            bankName: document.getElementById('fs-bank-name')?.value.trim() || '',
            accountNumber: document.getElementById('fs-account-number')?.value.trim() || '',
            ifscCode: (document.getElementById('fs-ifsc-code')?.value.trim() || '').toUpperCase(),
            branchName: document.getElementById('fs-branch-name')?.value.trim() || '',
            accountType: document.getElementById('fs-account-type')?.value === 'Savings' ? 'Savings' : 'Current',
            upiId: document.getElementById('fs-upi-id')?.value.trim() || '',
            upiName: document.getElementById('fs-upi-name')?.value.trim() || '',
            customQrDataUrl,
            showOnInvoice: Boolean(document.getElementById('fs-show-on-invoice')?.checked),
            updatedAt: Date.now()
        };

        if (saveBtn) saveBtn.disabled = true;
        if (statusEl) {
            statusEl.textContent = 'Saving...';
            statusEl.classList.remove('is-error');
        }
        try {
            await db.ref(`hotels/${hotelId}/property_config/financeSettings`).set(payload);
            propertyConfigData = { ...(propertyConfigData || {}), financeSettings: payload };
            financeCustomQrDirty = false;
            financeCustomQrDraft = payload.customQrDataUrl || null;
            updateFinanceQrPreview();
            if (statusEl) statusEl.textContent = 'Finance settings saved successfully.';
        } catch (err) {
            console.error('Finance settings save failed:', err);
            if (statusEl) {
                statusEl.textContent = `Could not save finance settings: ${err.message}`;
                statusEl.classList.add('is-error');
            }
        } finally {
            if (saveBtn) saveBtn.disabled = false;
        }
    };

    window.switchTab = (tabId) => {
        if (tabId === 'property-detail') {
            const activeSub = document.querySelector('.property-sub-tabs .sub-tab.active')?.dataset?.subtab || 'general-info';
            window.switchSubTab(activeSub);
            return;
        }
        if (tabId === 'pms-grid') {
            window.switchRatesTool(activeRatesTool || 'calendar');
            return;
        }
        if (tabId === 'calendar') {
            window.switchRatesTool('calendar');
            return;
        }
        if (tabId === 'profile') {
            document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
            document.getElementById('tab-profile')?.classList.remove('hidden');
            document.body.classList.remove('dashboard-theme-active');
            document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
            renderProfileSection();
            window.scrollTo({ top: 0, behavior: 'smooth' });
            return;
        }
        if (tabId === 'settings') {
            document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
            document.getElementById('tab-settings')?.classList.remove('hidden');
            document.body.classList.remove('dashboard-theme-active');
            document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
            renderSettingsSection();
            window.scrollTo({ top: 0, behavior: 'smooth' });
            return;
        }
        if (tabId === 'new-booking') {
            document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
            document.getElementById('tab-new-booking')?.classList.remove('hidden');
            document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
            window.scrollTo({ top: 0, behavior: 'smooth' });
            return;
        }
        if (tabId === 'guest-ledger') {
            document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
            document.getElementById('tab-finance')?.classList.remove('hidden');
            window.switchFinanceSubTab('guest-ledger');
            document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
            document.querySelectorAll('[data-nav="finance"]').forEach(i => i.classList.add('active'));
            return;
        }
        if (tabId === 'finance') {
            document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
            document.getElementById('tab-finance')?.classList.remove('hidden');
            const activeSub = document.querySelector('.finance-sub-tabs .sub-tab.active')?.dataset?.financeSubtab || 'overview';
            window.switchFinanceSubTab(activeSub);
            document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
            document.querySelectorAll('[data-nav="finance"]').forEach(i => i.classList.add('active'));
            return;
        }
        if (tabId === 'reports') {
            document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
            document.getElementById('tab-reports')?.classList.remove('hidden');
            document.body.classList.remove('dashboard-theme-active');
            renderReportsTab();
            document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
            document.querySelectorAll('[data-nav="reports"]').forEach(i => i.classList.add('active'));
            return;
        }
        if (tabId === 'channel-manager') {
            document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
            document.getElementById('tab-channel-manager')?.classList.remove('hidden');
            document.body.classList.remove('dashboard-theme-active');
            renderChannelManager();
            document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
            document.querySelectorAll('[data-nav="channel-manager"]').forEach(i => i.classList.add('active'));
            return;
        }
        if (tabId === 'agents') {
            document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
            document.getElementById('tab-agents')?.classList.remove('hidden');
            renderAgentsTab();
            document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
            document.querySelectorAll('[data-nav="agents"]').forEach(i => i.classList.add('active'));
            return;
        }
        if (tabId === 'reservations') {
            document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
            document.getElementById('tab-reservations')?.classList.remove('hidden');
            document.body.classList.remove('dashboard-theme-active');
            applyReservationFilters();
            document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
            document.querySelectorAll('[data-nav="reservations"]').forEach(i => i.classList.add('active'));
            return;
        }

        document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
        const target = document.getElementById(`tab-${tabId}`);
        if (target) target.classList.remove('hidden');
        document.body.classList.toggle(
            'dashboard-theme-active',
            tabId === 'dashboard' && !document.querySelector('main.container')?.classList.contains('hidden')
        );

        document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
        document.querySelectorAll(`[data-nav="${tabId}"]`).forEach(i => i.classList.add('active'));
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
        const tbody = document.getElementById('reservations-table-body');
        renderReservationsTable(
            tbody,
            allBookings,
            search,
            status,
            { dateField, fromMs, toMs }
        );
        const countEl = document.getElementById('res-count-badge');
        if (countEl && tbody) {
            const shown = [...tbody.querySelectorAll('tr')].filter(tr => !tr.querySelector('td[colspan]')).length;
            const total = allBookings.length;
            countEl.textContent = (search || status !== 'ALL' || fromMs || toMs)
                ? `Showing ${shown} of ${total} bookings (filtered)`
                : `Total bookings: ${total}`;
        }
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

    window.setFinanceRange = (range) => {
        financeRange = range || 'This Month';
        renderFinanceTab();
    };

    window.copyIcalExportUrl = async (roomCategoryId = '') => {
        const statusEl = document.getElementById('cm-ical-export-status');
        let url = getIcalExportUrl(roomCategoryId);
        if (!url) {
            await ensureIcalExportToken(false);
            renderIcalExportSection();
            url = getIcalExportUrl(roomCategoryId);
        }
        if (!url) {
            if (statusEl) {
                statusEl.textContent = 'Sign in to copy your iCal export link.';
                statusEl.classList.add('is-error');
            }
            return;
        }
        try {
            await navigator.clipboard.writeText(url);
            if (statusEl) {
                statusEl.textContent = roomCategoryId ? 'Room iCal export link copied!' : 'All-rooms iCal export link copied!';
                statusEl.classList.remove('is-error');
            }
        } catch (_) {
            prompt('Copy this iCal export link:', url);
        }
    };

    window.regenerateIcalExportToken = async () => {
        const statusEl = document.getElementById('cm-ical-export-status');
        if (!confirm('Regenerate your private iCal export link? Old links shared with OTAs will stop working.')) return;
        const token = await ensureIcalExportToken(true);
        renderIcalExportSection();
        if (statusEl) {
            if (token) {
                statusEl.textContent = 'New iCal export link generated. Update it in your connected OTAs.';
                statusEl.classList.remove('is-error');
            } else {
                statusEl.textContent = 'Could not generate a new token. Please try again.';
                statusEl.classList.add('is-error');
            }
        }
    };

    window.downloadIcalExport = (roomCategoryId = '') => {
        const statusEl = document.getElementById('cm-ical-export-status');
        const icsContent = buildIcalString(roomFilterOrEmpty(roomCategoryId));
        const blob = new Blob([icsContent], { type: 'text/calendar;charset=utf-8' });
        const blobUrl = URL.createObjectURL(blob);
        const safeName = `${getHotelId() || 'staydesk'}${roomCategoryId ? `-${roomCategoryId}` : '-all-rooms'}.ics`.replace(/[^A-Za-z0-9._-]/g, '_');
        const a = document.createElement('a');
        a.href = blobUrl;
        a.download = safeName;
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(blobUrl), 1000);
        if (statusEl) {
            statusEl.textContent = `Downloaded ${safeName}`;
            statusEl.classList.remove('is-error');
        }
    };

    function roomFilterOrEmpty(v) {
        return String(v || '').trim();
    }

    window.saveRoomExternalIcalUrl = async (roomCategoryId, channelKey, inputId) => {
        const hotelId = getHotelId();
        const url = document.getElementById(inputId)?.value.trim() || '';
        if (!url || !/^https?:\/\//i.test(url)) {
            alert('Please enter a valid http(s) .ics calendar URL.');
            return;
        }
        try {
            await db.ref(`hotels/${hotelId}/rooms/${roomCategoryId}/externalIcalUrls/${channelKey}`).set(url);
            const room = allRooms.find(r => getRoomCategoryId(r) === roomCategoryId);
            if (room) {
                room.externalIcalUrls = { ...(room.externalIcalUrls || {}), [channelKey]: url };
            }
            renderIcalExportSection();
            const statusEl = document.getElementById('cm-ical-export-status');
            if (statusEl) {
                statusEl.textContent = `Saved ${channelKey} iCal link for ${roomCategoryId}.`;
                statusEl.classList.remove('is-error');
            }
        } catch (err) {
            alert(`Could not save iCal URL: ${err.message}`);
        }
    };

    window.addRoomExternalIcalUrl = async (roomCategoryId, selectId, inputId) => {
        const channelKey = document.getElementById(selectId)?.value.trim() || 'other';
        await window.saveRoomExternalIcalUrl(roomCategoryId, channelKey, inputId);
    };

    window.deleteRoomExternalIcalUrl = async (roomCategoryId, channelKey) => {
        const hotelId = getHotelId();
        if (!confirm(`Remove ${channelKey} iCal link for ${roomCategoryId}?`)) return;
        try {
            await db.ref(`hotels/${hotelId}/rooms/${roomCategoryId}/externalIcalUrls/${channelKey}`).remove();
            const room = allRooms.find(r => getRoomCategoryId(r) === roomCategoryId);
            if (room && room.externalIcalUrls) {
                delete room.externalIcalUrls[channelKey];
            }
            renderIcalExportSection();
        } catch (err) {
            alert(`Could not delete iCal URL: ${err.message}`);
        }
    };

    window.triggerIcalSyncNow = async (roomCategoryId = '') => {
        const hotelId = getHotelId();
        const statusEl = document.getElementById('cm-ical-sync-status');
        const btn = document.getElementById('cm-ical-sync-now-btn');
        if (!hotelId) return;
        const token = await ensureIcalExportToken(false);
        if (!token) {
            if (statusEl) {
                statusEl.textContent = 'Sign in and generate an iCal token before syncing.';
                statusEl.classList.add('is-error');
            }
            return;
        }
        if (btn) btn.disabled = true;
        if (statusEl) {
            statusEl.textContent = roomCategoryId ? `Syncing ${roomCategoryId}...` : 'Syncing all room iCal feeds...';
            statusEl.classList.remove('is-error');
        }
        try {
            const params = new URLSearchParams({ hotel: hotelId, token });
            if (roomCategoryId) params.set('room', roomCategoryId);
            const resp = await fetch(`${ICAL_SYNC_ENDPOINT}?${params.toString()}`, { method: 'POST' });
            const json = await resp.json().catch(() => ({}));
            if (!resp.ok || json.ok === false) {
                throw new Error(json.error || `HTTP ${resp.status}`);
            }
            channelManagerConfig = {
                ...(channelManagerConfig || {}),
                icalSyncMeta: json
            };
            renderIcalExportSection();
        } catch (err) {
            if (statusEl) {
                statusEl.textContent = `Sync failed: ${err.message} (Deploy Cloud Functions to enable live server sync.)`;
                statusEl.classList.add('is-error');
            }
        } finally {
            if (btn) btn.disabled = false;
        }
    };

    window.saveChannelConfig = async (channelKey) => {
        const hotelId = getHotelId();
        const propertyId = document.getElementById(`cm-id-${channelKey}`)?.value.trim() || '';
        const icalUrl = document.getElementById(`cm-ical-${channelKey}`)?.value.trim() || '';
        const existing = channelManagerConfig?.channels?.[channelKey] || {};
        try {
            await db.ref(`hotels/${hotelId}/channel_manager/channels/${channelKey}`).update({
                propertyId,
                icalUrl,
                connected: existing.connected === true || Boolean(propertyId || icalUrl),
                updatedAt: Date.now()
            });
        } catch (err) {
            alert(`Could not save channel settings: ${err.message}`);
        }
    };

    window.toggleChannelConnection = async (channelKey) => {
        const hotelId = getHotelId();
        const existing = channelManagerConfig?.channels?.[channelKey] || {};
        const propertyId = document.getElementById(`cm-id-${channelKey}`)?.value.trim() || existing.propertyId || '';
        const icalUrl = document.getElementById(`cm-ical-${channelKey}`)?.value.trim() || existing.icalUrl || '';
        try {
            await db.ref(`hotels/${hotelId}/channel_manager/channels/${channelKey}`).update({
                propertyId,
                icalUrl,
                connected: !(existing.connected === true),
                updatedAt: Date.now()
            });
        } catch (err) {
            alert(`Could not update channel status: ${err.message}`);
        }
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

        if (button.dataset.ledgerAction === 'edit') {
            window.openEditBooking(bookingId);
        } else if (button.dataset.ledgerAction === 'check-in') {
            window.updateBookingStatus(bookingId, 'CHECKED_IN');
        } else if (button.dataset.ledgerAction === 'check-out') {
            window.updateBookingStatus(bookingId, 'COMPLETED');
        } else if (button.dataset.ledgerAction === 'print-bill') {
            window.printBookingBill(bookingId);
        } else if (button.dataset.ledgerAction === 'actions') {
            window.openBookingActionsModal(bookingId);
        } else if (button.dataset.ledgerAction === 'cancel') {
            window.deleteBooking(bookingId);
        }
    });

    // Printable Tax Invoice (GST strictly INCLUDED in Total Amount — never added separately)
    window.printBookingBill = (bookingId) => {
        const booking = (allBookings || []).find(b => b.id === bookingId);
        if (!booking) {
            alert('Booking record not found.');
            return;
        }
        const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));
        const fmtINR = v => `₹${(Number(v) || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
        const fmtDate = ts => {
            if (!ts) return '—';
            const d = new Date(Number(ts));
            return Number.isNaN(d.getTime()) ? '—' : d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
        };

        const nights = booking.checkInDate && booking.checkOutDate
            ? Math.max(1, Math.round((Number(booking.checkOutDate) - Number(booking.checkInDate)) / 86400000))
            : Math.max(1, Number(booking.nights) || 1);
        const qty = Math.max(1, Number(booking.roomQuantity) || 1);
        const totalAmount = Math.max(0, Number(booking.totalAmount) || 0);
        const perNightRent = Number(booking.roomRent) > 0
            ? Number(booking.roomRent)
            : (totalAmount / Math.max(1, nights * qty));

        // India Hotel GST slab (effective 22 Sep 2025): per room, per night
        // Up to ₹7,500 -> 5% (no ITC); Above ₹7,500 -> 18% (ITC available)
        const gstRate = perNightRent <= 7500 ? 5 : 18;
        const gstAmount = Math.round(((totalAmount * gstRate) / (100 + gstRate)) * 100) / 100;
        const taxableValue = Math.round((totalAmount - gstAmount) * 100) / 100;
        const cgstAmt = Math.round((gstAmount / 2) * 100) / 100;
        const sgstAmt = Math.round((gstAmount - cgstAmt) * 100) / 100;
        const halfRate = gstRate / 2;
        const paid = Math.max(0, Number(booking.advancePaid) || 0);
        const balance = Math.max(0, totalAmount - paid);

        const hotelName = hotelSetupDetails?.hotelName || 'StayDesk Property';
        const hotelAddr = [hotelSetupDetails?.address, hotelSetupDetails?.city, hotelSetupDetails?.state, hotelSetupDetails?.pinCode].filter(Boolean).join(', ');
        const hotelPhone = hotelSetupDetails?.phone || '';
        const hotelEmail = hotelSetupDetails?.email || '';
        const gstin = (hotelSetupDetails?.gstNumber || currentGstNumber || '').trim();
        const bookingNo = String(booking.bookingNumber || String(booking.id || '').slice(-8).toUpperCase()).trim();
        const invoiceNo = String(booking.invoiceNumber || `INV-${bookingNo.slice(-6).toUpperCase()}`).trim();

        const win = window.open('', '_blank', 'width=820,height=920');
        if (!win) {
            alert('Please allow pop-ups in your browser to print the bill.');
            return;
        }
        win.document.write(`<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>Tax Invoice - ${esc(invoiceNo)}</title>
<style>
  * { box-sizing: border-box; }
  body { font-family: 'Segoe UI', Arial, sans-serif; color: #0F172A; margin: 0; padding: 28px; background: #F8FAFC; }
  .sheet { max-width: 740px; margin: 0 auto; background: #fff; border: 1px solid #CBD5E1; border-radius: 8px; padding: 32px; }
  .top { display: flex; justify-content: space-between; gap: 20px; border-bottom: 2px solid #0F172A; padding-bottom: 16px; margin-bottom: 20px; }
  .brand h1 { margin: 0 0 4px; font-size: 22px; color: #1E3A8A; }
  .brand p { margin: 2px 0; font-size: 12px; color: #475569; }
  .inv-meta { text-align: right; font-size: 12px; }
  .inv-meta h2 { margin: 0 0 6px; font-size: 18px; letter-spacing: 0.04em; color: #0F172A; }
  .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; margin-bottom: 22px; font-size: 13px; }
  .box { background: #F8FAFC; border: 1px solid #E2E8F0; border-radius: 6px; padding: 12px 14px; }
  .box strong { display: block; font-size: 11px; text-transform: uppercase; letter-spacing: 0.04em; color: #64748B; margin-bottom: 5px; }
  table { width: 100%; border-collapse: collapse; margin-bottom: 18px; font-size: 13px; }
  th, td { border: 1px solid #CBD5E1; padding: 10px 12px; text-align: left; }
  th { background: #F1F5F9; font-weight: 700; color: #0F172A; }
  .right { text-align: right; }
  .tax-note { background: #EFF6FF; border: 1px solid #BFDBFE; border-radius: 6px; padding: 10px 14px; font-size: 12px; color: #1E3A8A; margin-bottom: 18px; }
  .summary { width: 340px; margin-left: auto; font-size: 13px; }
  .summary tr td { border: none; border-bottom: 1px solid #E2E8F0; padding: 7px 6px; }
  .summary tr.grand td { border-top: 2px solid #0F172A; border-bottom: 2px solid #0F172A; font-size: 16px; font-weight: 800; color: #0F172A; padding: 10px 6px; }
  .summary tr.sub td { color: #475569; font-size: 12px; }
  .actions { text-align: center; margin-top: 24px; }
  .btn-print { background: #1E3A8A; color: #fff; border: none; padding: 10px 26px; border-radius: 6px; font-size: 14px; font-weight: 700; cursor: pointer; }
  @media print { body { background: #fff; padding: 0; } .sheet { border: none; padding: 0; } .actions { display: none; } }
</style>
</head>
<body>
<div class="sheet">
  <div class="top">
    <div class="brand">
      <h1>${esc(hotelName)}</h1>
      ${hotelAddr ? `<p>${esc(hotelAddr)}</p>` : ''}
      ${hotelPhone || hotelEmail ? `<p>${esc([hotelPhone, hotelEmail].filter(Boolean).join(' · '))}</p>` : ''}
      ${gstin ? `<p><strong>GSTIN:</strong> ${esc(gstin)}</p>` : ''}
    </div>
    <div class="inv-meta">
      <h2>TAX INVOICE</h2>
      <div><strong>Invoice #:</strong> ${esc(invoiceNo)}</div>
      <div><strong>Booking #:</strong> ${esc(bookingNo)}</div>
      <div><strong>Date:</strong> ${fmtDate(Date.now())}</div>
      <div><strong>Status:</strong> ${esc((booking.status || 'BOOKED').toUpperCase())}</div>
    </div>
  </div>
  <div class="grid">
    <div class="box">
      <strong>Guest Details</strong>
      <div><b>${esc(booking.guestName || 'Guest')}</b></div>
      ${booking.guestPhone ? `<div>${esc(booking.guestPhone)}</div>` : ''}
      ${booking.guestEmail ? `<div>${esc(booking.guestEmail)}</div>` : ''}
    </div>
    <div class="box">
      <strong>Stay Details</strong>
      <div>Room: <b>${esc(booking.roomType || 'Room')}</b> (Qty: ${qty})</div>
      <div>Check-in: ${fmtDate(booking.checkInDate)}${booking.checkInTimeLabel ? ` · ${esc(booking.checkInTimeLabel)}` : ''}</div>
      <div>Check-out: ${fmtDate(booking.checkOutDate)}${booking.checkOutTimeLabel ? ` · ${esc(booking.checkOutTimeLabel)}` : ''} (${nights} ${nights === 1 ? 'Night' : 'Nights'})</div>
    </div>
  </div>
  <table>
    <thead>
      <tr>
        <th>Description</th>
        <th class="right">Per Room / Night</th>
        <th class="right">Rooms × Nights</th>
        <th class="right">Amount (Incl. Tax)</th>
      </tr>
    </thead>
    <tbody>
      <tr>
        <td>Room Accommodation — ${esc(booking.roomType || 'Room')}<br><small style="color:#64748B;">GST ${gstRate}% included in tariff (${gstRate === 18 ? 'ITC Available' : 'No ITC'})</small></td>
        <td class="right">${fmtINR(perNightRent)}</td>
        <td class="right">${qty} × ${nights}</td>
        <td class="right"><strong>${fmtINR(totalAmount)}</strong></td>
      </tr>
    </tbody>
  </table>
  <div class="tax-note">
    <strong>Tax Included Note:</strong> Total bill amount includes <strong>${gstRate}% GST (${fmtINR(gstAmount)})</strong> — CGST ${halfRate}% (${fmtINR(cgstAmt)}) + SGST ${halfRate}% (${fmtINR(sgstAmt)}). Tax is <strong>not added separately</strong>.
  </div>
  <table class="summary">
    <tr class="sub"><td>Taxable Value (Excl. GST)</td><td class="right">${fmtINR(taxableValue)}</td></tr>
    <tr class="sub"><td>CGST (${halfRate}%) — included</td><td class="right">${fmtINR(cgstAmt)}</td></tr>
    <tr class="sub"><td>SGST (${halfRate}%) — included</td><td class="right">${fmtINR(sgstAmt)}</td></tr>
    <tr class="grand"><td>Total Amount (Incl. Tax)</td><td class="right">${fmtINR(totalAmount)}</td></tr>
    <tr><td>Amount Paid</td><td class="right" style="color:#15803D; font-weight:700;">${fmtINR(paid)}</td></tr>
    <tr><td><strong>Balance Due</strong></td><td class="right" style="color:${balance > 0 ? '#B91C1C' : '#15803D'}; font-weight:800;">${fmtINR(balance)}</td></tr>
  </table>
  ${(() => {
      const fs = getFinanceSettings();
      if (!fs.showOnInvoice) return '';
      const hasBank = Boolean(fs.bankName || fs.accountNumber || fs.ifscCode);
      const hasUpi = Boolean(fs.upiId);
      const qrSrc = fs.customQrDataUrl || (hasUpi ? generateQrDataUrl(buildUpiPayUri(fs.upiId, fs.upiName || fs.accountHolder || hotelName, balance)) : '');
      if (!hasBank && !hasUpi && !qrSrc) return '';
      return `
      <div style="display:flex; justify-content:space-between; align-items:center; gap:18px; margin-top:20px; padding:14px 16px; border:1px solid #CBD5E1; border-radius:8px; background:#F8FAFC; font-size:12px;">
        <div style="flex:1; line-height:1.6;">
          <div style="font-size:11px; font-weight:800; text-transform:uppercase; letter-spacing:0.05em; color:#1E3A8A; margin-bottom:4px;">Payment Details (Bank / UPI)</div>
          ${fs.accountHolder ? `<div><strong>A/C Holder:</strong> ${esc(fs.accountHolder)}</div>` : ''}
          ${fs.bankName ? `<div><strong>Bank:</strong> ${esc(fs.bankName)}${fs.accountType ? ` (${esc(fs.accountType)})` : ''}</div>` : ''}
          ${fs.accountNumber ? `<div><strong>A/C No.:</strong> ${esc(fs.accountNumber)}</div>` : ''}
          ${fs.ifscCode ? `<div><strong>IFSC:</strong> ${esc(fs.ifscCode)}${fs.branchName ? ` · ${esc(fs.branchName)}` : ''}</div>` : (fs.branchName ? `<div><strong>Branch:</strong> ${esc(fs.branchName)}</div>` : '')}
          ${hasUpi ? `<div><strong>UPI ID:</strong> ${esc(fs.upiId)}${fs.upiName ? ` (${esc(fs.upiName)})` : ''}</div>` : ''}
        </div>
        ${qrSrc ? `<div style="text-align:center; flex-shrink:0;"><img src="${qrSrc}" alt="UPI QR" style="width:108px; height:108px; border:1px solid #CBD5E1; border-radius:6px; background:#fff; padding:4px; object-fit:contain;"><div style="font-size:10px; color:#475569; margin-top:3px; font-weight:700;">Scan to Pay${balance > 0 ? ` ${fmtINR(balance)}` : ''}</div></div>` : ''}
      </div>`;
  })()}
  <div class="actions">
    <button type="button" class="btn-print" onclick="window.print()">Print Bill</button>
  </div>
</div>
</body>
</html>`);
        win.document.close();
        win.focus();
    };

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
        document.querySelectorAll('[data-nav="property-detail"]').forEach(i => i.classList.add('active'));
    };

    window.switchRatesTool = (toolId = 'calendar') => {
        activeRatesTool = toolId || 'calendar';
        document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
        document.getElementById('tab-pms-grid')?.classList.remove('hidden');
        document.body.classList.remove('dashboard-theme-active');

        document.querySelectorAll('.rates-sub-pane').forEach(p => p.classList.add('hidden'));
        document.getElementById(`rates-sub-${activeRatesTool}`)?.classList.remove('hidden');
        document.querySelectorAll('.rates-sub-tabs .sub-tab').forEach(btn => {
            btn.classList.toggle('active', btn.dataset.ratesTool === activeRatesTool);
        });

        if (ratesAvailabilityController) {
            ratesAvailabilityController.refreshActiveTool(activeRatesTool);
        } else if (activeRatesTool === 'calendar') {
            renderMonthlyCalendar();
        } else {
            syncRatesToolsUI();
        }

        document.querySelectorAll('.nav-item, .apk-bottom-item').forEach(i => i.classList.remove('active'));
        document.querySelectorAll('[data-nav="pms-grid"]').forEach(i => i.classList.add('active'));
        if (activeRatesTool === 'calendar') {
            document.querySelectorAll('[data-nav="calendar"]').forEach(i => i.classList.add('active'));
        }
    };

    window.openManualBooking = () => {
        const wasEditing = Boolean(editingBookingId);
        editingBookingId = null;
        editingBookingReturnTab = 'reservations';
        setManualBookingModeUI(null);
        if (wasEditing) {
            resetManualBookingForm();
        }
        const ciEl = document.getElementById('mb-check-in');
        const coEl = document.getElementById('mb-check-out');
        if (!ciEl?.value || !coEl?.value) {
            const today = new Date();
            today.setHours(0, 0, 0, 0);
            const tomorrow = new Date(today.getFullYear(), today.getMonth(), today.getDate() + 1);
            const ciKey = formatDateKeyLocal(today);
            const coKey = formatDateKeyLocal(tomorrow);
            if (ciEl) ciEl.value = ciKey;
            if (coEl) coEl.value = coKey;
            if (mbDateRangePicker) {
                mbDateRangePicker.setDate([today, tomorrow], false);
            } else {
                const rangeEl = document.getElementById('mb-date-range');
                if (rangeEl) rangeEl.value = `${ciKey} to ${coKey}`;
            }
        }
        mbRentManuallyEdited = false;
        populateRoomSelectModal(false);
        calculateBookingTotal();
        window.switchTab('new-booking');
    };

    window.openEditBooking = (bookingId) => {
        const booking = (allBookings || []).find(b => b.id === bookingId);
        if (!booking) {
            alert('Booking record not found.');
            return;
        }

        const visibleTab = document.querySelector('.tab-pane:not(.hidden)');
        editingBookingReturnTab = (visibleTab && visibleTab.id && visibleTab.id !== 'tab-new-booking')
            ? visibleTab.id.replace(/^tab-/, '')
            : 'reservations';
        editingBookingId = booking.id;
        setManualBookingModeUI(booking);

        const setVal = (id, val) => {
            const el = document.getElementById(id);
            if (el) el.value = val;
        };
        const toHHMM = (rawStr, ts, fallback) => {
            if (typeof rawStr === 'string' && /^\d{1,2}:\d{2}$/.test(rawStr.trim())) {
                const [h, m] = rawStr.trim().split(':');
                return `${h.padStart(2, '0')}:${m}`;
            }
            const d = new Date(Number(ts));
            if (Number(ts) > 0 && !Number.isNaN(d.getTime())) {
                return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
            }
            return fallback;
        };

        const ciDateObj = booking.checkInDate ? new Date(Number(booking.checkInDate)) : new Date();
        const coDateObj = booking.checkOutDate ? new Date(Number(booking.checkOutDate)) : new Date(ciDateObj.getTime() + 86400000);
        ciDateObj.setHours(0, 0, 0, 0);
        coDateObj.setHours(0, 0, 0, 0);
        const ciKey = formatDateKeyLocal(ciDateObj);
        const coKey = formatDateKeyLocal(coDateObj);
        setVal('mb-check-in', ciKey);
        setVal('mb-check-out', coKey);
        if (mbDateRangePicker) {
            mbDateRangePicker.setDate([ciDateObj, coDateObj], false);
        } else {
            setVal('mb-date-range', `${ciKey} to ${coKey}`);
        }
        setVal('mb-check-in-time', toHHMM(booking.checkInTime, booking.checkInDate, '13:00'));
        setVal('mb-check-out-time', toHHMM(booking.checkOutTime, booking.checkOutDate, '11:00'));

        const { code: phoneCode, number: phoneNum } = splitPhoneCountryCode(booking.guestPhone || '');
        setVal('mb-guest-name', booking.guestName || '');
        setVal('mb-country-code', phoneCode);
        setVal('mb-guest-contact', phoneNum);
        setVal('mb-id-type', booking.idType || 'Aadhaar Card');
        setVal('mb-id-number', booking.idNumber || '');
        setVal('mb-booking-source', booking.bookingSource || 'Direct / Walk-in');
        setVal('mb-commission', booking.commission || '0%');

        const adults = Math.max(1, Number(booking.numberOfAdults) || Number(booking.numberOfGuests) || 1);
        const children = Math.max(0, Number(booking.numberOfChildren) || 0);
        setVal('mb-adults', String(adults));
        setVal('mb-children', String(children));

        const savedRent = Number(booking.roomRent);
        mbRentManuallyEdited = true;
        populateRoomSelectModal(true);

        const roomSelect = document.getElementById('mb-room-type');
        if (roomSelect) {
            const targetCat = String(booking.roomCategoryId || '');
            const targetName = String(booking.roomType || '').trim().toLowerCase();
            let matchedVal = '';
            if (targetCat && [...roomSelect.options].some(o => o.value === targetCat)) {
                matchedVal = targetCat;
            } else if (targetName) {
                const matchRoom = allRooms.find(r => String(r.roomType || '').trim().toLowerCase() === targetName);
                if (matchRoom) matchedVal = getRoomCategoryId(matchRoom);
            }
            if (matchedVal) {
                roomSelect.value = matchedVal;
            }
        }
        updateManualRoomQuantityOptions();

        const qtySelect = document.getElementById('mb-room-quantity');
        const desiredQty = Math.max(1, Number(booking.roomQuantity) || 1);
        if (qtySelect) {
            if (![...qtySelect.options].some(o => o.value === String(desiredQty))) {
                qtySelect.add(new Option(String(desiredQty), String(desiredQty)));
            }
            qtySelect.value = String(desiredQty);
        }

        if (Number.isFinite(savedRent) && savedRent >= 0) {
            setVal('mb-rent', String(savedRent));
        }
        setVal('mb-discount', String(Number(booking.discount) || 0));
        setVal('mb-advance', String(Number(booking.advancePaid) || 0));
        const fullPayEl = document.getElementById('mb-full-pay');
        const totalAmt = Number(booking.totalAmount) || 0;
        const advAmt = Number(booking.advancePaid) || 0;
        if (fullPayEl) fullPayEl.checked = Boolean(booking.isFullPay || (totalAmt > 0 && advAmt >= totalAmt));

        calculateBookingTotal();
        window.switchTab('new-booking');
    };

    window.closeManualBooking = () => {
        const returnTab = editingBookingId ? (editingBookingReturnTab || 'reservations') : 'reservations';
        if (editingBookingId) {
            editingBookingId = null;
            setManualBookingModeUI(null);
            resetManualBookingForm();
        }
        window.switchTab(returnTab);
    };

    window.calculateBookingTotal = calculateBookingTotal;
    window.refreshManualRoomAvailability = refreshManualRoomAvailability;

    window.toggleFullPay = () => {
        calculateBookingTotal();
    };

    window.submitManualBooking = async () => {
        const guestName = document.getElementById('mb-guest-name')?.value.trim();
        const countryCode = document.getElementById('mb-country-code')?.value || '+91';
        const rawGuestContact = document.getElementById('mb-guest-contact')?.value.trim() || '';
        const guestContact = rawGuestContact
            ? (rawGuestContact.startsWith('+') ? rawGuestContact : `${countryCode} ${rawGuestContact}`)
            : '';
        const roomCategoryId = document.getElementById('mb-room-type')?.value;
        const roomQuantity = Number(document.getElementById('mb-room-quantity')?.value);
        const adults = Number(document.getElementById('mb-adults')?.value);
        const children = Number(document.getElementById('mb-children')?.value);
        const checkInVal = document.getElementById('mb-check-in')?.value;
        const checkOutVal = document.getElementById('mb-check-out')?.value;
        const checkInTimeRaw = document.getElementById('mb-check-in-time')?.value || '13:00';
        const checkOutTimeRaw = document.getElementById('mb-check-out-time')?.value || '11:00';

        const formatTime12h = hhmm => {
            const [hStr, mStr] = String(hhmm || '12:00').split(':');
            const h = Number(hStr);
            const m = Number(mStr);
            if (!Number.isFinite(h) || !Number.isFinite(m)) return '12:00 PM';
            const period = h >= 12 ? 'PM' : 'AM';
            const h12 = h % 12 === 0 ? 12 : h % 12;
            return `${h12}:${String(m).padStart(2, '0')} ${period}`;
        };
        const combineDateAndTime = combineDateAndTimeLocal;

        const idType = document.getElementById('mb-id-type')?.value || 'Aadhaar Card';
        const idNumber = document.getElementById('mb-id-number')?.value.trim() || '';
        const bookingSource = document.getElementById('mb-booking-source')?.value || 'Direct / Walk-in';
        const commission = document.getElementById('mb-commission')?.value.trim() || '0%';

        if (!guestName) {
            alert("Please enter guest name.");
            return;
        }
        const selectedRoom = allRooms.find(room => getRoomCategoryId(room) === roomCategoryId);
        const checkInDate = combineDateAndTime(checkInVal, checkInTimeRaw);
        const checkOutDate = combineDateAndTime(checkOutVal, checkOutTimeRaw);
        if (!selectedRoom || !Number.isInteger(roomQuantity) || roomQuantity < 1 ||
            !Number.isFinite(checkInDate) || !Number.isFinite(checkOutDate) || checkOutDate <= checkInDate) {
            alert('Select a room category, available room quantity, and valid stay dates & times.');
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
        const confirmButtonTop = document.getElementById('mb-confirm-booking-top');
        if (confirmButton) confirmButton.disabled = true;
        if (confirmButtonTop) confirmButtonTop.disabled = true;
        try {
            await loadCurrentTaxSettings().catch(err => console.warn('Tax reload skipped:', err));
            const amounts = calculateBookingTotal();
            if (!amounts) throw new Error('Review the room rent and discount before saving.');

            const isEdit = Boolean(editingBookingId);
            let existingBooking = null;
            if (isEdit) {
                const existingSnap = await db.ref(`hotels/${hotelId}/bookings/${editingBookingId}`).once('value');
                existingBooking = existingSnap.val() || allBookings.find(b => b.id === editingBookingId) || {};
            }

            const bookingId = isEdit ? editingBookingId : `bk_${Date.now()}`;
            const bookingNum = isEdit
                ? String(existingBooking.bookingNumber || bookingId.slice(-8))
                : Math.floor(1000000000 + Math.random() * 9000000000).toString();
            const invoiceNum = isEdit
                ? String(existingBooking.invoiceNumber || `INV-${bookingNum.slice(-6).toUpperCase()}`)
                : `INV-${bookingNum.slice(-6)}`;
            const checkInTimestamp = checkInDate;
            const checkOutTimestamp = checkOutDate;
            const checkInTimeLabel = formatTime12h(checkInTimeRaw);
            const checkOutTimeLabel = formatTime12h(checkOutTimeRaw);
            const rent = Number(document.getElementById('mb-rent')?.value || 0);
            const advance = Number(document.getElementById('mb-advance')?.value || 0);
            const discount = Number(document.getElementById('mb-discount')?.value || 0);

            const bookingPayload = {
                ...(isEdit ? existingBooking : {}),
                id: bookingId,
                bookingNumber: bookingNum,
                invoiceNumber: invoiceNum,
                hotelId,
                roomCategoryId,
                roomType: selectedRoom.roomType || 'Standard Room',
                roomQuantity,
                guestName,
                guestPhone: guestContact || '',
                idType,
                idNumber,
                bookingSource,
                commission,
                checkInDate: checkInTimestamp,
                checkOutDate: checkOutTimestamp,
                checkInTime: checkInTimeRaw,
                checkOutTime: checkOutTimeRaw,
                checkInTimeLabel,
                checkOutTimeLabel,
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
                paymentMode: (isEdit && existingBooking.paymentMode) ? existingBooking.paymentMode : 'Cash',
                numberOfGuests: adults + children,
                numberOfAdults: adults,
                numberOfChildren: children,
                status: (isEdit && existingBooking.status) ? existingBooking.status : 'BOOKED',
                bookingAgent: bookingSource || 'Manual Admin Portal',
                isFullPay: advance >= amounts.totalAmount,
                timestamp: (isEdit && existingBooking.timestamp) ? existingBooking.timestamp : Date.now(),
                ...(isEdit ? { updatedAt: Date.now() } : {})
            };

            const shouldCheckAvailability = !isEdit || !isBookingInactive(existingBooking);
            if (shouldCheckAvailability) {
                const roomSnapshot = await db.ref(`hotels/${hotelId}/rooms/${roomCategoryId}`).once('value');
                const rawRoom = roomSnapshot.val();
                if (!rawRoom || rawRoom.isAvailable === false) {
                    throw new Error('This room category is no longer available.');
                }
                const currentRoom = { ...rawRoom, roomCategoryId: rawRoom.roomCategoryId || roomCategoryId };
                const bookingsRef = db.ref(`hotels/${hotelId}/bookings`);
                const latestSnap = await bookingsRef.once('value');
                const latestBookings = bookingsFromValue(latestSnap.val());
                const bookingsForCheck = isEdit
                    ? latestBookings.filter(b => b.id !== bookingId)
                    : latestBookings;
                const availableUnits = getRoomAvailableUnits(
                    currentRoom,
                    bookingsForCheck,
                    checkInTimestamp,
                    checkOutTimestamp
                );
                if (availableUnits < roomQuantity) {
                    const blockers = getBlockingBookingsForRoom(currentRoom, bookingsForCheck, checkInTimestamp, checkOutTimestamp);
                    allBookings = latestBookings;
                    populateRoomSelectModal(mbRentManuallyEdited);
                    const details = blockers.length > 0
                        ? '\n\nActive overlapping booking(s):\n' + blockers.map(b => {
                            const fmt = ts => {
                                const d = new Date(Number(ts));
                                return Number.isNaN(d.getTime())
                                    ? '?'
                                    : d.toLocaleString('en-IN', { day: '2-digit', month: 'short', hour: 'numeric', minute: '2-digit', hour12: true });
                            };
                            return `• ${b.guestName || 'Guest'} (#${b.bookingNumber || b.id}) — ${String(b.status || 'BOOKED').toUpperCase()}, ${fmt(b.checkInDate)} → ${fmt(b.checkOutDate)}, ${Math.max(1, Number(b.roomQuantity) || 1)} room(s)`;
                        }).join('\n')
                        : '';
                    throw new Error(`Only ${availableUnits} room(s) available for those dates & times. Please choose another quantity or date.${details}`);
                }
            }

            // Write directly to bookings/{bookingId} to avoid parent-node transaction conflicts & match DB rules
            await db.ref(`hotels/${hotelId}/bookings/${bookingId}`).set(bookingPayload);

            // Immediately reflect the change locally
            const existingIdx = allBookings.findIndex(b => b.id === bookingId);
            if (existingIdx >= 0) {
                allBookings[existingIdx] = bookingPayload;
            } else {
                allBookings.push(bookingPayload);
            }

            const returnTab = isEdit ? (editingBookingReturnTab || 'reservations') : 'reservations';
            editingBookingId = null;
            setManualBookingModeUI(null);
            alert(isEdit ? `Booking Updated Successfully! BK# ${bookingNum}` : `Booking Created Successfully! ID: ${bookingNum}`);
            resetManualBookingForm();
            if (!isEdit) {
                clearReservationFilters();
            } else {
                applyReservationFilters();
            }
            renderDashboardStats(allBookings, allRooms);
            renderDashboardFeed();
            filterGuestLedger();
            renderFinanceTab();
            renderMonthlyCalendar();
            syncRatesToolsUI();
            window.switchTab(returnTab);
        } catch (error) {
            console.error('Manual booking save failed:', error);
            alert(`Booking could not be saved: ${error.message}`);
        } finally {
            if (confirmButton) confirmButton.disabled = !taxSettingsLoaded;
            if (confirmButtonTop) confirmButtonTop.disabled = false;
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

    function renderBookingActionsModalState() {
        const booking = (allBookings || []).find(b => b.id === activeBookingActionId);
        if (!booking) {
            window.closeBookingActionsModal();
            return;
        }
        const status = String(booking.status || 'BOOKED').toUpperCase();
        const isClosed = status === 'CANCELLED' || status === 'CANCELED' || status === 'COMPLETED' || status === 'CHECKED_OUT' || status === 'NO_SHOW';

        const summaryEl = document.getElementById('ba-summary');
        if (summaryEl) {
            summaryEl.replaceChildren();
            const fmt = ts => ts ? new Date(Number(ts)).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' }) : '—';
            const titleEl = document.createElement('strong');
            titleEl.textContent = `${booking.guestName || 'Guest'} (${booking.bookingNumber || booking.id})`;
            const roomLine = document.createElement('span');
            roomLine.textContent = `${booking.roomType || booking.roomCategoryId || 'Room'} • ${fmt(booking.checkInDate)} → ${fmt(booking.checkOutDate)}`;
            const statusLine = document.createElement('span');
            statusLine.textContent = `Current status: ${status.replace(/_/g, ' ')}`;
            summaryEl.append(titleEl, roomLine, statusLine);
        }

        const dateBtn = document.getElementById('ba-date-change-btn');
        const cancelBtn = document.getElementById('ba-cancel-btn');
        const noShowBtn = document.getElementById('ba-noshow-btn');
        const noShowHint = document.getElementById('ba-noshow-hint');

        if (dateBtn) dateBtn.disabled = isClosed;
        if (cancelBtn) cancelBtn.disabled = isClosed;

        const eligibility = getNoShowEligibility(booking);
        if (noShowBtn) noShowBtn.disabled = !eligibility.allowed;
        if (noShowHint) noShowHint.textContent = eligibility.reason;

        const inInput = document.getElementById('ba-new-checkin');
        const outInput = document.getElementById('ba-new-checkout');
        if (inInput && booking.checkInDate) inInput.value = formatDateKeyLocal(new Date(Number(booking.checkInDate)));
        if (outInput && booking.checkOutDate) outInput.value = formatDateKeyLocal(new Date(Number(booking.checkOutDate)));
    }
    window.refreshBookingActionsModal = renderBookingActionsModalState;

    window.openBookingActionsModal = (bookingId, initialMode = '') => {
        activeBookingActionId = bookingId;
        document.getElementById('ba-date-change-panel')?.classList.toggle('hidden', initialMode !== 'date-change');
        document.getElementById('ba-cancel-panel')?.classList.toggle('hidden', initialMode !== 'cancel');
        const statusEl = document.getElementById('ba-action-status');
        if (statusEl) statusEl.textContent = '';
        const noteEl = document.getElementById('ba-date-note');
        const reasonEl = document.getElementById('ba-cancel-reason');
        if (noteEl) noteEl.value = '';
        if (reasonEl) reasonEl.value = '';
        renderBookingActionsModalState();
        document.getElementById('booking-actions-modal')?.classList.remove('hidden');
    };

    window.closeBookingActionsModal = () => {
        activeBookingActionId = null;
        document.getElementById('booking-actions-modal')?.classList.add('hidden');
    };

    window.toggleBookingDateChangeForm = (forceOpen) => {
        const panel = document.getElementById('ba-date-change-panel');
        if (!panel) return;
        const show = typeof forceOpen === 'boolean' ? forceOpen : panel.classList.contains('hidden');
        panel.classList.toggle('hidden', !show);
        if (show) document.getElementById('ba-cancel-panel')?.classList.add('hidden');
    };

    window.toggleBookingCancelConfirm = (forceOpen) => {
        const panel = document.getElementById('ba-cancel-panel');
        if (!panel) return;
        const show = typeof forceOpen === 'boolean' ? forceOpen : panel.classList.contains('hidden');
        panel.classList.toggle('hidden', !show);
        if (show) document.getElementById('ba-date-change-panel')?.classList.add('hidden');
    };

    window.submitBookingDateChange = async () => {
        const booking = (allBookings || []).find(b => b.id === activeBookingActionId);
        const statusEl = document.getElementById('ba-action-status');
        if (!booking) return;

        const inDate = parseDateKeyLocal(document.getElementById('ba-new-checkin')?.value);
        const outDate = parseDateKeyLocal(document.getElementById('ba-new-checkout')?.value);
        if (!inDate || !outDate || outDate.getTime() <= inDate.getTime()) {
            if (statusEl) statusEl.textContent = 'Check-out date must be after check-in date.';
            return;
        }

        const nights = Math.max(1, Math.round((outDate.getTime() - inDate.getTime()) / 86400000));
        const updates = {
            checkInDate: inDate.getTime(),
            checkOutDate: outDate.getTime(),
            nights,
            dateChangeNote: document.getElementById('ba-date-note')?.value.trim() || '',
            dateChangeRequestedAt: Date.now()
        };

        const rent = Number(booking.roomRent);
        if (Number.isFinite(rent) && rent > 0) {
            const amounts = calculateBookingAmounts({
                roomRent: rent,
                nights,
                roomQuantity: Math.max(1, Number(booking.roomQuantity) || 1),
                discountPercent: Number(booking.discountPercent) || 0,
                taxSettings: currentTaxSettings
            });
            updates.gstAmount = amounts.gstAmount;
            updates.totalAmount = amounts.totalAmount;
        }

        if (statusEl) statusEl.textContent = 'Updating booking dates…';
        try {
            await db.ref(`hotels/${getHotelId()}/bookings/${booking.id}`).update(updates);
            if (statusEl) statusEl.textContent = 'Booking dates updated.';
            document.getElementById('ba-date-change-panel')?.classList.add('hidden');
            renderBookingActionsModalState();
        } catch (err) {
            if (statusEl) statusEl.textContent = `Could not update dates: ${err.message}`;
        }
    };

    window.submitBookingCancelRequest = async () => {
        const booking = (allBookings || []).find(b => b.id === activeBookingActionId);
        const statusEl = document.getElementById('ba-action-status');
        if (!booking) return;

        if (statusEl) statusEl.textContent = 'Cancelling reservation…';
        try {
            await db.ref(`hotels/${getHotelId()}/bookings/${booking.id}`).update({
                status: 'CANCELLED',
                cancellationReason: document.getElementById('ba-cancel-reason')?.value.trim() || '',
                cancelledAt: Date.now()
            });
            // Update local cache immediately so room frees up & status badge updates without waiting for round-trip
            const localMatch = (allBookings || []).find(b => b.id === booking.id);
            if (localMatch) {
                localMatch.status = 'CANCELLED';
                localMatch.cancelledAt = Date.now();
            }
            populateRoomSelectModal(mbRentManuallyEdited);
            calculateBookingTotal();
            renderMonthlyCalendar();
            syncRatesToolsUI();
            applyReservationFilters();
            filterGuestLedger();
            renderDashboardFeed();
            renderDashboardStats(allBookings, allRooms);
            if (statusEl) statusEl.textContent = 'Reservation cancelled.';
            document.getElementById('ba-cancel-panel')?.classList.add('hidden');
            renderBookingActionsModalState();
        } catch (err) {
            if (statusEl) statusEl.textContent = `Could not cancel: ${err.message}`;
        }
    };

    async function markBookingAsNoShow(booking, statusEl = null) {
        if (!booking) return;
        const eligibility = getNoShowEligibility(booking);
        if (!eligibility.allowed) {
            if (statusEl) statusEl.textContent = eligibility.reason;
            else alert(eligibility.reason);
            return;
        }
        if (!confirm(`Mark ${booking.guestName || 'this booking'} as a No-Show? Room inventory will be released.`)) return;

        if (statusEl) statusEl.textContent = 'Marking as no-show…';
        try {
            await db.ref(`hotels/${getHotelId()}/bookings/${booking.id}`).update({
                status: 'NO_SHOW',
                markedNoShowAt: Date.now()
            });
            const localMatch = (allBookings || []).find(b => b.id === booking.id);
            if (localMatch) {
                localMatch.status = 'NO_SHOW';
                localMatch.markedNoShowAt = Date.now();
            }
            populateRoomSelectModal(mbRentManuallyEdited);
            calculateBookingTotal();
            renderMonthlyCalendar();
            syncRatesToolsUI();
            applyReservationFilters();
            filterGuestLedger();
            renderDashboardFeed();
            renderDashboardStats(allBookings, allRooms);
            if (statusEl) statusEl.textContent = 'Marked as no-show.';
            if (activeBookingActionId === booking.id) renderBookingActionsModalState();
        } catch (err) {
            if (statusEl) statusEl.textContent = `Could not mark as no-show: ${err.message}`;
            else alert(`Could not mark as no-show: ${err.message}`);
        }
    }

    window.submitBookingNoShow = () => {
        const booking = (allBookings || []).find(b => b.id === activeBookingActionId);
        return markBookingAsNoShow(booking, document.getElementById('ba-action-status'));
    };

    window.submitBookingNoShowDirect = (bookingId) => {
        const booking = (allBookings || []).find(b => b.id === bookingId);
        return markBookingAsNoShow(booking, null);
    };

    function appendRoomBedRow(bed = { type: '', count: 1 }, allowRemove = true) {
        const container = document.getElementById('room-bed-arrangements');
        if (!container) return;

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
            ${allowRemove ? '<button type="button" class="btn btn-danger btn-sm room-bed-remove" aria-label="Remove bed arrangement">Remove</button>' : ''}
        `;
        const typeEl = row.querySelector('.room-bed-type');
        const countEl = row.querySelector('.room-bed-count');
        if (bed?.type) {
            if (![...typeEl.options].some(opt => opt.value === bed.type)) {
                typeEl.add(new Option(bed.type, bed.type));
            }
            typeEl.value = bed.type;
        }
        if (bed?.count && countEl) {
            countEl.value = String(Math.min(10, Math.max(1, Number(bed.count) || 1)));
        }
        row.querySelector('.room-bed-remove')?.addEventListener('click', () => row.remove());
        container.append(row);
    }

    function openRoomFormModal(existingRoom = null) {
        editingRoomCategoryId = existingRoom ? getRoomCategoryId(existingRoom) : null;
        const modalTitleEl = document.getElementById('add-room-modal-title');
        const saveBtnEl = document.getElementById('save-new-room-button');
        if (modalTitleEl) {
            modalTitleEl.textContent = existingRoom ? `Edit room: ${existingRoom.roomType || 'Room'}` : 'Create a new room';
        }
        if (saveBtnEl) {
            saveBtnEl.textContent = existingRoom ? 'Update Room' : 'Save Room';
        }

        const roomAmenitiesState = existingRoom
            ? normalizeRoomAmenities(existingRoom.amenities)
            : currentRoomAmenities;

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
                    <div id="room-bed-arrangements"></div>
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
                            <label><input type="radio" name="room-bathroom-private" value="yes" checked required> Yes</label>
                            <label><input type="radio" name="room-bathroom-private" value="no" required> No</label>
                        </fieldset>
                    </div>
                </section>

                <section class="room-form-section">
                    <h3>Room amenities</h3>
                    <div class="room-form-grid">
                        <fieldset class="room-specific-amenities room-form-grid-full">
                            <legend>Room amenities</legend>
                            <p>Choose amenities for this room. Property-wide selections are preselected as a starting point.</p>
                            <div class="room-specific-amenity-grid">
                                ${ROOM_AMENITIES.map(amenity => `
                                    <label class="room-specific-amenity">
                                        <input type="checkbox" id="new-room-amenity-${amenity.id}" ${roomAmenitiesState[amenity.id] ? 'checked' : ''}>
                                        <span>${amenity.icon} ${amenity.label}</span>
                                    </label>
                                `).join('')}
                            </div>
                        </fieldset>
                    </div>
                </section>
            `;
            setRoomFormStatus('');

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

            if (existingRoom) {
                if (existingRoom.roomType) {
                    if (![...typeSelect.options].some(opt => opt.value === existingRoom.roomType)) {
                        typeSelect.add(new Option(existingRoom.roomType, existingRoom.roomType), typeSelect.options.length - 1);
                    }
                    typeSelect.value = existingRoom.roomType;
                }
                const unitsEl = document.getElementById('new-room-units');
                if (unitsEl && existingRoom.totalUnits) {
                    unitsEl.value = String(Math.min(50, Math.max(1, Number(existingRoom.totalUnits) || 1)));
                }
                const maxAdultsEl = document.getElementById('new-room-max-adults');
                if (maxAdultsEl) {
                    const adultsVal = existingRoom.maxAdults ?? existingRoom.maxGuests ?? 2;
                    maxAdultsEl.value = String(Math.min(20, Math.max(1, Number(adultsVal) || 2)));
                }
                const maxChildrenEl = document.getElementById('new-room-max-children');
                if (maxChildrenEl) {
                    maxChildrenEl.value = String(Math.min(20, Math.max(0, Number(existingRoom.maxChildren) || 0)));
                }
                const sizeEl = document.getElementById('new-room-size');
                if (sizeEl && existingRoom.roomSize) {
                    sizeEl.value = String(existingRoom.roomSize);
                }
                const bathEl = document.getElementById('new-room-bathrooms');
                if (bathEl && existingRoom.numberOfBathrooms !== undefined) {
                    bathEl.value = String(Math.min(10, Math.max(0, Number(existingRoom.numberOfBathrooms) || 0)));
                }
                const privateRadioVal = existingRoom.bathroomPrivate === false ? 'no' : 'yes';
                const privateRadio = document.querySelector(`input[name="room-bathroom-private"][value="${privateRadioVal}"]`);
                if (privateRadio) privateRadio.checked = true;
            }

            const initialBeds = Array.isArray(existingRoom?.bedArrangements) && existingRoom.bedArrangements.length > 0
                ? existingRoom.bedArrangements
                : existingRoom?.bedType
                    ? String(existingRoom.bedType).split('+').map(part => {
                        const match = part.trim().match(/^(\d+)\s*x\s*(.+)$/i);
                        return match
                            ? { count: Number(match[1]) || 1, type: match[2].trim() }
                            : { count: 1, type: part.trim() };
                    }).filter(b => b.type)
                    : [{ type: '', count: 1 }];
            (initialBeds.length > 0 ? initialBeds : [{ type: '', count: 1 }]).forEach((bed, idx) => {
                appendRoomBedRow(bed, idx > 0);
            });

            document.getElementById('add-room-bed')?.addEventListener('click', () => {
                appendRoomBedRow({ type: '', count: 1 }, true);
            });
        }
        document.getElementById('add-room-modal').classList.remove('hidden');
    }

    window.openAddRoomModal = () => openRoomFormModal(null);

    window.openEditRoomModal = (roomCategoryId) => {
        const room = allRooms.find(r => getRoomCategoryId(r) === String(roomCategoryId || ''));
        if (!room) {
            alert('Room category could not be found.');
            return;
        }
        openRoomFormModal(room);
    };

    window.closeAddRoomModal = () => {
        editingRoomCategoryId = null;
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

        const existingRoom = editingRoomCategoryId
            ? allRooms.find(room => getRoomCategoryId(room) === editingRoomCategoryId)
            : null;
        const baseCategoryId = makeRoomCategoryId(roomType);
        let roomCategoryId = editingRoomCategoryId || baseCategoryId;
        const hotelId = getHotelId();

        // Check both local state and live server keys to prevent overwriting an existing room
        if (!editingRoomCategoryId) {
            const existingLocalIds = new Set(allRooms.map(room => getRoomCategoryId(room)));
            if (existingLocalIds.has(roomCategoryId)) {
                roomCategoryId = `${baseCategoryId}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`;
            } else {
                try {
                    const liveSnap = await db.ref(`hotels/${hotelId}/rooms/${roomCategoryId}`).once('value');
                    if (liveSnap.exists()) {
                        roomCategoryId = `${baseCategoryId}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`;
                    }
                } catch (_) { /* ignore check failure; write proceeds */ }
            }
        }

        const saveButton = document.getElementById('save-new-room-button');
        const closeButton = document.getElementById('close-add-room-modal');
        if (saveButton) saveButton.disabled = true;
        if (closeButton) closeButton.disabled = true;

        const amenities = normalizeRoomAmenities(Object.fromEntries(
            ROOM_AMENITIES.map(amenity => [
                amenity.id,
                document.getElementById(`new-room-amenity-${amenity.id}`)?.checked === true
            ])
        ));

        try {
            const bedType = bedArrangements.map(bed => `${bed.count} x ${bed.type}`).join(' + ');
            const rawRoomObj = {
                ...(existingRoom || {}),
                roomCategoryId,
                roomType,
                totalUnits: units,
                hotelId,
                imageUrl: existingRoom?.imageUrl || '',
                ...(existingRoom?.imageStoragePath ? { imageStoragePath: existingRoom.imageStoragePath } : {}),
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
            // Remove any undefined values so Firebase set() never rejects the payload
            const roomObj = Object.fromEntries(
                Object.entries(rawRoomObj).filter(([, val]) => val !== undefined)
            );

            setRoomFormStatus('Saving room details…');
            await db.ref(`hotels/${hotelId}/rooms/${roomCategoryId}`).set(roomObj);

            // Optimistically update local state & re-render immediately
            const normalizedSaved = {
                ...roomObj,
                roomCategoryId,
                roomNumber: roomObj.roomNumber || roomCategoryId,
                roomType: roomObj.roomType || `Room ${roomCategoryId}`,
                basePrice: Number(roomObj.basePrice ?? roomObj.price ?? 1500),
                totalUnits: Math.max(1, Number(roomObj.totalUnits) || 1),
                isAvailable: roomObj.isAvailable !== false
            };
            const existingIdx = allRooms.findIndex(r => getRoomCategoryId(r) === roomCategoryId);
            if (existingIdx >= 0) allRooms[existingIdx] = normalizedSaved;
            else allRooms.push(normalizedSaved);

            try {
                renderRoomDetails(allRooms, document.getElementById('room-details-container'));
            } catch (err) {
                console.error('Immediate renderRoomDetails failed:', err);
            }
            const safeRefresh = (label, fn) => {
                try { fn(); } catch (err) { console.error(`${label} failed:`, err); }
            };
            safeRefresh('renderMonthlyCalendar', () => renderMonthlyCalendar());
            safeRefresh('renderDashboardStats', () => renderDashboardStats(allBookings, allRooms));
            safeRefresh('renderChannelManager', () => renderChannelManager());
            safeRefresh('syncRatesToolsUI', () => syncRatesToolsUI());
            safeRefresh('populateRoomSelectModal', () => populateRoomSelectModal());

            setRoomFormStatus('Room details saved successfully.');
            window.closeAddRoomModal();
        } catch (error) {
            console.error('Room details save failed:', error);
            setRoomFormStatus(`Room could not be saved: ${error.message}`, true);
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

    window.applyBulkOpenCloseRooms = async () => {
        const startDate = parseDateKeyLocal(document.getElementById('ocr-start-date')?.value);
        const endDate = parseDateKeyLocal(document.getElementById('ocr-end-date')?.value);
        const statusEl = document.getElementById('ocr-save-status');
        if (!startDate || !endDate || endDate < startDate) {
            if (statusEl) statusEl.textContent = 'Select a valid start and end date range.';
            return;
        }
        const selectedWeekdays = new Set(
            [...document.querySelectorAll('#ocr-weekdays input:checked')].map(el => Number(el.value))
        );
        const roomScope = document.getElementById('ocr-room-select')?.value || 'ALL';
        const openSelected = document.getElementById('ocr-status-select')?.value !== 'closed';
        const hotelId = getHotelId();
        const patch = {};
        const iter = new Date(startDate.getTime());
        let count = 0;

        while (iter.getTime() <= endDate.getTime() && count < 366) {
            if (selectedWeekdays.has(iter.getDay())) {
                const key = formatDateKeyLocal(iter);
                const existing = calendarDatesConfig?.[key] || {};
                if (roomScope === 'ALL') {
                    patch[`hotels/${hotelId}/property_config/calendarDates/${key}`] = {
                        ...existing,
                        isOpen: openSelected
                    };
                } else {
                    const closedRooms = { ...(existing.closedRooms || {}) };
                    if (openSelected) delete closedRooms[roomScope];
                    else closedRooms[roomScope] = true;
                    patch[`hotels/${hotelId}/property_config/calendarDates/${key}`] = {
                        ...existing,
                        closedRooms
                    };
                }
                count++;
            }
            iter.setDate(iter.getDate() + 1);
        }

        if (count === 0) {
            if (statusEl) statusEl.textContent = 'No dates matched the selected weekdays.';
            return;
        }
        if (statusEl) statusEl.textContent = 'Updating room availability…';
        try {
            await db.ref().update(patch);
            if (statusEl) statusEl.textContent = `Updated ${count} date(s) (${openSelected ? 'Open' : 'Closed'}).`;
        } catch (err) {
            if (statusEl) statusEl.textContent = `Update failed: ${err.message}`;
        }
    };

    window.copyRatesToFutureDates = async () => {
        const srcStart = parseDateKeyLocal(document.getElementById('cr-source-start')?.value);
        const srcEnd = parseDateKeyLocal(document.getElementById('cr-source-end')?.value);
        const tgtStart = parseDateKeyLocal(document.getElementById('cr-target-start')?.value);
        const tgtEnd = parseDateKeyLocal(document.getElementById('cr-target-end')?.value);
        const statusEl = document.getElementById('cr-save-status');
        if (!srcStart || !srcEnd || !tgtStart || !tgtEnd || srcEnd < srcStart || tgtEnd < tgtStart) {
            if (statusEl) statusEl.textContent = 'Please select valid source and target date ranges.';
            return;
        }

        const overrideRaw = document.getElementById('cr-override-price')?.value;
        const overridePrice = overrideRaw !== '' && Number(overrideRaw) > 0 ? Number(overrideRaw) : null;
        const sourceConfigs = [];
        const sIter = new Date(srcStart.getTime());
        while (sIter.getTime() <= srcEnd.getTime() && sourceConfigs.length < 366) {
            const sKey = formatDateKeyLocal(sIter);
            sourceConfigs.push(calendarDatesConfig?.[sKey] || {});
            sIter.setDate(sIter.getDate() + 1);
        }

        const hotelId = getHotelId();
        const patch = {};
        const tIter = new Date(tgtStart.getTime());
        let idx = 0;
        while (tIter.getTime() <= tgtEnd.getTime() && idx < 366) {
            const tKey = formatDateKeyLocal(tIter);
            const src = sourceConfigs[idx % sourceConfigs.length] || {};
            const basePrice = overridePrice ?? (Number(src.basePrice) > 0 ? Number(src.basePrice) : getDefaultRoomBasePrice());
            patch[`hotels/${hotelId}/property_config/calendarDates/${tKey}`] = {
                ...(calendarDatesConfig?.[tKey] || {}),
                isOpen: src.isOpen !== false,
                basePrice,
                roomsToSell: src.roomsToSell ?? null,
                ratePlanPrices: {
                    ...(src.ratePlanPrices || {}),
                    'Standard Rate': basePrice,
                    'Early booker rate plan (15+ days)': Math.round(basePrice * 0.9 * 10) / 10
                }
            };
            tIter.setDate(tIter.getDate() + 1);
            idx++;
        }

        if (statusEl) statusEl.textContent = 'Copying rates…';
        try {
            await db.ref().update(patch);
            if (statusEl) statusEl.textContent = `Copied rates across ${idx} target date(s).`;
        } catch (err) {
            if (statusEl) statusEl.textContent = `Copy failed: ${err.message}`;
        }
    };

    window.saveDynamicRestrictions = () => savePropertyConfigNode('dynamicRestrictions', {
        minStay: Math.max(1, Number(document.getElementById('drr-min-stay')?.value) || 1),
        maxStay: Math.max(1, Number(document.getElementById('drr-max-stay')?.value) || 30),
        cutoffHours: Math.max(0, Number(document.getElementById('drr-cutoff-hours')?.value) || 0),
        leadDays: Math.max(0, Number(document.getElementById('drr-lead-days')?.value) || 0),
        closedToArrival: Boolean(document.getElementById('drr-closed-arrival')?.checked),
        autoCloseOnZero: Boolean(document.getElementById('drr-auto-close')?.checked),
        updatedAt: Date.now()
    }, 'drr-save-status', 'Dynamic restriction rules saved.');

    window.saveRatePlansConfig = () => {
        const plans = getActiveRatePlansList().map((plan, idx) => {
            const isStandard = (idx === 0 || plan.id === 'standard' || plan.isDefault === true);
            const activeEl = document.querySelector(`input[data-rp-active-idx="${idx}"]`);
            const discEl = document.querySelector(`input[data-rp-discount-idx="${idx}"]`);
            return {
                ...plan,
                isActive: isStandard ? true : (activeEl ? activeEl.checked : plan.isActive !== false),
                discountPct: isStandard ? 0 : (discEl ? Math.max(0, Math.min(80, Number(discEl.value) || 0)) : (Number(plan.discountPct) || 0))
            };
        });
        return savePropertyConfigNode('ratePlans', plans, 'rp-save-status', 'Rate plans saved.');
    };

    window.addRatePlanItem = async () => {
        const nameInput = document.getElementById('rp-new-name');
        const discInput = document.getElementById('rp-new-discount');
        const minNightsInput = document.getElementById('rp-new-min-nights');
        const refSelect = document.getElementById('rp-new-refundable');
        const statusEl = document.getElementById('rp-save-status');

        const name = nameInput?.value.trim() || '';
        if (!name) {
            if (statusEl) statusEl.textContent = 'Please enter a rate plan name first.';
            return;
        }

        const discountPct = Math.max(0, Math.min(80, Number(discInput?.value) || 0));
        const minNights = Math.max(1, Number(minNightsInput?.value) || 1);
        const refundable = refSelect?.value !== 'false';

        const currentPlans = getActiveRatePlansList().map((plan, idx) => {
            const isStandard = (idx === 0 || plan.id === 'standard' || plan.isDefault === true);
            const activeEl = document.querySelector(`input[data-rp-active-idx="${idx}"]`);
            const discEl = document.querySelector(`input[data-rp-discount-idx="${idx}"]`);
            return {
                ...plan,
                isActive: isStandard ? true : (activeEl ? activeEl.checked : plan.isActive !== false),
                discountPct: isStandard ? 0 : (discEl ? Math.max(0, Math.min(80, Number(discEl.value) || 0)) : (Number(plan.discountPct) || 0))
            };
        });

        currentPlans.push({
            id: `rp_${Date.now()}`,
            name,
            discountPct,
            minNights,
            refundable,
            isActive: true
        });

        await savePropertyConfigNode('ratePlans', currentPlans, 'rp-save-status', 'Rate plan added and saved.');
        if (nameInput) nameInput.value = '';
        if (discInput) discInput.value = '';
        if (minNightsInput) minNightsInput.value = '1';
        if (refSelect) refSelect.value = 'true';
        renderRatePlansEditor();
    };

    window.removeRatePlanItem = async (idx) => {
        if (idx === 0) {
            const statusEl = document.getElementById('rp-save-status');
            if (statusEl) statusEl.textContent = 'Standard Rate Plan cannot be removed.';
            return;
        }
        const currentPlans = getActiveRatePlansList();
        const updatedPlans = currentPlans.filter((_, i) => i !== idx);
        await savePropertyConfigNode('ratePlans', updatedPlans, 'rp-save-status', 'Rate plan removed.');
        renderRatePlansEditor();
    };

    window.renderAgentsTab = renderAgentsTab;

    window.openAddAgentModal = () => {
        document.getElementById('add-agent-modal')?.classList.remove('hidden');
    };

    window.closeAddAgentModal = () => {
        document.getElementById('add-agent-modal')?.classList.add('hidden');
    };

    window.saveAgentPartner = async () => {
        const nameInput = document.getElementById('ag-name');
        const typeSelect = document.getElementById('ag-type');
        const commInput = document.getElementById('ag-commission');
        const phoneInput = document.getElementById('ag-phone');
        const emailInput = document.getElementById('ag-email');
        const statusEl = document.getElementById('ag-save-status');

        const name = nameInput?.value.trim() || '';
        if (!name) {
            if (statusEl) statusEl.textContent = 'Please enter agent or company name.';
            return;
        }

        const agents = getActiveAgentsList();
        agents.push({
            id: `ag_${Date.now()}`,
            name,
            category: typeSelect?.value || 'Travel Agent',
            commission: commInput?.value.trim() || '0%',
            phone: phoneInput?.value.trim() || '—',
            email: emailInput?.value.trim() || '—',
            isActive: true
        });

        await savePropertyConfigNode('agents', agents, 'ag-save-status', 'Agent added successfully.');
        if (nameInput) nameInput.value = '';
        if (phoneInput) phoneInput.value = '';
        if (emailInput) emailInput.value = '';
        closeAddAgentModal();
        renderAgentsTab();
    };

    window.removeAgentPartner = async (idx) => {
        const agents = getActiveAgentsList();
        if (idx < 0 || idx >= agents.length) return;
        const updated = agents.filter((_, i) => i !== idx);
        await savePropertyConfigNode('agents', updated, 'ag-save-status', 'Agent removed.');
        renderAgentsTab();
    };

    window.addValueAddItem = async () => {
        const titleInput = document.getElementById('va-new-title');
        const priceInput = document.getElementById('va-new-price');
        const title = titleInput?.value.trim() || '';
        const statusEl = document.getElementById('va-save-status');
        if (!title) {
            if (statusEl) statusEl.textContent = 'Enter a perk title first.';
            return;
        }
        const items = getActiveValueAddsList();
        items.push({
            id: `va_${Date.now()}`,
            title,
            description: 'Custom property value add',
            price: Math.max(0, Number(priceInput?.value) || 0),
            isActive: true
        });
        await savePropertyConfigNode('valueAdds', items, 'va-save-status', 'Value add added and saved.');
        if (titleInput) titleInput.value = '';
        if (priceInput) priceInput.value = '';
    };

    window.removeValueAddItem = (idx) => {
        const items = getActiveValueAddsList().filter((_, i) => i !== idx);
        return savePropertyConfigNode('valueAdds', items, 'va-save-status', 'Value add removed.');
    };

    window.saveValueAddsConfig = () => {
        const items = getActiveValueAddsList().map((item, idx) => {
            const chk = document.querySelector(`input[data-va-active-idx="${idx}"]`);
            return { ...item, isActive: chk ? chk.checked : item.isActive === true };
        });
        return savePropertyConfigNode('valueAdds', items, 'va-save-status', 'Value adds saved.');
    };

    window.savePricingPerGuest = () => savePropertyConfigNode('guestPricing', {
        twoGuestsPct: Math.max(0, Number(document.getElementById('ppg-two-guests')?.value) || 0),
        threeGuestsPct: Math.max(0, Number(document.getElementById('ppg-three-guests')?.value) || 0),
        fourGuestsPct: Math.max(0, Number(document.getElementById('ppg-four-guests')?.value) || 0),
        extraAdultFee: Math.max(0, Number(document.getElementById('ppg-extra-bed')?.value) || 0),
        updatedAt: Date.now()
    }, 'ppg-save-status', 'Pricing per guest saved.');

    window.saveCountryRates = () => savePropertyConfigNode('countryRates', {
        market: document.getElementById('ctr-market')?.value || 'IN',
        discountPct: Math.max(0, Math.min(60, Number(document.getElementById('ctr-discount')?.value) || 0)),
        enabled: Boolean(document.getElementById('ctr-enabled')?.checked),
        updatedAt: Date.now()
    }, 'ctr-save-status', 'Country rates saved.');

    window.saveMobileRates = () => savePropertyConfigNode('mobileRates', {
        discountPct: Math.max(0, Math.min(50, Number(document.getElementById('mob-discount')?.value) || 0)),
        minNights: Math.max(1, Number(document.getElementById('mob-min-nights')?.value) || 1),
        enabled: Boolean(document.getElementById('mob-enabled')?.checked),
        updatedAt: Date.now()
    }, 'mob-save-status', 'Mobile rates saved.');

    window.saveChildRates = () => {
        const existingPolicies = propertyConfigData?.propertyPolicies || {};
        return savePropertyConfigNode('propertyPolicies', {
            ...existingPolicies,
            minChildAge: Math.max(0, Math.min(17, Number(document.getElementById('ch-free-age')?.value) || 0)),
            childRatePercent: Math.max(0, Math.min(100, Number(document.getElementById('ch-paid-percent')?.value) || 0)),
            allowChildren: Boolean(document.getElementById('ch-allow-children')?.checked),
            updatedAt: Date.now()
        }, 'ch-save-status', 'Child rates saved.');
    };

    window.selectCalendarDate = (dateKey, isShift = false) => {
        if (!dateKey) return;
        const todayKey = formatDateKeyLocal(new Date());
        if (dateKey < todayKey) return;
        if (isShift && calSelectedStart && calSelectedStart >= todayKey) {
            calSelectedEnd = dateKey;
        } else {
            calSelectedStart = dateKey;
            calSelectedEnd = dateKey;
        }
        const statusEl = document.getElementById('cal-save-status');
        if (statusEl) statusEl.textContent = '';
        renderMonthlyCalendar();
    };

    window.onCalendarDateInputsChange = () => {
        const startVal = document.getElementById('cal-edit-start')?.value;
        const endVal = document.getElementById('cal-edit-end')?.value;
        if (startVal) calSelectedStart = startVal;
        if (endVal) calSelectedEnd = endVal;
        renderMonthlyCalendar();
    };

    window.onCalendarEditorInput = () => {
        const priceVal = Number(document.getElementById('cal-edit-price')?.value || 0);
        const earlyInput = document.getElementById('cal-edit-early-price');
        if (earlyInput) earlyInput.value = String(Math.round(Math.max(0, priceVal) * 0.9 * 10) / 10);
    };

    window.cancelCalendarSelection = () => {
        const statusEl = document.getElementById('cal-save-status');
        if (statusEl) statusEl.textContent = '';
        syncCalendarEditorFromSelection();
    };

    window.saveCalendarDateChanges = async () => {
        ensureCalendarSelectionDefaults();
        const startKey = calSelectedStart <= calSelectedEnd ? calSelectedStart : calSelectedEnd;
        const endKey = calSelectedStart <= calSelectedEnd ? calSelectedEnd : calSelectedStart;
        const todayKey = formatDateKeyLocal(new Date());
        const saveBtn = document.getElementById('cal-save-btn');
        const statusEl = document.getElementById('cal-save-status');

        if (startKey < todayKey) {
            if (statusEl) statusEl.textContent = 'Past dates cannot be edited.';
            if (saveBtn) saveBtn.disabled = false;
            return;
        }

        const startDate = parseDateKeyLocal(startKey);
        const endDate = parseDateKeyLocal(endKey);
        if (!startDate || !endDate) return;

        const openRadio = document.querySelector('input[name="cal-open-status"]:checked')?.value || 'open';
        const rateRadio = document.querySelector('input[name="cal-rate-status"]:checked')?.value || 'open';
        const isOpen = openRadio === 'open' && rateRadio === 'open';
        const price = Math.max(0, Number(document.getElementById('cal-edit-price')?.value) || getDefaultRoomBasePrice());
        const sellVal = document.getElementById('cal-edit-rooms-to-sell')?.value;
        const roomsToSell = sellVal !== '' && sellVal !== undefined ? Number(sellVal) : null;

        if (saveBtn) saveBtn.disabled = true;
        if (statusEl) statusEl.textContent = 'Saving calendar updates…';

        const hotelId = getHotelId();
        const patch = {};
        const iter = new Date(startDate.getTime());
        let guard = 0;
        while (iter.getTime() <= endDate.getTime() && guard < 366) {
            const key = formatDateKeyLocal(iter);
            const existing = calendarDatesConfig?.[key] || {};
            patch[`hotels/${hotelId}/property_config/calendarDates/${key}`] = {
                ...existing,
                isOpen,
                basePrice: price,
                roomsToSell,
                ratePlanPrices: {
                    ...(existing.ratePlanPrices || {}),
                    'Standard Rate': price,
                    'Early booker rate plan (15+ days)': Math.round(price * 0.9 * 10) / 10
                }
            };
            iter.setDate(iter.getDate() + 1);
            guard++;
        }

        try {
            await db.ref().update(patch);
            if (statusEl) statusEl.textContent = `Saved ${guard} ${guard === 1 ? 'date' : 'dates'}.`;
            const updatedEl = document.getElementById('cal-last-updated');
            if (updatedEl) {
                updatedEl.textContent = new Date().toLocaleString('en-IN', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
            }
        } catch (err) {
            if (statusEl) statusEl.textContent = `Save failed: ${err.message}`;
        } finally {
            if (saveBtn) saveBtn.disabled = false;
        }
    };

    window.calShiftMonth = (delta) => {
        calBaseMonth = new Date(calBaseMonth.getFullYear(), calBaseMonth.getMonth() + delta, 1);
        renderMonthlyCalendar();
    };

    window.setCalendarMonth = (ymStr) => {
        const [y, m] = String(ymStr || '').split('-').map(Number);
        if (!Number.isFinite(y) || !Number.isFinite(m)) return;
        calBaseMonth = new Date(y, m - 1, 1);
        renderMonthlyCalendar();
    };

    window.calGoToday = () => {
        const now = new Date();
        calBaseMonth = new Date(now.getFullYear(), now.getMonth(), 1);
        const todayKey = formatDateKeyLocal(now);
        calSelectedStart = todayKey;
        calSelectedEnd = todayKey;
        renderMonthlyCalendar();
    };

    window.toggleMoreFilters = () => {
        const panel = document.getElementById('filters-expanded-panel');
        if (panel) panel.classList.toggle('hidden');
    };
}

// Initialize modular Rates & Availability controller
ratesAvailabilityController = createRatesAvailabilityController({
    getRooms: () => allRooms,
    getBookings: () => allBookings,
    getPropertyConfig: () => propertyConfigData,
    getCalendarDates: () => calendarDatesConfig,
    getHotelId: () => getHotelId(),
    getDb: () => db,
    getDefaultRoomBasePrice: () => getDefaultRoomBasePrice(),
    renderMonthlyCalendar: () => renderMonthlyCalendar(),
    jumpToMonthlyDate: (dateObj, dateKey) => {
        calBaseMonth = new Date(dateObj.getFullYear(), dateObj.getMonth(), 1);
        calSelectedStart = dateKey;
        calSelectedEnd = dateKey;
        renderMonthlyCalendar();
    }
});

// Bind all global window functions immediately at top-level module load
bindGlobalFunctions();

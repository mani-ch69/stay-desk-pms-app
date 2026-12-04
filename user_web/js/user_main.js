import {
    auth,
    createEmailAccount,
    db,
    getHotelId,
    signInAnonymously,
    signInWithEmail,
    signInWithGoogle,
    signOut
} from './services/firebaseService.js';
import { renderPropertyAmenities, renderUserRooms } from './components/userUI.js?v=property-amenities';
import { normalizeRoomAmenities } from './utils/roomAmenities.js?v=room-amenities';
import { getRoomAvailableUnits, normalizeRoomIdentifier } from './utils/availabilityUtils.js?v=guest-availability';
import {
    DEFAULT_TAX_SETTINGS,
    calculateBookingAmounts,
    normalizeTaxSettings
} from './utils/taxUtils.js?v=service-charge-label';

let selectedRoomType = "";
let selectedRoomPrice = 1500;
let selectedRoomNumber = "";
let currentTaxSettings = { ...DEFAULT_TAX_SETTINGS };
let currentGstNumber = '';
let taxSettingsReady = false;
let taxSettingsError = '';
let currentRoomAmenities = normalizeRoomAmenities();
let availableRooms = [];
let propertyPhotos = [];
let allBookings = [];
let roomsLoaded = false;
let roomsLoadError = '';
let bookingsLoaded = false;
let bookingsLoadError = '';
let availabilitySearch = null;
let selectedRoomQuantity = 1;
let selectedGuestCount = 2;
const guestOccupancy = { adults: 2, children: 0, rooms: 1 };

function parseDateValue(value) {
    if (!value) return NaN;
    const time = Date.parse(value);
    return Number.isFinite(time) ? time : NaN;
}

function localDateInputValue(date) {
    const pad = value => String(value).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function addDateInputDays(value, days) {
    const time = parseDateValue(value);
    return Number.isFinite(time) ? new Date(time + days * 86400000).toISOString().split('T')[0] : '';
}

function setAvailabilityMessage(message, state = '') {
    const messageElement = document.getElementById('availability-message');
    if (!messageElement) return;
    messageElement.textContent = message;
    if (state) messageElement.dataset.state = state;
    else delete messageElement.dataset.state;
}

function refreshRoomResults() {
    if (!roomsLoaded) return;
    if (!availabilitySearch) {
        renderUserRooms(availableRooms, document.getElementById('rooms-grid'), currentRoomAmenities, propertyPhotos);
        return;
    }

    if (!bookingsLoaded) {
        renderUserRooms([], document.getElementById('rooms-grid'), currentRoomAmenities, propertyPhotos);
        setAvailabilityMessage(bookingsLoadError
            ? `Unable to load current bookings: ${bookingsLoadError}`
            : 'Loading current bookings…', bookingsLoadError ? 'error' : '');
        return;
    }

    const { checkInTime, checkOutTime, adults, children, rooms } = availabilitySearch;
    const guestCount = adults + children;
    const roomsForDates = availableRooms.map(room => {
        const availableUnits = getRoomAvailableUnits(room, allBookings, checkInTime, checkOutTime);
        const requestedUnits = Math.min(rooms, availableUnits);
        const maxGuests = Math.max(1, Number(room.maxGuests) || 2);
        return {
            ...room,
            availabilityChecked: true,
            availableUnits,
            requestedUnits,
            guestCount,
            canFitGuests: requestedUnits > 0 && maxGuests * requestedUnits >= guestCount
        };
    }).filter(room => room.availableUnits > 0);

    const totalAvailable = roomsForDates.reduce((total, room) => total + room.availableUnits, 0);
    const hasCapacity = roomsForDates.some(room => room.canFitGuests);
    renderUserRooms(roomsForDates, document.getElementById('rooms-grid'), currentRoomAmenities, propertyPhotos);

    if (totalAvailable === 0) {
        setAvailabilityMessage('No rooms are available for your selected dates.', 'error');
    } else if (totalAvailable < rooms) {
        setAvailabilityMessage(
            `We have only ${totalAvailable} ${totalAvailable === 1 ? 'room' : 'rooms'} available for your selected dates.`,
            'error'
        );
    } else if (!hasCapacity) {
        setAvailabilityMessage('Rooms are available, but they cannot accommodate all selected guests in this room selection.', 'error');
    } else {
        setAvailabilityMessage(`${totalAvailable} ${totalAvailable === 1 ? 'room' : 'rooms'} available for your selected dates.`, 'success');
    }
}

window.onload = async () => {
    console.log("Guest Website Initializing...");

    // Prefill dates
    const today = localDateInputValue(new Date());
    const tomorrow = addDateInputDays(today, 1);

    if (document.getElementById('check-in-date')) document.getElementById('check-in-date').value = today;
    if (document.getElementById('check-out-date')) document.getElementById('check-out-date').value = tomorrow;
    if (document.getElementById('hero-check-in')) document.getElementById('hero-check-in').value = today;
    if (document.getElementById('hero-check-out')) document.getElementById('hero-check-out').value = tomorrow;
    for (const id of ['check-in-date', 'hero-check-in']) {
        const input = document.getElementById(id);
        if (input) input.min = today;
    }
    for (const id of ['check-out-date', 'hero-check-out']) {
        const input = document.getElementById(id);
        if (input) input.min = tomorrow;
    }

    try {
        await signInAnonymously();
        startRealtimeSync();
    } catch (e) {
        console.error("Firebase Connection Error:", e);
        taxSettingsError = `Unable to load hotel tax settings: ${e.message}`;
        const estimate = document.getElementById('booking-tax-estimate');
        if (estimate) estimate.textContent = taxSettingsError;
        const confirmButton = document.getElementById('btn-confirm-booking');
        if (confirmButton) confirmButton.disabled = true;
        setAvailabilityMessage(`Unable to connect to hotel data: ${e.message}`, 'error');
    }

    bindUserFunctions();
};

function startRealtimeSync() {
    const hotelId = getHotelId();

    // Business Details Sync
    db.ref(`hotels/${hotelId}/business_details`).on('value', snap => {
        const d = snap.val() || { hotelName: "Stay Desk" };
        currentRoomAmenities = normalizeRoomAmenities(d.roomAmenities);
        renderPropertyAmenities(currentRoomAmenities, document.getElementById('property-amenities-grid'));
        refreshRoomResults();
        try {
            currentTaxSettings = normalizeTaxSettings(d);
            currentGstNumber = d.gstNumber || '';
            taxSettingsReady = true;
            taxSettingsError = '';
            const confirmButton = document.getElementById('btn-confirm-booking');
            if (confirmButton) confirmButton.disabled = false;
            updateBookingEstimate();
        } catch (error) {
            console.error('Unable to load hotel tax settings:', error);
            taxSettingsReady = false;
            taxSettingsError = `Unable to load hotel tax settings: ${error.message}`;
            const confirmButton = document.getElementById('btn-confirm-booking');
            if (confirmButton) confirmButton.disabled = true;
            const estimate = document.getElementById('booking-tax-estimate');
            if (estimate) estimate.textContent = taxSettingsError;
        }
        const hotelName = typeof d.hotelName === 'string' && d.hotelName.trim() ? d.hotelName.trim() : 'Stay Desk';
        const hotelNameElement = document.getElementById('hotel-name');
        if (hotelNameElement) hotelNameElement.textContent = hotelName;
        const heroHotelName = document.getElementById('hero-hotel-name');
        if (heroHotelName) heroHotelName.textContent = hotelName;
    }, error => {
        console.error('Hotel tax settings read failed:', error);
        taxSettingsReady = false;
        taxSettingsError = `Unable to load hotel tax settings: ${error.message}`;
        const confirmButton = document.getElementById('btn-confirm-booking');
        if (confirmButton) confirmButton.disabled = true;
        const estimate = document.getElementById('booking-tax-estimate');
        if (estimate) estimate.textContent = taxSettingsError;
        const amenitiesGrid = document.getElementById('property-amenities-grid');
        if (amenitiesGrid) {
            amenitiesGrid.innerHTML = '<p class="amenities-placeholder">Unable to load property amenities.</p>';
        }
    });

    // Rooms Sync
    db.ref(`hotels/${hotelId}/rooms`).on('value', snap => {
        availableRooms = [];
        if (snap.exists()) {
            snap.forEach(c => {
                const room = c.val() || {};
                availableRooms.push({ ...room, roomNumber: room.roomNumber || c.key });
            });
        }
        roomsLoaded = true;
        roomsLoadError = '';
        refreshRoomResults();
    }, error => {
        console.error('Hotel room inventory read failed:', error);
        roomsLoadError = error.message || 'Unknown database error';
        setAvailabilityMessage(`Unable to load room inventory: ${error.message}`, 'error');
    });

    // Property gallery photos are shared by the guest room cards.
    db.ref(`hotels/${hotelId}/property_photos/main_gallery`).on('value', snap => {
        propertyPhotos = [];
        if (snap.exists()) {
            snap.forEach(photoSnapshot => {
                const photo = photoSnapshot.val();
                if (!photo || typeof photo.downloadURL !== 'string') return;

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

                propertyPhotos.push({
                    url: imageUrl.href,
                    name: photo.name || 'Property photo'
                });
            });
        }
        refreshRoomResults();
    }, error => {
        console.error('Property photo gallery read failed:', error);
    });

    db.ref(`hotels/${hotelId}/bookings`).on('value', snap => {
        allBookings = [];
        if (snap.exists()) {
            snap.forEach(c => {
                const booking = c.val() || {};
                allBookings.push({ ...booking, id: booking.id || c.key });
            });
        }
        bookingsLoaded = true;
        bookingsLoadError = '';
        refreshRoomResults();
    }, error => {
        console.error('Hotel booking availability read failed:', error);
        bookingsLoadError = error.message || 'Unknown database error';
        bookingsLoaded = false;
        refreshRoomResults();
    });
}

function updateBookingEstimate() {
    const estimate = document.getElementById('booking-tax-estimate');
    const confirmButton = document.getElementById('btn-confirm-booking');
    if (!taxSettingsReady) {
        if (estimate) estimate.textContent = taxSettingsError || 'Loading hotel tax settings…';
        if (confirmButton) confirmButton.disabled = true;
        return null;
    }

    const checkInVal = document.getElementById('check-in-date')?.value;
    const checkOutVal = document.getElementById('check-out-date')?.value;
    const checkInTime = parseDateValue(checkInVal);
    const checkOutTime = parseDateValue(checkOutVal);
    if (!Number.isFinite(checkInTime) || !Number.isFinite(checkOutTime) || checkOutTime <= checkInTime) {
        if (estimate) estimate.textContent = 'Select valid check-in and check-out dates.';
        if (confirmButton) confirmButton.disabled = true;
        return null;
    }
    const nights = Math.round((checkOutTime - checkInTime) / 86400000);

    try {
        const amounts = calculateBookingAmounts({
            roomRent: selectedRoomPrice,
            nights,
            roomQuantity: selectedRoomQuantity,
            taxSettings: currentTaxSettings
        });
        const formatCurrency = amount => `₹${Number(amount).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
        const taxMode = amounts.priceIncludesTax ? 'included' : 'added';
        const serviceChargeText = amounts.otherChargePercent > 0
            ? `Service charge: ${formatCurrency(amounts.otherChargeAmount)}. `
            : '';
        if (estimate) {
            estimate.textContent =
                `${selectedRoomQuantity} ${selectedRoomQuantity === 1 ? 'room' : 'rooms'} · ${nights} night(s) · ` +
                `${amounts.gstRate}% GST ${taxMode} (${formatCurrency(amounts.gstAmount)}). ` +
                `${serviceChargeText}Total: ${formatCurrency(amounts.totalAmount)}. ` +
                `${amounts.itcEligible ? 'ITC available.' : 'ITC not available.'}`;
        }
        return amounts;
    } catch (error) {
        console.error('Guest booking amount calculation failed:', error);
        if (estimate) estimate.textContent = `Unable to calculate booking total: ${error.message}`;
        if (confirmButton) confirmButton.disabled = true;
        return null;
    }
}

function bindUserFunctions() {
    const occupancy = guestOccupancy;
    const occupancyLimits = {
        adults: { min: 1, max: 20 },
        children: { min: 0, max: 20 },
        rooms: { min: 1, max: 10 }
    };
    const occupancyTrigger = document.getElementById('hero-guests-trigger');
    const occupancyPopover = document.getElementById('guest-occupancy-popover');
    const occupancySummary = document.getElementById('hero-guests-summary');
    const closeOccupancyPopover = () => {
        occupancyPopover?.classList.add('hidden');
        occupancyTrigger?.setAttribute('aria-expanded', 'false');
    };
    const updateOccupancy = () => {
        Object.entries(occupancy).forEach(([key, count]) => {
            const countElement = document.getElementById(`${key}-count`);
            if (countElement) countElement.textContent = String(count);
            document.querySelectorAll(`[data-count-target="${key}"]`).forEach(button => {
                const adjustment = Number(button.dataset.adjust);
                button.disabled = adjustment < 0
                    ? count <= occupancyLimits[key].min
                    : count >= occupancyLimits[key].max;
            });
        });

        if (occupancySummary) {
            const childrenLabel = occupancy.children === 1 ? 'child' : 'children';
            occupancySummary.textContent =
                `${occupancy.adults} ${occupancy.adults === 1 ? 'adult' : 'adults'} · ` +
                `${occupancy.children} ${childrenLabel} · ` +
                `${occupancy.rooms} ${occupancy.rooms === 1 ? 'room' : 'rooms'}`;
        }
    };
    const invalidateAvailabilitySearch = () => {
        availabilitySearch = null;
        setAvailabilityMessage('Check availability to update the rooms for your selection.');
        refreshRoomResults();
    };

    occupancyTrigger?.addEventListener('click', () => {
        const isOpen = occupancyPopover && !occupancyPopover.classList.contains('hidden');
        if (isOpen) {
            closeOccupancyPopover();
        } else {
            occupancyPopover?.classList.remove('hidden');
            occupancyTrigger.setAttribute('aria-expanded', 'true');
        }
    });
    document.querySelectorAll('[data-count-target]').forEach(button => {
        button.addEventListener('click', () => {
            const key = button.dataset.countTarget;
            const adjustment = Number(button.dataset.adjust);
            if (!Object.prototype.hasOwnProperty.call(occupancy, key)) return;
            occupancy[key] = Math.min(
                occupancyLimits[key].max,
                Math.max(occupancyLimits[key].min, occupancy[key] + adjustment)
            );
            updateOccupancy();
            invalidateAvailabilitySearch();
        });
    });
    document.getElementById('guest-occupancy-done')?.addEventListener('click', () => {
        closeOccupancyPopover();
        occupancyTrigger?.focus();
    });
    document.addEventListener('click', event => {
        if (!event.target.closest('.availability-guests')) closeOccupancyPopover();
    });
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape') closeOccupancyPopover();
    });

    const checkInInput = document.getElementById('hero-check-in');
    const checkOutInput = document.getElementById('hero-check-out');
    const updateSearchDateLimits = () => {
        if (checkInInput && checkOutInput) {
            const checkInTime = parseDateValue(checkInInput.value);
            if (Number.isFinite(checkInTime)) {
                const minCheckOut = addDateInputDays(checkInInput.value, 1);
                checkOutInput.min = minCheckOut;
                if (checkOutInput.value && checkOutInput.value < minCheckOut) checkOutInput.value = minCheckOut;
            }
        }
        invalidateAvailabilitySearch();
    };
    checkInInput?.addEventListener('change', updateSearchDateLimits);
    checkOutInput?.addEventListener('change', invalidateAvailabilitySearch);
    updateOccupancy();

    document.getElementById('btn-check-availability')?.addEventListener('click', () => {
        if (roomsLoadError) {
            setAvailabilityMessage(`Unable to load room inventory: ${roomsLoadError}`, 'error');
            return;
        }
        if (bookingsLoadError) {
            setAvailabilityMessage(`Unable to load current bookings: ${bookingsLoadError}`, 'error');
            return;
        }
        if (!roomsLoaded || !bookingsLoaded) {
            setAvailabilityMessage('Room availability is still loading. Please try again shortly.');
            return;
        }

        const checkInDate = checkInInput?.value || '';
        const checkOutDate = checkOutInput?.value || '';
        const checkInTime = parseDateValue(checkInDate);
        const checkOutTime = parseDateValue(checkOutDate);
        const today = localDateInputValue(new Date());
        if (!Number.isFinite(checkInTime) || !Number.isFinite(checkOutTime)) {
            setAvailabilityMessage('Select both check-in and check-out dates.', 'error');
            return;
        }
        if (checkInDate < today) {
            setAvailabilityMessage('Check-in cannot be in the past.', 'error');
            return;
        }
        if (checkOutTime <= checkInTime) {
            setAvailabilityMessage('Check-out must be after check-in.', 'error');
            return;
        }

        availabilitySearch = {
            checkInDate,
            checkOutDate,
            checkInTime,
            checkOutTime,
            adults: occupancy.adults,
            children: occupancy.children,
            rooms: occupancy.rooms
        };
        refreshRoomResults();
        window.scrollToRooms?.();
    });

    const accountTrigger = document.getElementById('guest-account-trigger');
    const profileMenu = document.getElementById('guest-profile-menu');
    const authModal = document.getElementById('guest-auth-modal');
    const authMessage = document.getElementById('guest-auth-message');
    const profileIcon = document.getElementById('guest-profile-icon');
    const profileInitials = document.getElementById('guest-profile-initials');
    const profilePhoto = document.getElementById('guest-profile-photo');

    const getProfileInitials = user => {
        const name = user.displayName || user.email || '';
        return name.split(/[\s@._-]+/).filter(Boolean).slice(0, 2).map(part => part[0]).join('').toUpperCase();
    };

    const updateAccountUI = user => {
        const signedInUser = user && !user.isAnonymous ? user : null;
        if (accountTrigger) {
            const label = signedInUser ? `Profile for ${signedInUser.displayName || signedInUser.email}` : 'Login or profile';
            accountTrigger.setAttribute('aria-label', label);
            accountTrigger.title = label;
            accountTrigger.setAttribute('aria-expanded', 'false');
        }
        if (profileMenu) profileMenu.classList.add('hidden');
        const name = document.getElementById('guest-profile-name');
        const email = document.getElementById('guest-profile-email');
        if (name) name.textContent = signedInUser?.displayName || signedInUser?.email || 'Guest';
        if (email) email.textContent = signedInUser?.email || '';
        profilePhoto?.classList.add('hidden');
        profileInitials?.classList.add('hidden');
        profileIcon?.classList.toggle('hidden', Boolean(signedInUser));
        if (signedInUser?.photoURL && profilePhoto) {
            profilePhoto.src = signedInUser.photoURL;
            profilePhoto.classList.remove('hidden');
        } else if (signedInUser && profileInitials) {
            profileInitials.textContent = getProfileInitials(signedInUser);
            profileInitials.classList.remove('hidden');
        }
    };

    profilePhoto?.addEventListener('error', () => {
        profilePhoto.classList.add('hidden');
        if (auth.currentUser && !auth.currentUser.isAnonymous && profileInitials) {
            profileInitials.textContent = getProfileInitials(auth.currentUser);
            profileInitials.classList.remove('hidden');
        } else {
            profileIcon?.classList.remove('hidden');
        }
    });

    const closeGuestAuth = () => {
        authModal?.classList.add('hidden');
        if (authMessage) authMessage.textContent = '';
    };

    const showGuestAuthMessage = error => {
        if (authMessage) authMessage.textContent = error.message || 'Unable to sign in. Please try again.';
    };

    const setGuestAuthBusy = busy => {
        document.querySelectorAll('.guest-auth-form button[type="submit"], #guest-google-login').forEach(button => {
            button.disabled = busy;
        });
    };

    accountTrigger?.addEventListener('click', () => {
        if (!auth.currentUser || auth.currentUser.isAnonymous) {
            authModal?.classList.remove('hidden');
            document.getElementById('guest-login-email')?.focus();
            return;
        }
        profileMenu?.classList.toggle('hidden');
        accountTrigger.setAttribute('aria-expanded', String(!profileMenu?.classList.contains('hidden')));
    });

    document.getElementById('guest-auth-close')?.addEventListener('click', closeGuestAuth);
    authModal?.addEventListener('click', event => {
        if (event.target === authModal) closeGuestAuth();
    });
    document.getElementById('show-guest-signup')?.addEventListener('click', () => {
        document.getElementById('guest-login-form')?.classList.add('hidden');
        document.getElementById('guest-signup-form')?.classList.remove('hidden');
        document.getElementById('guest-auth-title').textContent = 'Create your account';
        if (authMessage) authMessage.textContent = '';
    });
    document.getElementById('show-guest-login')?.addEventListener('click', () => {
        document.getElementById('guest-signup-form')?.classList.add('hidden');
        document.getElementById('guest-login-form')?.classList.remove('hidden');
        document.getElementById('guest-auth-title').textContent = 'Welcome back';
        if (authMessage) authMessage.textContent = '';
    });

    document.getElementById('guest-login-form')?.addEventListener('submit', async event => {
        event.preventDefault();
        setGuestAuthBusy(true);
        try {
            await signInWithEmail(
                document.getElementById('guest-login-email').value.trim(),
                document.getElementById('guest-login-password').value
            );
            closeGuestAuth();
        } catch (error) {
            console.error('Guest email login failed:', error);
            showGuestAuthMessage(error);
        } finally {
            setGuestAuthBusy(false);
        }
    });

    document.getElementById('guest-signup-form')?.addEventListener('submit', async event => {
        event.preventDefault();
        setGuestAuthBusy(true);
        try {
            const credential = await createEmailAccount(
                document.getElementById('guest-signup-email').value.trim(),
                document.getElementById('guest-signup-password').value
            );
            try {
                await credential.user.updateProfile({
                    displayName: document.getElementById('guest-signup-name').value.trim()
                });
            } catch (error) {
                console.error('Guest profile name update failed:', error);
                showGuestAuthMessage(`Account created, but the profile name could not be saved: ${error.message}`);
                return;
            }
            closeGuestAuth();
            updateAccountUI(credential.user);
        } catch (error) {
            console.error('Guest account creation failed:', error);
            showGuestAuthMessage(error);
        } finally {
            setGuestAuthBusy(false);
        }
    });

    document.getElementById('guest-google-login')?.addEventListener('click', async () => {
        setGuestAuthBusy(true);
        try {
            await signInWithGoogle();
            closeGuestAuth();
        } catch (error) {
            console.error('Guest Google login failed:', error);
            showGuestAuthMessage(error);
        } finally {
            setGuestAuthBusy(false);
        }
    });

    document.getElementById('guest-sign-out')?.addEventListener('click', async () => {
        try {
            await signOut();
            await signInAnonymously();
            profileMenu?.classList.add('hidden');
        } catch (error) {
            console.error('Guest sign out failed:', error);
            if (authMessage) {
                authMessage.textContent = `Unable to sign out: ${error.message}`;
                authModal?.classList.remove('hidden');
            }
        }
    });

    auth.onAuthStateChanged(updateAccountUI);
    updateAccountUI(auth.currentUser);

    window.openBookingModal = (roomType, price, roomNumber, roomQuantity, availableUnits, guestCount) => {
        if (price === undefined || price === null || price === '' ||
            !Number.isFinite(Number(price)) || Number(price) < 0) {
            alert('Room pricing is not configured yet. Please contact the property.');
            return;
        }
        const quantity = Number(roomQuantity);
        const available = Number(availableUnits);
        if (!Number.isInteger(quantity) || quantity < 1 || !Number.isInteger(available) || quantity > available) {
            alert('Please check availability again before booking this room.');
            return;
        }
        selectedRoomType = roomType || "Deluxe Room";
        selectedRoomPrice = Number(price);
        selectedRoomNumber = roomNumber || "101";
        selectedRoomQuantity = quantity;
        selectedGuestCount = Math.max(1, Number(guestCount) || guestOccupancy.adults + guestOccupancy.children);

        const typeEl = document.getElementById('modal-room-type');
        if (typeEl) {
            const roomLabel = selectedRoomQuantity === 1 ? 'room' : 'rooms';
            typeEl.textContent = `${selectedRoomType} × ${selectedRoomQuantity} ${roomLabel} (₹${selectedRoomPrice}/night each)`;
        }

        const heroCheckIn = document.getElementById('hero-check-in')?.value || '';
        const heroCheckOut = document.getElementById('hero-check-out')?.value || '';
        const bookingCheckIn = document.getElementById('check-in-date');
        const bookingCheckOut = document.getElementById('check-out-date');
        if (bookingCheckIn) bookingCheckIn.value = heroCheckIn;
        if (bookingCheckOut) bookingCheckOut.value = heroCheckOut;
        if (bookingCheckIn) bookingCheckIn.min = localDateInputValue(new Date());
        if (bookingCheckOut && heroCheckIn) {
            const minCheckOut = addDateInputDays(heroCheckIn, 1);
            bookingCheckOut.min = minCheckOut;
        }

        const modal = document.getElementById('booking-modal');
        if (modal) modal.classList.remove('hidden');
        updateBookingEstimate();
    };

    window.closeBookingModal = () => {
        const modal = document.getElementById('booking-modal');
        if (modal) modal.classList.add('hidden');
    };

    const confirmBtn = document.getElementById('btn-confirm-booking');
    if (confirmBtn) {
        confirmBtn.onclick = async () => {
            const guestName = document.getElementById('guest-name')?.value.trim();
            const guestPhone = document.getElementById('guest-phone')?.value.trim();
            const checkInVal = document.getElementById('check-in-date')?.value;
            const checkOutVal = document.getElementById('check-out-date')?.value;

            if (!guestName || !guestPhone) {
                alert("Please enter your name and phone number.");
                return;
            }

            if (!taxSettingsReady) {
                alert('Hotel tax settings are still loading. Please try again in a moment.');
                return;
            }

            const checkInTime = parseDateValue(checkInVal);
            const checkOutTime = parseDateValue(checkOutVal);
            const today = localDateInputValue(new Date());
            if (!Number.isFinite(checkInTime) || !Number.isFinite(checkOutTime) ||
                checkInVal < today || checkOutTime <= checkInTime) {
                alert('Select valid check-in and check-out dates before booking.');
                return;
            }
            if (!bookingsLoaded) {
                alert('Current room availability could not be verified. Please try again shortly.');
                return;
            }
            const diffDays = Math.round((checkOutTime - checkInTime) / 86400000);
            let amounts;
            try {
                amounts = calculateBookingAmounts({
                    roomRent: selectedRoomPrice,
                    nights: diffDays,
                    roomQuantity: selectedRoomQuantity,
                    taxSettings: currentTaxSettings
                });
            } catch (error) {
                console.error('Guest booking amount calculation failed:', error);
                alert(`Unable to calculate booking total: ${error.message}`);
                return;
            }

            const hotelId = getHotelId();
            const bookingsPath = `hotels/${hotelId}/bookings`;
            try {
                const [roomsSnapshot, bookingsSnapshot] = await Promise.all([
                    db.ref(`hotels/${hotelId}/rooms`).once('value'),
                    db.ref(bookingsPath).once('value')
                ]);
                let selectedRoom = null;
                if (roomsSnapshot.exists()) {
                    roomsSnapshot.forEach(roomSnapshot => {
                        const room = roomSnapshot.val() || {};
                        const roomNumber = room.roomNumber || roomSnapshot.key;
                        if (normalizeRoomIdentifier(roomNumber) === normalizeRoomIdentifier(selectedRoomNumber)) {
                            selectedRoom = { ...room, roomNumber };
                        }
                    });
                }
                if (!selectedRoom || selectedRoom.isAvailable === false) {
                    alert('This room is no longer available. Please search again.');
                    return;
                }
                const livePrice = Number(selectedRoom.basePrice ?? selectedRoom.price);
                if (!Number.isFinite(livePrice) || livePrice !== selectedRoomPrice) {
                    alert('The room price has changed. Please search again to review the current price.');
                    return;
                }
                const latestBookings = [];
                if (bookingsSnapshot.exists()) {
                    bookingsSnapshot.forEach(bookingSnapshot => latestBookings.push(bookingSnapshot.val() || {}));
                }
                const liveAvailability = getRoomAvailableUnits(selectedRoom, latestBookings, checkInTime, checkOutTime);
                if (liveAvailability < selectedRoomQuantity) {
                    alert(`We have only ${liveAvailability} ${liveAvailability === 1 ? 'room' : 'rooms'} left for these dates. Please search again.`);
                    return;
                }
                const liveMaxGuests = Math.max(1, Number(selectedRoom.maxGuests) || 2);
                if (liveMaxGuests * selectedRoomQuantity < selectedGuestCount) {
                    alert('This room selection cannot accommodate all selected guests. Please choose another room or change the occupancy.');
                    return;
                }
            } catch (error) {
                console.error('Guest booking availability recheck failed:', error);
                alert(`Unable to verify room availability: ${error.message}`);
                return;
            }

            const bookingId = "web_" + Date.now() + "_" + Math.random().toString(36).slice(2, 8);
            const bookingNum = Math.floor(1000000000 + Math.random() * 9000000000).toString();

            const bookingData = {
                id: bookingId,
                bookingNumber: bookingNum,
                hotelId: hotelId,
                roomNumber: selectedRoomNumber || selectedRoomType,
                roomType: selectedRoomType,
                roomQuantity: selectedRoomQuantity,
                guestName: guestName,
                guestPhone: guestPhone,
                checkInDate: checkInTime,
                checkOutDate: checkOutTime,
                roomRent: selectedRoomPrice,
                roomSubtotal: amounts.roomSubtotal,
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
                advancePaid: 0.0,
                paymentMode: "Online / At Desk",
                numberOfGuests: selectedGuestCount,
                numberOfAdults: guestOccupancy.adults,
                numberOfChildren: guestOccupancy.children,
                travellingForWork: document.getElementById('travelling-for-work')?.checked === true,
                travellingWithPets: document.getElementById('travelling-with-pets')?.checked === true,
                status: "BOOKED",
                bookingAgent: "Website Direct",
                timestamp: Date.now()
            };

            confirmBtn.disabled = true;
            try {
                await db.ref(`${bookingsPath}/${bookingId}`).set(bookingData);
                window.closeBookingModal();
                const formatCurrency = amount => `₹${Number(amount).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
                const idSpan = document.getElementById('success-booking-id');
                if (idSpan) idSpan.innerText = `#${bookingNum}`;
                const totalEl = document.getElementById('success-booking-total');
                if (totalEl) totalEl.textContent = `Total: ${formatCurrency(amounts.totalAmount)}`;
                const taxSummaryEl = document.getElementById('success-booking-tax-summary');
                if (taxSummaryEl) {
                    const taxMode = amounts.priceIncludesTax ? 'included' : 'added';
                    taxSummaryEl.textContent =
                        `${amounts.gstRate}% GST ${taxMode}: ${formatCurrency(amounts.gstAmount)}. ` +
                        `Service charge: ${formatCurrency(amounts.otherChargeAmount)}.`;
                }
                const successModal = document.getElementById('success-modal');
                if (successModal) successModal.classList.remove('hidden');
            } catch (error) {
                console.error('Guest reservation failed:', error);
                alert(`Reservation failed: ${error.message}`);
            } finally {
                confirmBtn.disabled = !taxSettingsReady;
            }
        };
    }

    document.getElementById('check-in-date')?.addEventListener('change', () => {
        const checkInValue = document.getElementById('check-in-date').value;
        const checkOutInput = document.getElementById('check-out-date');
        const checkInTime = parseDateValue(checkInValue);
        if (checkOutInput && Number.isFinite(checkInTime)) {
            const minCheckOut = addDateInputDays(checkInValue, 1);
            checkOutInput.min = minCheckOut;
            if (checkOutInput.value && checkOutInput.value < minCheckOut) checkOutInput.value = minCheckOut;
        }
        updateBookingEstimate();
    });
    document.getElementById('check-out-date')?.addEventListener('change', updateBookingEstimate);
}

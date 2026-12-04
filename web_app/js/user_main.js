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

window.onload = async () => {
    console.log("Guest Website Initializing...");

    // Prefill dates
    const today = new Date().toISOString().split('T')[0];
    const tomorrow = new Date(Date.now() + 86400000).toISOString().split('T')[0];

    if (document.getElementById('check-in-date')) document.getElementById('check-in-date').value = today;
    if (document.getElementById('check-out-date')) document.getElementById('check-out-date').value = tomorrow;
    if (document.getElementById('hero-check-in')) document.getElementById('hero-check-in').value = today;
    if (document.getElementById('hero-check-out')) document.getElementById('hero-check-out').value = tomorrow;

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
        renderUserRooms(availableRooms, document.getElementById('rooms-grid'), currentRoomAmenities, propertyPhotos);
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
        const hotelNameElement = document.getElementById('hotel-name');
        if (hotelNameElement) {
            const hotelName = (d.hotelName || 'Stay Desk').trim() || 'Stay Desk';
            hotelNameElement.textContent = hotelName;
        }
        const heroTitle = document.querySelector('.hero-title');
        if (heroTitle && d.hotelName) heroTitle.innerHTML = `${d.hotelName}<br>Home Stay's Chain`;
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
            snap.forEach(c => availableRooms.push(c.val()));
        }
        renderUserRooms(availableRooms, document.getElementById('rooms-grid'), currentRoomAmenities, propertyPhotos);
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
        renderUserRooms(availableRooms, document.getElementById('rooms-grid'), currentRoomAmenities, propertyPhotos);
    }, error => {
        console.error('Property photo gallery read failed:', error);
    });

    // Recent Bookings Sync
    db.ref(`hotels/${hotelId}/bookings`).limitToLast(5).on('value', snap => {
        const bookingsListEl = document.getElementById('recent-bookings-list');
        if (!bookingsListEl) return;

        if (!snap.exists()) {
            bookingsListEl.innerHTML = `<p style="text-align:center; color:#888;">No recent bookings display yet.</p>`;
            return;
        }

        const recent = [];
        snap.forEach(c => recent.push(c.val()));

        bookingsListEl.innerHTML = `
            <div style="display: flex; gap: 15px; overflow-x: auto; padding: 10px 0;">
                ${recent.reverse().map(b => `
                    <div style="background: white; border-radius: 8px; padding: 15px; min-width: 220px; box-shadow: 0 2px 8px rgba(0,0,0,0.06); border: 1px solid #EEE;">
                        <span style="display: inline-block; background: #E3F2FD; color: #1976D2; font-size: 0.75rem; font-weight: bold; padding: 2px 8px; border-radius: 4px; margin-bottom: 6px;">#${b.bookingNumber || (b.id ? b.id.slice(-6) : '')}</span>
                        <h4 style="font-size: 0.95rem; margin-bottom: 4px; font-weight: bold; color: #1E293B;">${b.guestName || 'Guest'}</h4>
                        <p style="font-size: 0.8rem; color: #64748B; margin: 0;">Room: ${b.roomType || b.roomNumber || 'Deluxe Room'}</p>
                        <p style="font-size: 0.75rem; color: #10B981; font-weight: bold; margin-top: 6px;">Confirmed ✓</p>
                    </div>
                `).join('')}
            </div>
        `;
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
    const checkInTime = checkInVal ? new Date(checkInVal).getTime() : Date.now();
    const checkOutTime = checkOutVal ? new Date(checkOutVal).getTime() : checkInTime + 86400000;
    const nights = Math.max(1, Math.round((checkOutTime - checkInTime) / 86400000));

    try {
        const amounts = calculateBookingAmounts({
            roomRent: selectedRoomPrice,
            nights,
            taxSettings: currentTaxSettings
        });
        const formatCurrency = amount => `₹${Number(amount).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
        const taxMode = amounts.priceIncludesTax ? 'included' : 'added';
        const serviceChargeText = amounts.otherChargePercent > 0
            ? `Service charge: ${formatCurrency(amounts.otherChargeAmount)}. `
            : '';
        if (estimate) {
            estimate.textContent =
                `${nights} night(s) · ${amounts.gstRate}% GST ${taxMode} (${formatCurrency(amounts.gstAmount)}). ` +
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
    const occupancy = { adults: 2, children: 0, rooms: 1 };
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

    window.openBookingModal = (roomType, price, roomNumber) => {
        if (price === undefined || price === null || price === '' ||
            !Number.isFinite(Number(price)) || Number(price) < 0) {
            alert('Room pricing is not configured yet. Please contact the property.');
            return;
        }
        selectedRoomType = roomType || "Deluxe Room";
        selectedRoomPrice = Number(price);
        selectedRoomNumber = roomNumber || "101";

        const typeEl = document.getElementById('modal-room-type');
        if (typeEl) typeEl.innerText = `${selectedRoomType} (₹${selectedRoomPrice}/night)`;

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

            const checkInTime = checkInVal ? new Date(checkInVal).getTime() : Date.now();
            const checkOutTime = checkOutVal ? new Date(checkOutVal).getTime() : Date.now() + 86400000;
            const diffDays = Math.max(1, Math.round((checkOutTime - checkInTime) / 86400000));
            let amounts;
            try {
                amounts = calculateBookingAmounts({
                    roomRent: selectedRoomPrice,
                    nights: diffDays,
                    taxSettings: currentTaxSettings
                });
            } catch (error) {
                console.error('Guest booking amount calculation failed:', error);
                alert(`Unable to calculate booking total: ${error.message}`);
                return;
            }

            const hotelId = getHotelId();
            const bookingId = "web_" + Date.now();
            const bookingNum = Math.floor(1000000000 + Math.random() * 9000000000).toString();

            const bookingData = {
                id: bookingId,
                bookingNumber: bookingNum,
                hotelId: hotelId,
                roomNumber: selectedRoomNumber || selectedRoomType,
                roomType: selectedRoomType,
                roomQuantity: 1,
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
                numberOfGuests: 2,
                status: "BOOKED",
                bookingAgent: "Website Direct",
                timestamp: Date.now()
            };

            confirmBtn.disabled = true;
            try {
                await db.ref(`hotels/${hotelId}/bookings/${bookingId}`).set(bookingData);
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

    document.getElementById('check-in-date')?.addEventListener('change', updateBookingEstimate);
    document.getElementById('check-out-date')?.addEventListener('change', updateBookingEstimate);
}

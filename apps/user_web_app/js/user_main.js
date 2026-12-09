import { db, getHotelId, signInAnonymously } from './services/firebaseService.js';
import { renderUserRooms } from './components/userUI.js?v=category-inventory';
import { normalizeRoomAmenities } from './utils/roomAmenities.js?v=room-amenities';
import {
    DEFAULT_TAX_SETTINGS,
    calculateBookingAmounts,
    normalizeTaxSettings
} from './utils/taxUtils.js?v=service-charge-label';

let selectedRoomType = "";
let selectedRoomPrice = 1500;
let selectedRoomCategoryId = "";
let currentTaxSettings = { ...DEFAULT_TAX_SETTINGS };
let currentGstNumber = '';
let taxSettingsReady = false;
let taxSettingsError = '';
let currentRoomAmenities = normalizeRoomAmenities();
let availableRooms = [];

window.onload = async () => {
    console.log("Guest Website Initializing...");

    const hotelId = getHotelId();
    const idEl = document.getElementById('user-display-id');
    if (idEl) idEl.innerText = `ID: ${hotelId}`;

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
        renderUserRooms(availableRooms, document.getElementById('rooms-grid'), currentRoomAmenities);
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
        if (document.getElementById('hotel-name')) document.getElementById('hotel-name').innerText = (d.hotelName || "STAY DESK").toUpperCase();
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
    });

    // Rooms Sync
    db.ref(`hotels/${hotelId}/rooms`).on('value', snap => {
        availableRooms = [];
        if (snap.exists()) {
            snap.forEach(c => availableRooms.push(c.val()));
        }
        renderUserRooms(availableRooms, document.getElementById('rooms-grid'), currentRoomAmenities);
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
    window.openBookingModal = (roomType, price, roomCategoryId) => {
        if (price === undefined || price === null || price === '' ||
            !Number.isFinite(Number(price)) || Number(price) < 0) {
            alert('Room pricing is not configured yet. Please contact the property.');
            return;
        }
        selectedRoomType = roomType || "Deluxe Room";
        selectedRoomPrice = Number(price);
        selectedRoomCategoryId = roomCategoryId || roomType;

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
                roomCategoryId: selectedRoomCategoryId || selectedRoomType,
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

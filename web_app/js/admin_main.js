import { db, getHotelId, signInAnonymously } from './services/firebaseService.js';
import {
    renderDashboardStats,
    renderDashBookings,
    renderReservationsTable,
    renderRoomDetails,
    renderPmsGrid
} from './components/adminUI.js?v=20261202';

let allRooms = [];
let allBookings = [];
let pmsStartDate = new Date();

window.onload = async () => {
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

    try {
        await signInAnonymously();
        startRealtimeSync();
    } catch (e) {
        console.error("Firebase Connection Warning:", e);
    }

    bindGlobalFunctions();
};

function startRealtimeSync() {
    const hotelId = getHotelId();
    console.log("Starting Realtime Sync for Hotel:", hotelId);

    // Business Details
    db.ref(`hotels/${hotelId}/business_details`).on('value', snap => {
        const d = snap.val() || { hotelName: "Stay Desk", address: "Varanasi" };
        const nameEl = document.getElementById('header-hotel-name');
        if (nameEl) nameEl.innerText = d.hotelName || "Stay Desk";
        const welcomeEl = document.getElementById('welcome-text');
        if (welcomeEl) welcomeEl.innerText = `Good Morning, ${d.hotelName || 'Manager'} 👋`;
    });

    // Rooms
    db.ref(`hotels/${hotelId}/rooms`).on('value', snap => {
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
    db.ref(`hotels/${hotelId}/bookings`).on('value', snap => {
        allBookings = [];
        if (snap.exists()) {
            snap.forEach(c => allBookings.push(c.val()));
        }

        renderDashboardStats(allBookings, allRooms);
        renderDashBookings(document.getElementById('dash-recent-bookings'), allBookings);
        renderReservationsTable(document.getElementById('reservations-table-body'), allBookings);
        renderPmsGrid(document.getElementById('pms-timeline-content'), allRooms, allBookings, pmsStartDate);
    });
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
    window.switchTab = (tabId) => {
        document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
        const target = document.getElementById(`tab-${tabId}`);
        if (target) target.classList.remove('hidden');

        document.querySelectorAll('.nav-item').forEach(i => i.classList.remove('active'));
        if (window.event && window.event.currentTarget) {
            window.event.currentTarget.classList.add('active');
        }
    };

    window.switchSubTab = (subId) => {
        document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
        const parentTab = document.getElementById('tab-property-detail');
        if (parentTab) parentTab.classList.remove('hidden');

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

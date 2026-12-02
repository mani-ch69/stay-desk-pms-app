import { db, getHotelId, signInAnonymously } from './services/firebaseService.js';
import { renderDashboardStats, renderDashBookings, renderReservationsTable, renderRoomDetails, renderPmsGrid } from './components/adminUI.js';

let allRooms = [];
let allBookings = [];

window.onload = async () => {
    const hotelId = getHotelId();
    try {
        await signInAnonymously();
        startRealtimeSync();
    } catch (e) {
        console.error(e);
    }
    bindGlobalFunctions();
};

function startRealtimeSync() {
    const hotelId = getHotelId();
    db.ref(`hotels/${hotelId}/rooms`).on('value', snap => {
        allRooms = [];
        if (snap.exists()) snap.forEach(c => allRooms.push(c.val()));
        renderRoomDetails(allRooms, document.getElementById('room-details-container'));
    });

    db.ref(`hotels/${hotelId}/bookings`).on('value', snap => {
        allBookings = [];
        if (snap.exists()) snap.forEach(c => allBookings.push(c.val()));
        renderDashboardStats(allBookings, allRooms);
        renderDashBookings(document.getElementById('dash-recent-bookings'), allBookings);
        renderReservationsTable(document.getElementById('reservations-table-body'), allBookings);
    });
}

function bindGlobalFunctions() {
    window.switchTab = (tabId) => {
        document.querySelectorAll('.tab-pane').forEach(p => p.classList.add('hidden'));
        const target = document.getElementById(`tab-${tabId}`);
        if (target) target.classList.remove('hidden');
    };

    window.openManualBooking = () => {
        document.getElementById('manual-booking-modal').classList.remove('hidden');
    };

    window.closeManualBooking = () => {
        document.getElementById('manual-booking-modal').classList.add('hidden');
    };

    window.submitManualBooking = () => {
        const guestName = document.getElementById('mb-guest-name')?.value.trim();
        if (!guestName) return alert("Enter guest name");

        const hotelId = getHotelId();
        const bookingId = "bk_" + Date.now();
        const bookingData = {
            id: bookingId,
            bookingNumber: Math.floor(1000000000 + Math.random() * 9000000000).toString(),
            hotelId: hotelId,
            guestName: guestName,
            status: "BOOKED",
            totalAmount: 1500,
            timestamp: Date.now()
        };

        db.ref(`hotels/${hotelId}/bookings/${bookingId}`).set(bookingData, () => {
            alert("Booking Created!");
            window.closeManualBooking();
        });
    };
}

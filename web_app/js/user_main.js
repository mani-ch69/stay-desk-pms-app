import { db, getHotelId, signInAnonymously } from './services/firebaseService.js';
import { renderUserRooms } from './components/userUI.js';

let selectedRoomType = "";
let selectedRoomPrice = 1500;
let selectedRoomNumber = "";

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
    }

    bindUserFunctions();
};

function startRealtimeSync() {
    const hotelId = getHotelId();

    // Business Details Sync
    db.ref(`hotels/${hotelId}/business_details`).on('value', snap => {
        const d = snap.val() || { hotelName: "Stay Desk" };
        if (document.getElementById('hotel-name')) document.getElementById('hotel-name').innerText = (d.hotelName || "STAY DESK").toUpperCase();
        const heroTitle = document.querySelector('.hero-title');
        if (heroTitle && d.hotelName) heroTitle.innerHTML = `${d.hotelName}<br>Home Stay's Chain`;
    });

    // Rooms Sync
    db.ref(`hotels/${hotelId}/rooms`).on('value', snap => {
        const rooms = [];
        if (snap.exists()) {
            snap.forEach(c => rooms.push(c.val()));
        }
        renderUserRooms(rooms, document.getElementById('rooms-grid'));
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

function bindUserFunctions() {
    window.openBookingModal = (roomType, price, roomNumber) => {
        selectedRoomType = roomType || "Deluxe Room";
        selectedRoomPrice = price || 1500;
        selectedRoomNumber = roomNumber || "101";

        const typeEl = document.getElementById('modal-room-type');
        if (typeEl) typeEl.innerText = `${selectedRoomType} (₹${selectedRoomPrice}/night)`;

        const modal = document.getElementById('booking-modal');
        if (modal) modal.classList.remove('hidden');
    };

    window.closeBookingModal = () => {
        const modal = document.getElementById('booking-modal');
        if (modal) modal.classList.add('hidden');
    };

    const confirmBtn = document.getElementById('btn-confirm-booking');
    if (confirmBtn) {
        confirmBtn.onclick = () => {
            const guestName = document.getElementById('guest-name')?.value.trim();
            const guestPhone = document.getElementById('guest-phone')?.value.trim();
            const checkInVal = document.getElementById('check-in-date')?.value;
            const checkOutVal = document.getElementById('check-out-date')?.value;

            if (!guestName || !guestPhone) {
                alert("Please enter your name and phone number.");
                return;
            }

            const checkInTime = checkInVal ? new Date(checkInVal).getTime() : Date.now();
            const checkOutTime = checkOutVal ? new Date(checkOutVal).getTime() : Date.now() + 86400000;
            const diffDays = Math.max(1, Math.round((checkOutTime - checkInTime) / 86400000));
            const totalAmount = selectedRoomPrice * diffDays;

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
                totalAmount: totalAmount,
                advancePaid: 0.0,
                paymentMode: "Online / At Desk",
                numberOfGuests: 2,
                status: "BOOKED",
                bookingAgent: "Website Direct",
                timestamp: Date.now()
            };

            db.ref(`hotels/${hotelId}/bookings/${bookingId}`).set(bookingData, (err) => {
                if (err) {
                    alert("Reservation Failed: " + err.message);
                } else {
                    window.closeBookingModal();
                    const idSpan = document.getElementById('success-booking-id');
                    if (idSpan) idSpan.innerText = `#${bookingNum}`;
                    const successModal = document.getElementById('success-modal');
                    if (successModal) successModal.classList.remove('hidden');
                }
            });
        };
    }
}

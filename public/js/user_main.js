import { db, getHotelId, signInAnonymously } from './services/firebaseService.js';
import { renderUserRooms } from './components/userUI.js?v=room-no-type-price';

let selectedType = "";
let selectedPrice = null;
let selectedCategoryId = "";

window.onload = async () => {
    try {
        await signInAnonymously();
        startRealtimeSync();
    } catch (e) {
        console.error(e);
    }
    bindUserFunctions();
};

function startRealtimeSync() {
    const hotelId = getHotelId();
    db.ref(`hotels/${hotelId}/rooms`).on('value', snap => {
        const rooms = [];
        if (snap.exists()) snap.forEach(c => rooms.push(c.val()));
        renderUserRooms(rooms, document.getElementById('rooms-grid'));
    });
}

function bindUserFunctions() {
    window.openBookingModal = (type, price, categoryId) => {
        if (price === undefined || price === null || price === '' ||
            !Number.isFinite(Number(price)) || Number(price) < 0) {
            alert('Room pricing is not configured yet. Please contact the property.');
            return;
        }
        selectedType = type;
        selectedPrice = Number(price);
        selectedCategoryId = categoryId || type;
        document.getElementById('booking-modal').classList.remove('hidden');
    };

    window.closeBookingModal = () => {
        document.getElementById('booking-modal').classList.add('hidden');
    };

    const btn = document.getElementById('btn-confirm-booking');
    if (btn) {
        btn.onclick = () => {
            const name = document.getElementById('guest-name')?.value.trim();
            const phone = document.getElementById('guest-phone')?.value.trim();
            if (!name || !phone) return alert("Enter name and phone");

            const hotelId = getHotelId();
            const bookingId = "web_" + Date.now();
            const bookingNum = Math.floor(1000000000 + Math.random() * 9000000000).toString();

            db.ref(`hotels/${hotelId}/bookings/${bookingId}`).set({
                id: bookingId,
                bookingNumber: bookingNum,
                hotelId: hotelId,
                guestName: name,
                guestPhone: phone,
                roomCategoryId: selectedCategoryId,
                roomType: selectedType,
                totalAmount: selectedPrice,
                status: "BOOKED",
                timestamp: Date.now()
            }, () => {
                window.closeBookingModal();
                document.getElementById('success-booking-id').innerText = `#${bookingNum}`;
                document.getElementById('success-modal').classList.remove('hidden');
            });
        };
    }
}

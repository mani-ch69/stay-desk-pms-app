import { db, getHotelId } from '../services/firebaseService.js';

export const UI = {
    badge: (text) => `<span class="status-badge-v2 status-green">${text}</span>`
};

export function renderDashboardStats(bookings, rooms) {
    let checkIns = 0, checkOuts = 0, occupied = 0, revenue = 0, pending = 0;
    const today = new Date().setHours(0,0,0,0);

    bookings.forEach(b => {
        if (b.status !== 'CANCELLED') {
            revenue += (b.totalAmount || 0);
            pending += Math.max(0, (b.totalAmount || 0) - (b.advancePaid || 0));
        }
    });

    const elements = {
        checkIns: document.querySelector('.stat-card:nth-child(1) h3'),
        checkOuts: document.querySelector('.stat-card:nth-child(2) h3'),
        occupied: document.querySelector('.stat-card:nth-child(3) h3'),
        vacant: document.querySelector('.stat-card:nth-child(4) h3'),
        pending: document.querySelector('.stat-card:nth-child(5) h3'),
    };

    if (elements.pending) elements.pending.innerText = `₹ ${pending.toLocaleString('en-IN')}`;
}

export function renderDashBookings(container, bookings) {
    if (!container) return;
    const recent = [...bookings].reverse().slice(0, 5);

    container.innerHTML = recent.map(b => `
        <tr>
            <td><b>${b.bookingNumber || b.id.slice(-8)}</b></td>
            <td><b>${b.guestName || 'Guest'}</b></td>
            <td>${b.roomType || 'Standard'}</td>
            <td>${b.checkInDate ? new Date(b.checkInDate).toLocaleDateString('en-GB') : '—'}</td>
            <td>${b.checkOutDate ? new Date(b.checkOutDate).toLocaleDateString('en-GB') : '—'}</td>
            <td>${b.status || 'BOOKED'}</td>
        </tr>
    `).join('');
}

export function renderReservationsTable(container, bookings) {
    if (!container) return;
    container.innerHTML = [...bookings].reverse().map(b => `
        <tr>
            <td><strong>${b.guestName || 'Guest'}</strong></td>
            <td>${b.checkInDate ? new Date(b.checkInDate).toLocaleDateString('en-GB') : '—'}</td>
            <td>${b.checkOutDate ? new Date(b.checkOutDate).toLocaleDateString('en-GB') : '—'}</td>
            <td>${b.roomType || 'Deluxe'}</td>
            <td>${b.timestamp ? new Date(b.timestamp).toLocaleDateString('en-GB') : '—'}</td>
            <td>${b.status || 'BOOKED'}</td>
            <td>₹${(b.totalAmount || 0).toLocaleString('en-IN')}</td>
            <td>₹${Math.round((b.totalAmount || 0) * 0.1)}</td>
            <td><b>${b.bookingNumber || b.id.slice(-8)}</b></td>
        </tr>
    `).join('');
}

export function renderRoomDetails(allRooms, container) {
    if (!container) return;
    container.innerHTML = allRooms.map(room => `
        <div class="room-card-v2" style="background: white; border-radius: 8px; padding: 16px; border: 1px solid #CCC;">
            <h4>${room.roomType || 'Deluxe Room'} (#${room.roomNumber})</h4>
            <p>Price: ₹${room.basePrice || 1500}</p>
        </div>
    `).join('');
}

export function renderPmsGrid(container, rooms, bookings) {
    if (!container) return;
    container.innerHTML = '<p style="padding:10px;">PMS Grid Calendar Sync Active</p>';
}

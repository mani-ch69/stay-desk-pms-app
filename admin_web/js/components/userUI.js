export function renderUserRooms(allRooms, container) {
    if (!container) return;
    if (!allRooms || allRooms.length === 0) {
        container.innerHTML = `<div style="text-align:center; padding:40px; color:#666;">No rooms available.</div>`;
        return;
    }

    container.innerHTML = allRooms.map(room => `
        <div class="room-card" style="background: white; padding: 20px; border-radius: 8px; border: 1px solid #EEE;">
            <h3>${room.roomType || "Standard Room"}</h3>
            <p style="font-size: 1.2rem; font-weight: bold; color: #B38E3D; margin: 10px 0;">₹${room.basePrice || 1500} / night</p>
            <button class="btn-confirm" onclick="window.openBookingModal('${room.roomType}', ${room.basePrice || 1500}, '${room.roomNumber}')">Reserve Now</button>
        </div>
    `).join('');
}

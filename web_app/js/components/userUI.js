import { ROOM_AMENITIES, normalizeRoomAmenities } from '../utils/roomAmenities.js?v=room-amenities';

const escapeRoomField = value => String(value ?? '').replace(/[&<>"']/g, char => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
})[char]);

export function renderUserRooms(allRooms, container, availableAmenities = {}) {
    if (!container) return;
    container.innerHTML = '';

    if (!allRooms || allRooms.length === 0) {
        container.innerHTML = `
            <div style="text-align:center; padding:60px; color:#666; grid-column: 1/-1;">
                <h3>No rooms available right now.</h3>
                <p>Please check back shortly or contact our desk directly.</p>
            </div>
        `;
        return;
    }

    container.innerHTML = allRooms.map(room => {
        const roomImg = escapeRoomField(room.imageUrl || 'https://images.unsplash.com/photo-1611892440504-42a792e24d32?q=80&w=800');
        const price = Number(room.basePrice || room.price || 1500);
        const categoryName = room.roomType || room.roomNumber || "Standard Room";
        const safeCategoryName = escapeRoomField(categoryName);
        const categoryNameArgument = escapeRoomField(JSON.stringify(String(categoryName)));
        const roomNumberArgument = escapeRoomField(JSON.stringify(String(room.roomNumber || '')));
        const isAvailable = room.isAvailable !== false;
        const bedType = escapeRoomField(room.bedType || 'King Bed');
        const roomAmenities = room.amenities && typeof room.amenities === 'object'
            ? normalizeRoomAmenities(room.amenities)
            : availableAmenities;
        const amenityMarkup = ROOM_AMENITIES
            .filter(amenity => roomAmenities[amenity.id] === true)
            .map(amenity => `<span title="${amenity.label}" aria-label="${amenity.label}">${amenity.icon}</span>`)
            .join('');
        const amenitySummary = amenityMarkup || '<span class="room-amenities-empty">Amenities not listed</span>';

        return `
            <div class="room-card" style="background: white; border-radius: 12px; overflow: hidden; box-shadow: 0 4px 15px rgba(0,0,0,0.06); transition: 0.3s;">
                <div class="room-img-wrapper" style="position: relative; height: 220px; overflow: hidden;">
                    <img src="${roomImg}" alt="${safeCategoryName}" style="width: 100%; height: 100%; object-fit: cover;">
                    ${isAvailable ? '' : '<div class="popular-badge" style="position: absolute; top: 12px; right: 12px; background: #EF4444; color: white; padding: 4px 10px; border-radius: 4px; font-size: 0.75rem; font-weight: bold;">Fully Booked</div>'}
                </div>
                <div class="room-info" style="padding: 20px;">
                    <h3 style="font-family: 'Playfair Display', serif; font-size: 1.3rem; margin-bottom: 10px; color: #1A1A1A;">${safeCategoryName}</h3>
                    <div class="room-stats" style="display: flex; gap: 15px; font-size: 0.85rem; color: #666; margin-bottom: 12px;">
                        <span>👤 ${room.maxGuests || 2} Guests</span>
                        <span>🛏️ ${bedType}</span>
                        <span>📏 ${room.roomSize ? `${room.roomSize} sq. ft.` : '250 sq. ft.'}</span>
                    </div>
                    <div class="room-icons" style="display: flex; gap: 10px; font-size: 1.1rem; margin-bottom: 16px;">
                        ${amenitySummary}
                    </div>
                    <div class="room-footer" style="display: flex; justify-content: space-between; align-items: center; border-top: 1px solid #EEE; padding-top: 15px;">
                        <div class="room-price-info">
                            <span class="price-tag" style="font-size: 1.4rem; font-weight: 800; color: #B38E3D;">₹${price}</span>
                            <span class="price-unit" style="font-size: 0.8rem; color: #888;">/ night</span>
                        </div>
                        <button class="btn-view-details" style="background: #B38E3D; color: white; border: none; padding: 10px 18px; border-radius: 4px; font-weight: 600; cursor: pointer;" onclick="window.openBookingModal(${categoryNameArgument}, ${price}, ${roomNumberArgument})">
                            ${isAvailable ? 'Reserve Now' : 'Check Dates'}
                        </button>
                    </div>
                </div>
            </div>
        `;
    }).join('');
}

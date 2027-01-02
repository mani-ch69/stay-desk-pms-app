import { ROOM_AMENITIES, normalizeRoomAmenities } from '../utils/roomAmenities.js?v=room-amenities';

const escapeRoomField = value => String(value ?? '').replace(/[&<>"']/g, char => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
})[char]);

let roomSlideshowTimer = null;

function showRoomSlide(slideshow, index) {
    const slides = [...slideshow.querySelectorAll('.room-slide')];
    if (slides.length < 2) return;

    const activeIndex = (index + slides.length) % slides.length;
    slides.forEach((slide, slideIndex) => {
        const isActive = slideIndex === activeIndex;
        slide.classList.toggle('is-active', isActive);
        slide.setAttribute('aria-hidden', String(!isActive));
    });

    const counter = slideshow.querySelector('.room-slide-count');
    if (counter) counter.textContent = `${activeIndex + 1} / ${slides.length}`;
    slideshow.dataset.activeSlide = String(activeIndex);
}

export function renderUserRooms(allRooms, container, availableAmenities = {}, propertyPhotos = []) {
    if (!container) return;
    if (roomSlideshowTimer) {
        window.clearInterval(roomSlideshowTimer);
        roomSlideshowTimer = null;
    }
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
        const priceValue = room.basePrice ?? room.price;
        const price = Number(priceValue);
        const hasPrice = priceValue !== undefined && priceValue !== null && priceValue !== '' &&
            Number.isFinite(price) && price >= 0;
        const searchActive = room.availabilityChecked === true;
        const availableUnits = Math.max(0, Number(room.availableUnits ?? room.totalUnits ?? 1) || 0);
        const requestedUnits = Math.max(1, Number(room.requestedUnits) || 1);
        const guestCount = Math.max(0, Number(room.guestCount) || 0);
        const maxGuests = Math.max(1, Number(room.maxGuests) || 2);
        const categoryName = room.roomType || 'Standard Room';
        const hotelName = room.hotelName || 'Stay Desk Property';
        const hotelId = room.hotelId || '';
        const hotelAddress = room.hotelAddress || '';
        const hotelIsOpen = room.hotelIsOpen !== false;
        const safeCategoryName = escapeRoomField(categoryName);
        const safeHotelName = escapeRoomField(hotelName);
        const safeHotelAddress = escapeRoomField(hotelAddress);
        const categoryNameArgument = escapeRoomField(JSON.stringify(String(categoryName)));
        const categoryIdArgument = escapeRoomField(JSON.stringify(String(
            room.roomCategoryId || room.roomNumber || room.roomType || ''
        )));
        const hotelIdArgument = escapeRoomField(JSON.stringify(String(hotelId)));
        const hotelNameArgument = escapeRoomField(JSON.stringify(String(hotelName)));
        const isAvailable = hotelIsOpen && room.isAvailable !== false && (!searchActive || availableUnits > 0);
        const canFitGuests = !searchActive || room.canFitGuests === true;
        const canBook = hasPrice && searchActive && isAvailable && canFitGuests;
        const roomsToReserve = Math.min(requestedUnits, availableUnits);
        const availabilityMarkup = searchActive
            ? `<p class="room-availability-meta${availableUnits < requestedUnits ? ' is-limited' : ''}">${availableUnits} ${availableUnits === 1 ? 'room' : 'rooms'} available</p>`
            : '<p class="room-availability-meta">Check your dates to see availability.</p>';
        const reserveLabel = !hotelIsOpen
            ? 'Property Closed'
            : !hasPrice
                ? 'Contact for pricing'
                : !searchActive
                    ? 'Check Availability'
                    : !isAvailable
                        ? 'Unavailable'
                        : !canFitGuests
                            ? 'Not enough capacity'
                            : roomsToReserve > 1
                                ? `Reserve ${roomsToReserve} rooms`
                                : 'Reserve Now';
        const bedType = escapeRoomField(room.bedType || 'King Bed');
        const roomAmenities = room.amenities && typeof room.amenities === 'object'
            ? normalizeRoomAmenities(room.amenities)
            : availableAmenities;
        const amenityMarkup = ROOM_AMENITIES
            .filter(amenity => roomAmenities[amenity.id] === true)
            .map(amenity => `<span title="${amenity.label}" aria-label="${amenity.label}">${amenity.icon}</span>`)
            .join('');
        const amenitySummary = amenityMarkup || '<span class="room-amenities-empty">Amenities not listed</span>';
        const cardPhotos = Array.isArray(room.hotelPhotos) && room.hotelPhotos.length > 0
            ? room.hotelPhotos
            : propertyPhotos;
        const roomPhotos = room.imageUrl
            ? [{ url: room.imageUrl, name: categoryName }, ...cardPhotos.filter(p => p.url !== room.imageUrl)]
            : (cardPhotos.length
                ? cardPhotos
                : [{ url: 'https://images.unsplash.com/photo-1611892440504-42a792e24d32?q=80&w=800', name: categoryName }]);
        const roomPhotoSlides = roomPhotos.map((photo, index) => `
            <img class="room-slide${index === 0 ? ' is-active' : ''}"
                src="${escapeRoomField(photo.url)}"
                alt="${escapeRoomField(photo.name || `${categoryName} photo ${index + 1}`)}"
                aria-hidden="${index !== 0}"
                loading="${index === 0 ? 'eager' : 'lazy'}"
                style="width: 100%; height: 100%; object-fit: cover;">
        `).join('');
        const slideshowControls = roomPhotos.length > 1 ? `
            <button class="room-slide-control room-slide-prev" type="button" data-slide-step="-1" aria-label="Show previous photo">&lsaquo;</button>
            <span class="room-slide-count" aria-live="polite">1 / ${roomPhotos.length}</span>
            <button class="room-slide-control room-slide-next" type="button" data-slide-step="1" aria-label="Show next photo">&rsaquo;</button>
        ` : '';
        const priceDisplay = hasPrice
            ? `<div style="display:flex;align-items:baseline;gap:4px;"><strong style="font-size:1.2rem;color:#1A1A1A;">₹${price.toLocaleString('en-IN')}</strong><span style="font-size:0.78rem;color:#6B7280;">/ night</span></div>`
            : `<span style="font-size:0.85rem;color:#6B7280;">Price on request</span>`;

        const saveKey = `${room.hotelId || ''}:${room.roomCategoryId || room.roomNumber || categoryName}`;
        const safeSaveKey = escapeRoomField(saveKey);
        const safeHotelAddressRaw = escapeRoomField(room.hotelAddress || '');

        return `
            <div class="room-card" style="background: white; border-radius: 12px; overflow: hidden; box-shadow: 0 4px 15px rgba(0,0,0,0.06); transition: 0.3s;">
                <div class="room-img-wrapper" style="position: relative; height: 220px; overflow: hidden;">
                    ${roomPhotoSlides}
                    ${slideshowControls}
                    <button class="room-save-btn" type="button" data-save-room="${safeSaveKey}" data-hotel-name="${safeHotelName}" data-hotel-address="${safeHotelAddressRaw}" data-room-type="${safeCategoryName}" data-room-price="${hasPrice ? price : ''}" aria-label="Save ${safeCategoryName}" aria-pressed="false">
                        <svg viewBox="0 0 24 24" aria-hidden="true">
                            <path d="M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z"></path>
                        </svg>
                    </button>
                    ${isAvailable ? '' : `<div class="popular-badge" style="position: absolute; top: 12px; right: 12px; background: #EF4444; color: white; padding: 4px 10px; border-radius: 4px; font-size: 0.75rem; font-weight: bold;">${hotelIsOpen ? 'Fully Booked' : 'Property Closed'}</div>`}
                </div>
                <div class="room-info" style="padding: 20px;">
                    <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:8px;flex-wrap:wrap;">
                        <span style="display:inline-flex;align-items:center;gap:4px;background:#FAF6EE;border:1px solid #E5D4B3;color:#1B2A4A;padding:3px 10px;border-radius:999px;font-size:0.75rem;font-weight:700;">🏨 ${safeHotelName}</span>
                        ${safeHotelAddress ? `<span style="font-size:0.75rem;color:#6B7280;">${safeHotelAddress}</span>` : ''}
                    </div>
                    <h3 style="font-family: 'Playfair Display', serif; font-size: 1.3rem; margin-bottom: 10px; color: #1A1A1A;">${safeCategoryName}</h3>
                    <div class="room-stats" style="display: flex; gap: 15px; font-size: 0.85rem; color: #666; margin-bottom: 12px;">
                        <span>👤 ${room.maxAdults ?? room.maxGuests ?? 2} Adults${room.maxChildren > 0 ? `, ${room.maxChildren} children` : ''}</span>
                        <span>🛏️ ${bedType}</span>
                        <span>📏 ${room.roomSize ? `${room.roomSize} sq. ft.` : '250 sq. ft.'}</span>
                    </div>
                    <div class="room-icons" style="display: flex; gap: 10px; font-size: 1.1rem; margin-bottom: 16px;">
                        ${amenitySummary}
                    </div>
                    ${availabilityMarkup}
                    <div class="room-footer" style="display: flex; justify-content: space-between; align-items: center; border-top: 1px solid #EEE; padding-top: 15px;">
                        ${priceDisplay}
                        <button class="btn-view-details room-reserve-button" ${canBook ? `onclick="window.openBookingModal(${categoryNameArgument}, ${price}, ${categoryIdArgument}, ${roomsToReserve}, ${availableUnits}, ${guestCount}, ${hotelIdArgument}, ${hotelNameArgument})"` : 'disabled aria-disabled="true"'} style="background: #B38E3D; color: white; border: none; padding: 10px 18px; border-radius: 4px; font-weight: 600; cursor: ${canBook ? 'pointer' : 'not-allowed'}; opacity: ${canBook ? '1' : '0.6'};">
                            ${reserveLabel}
                        </button>
                    </div>
                </div>
            </div>
        `;
    }).join('');

    const slideshows = [...container.querySelectorAll('.room-img-wrapper')].filter(slideshow =>
        slideshow.querySelectorAll('.room-slide').length > 1
    );
    slideshows.forEach(slideshow => {
        slideshow.querySelectorAll('[data-slide-step]').forEach(button => {
            button.addEventListener('click', () => {
                const currentIndex = Number(slideshow.dataset.activeSlide || 0);
                showRoomSlide(slideshow, currentIndex + Number(button.dataset.slideStep));
            });
        });
    });

    if (slideshows.length > 0) {
        roomSlideshowTimer = window.setInterval(() => {
            if (document.hidden) return;
            slideshows.forEach(slideshow => {
                const currentIndex = Number(slideshow.dataset.activeSlide || 0);
                showRoomSlide(slideshow, currentIndex + 1);
            });
        }, 4500);
    }
}

export function renderPropertyAmenities(savedAmenities, container) {
    if (!container) return;

    const normalizedAmenities = normalizeRoomAmenities(savedAmenities);
    const enabledAmenities = ROOM_AMENITIES.filter(({ id }) => normalizedAmenities[id]);

    if (enabledAmenities.length === 0) {
        container.innerHTML = '<p class="amenities-placeholder">No property amenities have been added yet.</p>';
        return;
    }

    container.innerHTML = enabledAmenities.map(amenity => `
        <div class="amenity-item">
            <span aria-hidden="true">${amenity.icon}</span>
            <p>${escapeRoomField(amenity.label)}</p>
        </div>
    `).join('');
}

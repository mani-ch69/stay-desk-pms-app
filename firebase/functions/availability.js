'use strict';

function normalizeRoomIdentifier(value) {
    return String(value ?? '')
        .trim()
        .toLowerCase()
        .replace(/^room\s*#?\s*/i, '')
        .replace(/\s+/g, ' ');
}

function bookingMatchesRoom(booking, room) {
    const categoryId = normalizeRoomIdentifier(room.roomCategoryId);
    const bookingCategoryId = normalizeRoomIdentifier(booking.roomCategoryId);
    if (categoryId && bookingCategoryId) return categoryId === bookingCategoryId;

    const roomIdentifiers = new Set(
        [room.roomNumber, room.roomType]
            .map(normalizeRoomIdentifier)
            .filter(Boolean)
    );
    return [booking.roomNumber, booking.roomType]
        .map(normalizeRoomIdentifier)
        .some(identifier => identifier && roomIdentifiers.has(identifier));
}

function roomCanFitGuests(room, adults, children, roomQuantity) {
    const maxAdults = Number(room.maxAdults);
    const maxChildren = Number(room.maxChildren);
    if (Number.isInteger(maxAdults) && maxAdults >= 0 &&
        Number.isInteger(maxChildren) && maxChildren >= 0) {
        return adults <= maxAdults * roomQuantity && children <= maxChildren * roomQuantity;
    }

    return Number(room.maxGuests || 2) * roomQuantity >= adults + children;
}

function toTimestamp(value) {
    const numericValue = Number(value);
    if (Number.isFinite(numericValue) && numericValue > 0) return numericValue;
    return typeof value === 'string' ? Date.parse(value) : NaN;
}

function getRoomAvailableUnits(room, bookings, checkInTime, checkOutTime) {
    const storedUnits = Number(room.totalUnits);
    const totalUnits = Number.isFinite(storedUnits) && storedUnits > 0 ? Math.floor(storedUnits) : 1;
    if (room.isAvailable === false) return 0;

    const bookedUnits = bookings.reduce((total, booking) => {
        const status = String(booking.status || 'BOOKED').toUpperCase();
        if (status === 'CANCELLED' || status === 'CANCELED' || !bookingMatchesRoom(booking, room)) return total;

        const bookingCheckIn = toTimestamp(booking.checkInDate);
        const bookingCheckOut = toTimestamp(booking.checkOutDate);
        if (!Number.isFinite(bookingCheckIn) || !Number.isFinite(bookingCheckOut) ||
            bookingCheckIn >= checkOutTime || bookingCheckOut <= checkInTime) {
            return total;
        }

        const storedQuantity = Number(booking.roomQuantity);
        const quantity = Number.isFinite(storedQuantity) && storedQuantity > 0
            ? Math.floor(storedQuantity)
            : 1;
        return total + quantity;
    }, 0);

    return Math.max(0, totalUnits - bookedUnits);
}

function bookingsFromValue(value) {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return [];
    return Object.entries(value).map(([key, booking]) => ({
        ...(booking && typeof booking === 'object' ? booking : {}),
        id: booking?.id || key
    }));
}

module.exports = {
    bookingsFromValue,
    getRoomAvailableUnits,
    normalizeRoomIdentifier,
    roomCanFitGuests
};

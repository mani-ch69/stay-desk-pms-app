function normalizeCategoryId(value) {
    return String(value ?? '').trim().toLowerCase();
}

function toTimestamp(value) {
    const numericValue = Number(value);
    if (Number.isFinite(numericValue) && numericValue > 0) return numericValue;
    return typeof value === 'string' ? Date.parse(value) : NaN;
}

export function bookingsFromValue(value) {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return [];
    return Object.entries(value).map(([key, booking]) => ({
        ...(booking && typeof booking === 'object' ? booking : {}),
        id: booking?.id || key
    }));
}

function isBookingInactive(booking) {
    if (!booking || typeof booking !== 'object') return true;
    if (booking.isCancelled === true || booking.isCanceled === true) return true;
    if (Number(booking.cancelledAt) > 0 || Number(booking.canceledAt) > 0) return true;
    const status = String(booking.status ?? 'BOOKED').trim().toUpperCase();
    return ['CANCELLED', 'CANCELED', 'CANCEL', 'NO_SHOW', 'NOSHOW', 'DELETED', 'REMOVED'].includes(status);
}

export function getRoomAvailableUnits(room, bookings, checkInTime, checkOutTime) {
    const storedUnits = Number(room.totalUnits);
    const totalUnits = Number.isInteger(storedUnits) && storedUnits > 0 ? storedUnits : 1;
    if (room.isAvailable === false) return 0;

    const categoryId = normalizeCategoryId(room.roomCategoryId || room.roomNumber);
    const roomType = normalizeCategoryId(room.roomType);
    const bookedUnits = bookings.reduce((total, booking) => {
        if (isBookingInactive(booking)) return total;

        const bookingCategoryId = normalizeCategoryId(booking.roomCategoryId);
        const matchesCategory = bookingCategoryId
            ? bookingCategoryId === categoryId
            : normalizeCategoryId(booking.roomNumber) === categoryId ||
                normalizeCategoryId(booking.roomType) === roomType;
        if (!matchesCategory) return total;

        const bookingCheckIn = toTimestamp(booking.checkInDate ?? booking.checkIn);
        const bookingCheckOut = toTimestamp(booking.checkOutDate ?? booking.checkOut);
        if (!Number.isFinite(bookingCheckIn) || !Number.isFinite(bookingCheckOut) ||
            bookingCheckIn >= checkOutTime || bookingCheckOut <= checkInTime) {
            return total;
        }

        const storedQuantity = Number(booking.roomQuantity);
        const quantity = Number.isInteger(storedQuantity) && storedQuantity > 0 ? storedQuantity : 1;
        return total + quantity;
    }, 0);

    return Math.max(0, totalUnits - bookedUnits);
}

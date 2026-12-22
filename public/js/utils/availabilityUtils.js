function normalizeCategoryId(value) {
    return String(value ?? '').trim().toLowerCase();
}

function toTimestamp(value) {
    const numericValue = Number(value);
    if (Number.isFinite(numericValue) && numericValue > 0) return numericValue;
    if (typeof value === 'string') {
        const trimmed = value.trim();
        const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(trimmed);
        if (m) {
            return new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]), 12, 0, 0, 0).getTime();
        }
        return Date.parse(trimmed);
    }
    return NaN;
}

export function bookingsFromValue(value) {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return [];
    return Object.entries(value).map(([key, booking]) => ({
        ...(booking && typeof booking === 'object' ? booking : {}),
        id: booking?.id || key
    }));
}

export function isBookingInactive(booking) {
    if (!booking || typeof booking !== 'object') return true;
    if (booking.isCancelled === true || booking.isCanceled === true) return true;
    if (Number(booking.cancelledAt) > 0 || Number(booking.canceledAt) > 0) return true;
    const status = String(booking.status ?? 'BOOKED').trim().toUpperCase();
    return [
        'CANCELLED', 'CANCELED', 'CANCEL',
        'NO_SHOW', 'NOSHOW',
        'DELETED', 'REMOVED',
        'COMPLETED', 'CHECKED_OUT'
    ].includes(status);
}

export function getBlockingBookingsForRoom(room, bookings, checkInTime, checkOutTime) {
    if (!room || !Array.isArray(bookings)) return [];
    const categoryId = normalizeCategoryId(room.roomCategoryId || room.roomNumber);
    const roomType = normalizeCategoryId(room.roomType);
    return bookings.filter(booking => {
        if (isBookingInactive(booking)) return false;

        const bookingCategoryId = normalizeCategoryId(booking.roomCategoryId);
        const matchesCategory = bookingCategoryId
            ? bookingCategoryId === categoryId
            : normalizeCategoryId(booking.roomNumber) === categoryId ||
                normalizeCategoryId(booking.roomType) === roomType;
        if (!matchesCategory) return false;

        const bookingCheckIn = toTimestamp(booking.checkInDate ?? booking.checkIn);
        const bookingCheckOut = toTimestamp(booking.checkOutDate ?? booking.checkOut);
        if (!Number.isFinite(bookingCheckIn) || !Number.isFinite(bookingCheckOut) ||
            bookingCheckIn >= checkOutTime || bookingCheckOut <= checkInTime) {
            return false;
        }
        return true;
    });
}

export function getRoomAvailableUnits(room, bookings, checkInTime, checkOutTime) {
    const storedUnits = Number(room?.totalUnits);
    const totalUnits = Number.isFinite(storedUnits) && storedUnits >= 1 ? Math.floor(storedUnits) : 1;
    if (room?.isAvailable === false) return 0;

    const blocking = getBlockingBookingsForRoom(room, bookings, checkInTime, checkOutTime);
    const bookedUnits = blocking.reduce((total, booking) => {
        const storedQuantity = Number(booking.roomQuantity);
        const quantity = Number.isFinite(storedQuantity) && storedQuantity >= 1 ? Math.floor(storedQuantity) : 1;
        return total + quantity;
    }, 0);

    return Math.max(0, totalUnits - bookedUnits);
}

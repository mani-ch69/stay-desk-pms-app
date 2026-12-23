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

export function getEffectiveBookingStatus(booking, nowMs = Date.now()) {
    const rawStatus = String(booking.status || 'BOOKED').trim().toUpperCase();
    if (['CANCELLED', 'CANCELED', 'CANCEL', 'NO_SHOW', 'NOSHOW', 'DELETED', 'REMOVED'].includes(rawStatus) || booking.isCancelled) {
        if (rawStatus === 'NO_SHOW' || rawStatus === 'NOSHOW') return 'No-Show';
        return 'Cancelled';
    }

    const ciDate = new Date(Number(booking.checkInDate) || 0);
    const coDate = new Date(Number(booking.checkOutDate) || 0);
    if (Number.isNaN(ciDate.getTime()) || Number.isNaN(coDate.getTime()) || ciDate.getTime() <= 0) return 'Confirmed';

    const ci0 = new Date(ciDate); ci0.setHours(0, 0, 0, 0);
    const co0 = new Date(coDate); co0.setHours(0, 0, 0, 0);
    const now0 = new Date(nowMs); now0.setHours(0, 0, 0, 0);
    const currentHour = new Date(nowMs).getHours();

    const ci0Time = ci0.getTime();
    const co0Time = co0.getTime();
    const now0Time = now0.getTime();

    if (now0Time < ci0Time) {
        return 'Confirmed';
    } else if (now0Time === ci0Time && currentHour < 12) {
        return 'Check-In';
    } else if ((now0Time === ci0Time && currentHour >= 12) || (now0Time > ci0Time && now0Time < co0Time)) {
        return 'Stayover';
    } else if (now0Time === co0Time && currentHour < 12) {
        return 'Check-Out';
    } else if ((now0Time === co0Time && currentHour >= 12) || now0Time > co0Time) {
        return 'Completed';
    }
    return 'Confirmed';
}
        }
        return rawStatus === 'CHECKED_IN' ? 'CHECKED_IN' : 'CHECK_IN_DUE';
    }
    return 'CONFIRMED';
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

        if (!Number.isFinite(bookingCheckIn) || !Number.isFinite(bookingCheckOut)) return false;

        const bCiDate = new Date(bookingCheckIn); bCiDate.setHours(0,0,0,0);
        const bCoDate = new Date(bookingCheckOut); bCoDate.setHours(0,0,0,0);
        const nCiDate = new Date(checkInTime); nCiDate.setHours(0,0,0,0);
        const nCoDate = new Date(checkOutTime); nCoDate.setHours(0,0,0,0);

        const bCi0 = bCiDate.getTime();
        const bCo0 = Math.max(bCoDate.getTime(), bCi0 + 86400000); // ensure at least 1 night for logic
        const nCi0 = nCiDate.getTime();
        const nCo0 = Math.max(nCoDate.getTime(), nCi0 + 86400000);

        // Strict overlap interval: (newCheckIn < existingCheckOut) && (newCheckOut > existingCheckIn)
        if (nCi0 >= bCo0 || nCo0 <= bCi0) {
            return false; // No overlap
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

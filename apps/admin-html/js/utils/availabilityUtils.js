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

export function istDateKey(tsMs = Date.now()) {
    if (!tsMs) tsMs = Date.now();
    const d = new Date(Number(tsMs));
    if (isNaN(d.getTime())) return '';
    return d.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
}

export function addDaysToDateKey(dateKey, days) {
    if (!dateKey) return '';
    const parts = dateKey.split('-');
    if (parts.length < 3) return dateKey;
    const year = parseInt(parts[0], 10);
    const month = parseInt(parts[1], 10) - 1;
    const day = parseInt(parts[2], 10) + days;
    const d = new Date(Date.UTC(year, month, day));
    return d.toISOString().slice(0, 10);
}

export function getBookingDateRange(booking) {
    const ciTs = Number(booking.checkInDate) > 0 ? Number(booking.checkInDate) : (Number(booking.timestamp) || Date.now());
    const ciKey = istDateKey(ciTs);
    const coTs = Number(booking.checkOutDate) > 0 ? Number(booking.checkOutDate) : ciTs;
    const coRawKey = istDateKey(coTs);
    const coKey = (coRawKey > ciKey) ? coRawKey : addDaysToDateKey(ciKey, 1);
    return { ciKey, coKey };
}

export function getNightCount(ciKey, coKey) {
    if (!ciKey || !coKey) return 1;
    const d1 = new Date(ciKey + 'T00:00:00Z').getTime();
    const d2 = new Date(coKey + 'T00:00:00Z').getTime();
    const diff = Math.round((d2 - d1) / 86400000);
    return diff > 0 ? diff : 1;
}

export function isOverlap(nCiKey, nCoKey, bCiKey, bCoKey) {
    return (nCiKey < bCoKey) && (nCoKey > bCiKey);
}

export function isNightOccupied(dayKey, booking) {
    const rawStatus = String(booking?.status || '').toUpperCase();
    if (rawStatus === 'CANCELLED' || rawStatus === 'CANCELED' || rawStatus === 'NO_SHOW' || rawStatus === 'NOSHOW') {
        return false;
    }
    const { ciKey, coKey } = getBookingDateRange(booking);
    return (ciKey <= dayKey) && (dayKey < coKey);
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

    const { ciKey, coKey } = getBookingDateRange(booking);
    const todayKey = istDateKey(nowMs);
    const now = new Date(nowMs);
    const currentHour = now.getHours();

    if (todayKey < ciKey) {
        return 'Confirmed';
    } else if (todayKey === ciKey && currentHour < 12) {
        return 'Check-In';
    } else if ((todayKey === ciKey && currentHour >= 12) || (todayKey > ciKey && todayKey < coKey)) {
        return 'Stayover';
    } else if (todayKey === coKey && currentHour < 12) {
        return 'Check-Out';
    } else if ((todayKey === coKey && currentHour >= 12) || todayKey > coKey) {
        return 'Completed';
    }
    return 'Confirmed';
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

    const nCiKey = istDateKey(toTimestamp(checkInTime));
    let nCoKey = istDateKey(toTimestamp(checkOutTime));
    if (nCoKey <= nCiKey) nCoKey = addDaysToDateKey(nCiKey, 1);

    return bookings.filter(booking => {
        if (isBookingInactive(booking)) return false;

        const bookingCategoryId = normalizeCategoryId(booking.roomCategoryId);
        const matchesCategory = bookingCategoryId
            ? bookingCategoryId === categoryId
            : normalizeCategoryId(booking.roomNumber) === categoryId ||
                normalizeCategoryId(booking.roomType) === roomType;
        if (!matchesCategory) return false;

        const { ciKey: bCiKey, coKey: bCoKey } = getBookingDateRange(booking);
        return isOverlap(nCiKey, nCoKey, bCiKey, bCoKey);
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

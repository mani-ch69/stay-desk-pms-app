'use strict';

const CHANNEL_LABELS = Object.freeze({
    airbnb: 'Airbnb',
    bookingCom: 'Booking.com',
    agoda: 'Agoda',
    googleCalendar: 'Google Calendar',
    makeMyTrip: 'MakeMyTrip',
    goibibo: 'Goibibo',
    other: 'External iCal'
});

const INACTIVE_STATUSES = new Set([
    'CANCELLED',
    'CANCELED',
    'CANCEL',
    'NO_SHOW',
    'NOSHOW',
    'DELETED',
    'REMOVED'
]);

function normalizeChannelKey(raw) {
    const clean = String(raw || '').trim().toLowerCase().replace(/[^a-z0-9]/g, '');
    if (!clean) return '';
    if (clean.includes('airbnb')) return 'airbnb';
    if (clean.includes('booking')) return 'bookingCom';
    if (clean.includes('agoda')) return 'agoda';
    if (clean.includes('google')) return 'googleCalendar';
    if (clean.includes('makemytrip') || clean === 'mmt') return 'makeMyTrip';
    if (clean.includes('goibibo')) return 'goibibo';
    return 'other';
}

function getChannelLabel(channelKey) {
    return CHANNEL_LABELS[channelKey] || CHANNEL_LABELS[normalizeChannelKey(channelKey)] || 'External iCal';
}

function escapeIcalText(value) {
    return String(value ?? '')
        .replace(/\\/g, '\\\\')
        .replace(/\r?\n/g, '\\n')
        .replace(/,/g, '\\,')
        .replace(/;/g, '\\;');
}

function formatDateYmdInIst(value) {
    if (typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value.trim())) {
        return value.trim();
    }
    const ms = value instanceof Date ? value.getTime() : Number(value);
    if (!Number.isFinite(ms) || ms <= 0) return '';
    const parts = new Intl.DateTimeFormat('en-CA', {
        timeZone: 'Asia/Kolkata',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit'
    }).formatToParts(new Date(ms));
    const map = Object.fromEntries(parts.map(p => [p.type, p.value]));
    return `${map.year}-${map.month}-${map.day}`;
}

function ymdToCompact(ymd) {
    return String(ymd || '').replace(/-/g, '');
}

function addDaysYmd(ymd, days) {
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(ymd || ''));
    if (!m) return '';
    const dt = new Date(Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3]) + days));
    return dt.toISOString().slice(0, 10);
}

function ymdToNoonIstMillis(ymd) {
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(ymd || ''));
    if (!m) return 0;
    // 12:00 PM IST == 06:30 UTC
    return Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3]), 6, 30, 0, 0);
}

function isBookingActive(booking) {
    if (!booking || typeof booking !== 'object') return false;
    if (booking.isCancelled === true || booking.isCanceled === true) return false;
    const status = String(booking.status || 'BOOKED').trim().toUpperCase();
    return !INACTIVE_STATUSES.has(status);
}

function bookingMatchesRoom(booking, roomFilterKey, roomObj = null) {
    const norm = v => String(v ?? '').trim().toLowerCase().replace(/^room\s*#?\s*/i, '').replace(/\s+/g, ' ');
    const target = norm(roomFilterKey);
    if (!target) return true;
    if (norm(booking.roomCategoryId) === target) return true;
    if (norm(booking.roomId) === target) return true;
    if (norm(booking.roomNumber) === target) return true;
    if (roomObj && roomObj.roomNumber && norm(booking.roomNumber) === norm(roomObj.roomNumber)) return true;
    if (roomObj && roomObj.roomType && norm(booking.roomType) === norm(roomObj.roomType)) return true;
    return false;
}

/**
 * Crucial loop-prevention rule:
 * Only export Direct bookings (or bookings not originating from external iCal / requesting channel).
 */
function shouldExportBooking(booking, excludeChannel = '') {
    if (!isBookingActive(booking)) return false;
    const cleanExclude = normalizeChannelKey(excludeChannel);
    const bookingExtChannel = normalizeChannelKey(
        booking.externalChannel || (booking.isExternalSync ? booking.source || booking.bookingSource : '')
    );

    if (booking.isExternalSync === true) {
        if (!cleanExclude) {
            // Default export only publishes Direct/PMS bookings so OTAs don't loop back
            return false;
        }
        return Boolean(bookingExtChannel && bookingExtChannel !== cleanExclude);
    }

    if (cleanExclude) {
        const srcKey = normalizeChannelKey(booking.source || booking.bookingSource || booking.bookingAgent || '');
        if (srcKey && srcKey === cleanExclude) return false;
    }

    return true;
}

function buildIcalCalendar({
    hotelId = '',
    hotelName = 'Stay Desk Property',
    roomKey = '',
    roomObj = null,
    bookings = [],
    calendarDates = {},
    excludeChannel = ''
}) {
    const calName = roomObj?.roomType
        ? `${hotelName} - ${roomObj.roomType}`
        : `${hotelName} - Availability`;
    const dtStamp = new Date().toISOString().replace(/[-:]/g, '').replace(/\.\d{3}Z$/, 'Z');
    const events = [];

    for (const b of bookings || []) {
        if (!shouldExportBooking(b, excludeChannel)) continue;
        if (roomKey && !bookingMatchesRoom(b, roomKey, roomObj)) continue;
        const startYmd = formatDateYmdInIst(b.startDate || b.checkInDate);
        let endYmd = formatDateYmdInIst(b.endDate || b.checkOutDate);
        if (!startYmd || !endYmd) continue;
        if (endYmd <= startYmd) endYmd = addDaysYmd(startYmd, 1);

        events.push({
            uid: `${b.externalUid || b.uid || b.id || b.bookingNumber}@staydesk.local`,
            start: ymdToCompact(startYmd),
            end: ymdToCompact(endYmd),
            summary: roomKey ? 'Reserved' : `Reserved - ${b.roomType || b.roomCategoryId || 'Room'}`,
            description: `StayDesk Reservation${b.bookingNumber ? ` #${b.bookingNumber}` : ''}`
        });
    }

    if (calendarDates && typeof calendarDates === 'object') {
        const norm = v => String(v ?? '').trim().toLowerCase().replace(/^room\s*#?\s*/i, '');
        for (const [dateKey, dayEntry] of Object.entries(calendarDates)) {
            if (!/^\d{4}-\d{2}-\d{2}$/.test(dateKey) || !dayEntry || typeof dayEntry !== 'object') continue;
            const isWholeDayClosed = dayEntry.isOpen === false || dayEntry.open === false;
            if (isWholeDayClosed) {
                events.push({
                    uid: `closed-${hotelId}-${roomKey || 'all'}-${dateKey}@staydesk.local`,
                    start: ymdToCompact(dateKey),
                    end: ymdToCompact(addDaysYmd(dateKey, 1)),
                    summary: 'Not available (Closed)',
                    description: 'Closed in StayDesk Calendar'
                });
                continue;
            }
            const rkList = roomKey
                ? Object.keys(dayEntry).filter(k => norm(k) === norm(roomKey))
                : Object.keys(dayEntry);
            for (const rk of rkList) {
                const state = dayEntry[rk];
                if (!state || typeof state !== 'object') continue;
                const closed = state.isClosed === true || state.open === false || state.status === 'closed' ||
                    (state.roomsToSell !== undefined && Number(state.roomsToSell) <= 0);
                if (!closed) continue;
                events.push({
                    uid: `closed-${hotelId}-${rk}-${dateKey}@staydesk.local`,
                    start: ymdToCompact(dateKey),
                    end: ymdToCompact(addDaysYmd(dateKey, 1)),
                    summary: 'Not available (Closed)',
                    description: 'Blocked in StayDesk Calendar'
                });
            }
        }
    }

    const lines = [
        'BEGIN:VCALENDAR',
        'VERSION:2.0',
        'PRODID:-//StayDesk PMS//Multi-Channel iCal Sync//EN',
        'CALSCALE:GREGORIAN',
        'METHOD:PUBLISH',
        `X-WR-CALNAME:${escapeIcalText(calName)}`,
        'X-WR-TIMEZONE:Asia/Kolkata'
    ];
    for (const ev of events) {
        lines.push(
            'BEGIN:VEVENT',
            `UID:${escapeIcalText(ev.uid)}`,
            `DTSTAMP:${dtStamp}`,
            `DTSTART;VALUE=DATE:${ev.start}`,
            `DTEND;VALUE=DATE:${ev.end}`,
            `SUMMARY:${escapeIcalText(ev.summary)}`,
            `DESCRIPTION:${escapeIcalText(ev.description)}`,
            'STATUS:CONFIRMED',
            'TRANSP:OPAQUE',
            'END:VEVENT'
        );
    }
    lines.push('END:VCALENDAR', '');
    return { ics: lines.join('\r\n'), eventCount: events.length };
}

function makeSafeBookingKey(channelKey, roomKey, uid) {
    const raw = `${channelKey}_${roomKey}_${uid}`;
    const safe = raw.replace(/[^A-Za-z0-9_-]/g, '_').slice(0, 120);
    return `ical_${safe}`;
}

function extractVeventsFromParsedIcal(parsedObj) {
    const events = [];
    for (const item of Object.values(parsedObj || {})) {
        if (!item || item.type !== 'VEVENT') continue;
        if (String(item.status || '').toUpperCase() === 'CANCELLED') continue;
        const uid = String(item.uid || '').trim();
        if (!uid) continue;
        const startYmd = formatDateYmdInIst(item.start);
        let endYmd = formatDateYmdInIst(item.end);
        if (!startYmd) continue;
        if (!endYmd || endYmd <= startYmd) endYmd = addDaysYmd(startYmd, 1);
        events.push({
            uid,
            startYmd,
            endYmd,
            summary: String(item.summary || 'Reserved').trim().slice(0, 120)
        });
    }
    return events;
}

function computeExternalSyncDiff({
    hotelId,
    roomKey,
    roomObj,
    channelKey,
    existingBookingsMap = {},
    incomingEvents = [],
    nowMs = Date.now()
}) {
    const canonicalChannel = normalizeChannelKey(channelKey) || channelKey;
    const channelLabel = getChannelLabel(canonicalChannel);
    const updates = {};
    let added = 0;
    let updated = 0;
    let cancelled = 0;

    const existingForRoomChannel = new Map();
    for (const [bKey, bVal] of Object.entries(existingBookingsMap || {})) {
        if (!bVal || typeof bVal !== 'object') continue;
        const bChan = normalizeChannelKey(bVal.externalChannel || '');
        const bRoom = String(bVal.roomCategoryId || bVal.roomId || bVal.roomNumber || '');
        const bUid = String(bVal.externalUid || bVal.uid || '').trim();
        if (bVal.isExternalSync === true && bChan === canonicalChannel && bRoom === roomKey && bUid) {
            existingForRoomChannel.set(bUid, { key: bKey, value: bVal });
        }
    }

    const seenUids = new Set();
    for (const ev of incomingEvents) {
        seenUids.add(ev.uid);
        const existing = existingForRoomChannel.get(ev.uid);
        const checkInDate = ymdToNoonIstMillis(ev.startYmd);
        const checkOutDate = ymdToNoonIstMillis(ev.endYmd);
        const roomType = roomObj?.roomType || `Room ${roomObj?.roomNumber || roomKey}`;
        const roomNumber = roomObj?.roomNumber || roomKey;

        if (!existing) {
            const bookingKey = makeSafeBookingKey(canonicalChannel, roomKey, ev.uid);
            updates[bookingKey] = {
                id: bookingKey,
                uid: ev.uid,
                externalUid: ev.uid,
                bookingNumber: `${canonicalChannel.slice(0, 3).toUpperCase()}-${nowMs.toString().slice(-5)}${added}`,
                hotelId,
                roomId: roomKey,
                roomCategoryId: roomKey,
                roomNumber,
                roomType,
                roomQuantity: 1,
                guestName: ev.summary && !/^reserved$/i.test(ev.summary) ? `${channelLabel}: ${ev.summary}` : `${channelLabel} Guest`,
                guestPhone: '',
                source: channelLabel,
                bookingSource: channelLabel,
                bookingAgent: channelLabel,
                externalChannel: canonicalChannel,
                isExternalSync: true,
                startDate: ev.startYmd,
                endDate: ev.endYmd,
                checkInDate,
                checkOutDate,
                checkInTime: '12:00',
                checkOutTime: '12:00',
                checkInTimeLabel: '12:00 PM',
                checkOutTimeLabel: '12:00 PM',
                status: 'BOOKED',
                roomRent: 0,
                totalAmount: 0,
                advancePaid: 0,
                syncedAt: nowMs,
                timestamp: nowMs
            };
            added += 1;
        } else {
            const prev = existing.value;
            const prevInactive = !isBookingActive(prev);
            const datesChanged = prev.startDate !== ev.startYmd || prev.endDate !== ev.endYmd;
            if (prevInactive || datesChanged) {
                updates[existing.key] = {
                    ...prev,
                    startDate: ev.startYmd,
                    endDate: ev.endYmd,
                    checkInDate,
                    checkOutDate,
                    status: 'BOOKED',
                    cancelledAt: null,
                    syncedAt: nowMs,
                    updatedAt: nowMs
                };
                updated += 1;
            }
        }
    }

    for (const [uid, entry] of existingForRoomChannel.entries()) {
        if (!seenUids.has(uid) && isBookingActive(entry.value)) {
            updates[entry.key] = {
                ...entry.value,
                status: 'CANCELLED',
                cancelledAt: nowMs,
                syncedAt: nowMs,
                updatedAt: nowMs
            };
            cancelled += 1;
        }
    }

    return { updates, added, updated, cancelled };
}

module.exports = {
    CHANNEL_LABELS,
    normalizeChannelKey,
    getChannelLabel,
    formatDateYmdInIst,
    addDaysYmd,
    ymdToNoonIstMillis,
    isBookingActive,
    shouldExportBooking,
    buildIcalCalendar,
    extractVeventsFromParsedIcal,
    computeExternalSyncDiff
};

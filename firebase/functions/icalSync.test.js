'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const {
    buildIcalCalendar,
    shouldExportBooking,
    computeExternalSyncDiff
} = require('./icalSync');

test('shouldExportBooking excludes external OTA bookings by default to prevent sync loops', () => {
    const directBooking = { id: 'bk_1', status: 'BOOKED', source: 'Direct', isExternalSync: false };
    const airbnbBooking = { id: 'ical_1', status: 'BOOKED', externalChannel: 'airbnb', isExternalSync: true };

    assert.equal(shouldExportBooking(directBooking), true);
    assert.equal(shouldExportBooking(airbnbBooking), false);
    assert.equal(shouldExportBooking(airbnbBooking, 'airbnb'), false);
    assert.equal(shouldExportBooking(airbnbBooking, 'bookingCom'), true);
});

test('buildIcalCalendar emits VALUE=DATE events and skips cancelled bookings', () => {
    const { ics, eventCount } = buildIcalCalendar({
        hotelId: 'hotel_1',
        hotelName: 'Ganga Stay',
        roomKey: '101',
        roomObj: { roomNumber: '101', roomType: 'Deluxe 101' },
        bookings: [
            { id: 'b1', roomCategoryId: '101', startDate: '2026-12-20', endDate: '2026-12-22', status: 'BOOKED' },
            { id: 'b2', roomCategoryId: '101', startDate: '2026-12-25', endDate: '2026-12-27', status: 'CANCELLED' },
            { id: 'b3', roomCategoryId: '101', startDate: '2026-12-28', endDate: '2026-12-30', status: 'BOOKED', isExternalSync: true, externalChannel: 'airbnb' }
        ]
    });

    assert.equal(eventCount, 1);
    assert.match(ics, /DTSTART;VALUE=DATE:20261220/);
    assert.match(ics, /DTEND;VALUE=DATE:20261222/);
    assert.doesNotMatch(ics, /20261225/);
    assert.doesNotMatch(ics, /20261228/);
});

test('computeExternalSyncDiff adds new UIDs, updates changed dates, and cancels missing UIDs', () => {
    const existing = {
        ical_airbnb_101_old: {
            id: 'ical_airbnb_101_old',
            roomCategoryId: '101',
            externalChannel: 'airbnb',
            externalUid: 'uid-old',
            isExternalSync: true,
            startDate: '2026-12-10',
            endDate: '2026-12-12',
            status: 'BOOKED'
        },
        ical_airbnb_101_keep: {
            id: 'ical_airbnb_101_keep',
            roomCategoryId: '101',
            externalChannel: 'airbnb',
            externalUid: 'uid-keep',
            isExternalSync: true,
            startDate: '2026-12-15',
            endDate: '2026-12-17',
            status: 'BOOKED'
        }
    };

    const incoming = [
        { uid: 'uid-keep', startYmd: '2026-12-15', endYmd: '2026-12-18', summary: 'Reserved' },
        { uid: 'uid-new', startYmd: '2026-12-20', endYmd: '2026-12-22', summary: 'Airbnb Guest' }
    ];

    const diff = computeExternalSyncDiff({
        hotelId: 'hotel_1',
        roomKey: '101',
        roomObj: { roomNumber: '101', roomType: 'Deluxe 101' },
        channelKey: 'airbnb',
        existingBookingsMap: existing,
        incomingEvents: incoming,
        nowMs: 1700000000000
    });

    assert.equal(diff.added, 1);
    assert.equal(diff.updated, 1);
    assert.equal(diff.cancelled, 1);
    assert.equal(diff.updates.ical_airbnb_101_old.status, 'CANCELLED');
    assert.equal(diff.updates.ical_airbnb_101_keep.endDate, '2026-12-18');
});

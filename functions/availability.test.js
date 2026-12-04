'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { getRoomAvailableUnits } = require('./availability');

const day = value => Date.parse(`${value}T00:00:00.000Z`);
const room = { roomNumber: '101', roomType: 'Deluxe', totalUnits: 3 };

test('subtracts active overlapping bookings and ignores boundary-touching stays', () => {
    const bookings = [
        { roomNumber: '101', checkInDate: day('2026-12-10'), checkOutDate: day('2026-12-12'), roomQuantity: 2 },
        { roomNumber: '101', checkInDate: day('2026-12-12'), checkOutDate: day('2026-12-13'), roomQuantity: 2 }
    ];

    assert.equal(getRoomAvailableUnits(room, bookings, day('2026-12-11'), day('2026-12-12')), 1);
});

test('does not count cancelled bookings and honors room type matches', () => {
    const bookings = [
        { roomType: 'Deluxe', checkInDate: day('2026-12-10'), checkOutDate: day('2026-12-13'), roomQuantity: 2, status: 'CANCELLED' },
        { roomType: 'Deluxe', checkInDate: day('2026-12-10'), checkOutDate: day('2026-12-13'), roomQuantity: 1, status: 'BOOKED' }
    ];

    assert.equal(getRoomAvailableUnits(room, bookings, day('2026-12-11'), day('2026-12-12')), 2);
});

test('availability booking quantity is clamped at zero', () => {
    const bookings = [
        { roomNumber: '101', checkInDate: day('2026-12-10'), checkOutDate: day('2026-12-13'), roomQuantity: 5 }
    ];

    assert.equal(getRoomAvailableUnits(room, bookings, day('2026-12-11'), day('2026-12-12')), 0);
});

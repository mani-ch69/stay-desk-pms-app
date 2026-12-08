'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { getRoomAvailableUnits, roomCanFitGuests } = require('./availability');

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

test('category identifiers keep inventory separate when room names match', () => {
    const doubleRoom = { roomCategoryId: 'room-double-room', roomType: 'Double Room', totalUnits: 2 };
    const bookings = [
        {
            roomCategoryId: 'room-double-room',
            roomType: 'Double Room',
            checkInDate: day('2026-12-10'),
            checkOutDate: day('2026-12-13'),
            roomQuantity: 2
        },
        {
            roomCategoryId: 'room-suite',
            roomType: 'Double Room',
            checkInDate: day('2026-12-10'),
            checkOutDate: day('2026-12-13'),
            roomQuantity: 1
        }
    ];

    assert.equal(getRoomAvailableUnits(doubleRoom, bookings, day('2026-12-11'), day('2026-12-12')), 0);
});

test('guest capacity honors adult and child limits per room', () => {
    const room = { maxAdults: 2, maxChildren: 1 };

    assert.equal(roomCanFitGuests(room, 4, 2, 2), true);
    assert.equal(roomCanFitGuests(room, 5, 1, 2), false);
    assert.equal(roomCanFitGuests(room, 2, 3, 2), false);
});

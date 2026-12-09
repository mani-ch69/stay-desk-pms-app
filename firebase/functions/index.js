'use strict';

const crypto = require('node:crypto');
const { initializeApp } = require('firebase-admin/app');
const { getDatabase } = require('firebase-admin/database');
const { HttpsError, onCall } = require('firebase-functions/v2/https');
const {
    bookingsFromValue,
    getRoomAvailableUnits,
    normalizeRoomIdentifier,
    roomCanFitGuests
} = require('./availability');

initializeApp({
    databaseURL: 'https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app'
});

const database = getDatabase();
const REGION = 'asia-southeast1';
const ROOM_AMENITY_KEYS = [
    'wifi',
    'airConditioning',
    'television',
    'hotWater',
    'privateBathroom',
    'wardrobe',
    'workDesk',
    'miniFridge',
    'electricKettle',
    'dailyHousekeeping',
    'balcony',
    'roomService'
];

function requireAuthenticated(request) {
    if (!request.auth) {
        throw new HttpsError('unauthenticated', 'Sign in before requesting hotel data.');
    }
}

function getHotelId(value) {
    const hotelId = typeof value === 'string' ? value.trim() : '';
    if (!/^[A-Za-z0-9_-]{1,80}$/.test(hotelId)) {
        throw new HttpsError('invalid-argument', 'A valid hotel ID is required.');
    }
    return hotelId;
}

function getCurrentHotelDate() {
    const parts = new Intl.DateTimeFormat('en-US', {
        timeZone: 'Asia/Kolkata',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit'
    }).formatToParts(new Date());
    const dateParts = Object.fromEntries(parts.map(part => [part.type, part.value]));
    return `${dateParts.year}-${dateParts.month}-${dateParts.day}`;
}

function getStay(data) {
    const checkInDate = typeof data.checkInDate === 'string' ? data.checkInDate : '';
    const checkOutDate = typeof data.checkOutDate === 'string' ? data.checkOutDate : '';
    if (!/^\d{4}-\d{2}-\d{2}$/.test(checkInDate) || !/^\d{4}-\d{2}-\d{2}$/.test(checkOutDate)) {
        throw new HttpsError('invalid-argument', 'Valid check-in and check-out dates are required.');
    }

    const checkInTime = Date.parse(`${checkInDate}T00:00:00.000Z`);
    const checkOutTime = Date.parse(`${checkOutDate}T00:00:00.000Z`);
    const nights = (checkOutTime - checkInTime) / 86400000;
    if (!Number.isFinite(checkInTime) || !Number.isFinite(checkOutTime) ||
        new Date(checkInTime).toISOString().slice(0, 10) !== checkInDate ||
        new Date(checkOutTime).toISOString().slice(0, 10) !== checkOutDate ||
        checkInDate < getCurrentHotelDate() || !Number.isInteger(nights) ||
        nights < 1) {
        throw new HttpsError('invalid-argument', 'The selected stay dates are outside the allowed range.');
    }

    return { checkInDate, checkOutDate, checkInTime, checkOutTime, nights };
}

function getOccupancy(data) {
    const adults = Number(data.adults);
    const children = Number(data.children);
    const rooms = Number(data.rooms);
    if (!Number.isInteger(adults) || adults < 1 || adults > 20 ||
        !Number.isInteger(children) || children < 0 || children > 20 ||
        !Number.isInteger(rooms) || rooms < 1 || rooms > 10) {
        throw new HttpsError('invalid-argument', 'Guest and room counts are outside the allowed range.');
    }
    return { adults, children, rooms, guestCount: adults + children };
}

function normalizeAmenities(value) {
    const input = value && typeof value === 'object' && !Array.isArray(value) ? value : {};
    return Object.fromEntries(ROOM_AMENITY_KEYS.map(key => [key, input[key] === true]));
}

function validHttpsUrl(value) {
    if (typeof value !== 'string') return '';
    try {
        const url = new URL(value);
        return url.protocol === 'https:' ? url.href : '';
    } catch {
        return '';
    }
}

function publicRoom(room, key) {
    const roomCategoryId = String(room.roomCategoryId || key || room.roomNumber || '');
    const priceValue = Number(room.basePrice ?? room.price);
    const result = {
        roomCategoryId,
        roomType: typeof room.roomType === 'string' && room.roomType.trim()
            ? room.roomType.trim()
            : 'Standard Room',
        totalUnits: Number.isInteger(Number(room.totalUnits)) && Number(room.totalUnits) > 0
            ? Math.floor(Number(room.totalUnits))
            : 1,
        isAvailable: room.isAvailable !== false,
        maxGuests: Number.isInteger(Number(room.maxGuests)) && Number(room.maxGuests) > 0
            ? Number(room.maxGuests)
            : 2,
        maxAdults: Number.isInteger(Number(room.maxAdults)) && Number(room.maxAdults) >= 0
            ? Number(room.maxAdults)
            : null,
        maxChildren: Number.isInteger(Number(room.maxChildren)) && Number(room.maxChildren) >= 0
            ? Number(room.maxChildren)
            : null,
        numberOfBeds: Number.isInteger(Number(room.numberOfBeds)) && Number(room.numberOfBeds) > 0
            ? Number(room.numberOfBeds)
            : 1,
        numberOfBathrooms: Number.isInteger(Number(room.numberOfBathrooms)) && Number(room.numberOfBathrooms) >= 0
            ? Number(room.numberOfBathrooms)
            : 0,
        bathroomPrivate: room.bathroomPrivate === true,
        bedType: typeof room.bedType === 'string' ? room.bedType : '',
        roomSize: Number.isFinite(Number(room.roomSize)) && Number(room.roomSize) > 0
            ? Number(room.roomSize)
            : null,
        amenities: normalizeAmenities(room.amenities)
    };

    if (Number.isFinite(priceValue) && priceValue >= 0) result.basePrice = priceValue;
    const imageUrl = validHttpsUrl(room.imageUrl);
    if (imageUrl) result.imageUrl = imageUrl;
    return result;
}

function getTaxSettings(details) {
    const settings = details.taxSettings || {};
    const otherChargePercent = Number(settings.otherChargePercent ?? 0);
    if (!Number.isFinite(otherChargePercent) || otherChargePercent < 0 || otherChargePercent > 100) {
        throw new HttpsError('failed-precondition', 'The property tax settings are invalid.');
    }
    return {
        priceIncludesTax: settings.priceIncludesTax === true,
        otherChargePercent
    };
}

function getHotelData(hotelId) {
    const hotelPath = `hotels/${hotelId}`;
    return Promise.all([
        database.ref(`${hotelPath}/business_details`).once('value'),
        database.ref(`${hotelPath}/rooms`).once('value'),
        database.ref(`${hotelPath}/property_photos/main_gallery`).once('value')
    ]);
}

function getRoomEntries(snapshot) {
    const value = snapshot.val();
    if (!value || typeof value !== 'object' || Array.isArray(value)) return [];
    return Object.entries(value)
        .filter(([, room]) => room && typeof room === 'object' && !Array.isArray(room))
        .map(([key, room]) => ({
            ...room,
            roomCategoryId: room.roomCategoryId || key,
            roomNumber: room.roomNumber || key
        }));
}

function getPublicPhotos(snapshot) {
    const value = snapshot.val();
    if (!value || typeof value !== 'object' || Array.isArray(value)) return [];
    return Object.values(value)
        .filter(photo => photo && typeof photo === 'object')
        .map(photo => ({
            url: validHttpsUrl(photo.downloadURL),
            name: typeof photo.name === 'string' ? photo.name.slice(0, 120) : 'Property photo'
        }))
        .filter(photo => photo.url);
}

function calculateBookingAmounts(roomRent, nights, roomQuantity, taxSettings) {
    const roundCurrency = amount => Math.round((amount + Number.EPSILON) * 100) / 100;
    const roomSubtotal = roundCurrency(roomRent * nights * roomQuantity);
    const otherChargeAmount = roundCurrency(roomSubtotal * taxSettings.otherChargePercent / 100);
    const amountBeforeTax = roundCurrency(roomSubtotal + otherChargeAmount);
    const gstRate = roomRent <= 7500 ? 5 : 18;
    const gstAmount = roundCurrency(
        taxSettings.priceIncludesTax
            ? amountBeforeTax * gstRate / (100 + gstRate)
            : amountBeforeTax * gstRate / 100
    );
    const taxableAmount = taxSettings.priceIncludesTax
        ? roundCurrency(amountBeforeTax - gstAmount)
        : amountBeforeTax;

    return {
        roomSubtotal,
        discountAmount: 0,
        otherChargePercent: taxSettings.otherChargePercent,
        otherChargeAmount,
        taxableAmount,
        gstRate,
        gstAmount,
        priceIncludesTax: taxSettings.priceIncludesTax,
        itcEligible: gstRate === 18,
        totalAmount: roundCurrency(
            taxSettings.priceIncludesTax ? amountBeforeTax : amountBeforeTax + gstAmount
        )
    };
}

function findRoom(rooms, roomCategoryId) {
    const selectedIdentifier = normalizeRoomIdentifier(roomCategoryId);
    return rooms.find(room =>
        normalizeRoomIdentifier(room.roomCategoryId) === selectedIdentifier ||
        normalizeRoomIdentifier(room.roomNumber) === selectedIdentifier
    );
}

function getAvailableRoomResults(rooms, bookings, stay, occupancy) {
    return rooms.map(room => {
        const availableUnits = getRoomAvailableUnits(
            room,
            bookings,
            stay.checkInTime,
            stay.checkOutTime
        );
        const requestedUnits = Math.min(occupancy.rooms, availableUnits);
        return {
            ...publicRoom(room, room.roomCategoryId),
            availabilityChecked: true,
            availableUnits,
            requestedUnits,
            guestCount: occupancy.guestCount,
            canFitGuests: requestedUnits > 0 &&
                roomCanFitGuests(room, occupancy.adults, occupancy.children, requestedUnits)
        };
    }).filter(room => room.availableUnits > 0);
}

function validateGuestDetails(data) {
    const guestName = typeof data.guestName === 'string'
        ? data.guestName.replace(/[<>]/g, '').replace(/[\u0000-\u001f\u007f]/g, '').trim()
        : '';
    const guestPhone = typeof data.guestPhone === 'string' ? data.guestPhone.trim() : '';
    if (!guestName || guestName.length > 120) {
        throw new HttpsError('invalid-argument', 'Enter a valid guest name.');
    }
    if (!/^[+()\d\s-]{7,24}$/.test(guestPhone) || guestPhone.replace(/\D/g, '').length < 7) {
        throw new HttpsError('invalid-argument', 'Enter a valid guest phone number.');
    }
    return { guestName, guestPhone };
}

exports.getGuestSiteData = onCall({ region: REGION }, async request => {
    requireAuthenticated(request);
    const hotelId = getHotelId(request.data?.hotelId);
    const [detailsSnapshot, roomsSnapshot, photosSnapshot] = await getHotelData(hotelId);
    const details = detailsSnapshot.val() || {};

    return {
        businessDetails: {
            hotelName: typeof details.hotelName === 'string' ? details.hotelName.slice(0, 120) : 'Stay Desk',
            roomAmenities: normalizeAmenities(details.roomAmenities),
            taxSettings: getTaxSettings(details)
        },
        rooms: getRoomEntries(roomsSnapshot).map(room => publicRoom(room, room.roomNumber)),
        propertyPhotos: getPublicPhotos(photosSnapshot)
    };
});

exports.checkGuestAvailability = onCall({ region: REGION }, async request => {
    requireAuthenticated(request);
    const hotelId = getHotelId(request.data?.hotelId);
    const stay = getStay(request.data || {});
    const occupancy = getOccupancy(request.data || {});
    const [detailsSnapshot, roomsSnapshot, bookingsSnapshot] = await Promise.all([
        database.ref(`hotels/${hotelId}/business_details`).once('value'),
        database.ref(`hotels/${hotelId}/rooms`).once('value'),
        database.ref(`hotels/${hotelId}/bookings`).once('value')
    ]);
    getTaxSettings(detailsSnapshot.val() || {});

    const rooms = getAvailableRoomResults(
        getRoomEntries(roomsSnapshot),
        bookingsFromValue(bookingsSnapshot.val()),
        stay,
        occupancy
    );
    const totalAvailable = rooms.reduce((total, room) => total + room.availableUnits, 0);
    const hasCapacity = rooms.some(room => room.canFitGuests);
    let message;
    let state;
    if (totalAvailable === 0) {
        message = 'No rooms are available for your selected dates.';
        state = 'error';
    } else if (totalAvailable < occupancy.rooms) {
        message = `We have only ${totalAvailable} ${totalAvailable === 1 ? 'room' : 'rooms'} available for your selected dates.`;
        state = 'error';
    } else if (!hasCapacity) {
        message = 'Rooms are available, but they cannot accommodate all selected guests in this room selection.';
        state = 'error';
    } else {
        message = `${totalAvailable} ${totalAvailable === 1 ? 'room' : 'rooms'} available for your selected dates.`;
        state = 'success';
    }

    return { rooms, totalAvailable, message, state };
});

exports.createGuestBooking = onCall({ region: REGION }, async request => {
    requireAuthenticated(request);
    const data = request.data || {};
    const hotelId = getHotelId(data.hotelId);
    const stay = getStay(data);
    const occupancy = getOccupancy({
        adults: data.adults,
        children: data.children,
        rooms: data.roomQuantity
    });
    const { guestName, guestPhone } = validateGuestDetails(data);
    const roomCategoryId = typeof data.roomCategoryId === 'string'
        ? data.roomCategoryId.trim()
        : typeof data.roomNumber === 'string'
            ? data.roomNumber.trim()
            : '';
    if (!roomCategoryId || roomCategoryId.length > 240) {
        throw new HttpsError('invalid-argument', 'A valid room selection is required.');
    }

    const [detailsSnapshot, roomsSnapshot] = await Promise.all([
        database.ref(`hotels/${hotelId}/business_details`).once('value'),
        database.ref(`hotels/${hotelId}/rooms`).once('value')
    ]);
    const details = detailsSnapshot.val() || {};
    const room = findRoom(getRoomEntries(roomsSnapshot), roomCategoryId);
    if (!room || room.isAvailable === false) {
        throw new HttpsError('failed-precondition', 'This room is no longer available.');
    }

    const roomRent = Number(room.basePrice ?? room.price);
    if (!Number.isFinite(roomRent) || roomRent < 0) {
        throw new HttpsError('failed-precondition', 'Room pricing is not configured.');
    }
    const expectedRoomPrice = Number(data.expectedRoomPrice);
    if (!Number.isFinite(expectedRoomPrice) || expectedRoomPrice !== roomRent) {
        throw new HttpsError(
            'failed-precondition',
            'The room price has changed. Please search again to review the current price.'
        );
    }
    if (!roomCanFitGuests(room, occupancy.adults, occupancy.children, occupancy.rooms)) {
        throw new HttpsError('failed-precondition', 'This room selection cannot accommodate all selected guests.');
    }

    const amounts = calculateBookingAmounts(
        roomRent,
        stay.nights,
        occupancy.rooms,
        getTaxSettings(details)
    );
    const bookingsRef = database.ref(`hotels/${hotelId}/bookings`);
    const bookingId = bookingsRef.push().key;
    const bookingNumber = crypto.randomInt(1000000000, 10000000000).toString();
    const bookingData = {
        id: bookingId,
        bookingNumber,
        hotelId,
        roomCategoryId: room.roomCategoryId,
        roomType: room.roomType || 'Standard Room',
        roomQuantity: occupancy.rooms,
        guestName,
        guestPhone,
        guestEmail: typeof request.auth.token.email === 'string' ? request.auth.token.email : '',
        guestUid: request.auth.uid,
        checkInDate: stay.checkInTime,
        checkOutDate: stay.checkOutTime,
        roomRent,
        ...amounts,
        gstNumber: typeof details.gstNumber === 'string' ? details.gstNumber : '',
        totalAmount: amounts.totalAmount,
        advancePaid: 0,
        paymentMode: 'Online / At Desk',
        numberOfGuests: occupancy.guestCount,
        numberOfAdults: occupancy.adults,
        numberOfChildren: occupancy.children,
        travellingForWork: data.travellingForWork === true,
        travellingWithPets: data.travellingWithPets === true,
        status: 'BOOKED',
        bookingAgent: 'Website Direct',
        timestamp: Date.now()
    };

    const result = await bookingsRef.transaction(current => {
        const bookings = bookingsFromValue(current);
        const availableUnits = getRoomAvailableUnits(
            room,
            bookings,
            stay.checkInTime,
            stay.checkOutTime
        );
        if (availableUnits < occupancy.rooms) return;
        return { ...(current || {}), [bookingId]: bookingData };
    });

    if (!result.committed) {
        throw new HttpsError(
            'resource-exhausted',
            'The selected rooms are no longer available. Please search again.'
        );
    }

    return {
        bookingNumber,
        totalAmount: amounts.totalAmount,
        gstRate: amounts.gstRate,
        gstAmount: amounts.gstAmount,
        priceIncludesTax: amounts.priceIncludesTax,
        otherChargeAmount: amounts.otherChargeAmount
    };
});

'use strict';

const crypto = require('node:crypto');
const { initializeApp } = require('firebase-admin/app');
const { getDatabase } = require('firebase-admin/database');
const { HttpsError, onCall, onRequest } = require('firebase-functions/v2/https');
const { onSchedule } = require('firebase-functions/v2/scheduler');
const ical = require('node-ical');
const {
    bookingsFromValue,
    getRoomAvailableUnits,
    normalizeRoomIdentifier,
    roomCanFitGuests
} = require('./availability');
const {
    buildIcalCalendar,
    computeExternalSyncDiff,
    extractVeventsFromParsedIcal,
    normalizeChannelKey
} = require('./icalSync');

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

function isMarketplaceRequest(value) {
    const clean = typeof value === 'string' ? value.trim() : '';
    return !clean || clean.toUpperCase() === 'ALL';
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

function publicRoom(room, key, hotelMeta = null) {
    const roomCategoryId = String(room.roomCategoryId || key || room.roomNumber || '');
    const roomNumber = String(room.roomNumber || key || roomCategoryId);
    const priceValue = Number(room.basePrice ?? room.price);
    const result = {
        roomCategoryId,
        roomNumber,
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

    if (hotelMeta) {
        result.hotelId = hotelMeta.hotelId;
        result.hotelName = hotelMeta.hotelName;
        result.hotelAddress = hotelMeta.hotelAddress || '';
        result.hotelCity = hotelMeta.hotelCity || '';
        result.hotelIsOpen = hotelMeta.isPropertyOpen !== false;
        if (Array.isArray(hotelMeta.propertyPhotos) && hotelMeta.propertyPhotos.length > 0) {
            result.hotelPhotos = hotelMeta.propertyPhotos;
        }
        if (hotelMeta.taxSettings) {
            result.taxSettings = hotelMeta.taxSettings;
        }
    }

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
        database.ref(`${hotelPath}/property_photos/main_gallery`).once('value'),
        database.ref(`${hotelPath}/property_config/amenities`).once('value')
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
    const [detailsSnapshot, roomsSnapshot, photosSnapshot, amenitiesSnapshot] = await getHotelData(hotelId);
    const details = detailsSnapshot.val() || {};
    const isPropertyOpen = details.isPropertyOpen !== false && details.propertyOpen !== false;
function normalizeHotelSummary(hotelId, rawHotel) {
    const details = (rawHotel && rawHotel.business_details && typeof rawHotel.business_details === 'object')
        ? rawHotel.business_details
        : {};
    const isPropertyOpen = details.isPropertyOpen !== false && details.propertyOpen !== false;
    const hotelName = typeof details.hotelName === 'string' && details.hotelName.trim()
        ? details.hotelName.trim().slice(0, 120)
        : hotelId;
    const addressParts = [details.address, details.city, details.state]
        .filter(part => typeof part === 'string' && part.trim())
        .map(part => part.trim());
    const photosRaw = rawHotel?.property_photos?.main_gallery;
    const propertyPhotos = photosRaw && typeof photosRaw === 'object' && !Array.isArray(photosRaw)
        ? Object.values(photosRaw)
            .filter(photo => photo && typeof photo === 'object')
            .map(photo => ({
                url: validHttpsUrl(photo.downloadURL || photo.url),
                name: typeof photo.name === 'string' ? photo.name.slice(0, 120) : hotelName
            }))
            .filter(photo => photo.url)
        : [];
    const taxSettings = getTaxSettings(details);
    const roomAmenities = normalizeAmenities(details.roomAmenities);
    const rawPropertyAmenities = rawHotel?.property_config?.amenities;
    const propertyAmenities = rawPropertyAmenities && typeof rawPropertyAmenities === 'object' && !Array.isArray(rawPropertyAmenities)
        ? rawPropertyAmenities
        : {};
    const roomsObj = rawHotel?.rooms;
    const roomEntries = roomsObj && typeof roomsObj === 'object' && !Array.isArray(roomsObj)
        ? Object.entries(roomsObj)
            .filter(([, room]) => room && typeof room === 'object' && !Array.isArray(room))
            .map(([key, room]) => ({
                ...room,
                roomCategoryId: room.roomCategoryId || key,
                roomNumber: room.roomNumber || key
            }))
        : [];
    return {
        hotelId,
        hotelName,
        hotelAddress: addressParts.join(', '),
        hotelCity: typeof details.city === 'string' ? details.city.trim() : '',
        isPropertyOpen,
        roomAmenities,
        taxSettings,
        propertyPhotos,
        propertyAmenities,
        roomEntries,
        bookings: bookingsFromValue(rawHotel?.bookings)
    };
}

exports.getGuestSiteData = onCall({ region: REGION }, async request => {
    requireAuthenticated(request);
    if (isMarketplaceRequest(request.data?.hotelId)) {
        const hotelsSnapshot = await database.ref('hotels').once('value');
        const hotelsRaw = hotelsSnapshot.val() || {};
        const hotelList = [];
        const allRooms = [];
        const allPhotos = [];
        for (const [hId, rawHotel] of Object.entries(hotelsRaw)) {
            if (!rawHotel || typeof rawHotel !== 'object') continue;
            const summary = normalizeHotelSummary(hId, rawHotel);
            if (summary.roomEntries.length === 0) continue;
            hotelList.push({
                hotelId: summary.hotelId,
                hotelName: summary.hotelName,
                hotelAddress: summary.hotelAddress,
                hotelCity: summary.hotelCity,
                isPropertyOpen: summary.isPropertyOpen,
                taxSettings: summary.taxSettings,
                roomAmenities: summary.roomAmenities,
                propertyPhotos: summary.propertyPhotos,
                propertyAmenities: summary.propertyAmenities
            });
            allPhotos.push(...summary.propertyPhotos.slice(0, 2));
            for (const room of summary.roomEntries) {
                allRooms.push(publicRoom(room, room.roomNumber, summary));
            }
        }
        return {
            isMarketplace: true,
            businessDetails: {
                hotelName: 'Stay Desk Hotels',
                isPropertyOpen: true,
                roomAmenities: normalizeAmenities({}),
                taxSettings: { priceIncludesTax: false, otherChargePercent: 0 }
            },
            hotels: hotelList,
            rooms: allRooms,
            propertyPhotos: allPhotos,
            propertyAmenities: {}
        };
    }

    const hotelId = getHotelId(request.data?.hotelId);
    const [detailsSnapshot, roomsSnapshot, photosSnapshot, amenitiesSnapshot] = await getHotelData(hotelId);
    const details = detailsSnapshot.val() || {};
    const isPropertyOpen = details.isPropertyOpen !== false && details.propertyOpen !== false;
    const rawPropertyAmenities = amenitiesSnapshot.val();
    const propertyPhotos = getPublicPhotos(photosSnapshot);
    const taxSettings = getTaxSettings(details);
    const hotelName = typeof details.hotelName === 'string' && details.hotelName.trim()
        ? details.hotelName.trim().slice(0, 120)
        : 'Stay Desk';
    const addressParts = [details.address, details.city, details.state]
        .filter(part => typeof part === 'string' && part.trim())
        .map(part => part.trim());
    const meta = {
        hotelId,
        hotelName,
        hotelAddress: addressParts.join(', '),
        hotelCity: typeof details.city === 'string' ? details.city.trim() : '',
        isPropertyOpen,
        taxSettings,
        propertyPhotos
    };

    return {
        isMarketplace: false,
        businessDetails: {
            hotelName,
            isPropertyOpen,
            roomAmenities: normalizeAmenities(details.roomAmenities),
            taxSettings
        },
        rooms: getRoomEntries(roomsSnapshot).map(room => publicRoom(room, room.roomNumber, meta)),
        propertyPhotos,
        propertyAmenities: rawPropertyAmenities && typeof rawPropertyAmenities === 'object' && !Array.isArray(rawPropertyAmenities)
            ? rawPropertyAmenities
            : {}
    };
});

exports.checkGuestAvailability = onCall({ region: REGION }, async request => {
    requireAuthenticated(request);
    const stay = getStay(request.data || {});
    const occupancy = getOccupancy(request.data || {});

    if (isMarketplaceRequest(request.data?.hotelId)) {
        const hotelsSnapshot = await database.ref('hotels').once('value');
        const hotelsRaw = hotelsSnapshot.val() || {};
        const combinedRooms = [];
        for (const [hId, rawHotel] of Object.entries(hotelsRaw)) {
            if (!rawHotel || typeof rawHotel !== 'object') continue;
            const summary = normalizeHotelSummary(hId, rawHotel);
            if (!summary.isPropertyOpen || summary.roomEntries.length === 0) continue;
            const hotelResults = summary.roomEntries.map(room => {
                const availableUnits = getRoomAvailableUnits(
                    room,
                    summary.bookings,
                    stay.checkInTime,
                    stay.checkOutTime
                );
                const requestedUnits = Math.min(occupancy.rooms, availableUnits);
                return {
                    ...publicRoom(room, room.roomCategoryId, summary),
                    availabilityChecked: true,
                    availableUnits,
                    requestedUnits,
                    guestCount: occupancy.guestCount,
                    canFitGuests: requestedUnits > 0 &&
                        roomCanFitGuests(room, occupancy.adults, occupancy.children, requestedUnits)
                };
            }).filter(room => room.availableUnits > 0);
            combinedRooms.push(...hotelResults);
        }
        const totalAvailable = combinedRooms.reduce((total, room) => total + room.availableUnits, 0);
        const hasCapacity = combinedRooms.some(room => room.canFitGuests);
        let message;
        let state;
        if (totalAvailable === 0) {
            message = 'No rooms are available across listed properties for your selected dates.';
            state = 'error';
        } else if (!hasCapacity) {
            message = 'Rooms are available, but none match your guest count in a single room selection.';
            state = 'error';
        } else {
            message = `${totalAvailable} ${totalAvailable === 1 ? 'room' : 'rooms'} available across properties for your selected dates.`;
            state = 'success';
        }
        return { rooms: combinedRooms, totalAvailable, message, state };
    }

    const hotelId = getHotelId(request.data?.hotelId);
    const [detailsSnapshot, roomsSnapshot, bookingsSnapshot, photosSnapshot] = await Promise.all([
        database.ref(`hotels/${hotelId}/business_details`).once('value'),
        database.ref(`hotels/${hotelId}/rooms`).once('value'),
        database.ref(`hotels/${hotelId}/bookings`).once('value'),
        database.ref(`hotels/${hotelId}/property_photos/main_gallery`).once('value')
    ]);
    const details = detailsSnapshot.val() || {};
    const taxSettings = getTaxSettings(details);
    if (details.isPropertyOpen === false || details.propertyOpen === false) {
        return {
            rooms: [],
            totalAvailable: 0,
            message: 'This property is temporarily closed and not accepting bookings.',
            state: 'error'
        };
    }
    const hotelName = typeof details.hotelName === 'string' && details.hotelName.trim()
        ? details.hotelName.trim().slice(0, 120)
        : 'Stay Desk';
    const meta = {
        hotelId,
        hotelName,
        isPropertyOpen: true,
        taxSettings,
        propertyPhotos: getPublicPhotos(photosSnapshot)
    };

    const rooms = getAvailableRoomResults(
        getRoomEntries(roomsSnapshot),
        bookingsFromValue(bookingsSnapshot.val()),
        stay,
        occupancy
    ).map(r => ({
        ...r,
        hotelId: meta.hotelId,
        hotelName: meta.hotelName,
        hotelIsOpen: true,
        hotelPhotos: meta.propertyPhotos,
        taxSettings
    }));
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

function verifyRazorpaySignature(orderId, paymentId, signature, keySecret) {
    if (!orderId || !paymentId || !signature || !keySecret) return false;
    const expected = crypto
        .createHmac('sha256', keySecret)
        .update(`${orderId}|${paymentId}`)
        .digest('hex');
    const a = Buffer.from(expected, 'utf8');
    const b = Buffer.from(String(signature).trim(), 'utf8');
    return a.length === b.length && crypto.timingSafeEqual(a, b);
}

exports.createRazorpayOrder = onCall({ region: REGION }, async request => {
    requireAuthenticated(request);
    const keyId = (process.env.RAZORPAY_KEY_ID || '').trim();
    const keySecret = (process.env.RAZORPAY_KEY_SECRET || '').trim();
    if (!keyId || !keySecret) {
        throw new HttpsError(
            'failed-precondition',
            'Razorpay server credentials are not configured.'
        );
    }

    const data = request.data || {};
    const hotelId = getHotelId(data.hotelId);
    const stay = getStay(data);
    const occupancy = getOccupancy({
        adults: data.adults,
        children: data.children,
        rooms: data.roomQuantity
    });
    const roomCategoryId = typeof data.roomCategoryId === 'string'
        ? data.roomCategoryId.trim()
        : '';
    if (!roomCategoryId || roomCategoryId.length > 240) {
        throw new HttpsError('invalid-argument', 'A valid room selection is required.');
    }

    const [detailsSnapshot, roomsSnapshot] = await Promise.all([
        database.ref(`hotels/${hotelId}/business_details`).once('value'),
        database.ref(`hotels/${hotelId}/rooms`).once('value')
    ]);
    const details = detailsSnapshot.val() || {};
    if (details.isPropertyOpen === false || details.propertyOpen === false) {
        throw new HttpsError('failed-precondition', 'This property is temporarily closed and not accepting bookings.');
    }
    const room = findRoom(getRoomEntries(roomsSnapshot), roomCategoryId);
    if (!room || room.isAvailable === false) {
        throw new HttpsError('failed-precondition', 'This room is no longer available.');
    }

    const roomRent = Number(room.basePrice ?? room.price);
    if (!Number.isFinite(roomRent) || roomRent < 0) {
        throw new HttpsError('failed-precondition', 'Room pricing is not configured.');
    }
    const amounts = calculateBookingAmounts(
        roomRent,
        stay.nights,
        occupancy.rooms,
        getTaxSettings(details)
    );
    const percentRaw = Number(data.chargePercent ?? 100);
    const chargePercent = percentRaw === 20 ? 20 : 100;
    const payableInr = Math.round(((amounts.totalAmount * chargePercent / 100) + Number.EPSILON) * 100) / 100;
    const amountPaise = Math.max(100, Math.round(payableInr * 100));

    const authHeader = Buffer.from(`${keyId}:${keySecret}`).toString('base64');
    const resp = await fetch('https://api.razorpay.com/v1/orders', {
        method: 'POST',
        headers: {
            'Authorization': `Basic ${authHeader}`,
            'Content-Type': 'application/json'
        },
        body: JSON.stringify({
            amount: amountPaise,
            currency: 'INR',
            receipt: `sd_${Date.now().toString().slice(-10)}`,
            notes: {
                hotelId,
                roomCategoryId: room.roomCategoryId,
                chargePercent: String(chargePercent)
            }
        })
    });

    const orderJson = await resp.json().catch(() => ({}));
    if (!resp.ok || !orderJson.id) {
        throw new HttpsError(
            'internal',
            orderJson?.error?.description || 'Failed to create Razorpay order.'
        );
    }

    return {
        orderId: orderJson.id,
        amountPaise: orderJson.amount,
        currency: orderJson.currency || 'INR',
        keyId
    };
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
    if (details.isPropertyOpen === false || details.propertyOpen === false) {
        throw new HttpsError('failed-precondition', 'This property is temporarily closed and not accepting bookings.');
    }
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
    const requestedMode = typeof data.paymentMode === 'string' && data.paymentMode.trim()
        ? data.paymentMode.trim().slice(0, 60)
        : 'Online / At Desk';
    const rawAdvance = Number(data.advancePaid);
    const advancePaid = Number.isFinite(rawAdvance) && rawAdvance >= 0
        ? Math.min(rawAdvance, amounts.totalAmount)
        : 0;
    const paymentReference = typeof data.paymentReference === 'string'
        ? data.paymentReference.trim().slice(0, 120)
        : '';
    const razorpayOrderId = typeof data.razorpayOrderId === 'string'
        ? data.razorpayOrderId.trim().slice(0, 120)
        : '';
    const razorpaySignature = typeof data.razorpaySignature === 'string'
        ? data.razorpaySignature.trim().slice(0, 200)
        : '';

    const keySecret = (process.env.RAZORPAY_KEY_SECRET || '').trim();
    if (razorpayOrderId && paymentReference && razorpaySignature && keySecret) {
        if (!verifyRazorpaySignature(razorpayOrderId, paymentReference, razorpaySignature, keySecret)) {
            throw new HttpsError('permission-denied', 'Razorpay payment signature verification failed.');
        }
    }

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
        advancePaid,
        paymentMode: requestedMode,
        paymentReference,
        razorpayOrderId,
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

async function runInboundSyncForHotel(hotelId, targetRoomId = '') {
    const [roomsSnap, bookingsSnap, cmSnap] = await Promise.all([
        database.ref(`hotels/${hotelId}/rooms`).once('value'),
        database.ref(`hotels/${hotelId}/bookings`).once('value'),
        database.ref(`hotels/${hotelId}/channel_manager`).once('value')
    ]);
    const roomsObj = roomsSnap.val() || {};
    const existingBookingsMap = bookingsSnap.val() || {};
    const cmChannels = cmSnap.val()?.channels || {};

    let addedTotal = 0;
    let updatedTotal = 0;
    let cancelledTotal = 0;
    let feedsFetched = 0;
    const errors = [];
    const bookingUpdates = {};

    for (const [roomKey, roomObj] of Object.entries(roomsObj)) {
        if (!roomObj || typeof roomObj !== 'object') continue;
        const canonicalRoomKey = String(roomObj.roomCategoryId || roomKey);
        if (targetRoomId && canonicalRoomKey !== targetRoomId && roomKey !== targetRoomId) continue;

        const roomUrls = (roomObj.externalIcalUrls && typeof roomObj.externalIcalUrls === 'object')
            ? { ...roomObj.externalIcalUrls }
            : {};

        // Also support property-level channel_manager iCal URLs if no per-room override is present
        for (const [chKey, chCfg] of Object.entries(cmChannels)) {
            if (!roomUrls[chKey] && chCfg && typeof chCfg.icalUrl === 'string' && chCfg.icalUrl.trim()) {
                roomUrls[chKey] = chCfg.icalUrl.trim();
            }
        }

        for (const [rawChannelKey, rawUrl] of Object.entries(roomUrls)) {
            const url = typeof rawUrl === 'string' ? rawUrl.trim() : '';
            if (!url || !/^https?:\/\//i.test(url)) continue;
            const channelKey = normalizeChannelKey(rawChannelKey) || rawChannelKey;
            try {
                const parsed = await ical.async.fromURL(url);
                feedsFetched += 1;
                const incomingEvents = extractVeventsFromParsedIcal(parsed);
                const diff = computeExternalSyncDiff({
                    hotelId,
                    roomKey: canonicalRoomKey,
                    roomObj,
                    channelKey,
                    existingBookingsMap,
                    incomingEvents,
                    nowMs: Date.now()
                });
                addedTotal += diff.added;
                updatedTotal += diff.updated;
                cancelledTotal += diff.cancelled;
                Object.entries(diff.updates).forEach(([bkKey, bkVal]) => {
                    bookingUpdates[bkKey] = bkVal;
                });
            } catch (err) {
                errors.push(`${canonicalRoomKey}/${channelKey}: ${err.message}`);
            }
        }
    }

    if (Object.keys(bookingUpdates).length > 0) {
        await database.ref(`hotels/${hotelId}/bookings`).update(bookingUpdates);
    }

    const meta = {
        lastSyncedAt: Date.now(),
        feedsFetched,
        added: addedTotal,
        updated: updatedTotal,
        cancelled: cancelledTotal,
        errors: errors.slice(0, 10),
        lastStatus: errors.length > 0 ? 'partial_error' : 'ok'
    };
    await database.ref(`hotels/${hotelId}/channel_manager/icalSyncMeta`).set(meta);
    return meta;
}

function safeTokenEquals(a, b) {
    const bufA = Buffer.from(String(a || ''), 'utf8');
    const bufB = Buffer.from(String(b || ''), 'utf8');
    if (bufA.length === 0 || bufA.length !== bufB.length) return false;
    return crypto.timingSafeEqual(bufA, bufB);
}

/**
 * Outbound Sync: GET /exportIcal?hotel={hotelId}&token={token}&room={roomId}&channel={optionalExcludeChannel}
 */
exports.exportIcal = onRequest({ region: REGION, cors: true }, async (req, res) => {
    try {
        const hotelId = String(req.query.hotel || req.query.hotelId || '').trim();
        const token = String(req.query.token || '').trim();
        const roomKey = String(req.query.room || req.query.roomId || '').trim();
        const excludeChannel = String(req.query.channel || '').trim();

        if (!hotelId || !/^[A-Za-z0-9_-]{1,80}$/.test(hotelId)) {
            res.status(400).send('Invalid hotel ID.');
            return;
        }
        const [tokenSnap, detailsSnap, roomsSnap, bookingsSnap, calSnap] = await Promise.all([
            database.ref(`hotels/${hotelId}/channel_manager/icalExportToken`).once('value'),
            database.ref(`hotels/${hotelId}/business_details`).once('value'),
            database.ref(`hotels/${hotelId}/rooms`).once('value'),
            database.ref(`hotels/${hotelId}/bookings`).once('value'),
            database.ref(`hotels/${hotelId}/property_config/calendarDates`).once('value')
        ]);

        const storedToken = String(tokenSnap.val() || '').trim();
        if (!storedToken || !token || !safeTokenEquals(token, storedToken)) {
            res.status(403).send('Invalid or missing iCal export token.');
            return;
        }

        const details = detailsSnap.val() || {};
        const roomsObj = roomsSnap.val() || {};
        const roomObj = roomKey ? (roomsObj[roomKey] || Object.values(roomsObj).find(r => r && (r.roomCategoryId === roomKey || r.roomNumber === roomKey))) : null;
        const { ics } = buildIcalCalendar({
            hotelId,
            hotelName: details.hotelName || hotelId,
            roomKey,
            roomObj,
            bookings: bookingsFromValue(bookingsSnap.val()),
            calendarDates: calSnap.val() || {},
            excludeChannel
        });

        const safeFile = `${hotelId}${roomKey ? `-${roomKey}` : ''}`.replace(/[^A-Za-z0-9_-]/g, '_');
        res.set('Content-Type', 'text/calendar; charset=utf-8');
        res.set('Content-Disposition', `inline; filename="${safeFile}.ics"`);
        res.set('Cache-Control', 'no-cache, no-store, must-revalidate');
        res.status(200).send(ics);
    } catch (err) {
        console.error('exportIcal error:', err);
        res.status(500).send('Failed to generate iCal feed.');
    }
});

/**
 * Manual Inbound Sync Trigger: POST/GET /syncNow?hotel={hotelId}&token={token}&room={optionalRoomId}
 */
exports.syncNow = onRequest({ region: REGION, cors: true }, async (req, res) => {
    try {
        const hotelId = String(req.query.hotel || req.body?.hotelId || '').trim();
        const token = String(req.query.token || req.body?.token || '').trim();
        const roomId = String(req.query.room || req.body?.roomId || '').trim();
        if (!hotelId || !/^[A-Za-z0-9_-]{1,80}$/.test(hotelId)) {
            res.status(400).json({ ok: false, error: 'Invalid hotel ID.' });
            return;
        }
        const tokenSnap = await database.ref(`hotels/${hotelId}/channel_manager/icalExportToken`).once('value');
        const storedToken = String(tokenSnap.val() || '').trim();
        if (!storedToken || !token || !safeTokenEquals(token, storedToken)) {
            res.status(403).json({ ok: false, error: 'Unauthorized sync token.' });
            return;
        }
        const meta = await runInboundSyncForHotel(hotelId, roomId);
        res.status(200).json({ ok: true, ...meta });
    } catch (err) {
        console.error('syncNow error:', err);
        res.status(500).json({ ok: false, error: err.message || 'Sync failed.' });
    }
});

/**
 * Scheduled Inbound Sync Cron Job: runs every 30 minutes across all properties.
 */
exports.syncIcalCron = onSchedule({ region: REGION, schedule: 'every 30 minutes' }, async () => {
    const hotelsSnap = await database.ref('hotels').once('value');
    const hotelsObj = hotelsSnap.val() || {};
    for (const hotelId of Object.keys(hotelsObj)) {
        try {
            await runInboundSyncForHotel(hotelId);
        } catch (err) {
            console.error(`syncIcalCron failed for ${hotelId}:`, err);
        }
    }
});

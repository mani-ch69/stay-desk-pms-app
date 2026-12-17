import {
    auth,
    checkGuestAvailability,
    createEmailAccount,
    createGuestBooking,
    database,
    getHotelId,
    getGuestSiteData,
    signInAnonymously,
    signInWithEmail,
    signInWithGoogle,
    signOut
} from './services/firebaseService.js';
import { renderPropertyAmenities, renderUserRooms } from './components/userUI.js?v=category-inventory';
import { normalizeRoomAmenities } from './utils/roomAmenities.js?v=room-amenities';
import {
    DEFAULT_TAX_SETTINGS,
    calculateBookingAmounts,
    normalizeTaxSettings
} from './utils/taxUtils.js?v=service-charge-label';

let selectedRoomType = "";
let selectedRoomPrice = 1500;
let selectedRoomCategoryId = "";
let selectedHotelId = "";
let selectedHotelName = "";
let hotelsById = {};
let currentTaxSettings = { ...DEFAULT_TAX_SETTINGS };
let taxSettingsReady = false;
let taxSettingsError = '';
let currentRoomAmenities = normalizeRoomAmenities();
let availableRooms = [];
let propertyPhotos = [];
let roomsLoaded = false;
let roomsLoadError = '';
let availabilitySearch = null;
let availabilityResults = null;
let availabilityLoading = false;
let availabilityRequestId = 0;
let selectedRoomQuantity = 1;
let selectedGuestCount = 2;
const guestOccupancy = { adults: 2, children: 0, rooms: 1 };

function parseDateValue(value) {
    if (!value) return NaN;
    const time = Date.parse(value);
    return Number.isFinite(time) ? time : NaN;
}

function localDateInputValue(date) {
    const pad = value => String(value).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function addDateInputDays(value, days) {
    const time = parseDateValue(value);
    return Number.isFinite(time) ? new Date(time + days * 86400000).toISOString().split('T')[0] : '';
}

function setAvailabilityMessage(message, state = '') {
    const messageElement = document.getElementById('availability-message');
    if (!messageElement) return;
    messageElement.textContent = message;
    if (state) messageElement.dataset.state = state;
    else delete messageElement.dataset.state;
}

function refreshRoomResults() {
    if (!roomsLoaded) return;
    if (!availabilitySearch) {
        renderUserRooms(availableRooms, document.getElementById('rooms-grid'), currentRoomAmenities, propertyPhotos);
        return;
    }

    if (availabilityLoading) {
        renderUserRooms([], document.getElementById('rooms-grid'), currentRoomAmenities, propertyPhotos);
        setAvailabilityMessage('Checking room availability…');
        return;
    }

    if (!availabilityResults) {
        renderUserRooms([], document.getElementById('rooms-grid'), currentRoomAmenities, propertyPhotos);
        return;
    }

    renderUserRooms(
        availabilityResults.rooms,
        document.getElementById('rooms-grid'),
        currentRoomAmenities,
        propertyPhotos
    );
    setAvailabilityMessage(availabilityResults.message, availabilityResults.state);
}

window.onload = async () => {
    console.log("Guest Website Initializing...");

    // Keep availability dates empty until the guest selects a range.
    const today = localDateInputValue(new Date());
    const tomorrow = addDateInputDays(today, 1);

    for (const id of ['check-in-date', 'hero-check-in']) {
        const input = document.getElementById(id);
        if (input) input.min = today;
    }
    for (const id of ['check-out-date', 'hero-check-out']) {
        const input = document.getElementById(id);
        if (input) input.min = tomorrow;
    }

    try {
        await signInAnonymously();
        await loadGuestHotelData();
    } catch (e) {
        console.error("Firebase Connection Error:", e);
        taxSettingsError = `Unable to load hotel data: ${e.message}`;
        roomsLoadError = e.message || 'Unknown connection error';
        const estimate = document.getElementById('booking-tax-estimate');
        if (estimate) estimate.textContent = taxSettingsError;
        const confirmButton = document.getElementById('btn-confirm-booking');
        if (confirmButton) confirmButton.disabled = true;
        setAvailabilityMessage(`Unable to connect to hotel data: ${e.message}`, 'error');
    }

    bindUserFunctions();
};

function buildHotelsFromRtdbSnapshot(hotelsRaw) {
    const map = {};
    const allRooms = [];
    const allPhotos = [];
    for (const [hId, rawHotel] of Object.entries(hotelsRaw || {})) {
        if (!rawHotel || typeof rawHotel !== 'object') continue;
        const details = rawHotel.business_details || {};
        const isPropertyOpen = details.isPropertyOpen !== false && details.propertyOpen !== false;
        const hotelName = typeof details.hotelName === 'string' && details.hotelName.trim()
            ? details.hotelName.trim()
            : hId;
        const hotelAddress = [details.address, details.city, details.state]
            .filter(p => typeof p === 'string' && p.trim())
            .map(p => p.trim())
            .join(', ');
        const taxSettings = normalizeTaxSettings(details);
        const photosRaw = rawHotel.property_photos?.main_gallery || {};
        const hotelPhotos = Object.values(photosRaw)
            .filter(p => p && typeof p === 'object' && typeof p.downloadURL === 'string' && p.downloadURL.startsWith('https://'))
            .map(p => ({ url: p.downloadURL, name: p.name || hotelName }));
        allPhotos.push(...hotelPhotos.slice(0, 2));
        const roomsRaw = rawHotel.rooms || {};
        const rooms = Object.entries(roomsRaw)
            .filter(([, r]) => r && typeof r === 'object')
            .map(([key, r]) => ({
                ...r,
                roomCategoryId: r.roomCategoryId || key,
                roomNumber: r.roomNumber || key,
                hotelId: hId,
                hotelName,
                hotelAddress,
                hotelIsOpen: isPropertyOpen,
                hotelPhotos,
                taxSettings
            }));
        if (rooms.length === 0) continue;
        map[hId] = {
            hotelId: hId,
            hotelName,
            hotelAddress,
            isPropertyOpen,
            taxSettings,
            hotelPhotos,
            rooms,
            bookings: Object.values(rawHotel.bookings || {})
        };
        allRooms.push(...rooms);
    }
    return { hotelsById: map, rooms: allRooms, propertyPhotos: allPhotos };
}

async function loadGuestHotelData() {
    const hotelId = getHotelId();
    const isMarketplace = !hotelId || hotelId.toUpperCase() === 'ALL';
    try {
        let data = null;
        try {
            data = await getGuestSiteData({ hotelId });
        } catch (cfError) {
            if (!isMarketplace) throw cfError;
        }

        if (isMarketplace && (!data || data.isMarketplace !== true)) {
            const snap = await database.ref('hotels').once('value');
            const parsed = buildHotelsFromRtdbSnapshot(snap.val() || {});
            hotelsById = parsed.hotelsById;
            availableRooms = parsed.rooms;
            propertyPhotos = parsed.propertyPhotos;
            currentRoomAmenities = normalizeRoomAmenities({});
            currentTaxSettings = { ...DEFAULT_TAX_SETTINGS };
            taxSettingsReady = true;
            taxSettingsError = '';
            roomsLoaded = true;
            roomsLoadError = '';

            const hotelName = 'Stay Desk Hotels';
            const hotelNameElement = document.getElementById('hotel-name');
            if (hotelNameElement) hotelNameElement.textContent = hotelName;
            const heroHotelName = document.getElementById('hero-hotel-name');
            if (heroHotelName) heroHotelName.textContent = hotelName;
            renderPropertyAmenities(currentRoomAmenities, document.getElementById('property-amenities-grid'));
            const confirmButton = document.getElementById('btn-confirm-booking');
            if (confirmButton) confirmButton.disabled = false;
            refreshRoomResults();
            updateBookingEstimate();
            return;
        }

        const details = data.businessDetails || {};
        currentRoomAmenities = normalizeRoomAmenities(details.roomAmenities);
        renderPropertyAmenities(currentRoomAmenities, document.getElementById('property-amenities-grid'));
        currentTaxSettings = normalizeTaxSettings(details);
        taxSettingsReady = true;
        taxSettingsError = '';
        availableRooms = Array.isArray(data.rooms) ? data.rooms : [];
        propertyPhotos = Array.isArray(data.propertyPhotos) ? data.propertyPhotos : [];
        hotelsById = {};
        if (Array.isArray(data.hotels)) {
            data.hotels.forEach(h => {
                if (h?.hotelId) hotelsById[h.hotelId] = { ...h, taxSettings: normalizeTaxSettings(h) };
            });
        }
        roomsLoaded = true;
        roomsLoadError = '';

        const hotelName = typeof details.hotelName === 'string' && details.hotelName.trim()
            ? details.hotelName.trim()
            : 'Stay Desk';
        const hotelNameElement = document.getElementById('hotel-name');
        if (hotelNameElement) hotelNameElement.textContent = hotelName;
        const heroHotelName = document.getElementById('hero-hotel-name');
        if (heroHotelName) heroHotelName.textContent = hotelName;
        const confirmButton = document.getElementById('btn-confirm-booking');
        if (confirmButton) confirmButton.disabled = false;
        refreshRoomResults();
        updateBookingEstimate();
    } catch (error) {
        console.error('Guest hotel data request failed:', error);
        taxSettingsReady = false;
        roomsLoadError = error.message || 'Unknown database error';
        taxSettingsError = `Unable to load hotel data: ${error.message}`;
        const confirmButton = document.getElementById('btn-confirm-booking');
        if (confirmButton) confirmButton.disabled = true;
        const estimate = document.getElementById('booking-tax-estimate');
        if (estimate) estimate.textContent = taxSettingsError;
        const amenitiesGrid = document.getElementById('property-amenities-grid');
        if (amenitiesGrid) amenitiesGrid.innerHTML = '<p class="amenities-placeholder">Unable to load property amenities.</p>';
        setAvailabilityMessage(`Unable to load hotel data: ${error.message}`, 'error');
        refreshRoomResults();
        throw error;
    }
}

function updateBookingEstimate() {
    const estimate = document.getElementById('booking-tax-estimate');
    const confirmButton = document.getElementById('btn-confirm-booking');
    if (!taxSettingsReady) {
        if (estimate) estimate.textContent = taxSettingsError || 'Loading hotel tax settings…';
        if (confirmButton) confirmButton.disabled = true;
        return null;
    }

    const checkInVal = document.getElementById('check-in-date')?.value;
    const checkOutVal = document.getElementById('check-out-date')?.value;
    const checkInTime = parseDateValue(checkInVal);
    const checkOutTime = parseDateValue(checkOutVal);
    if (!Number.isFinite(checkInTime) || !Number.isFinite(checkOutTime) || checkOutTime <= checkInTime) {
        if (estimate) estimate.textContent = 'Select valid check-in and check-out dates.';
        if (confirmButton) confirmButton.disabled = true;
        return null;
    }
    const nights = Math.round((checkOutTime - checkInTime) / 86400000);

    try {
        const amounts = calculateBookingAmounts({
            roomRent: selectedRoomPrice,
            nights,
            roomQuantity: selectedRoomQuantity,
            taxSettings: currentTaxSettings
        });
        const formatCurrency = amount => `₹${Number(amount).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
        const taxMode = amounts.priceIncludesTax ? 'included' : 'added';
        const serviceChargeText = amounts.otherChargePercent > 0
            ? `Service charge: ${formatCurrency(amounts.otherChargeAmount)}. `
            : '';
        if (estimate) {
            estimate.textContent =
                `${selectedRoomQuantity} ${selectedRoomQuantity === 1 ? 'room' : 'rooms'} · ${nights} night(s) · ` +
                `${amounts.gstRate}% GST ${taxMode} (${formatCurrency(amounts.gstAmount)}). ` +
                `${serviceChargeText}Total: ${formatCurrency(amounts.totalAmount)}. ` +
                `${amounts.itcEligible ? 'ITC available.' : 'ITC not available.'}`;
        }
        return amounts;
    } catch (error) {
        console.error('Guest booking amount calculation failed:', error);
        if (estimate) estimate.textContent = `Unable to calculate booking total: ${error.message}`;
        if (confirmButton) confirmButton.disabled = true;
        return null;
    }
}

function bindUserFunctions() {
    const occupancy = guestOccupancy;
    const occupancyLimits = {
        adults: { min: 1, max: 20 },
        children: { min: 0, max: 20 },
        rooms: { min: 1, max: 10 }
    };
    const occupancyTrigger = document.getElementById('hero-guests-trigger');
    const occupancyPopover = document.getElementById('guest-occupancy-popover');
    const occupancySummary = document.getElementById('hero-guests-summary');
    const closeOccupancyPopover = () => {
        occupancyPopover?.classList.add('hidden');
        occupancyTrigger?.setAttribute('aria-expanded', 'false');
    };
    const updateOccupancy = () => {
        Object.entries(occupancy).forEach(([key, count]) => {
            const countElement = document.getElementById(`${key}-count`);
            if (countElement) countElement.textContent = String(count);
            document.querySelectorAll(`[data-count-target="${key}"]`).forEach(button => {
                const adjustment = Number(button.dataset.adjust);
                button.disabled = adjustment < 0
                    ? count <= occupancyLimits[key].min
                    : count >= occupancyLimits[key].max;
            });
        });

        if (occupancySummary) {
            const childrenLabel = occupancy.children === 1 ? 'child' : 'children';
            occupancySummary.textContent =
                `${occupancy.adults} ${occupancy.adults === 1 ? 'adult' : 'adults'} · ` +
                `${occupancy.children} ${childrenLabel} · ` +
                `${occupancy.rooms} ${occupancy.rooms === 1 ? 'room' : 'rooms'}`;
        }
    };
    const invalidateAvailabilitySearch = () => {
        availabilityRequestId += 1;
        availabilitySearch = null;
        availabilityResults = null;
        availabilityLoading = false;
        setAvailabilityMessage('Check availability to update the rooms for your selection.');
        refreshRoomResults();
    };
    const checkInInput = document.getElementById('hero-check-in');
    const checkOutInput = document.getElementById('hero-check-out');
    const dateTrigger = document.getElementById('hero-dates-trigger');
    const datePopover = document.getElementById('availability-date-popover');
    const dateSummary = document.getElementById('hero-dates-summary');
    const dateSelectionSummary = document.getElementById('date-range-selection-summary');
    const calendarContainer = document.getElementById('date-range-calendars');
    const previousMonthButton = document.getElementById('calendar-prev-month');
    const nextMonthButton = document.getElementById('calendar-next-month');
    const currentDate = localDateInputValue(new Date());
    const currentMonth = new Date();
    currentMonth.setDate(1);
    currentMonth.setHours(0, 0, 0, 0);
    let visibleMonth = new Date(currentMonth);
    const monthFormatter = new Intl.DateTimeFormat('en-US', { month: 'long', year: 'numeric' });
    const dateFormatter = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric' });
    const longDateFormatter = new Intl.DateTimeFormat('en-US', {
        weekday: 'long',
        month: 'long',
        day: 'numeric',
        year: 'numeric'
    });
    const parseDateInput = value => {
        const [year, month, day] = value.split('-').map(Number);
        return new Date(year, month - 1, day);
    };
    const formatDateInput = value => dateFormatter.format(parseDateInput(value));
    const closeDatePopover = () => {
        datePopover?.classList.add('hidden');
        dateTrigger?.setAttribute('aria-expanded', 'false');
    };
    const updateDateSummary = () => {
        const checkIn = checkInInput?.value || '';
        const checkOut = checkOutInput?.value || '';
        const summary = checkIn && checkOut
            ? `${formatDateInput(checkIn)} — ${formatDateInput(checkOut)}`
            : checkIn
                ? `${formatDateInput(checkIn)} — Check-out date`
                : 'Check-in date — Check-out date';
        if (dateSummary) dateSummary.textContent = summary;
        if (dateSelectionSummary) {
            dateSelectionSummary.textContent = checkIn && !checkOut
                ? `Select check-out date after ${formatDateInput(checkIn)}`
                : summary;
        }
    };
    const renderDateCalendars = () => {
        if (!calendarContainer) return;

        const checkIn = checkInInput?.value || '';
        const checkOut = checkOutInput?.value || '';
        calendarContainer.innerHTML = [0, 1].map(monthOffset => {
            const month = new Date(visibleMonth.getFullYear(), visibleMonth.getMonth() + monthOffset, 1);
            const firstWeekday = month.getDay();
            const daysInMonth = new Date(month.getFullYear(), month.getMonth() + 1, 0).getDate();
            const leadingDays = Array.from(
                { length: firstWeekday },
                () => '<span class="date-range-empty-day" aria-hidden="true"></span>'
            ).join('');
            const days = Array.from({ length: daysInMonth }, (_, index) => {
                const day = index + 1;
                const dateValue = localDateInputValue(new Date(month.getFullYear(), month.getMonth(), day));
                const isStart = dateValue === checkIn;
                const isEnd = dateValue === checkOut;
                const isInRange = checkIn && checkOut && dateValue > checkIn && dateValue < checkOut;
                const isToday = dateValue === currentDate;
                const classes = ['date-range-day'];
                if (isStart) classes.push('is-range-start');
                if (isEnd) classes.push('is-range-end');
                if (isInRange) classes.push('is-in-range');
                if (isToday) classes.push('is-today');
                return `<button type="button" class="${classes.join(' ')}" data-calendar-date="${dateValue}" aria-label="${longDateFormatter.format(parseDateInput(dateValue))}" aria-pressed="${isStart || isEnd}"${dateValue < currentDate ? ' disabled' : ''}>${day}</button>`;
            }).join('');

            return `
                <section class="date-range-month" aria-label="${monthFormatter.format(month)}">
                    <h3>${monthFormatter.format(month)}</h3>
                    <div class="date-range-weekdays" aria-hidden="true">
                        <span>Su</span><span>Mo</span><span>Tu</span><span>We</span><span>Th</span><span>Fr</span><span>Sa</span>
                    </div>
                    <div class="date-range-days">${leadingDays}${days}</div>
                </section>
            `;
        }).join('');

        if (previousMonthButton) {
            previousMonthButton.disabled =
                visibleMonth.getFullYear() === currentMonth.getFullYear() &&
                visibleMonth.getMonth() === currentMonth.getMonth();
        }
    };

    occupancyTrigger?.addEventListener('click', () => {
        const isOpen = occupancyPopover && !occupancyPopover.classList.contains('hidden');
        if (isOpen) {
            closeOccupancyPopover();
        } else {
            closeDatePopover();
            occupancyPopover?.classList.remove('hidden');
            occupancyTrigger.setAttribute('aria-expanded', 'true');
        }
    });
    dateTrigger?.addEventListener('click', () => {
        const isOpen = datePopover && !datePopover.classList.contains('hidden');
        if (isOpen) {
            closeDatePopover();
        } else {
            closeOccupancyPopover();
            const selectedCheckIn = checkInInput?.value;
            visibleMonth = selectedCheckIn ? parseDateInput(selectedCheckIn) : new Date(currentMonth);
            visibleMonth.setDate(1);
            datePopover?.classList.remove('hidden');
            dateTrigger.setAttribute('aria-expanded', 'true');
            updateDateSummary();
            renderDateCalendars();
        }
    });
    previousMonthButton?.addEventListener('click', () => {
        visibleMonth = new Date(visibleMonth.getFullYear(), visibleMonth.getMonth() - 1, 1);
        renderDateCalendars();
    });
    nextMonthButton?.addEventListener('click', () => {
        visibleMonth = new Date(visibleMonth.getFullYear(), visibleMonth.getMonth() + 1, 1);
        renderDateCalendars();
    });
    calendarContainer?.addEventListener('click', event => {
        const dayButton = event.target.closest('[data-calendar-date]');
        if (!dayButton || dayButton.disabled || !checkInInput || !checkOutInput) return;
        event.stopPropagation();

        const selectedDate = dayButton.dataset.calendarDate;
        const completesRange = Boolean(checkInInput.value && !checkOutInput.value && selectedDate > checkInInput.value);
        if (!checkInInput.value || checkOutInput.value || selectedDate <= checkInInput.value) {
            checkInInput.value = selectedDate;
            checkOutInput.value = '';
            checkOutInput.min = addDateInputDays(selectedDate, 1);
        } else {
            checkOutInput.value = selectedDate;
        }

        updateDateSummary();
        renderDateCalendars();
        invalidateAvailabilitySearch();
        if (completesRange) {
            closeDatePopover();
            dateTrigger?.focus();
        }
    });
    document.querySelectorAll('[data-count-target]').forEach(button => {
        button.addEventListener('click', () => {
            const key = button.dataset.countTarget;
            const adjustment = Number(button.dataset.adjust);
            if (!Object.prototype.hasOwnProperty.call(occupancy, key)) return;
            occupancy[key] = Math.min(
                occupancyLimits[key].max,
                Math.max(occupancyLimits[key].min, occupancy[key] + adjustment)
            );
            updateOccupancy();
            invalidateAvailabilitySearch();
        });
    });
    document.getElementById('guest-occupancy-done')?.addEventListener('click', () => {
        closeOccupancyPopover();
        occupancyTrigger?.focus();
    });
    document.addEventListener('click', event => {
        if (!event.target.closest('.availability-guests')) closeOccupancyPopover();
        if (!event.target.closest('.availability-dates')) closeDatePopover();
    });
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape') {
            closeOccupancyPopover();
            closeDatePopover();
        }
    });

    updateDateSummary();
    renderDateCalendars();
    updateOccupancy();

    document.getElementById('btn-check-availability')?.addEventListener('click', async () => {
        const requestId = ++availabilityRequestId;
        if (roomsLoadError) {
            setAvailabilityMessage(`Unable to load room inventory: ${roomsLoadError}`, 'error');
            return;
        }
        if (!roomsLoaded) {
            setAvailabilityMessage('Room availability is still loading. Please try again shortly.');
            return;
        }

        const checkInDate = checkInInput?.value || '';
        const checkOutDate = checkOutInput?.value || '';
        const checkInTime = parseDateValue(checkInDate);
        const checkOutTime = parseDateValue(checkOutDate);
        const today = localDateInputValue(new Date());
        if (!Number.isFinite(checkInTime) || !Number.isFinite(checkOutTime)) {
            setAvailabilityMessage('Select both check-in and check-out dates.', 'error');
            return;
        }
        if (checkInDate < today) {
            setAvailabilityMessage('Check-in cannot be in the past.', 'error');
            return;
        }
        if (checkOutTime <= checkInTime) {
            setAvailabilityMessage('Check-out must be after check-in.', 'error');
            return;
        }

        availabilitySearch = {
            checkInDate,
            checkOutDate,
            adults: occupancy.adults,
            children: occupancy.children,
            rooms: occupancy.rooms
        };
        availabilityResults = null;
        availabilityLoading = true;
        refreshRoomResults();
        window.scrollToRooms?.();
        const targetHotelId = getHotelId();
        const isMarketplace = !targetHotelId || targetHotelId.toUpperCase() === 'ALL';
        const computeLocalMarketplaceAvailability = () => {
            const openRooms = availableRooms.filter(room => {
                if (room.hotelIsOpen === false || room.isAvailable === false) return false;
                const hotelBookings = hotelsById[room.hotelId]?.bookings || [];
                const activeCount = hotelBookings.filter(b => {
                    const st = String(b?.status || '').toUpperCase();
                    if (st === 'CANCELLED' || st === 'CANCELED') return false;
                    const sameRoom = String(b?.roomCategoryId || b?.roomNumber || b?.roomType || '').toLowerCase()
                        === String(room.roomCategoryId || room.roomNumber || room.roomType || '').toLowerCase();
                    return sameRoom && Number(b?.checkInDate) < checkOutTime && Number(b?.checkOutDate) > checkInTime;
                }).reduce((sum, b) => sum + (Number(b?.roomQuantity) || 1), 0);
                const avail = Math.max(0, (Number(room.totalUnits) || 1) - activeCount);
                return avail > 0;
            }).map(room => ({
                ...room,
                availabilityChecked: true,
                availableUnits: Number(room.totalUnits) || 1,
                requestedUnits: Math.min(occupancy.rooms, Number(room.totalUnits) || 1),
                guestCount: occupancy.adults + occupancy.children,
                canFitGuests: (Number(room.maxGuests) || 2) * occupancy.rooms >= (occupancy.adults + occupancy.children)
            }));
            return {
                rooms: openRooms,
                totalAvailable: openRooms.reduce((s, r) => s + r.availableUnits, 0),
                message: openRooms.length
                    ? `${openRooms.length} room category listings available for your dates.`
                    : 'No rooms are available for your selected dates.',
                state: openRooms.length ? 'success' : 'error'
            };
        };

        try {
            const result = await checkGuestAvailability({
                hotelId: targetHotelId,
                checkInDate,
                checkOutDate,
                adults: occupancy.adults,
                children: occupancy.children,
                rooms: occupancy.rooms
            });
            if (requestId !== availabilityRequestId) return;
            if (isMarketplace && (!result?.rooms || result.rooms.length === 0) && availableRooms.length > 0) {
                availabilityResults = computeLocalMarketplaceAvailability();
            } else {
                availabilityResults = result;
            }
        } catch (error) {
            if (requestId !== availabilityRequestId) return;
            if (isMarketplace && availableRooms.length > 0) {
                availabilityResults = computeLocalMarketplaceAvailability();
            } else {
                console.error('Guest availability request failed:', error);
                setAvailabilityMessage(`Unable to check availability: ${error.message}`, 'error');
            }
        } finally {
            if (requestId === availabilityRequestId) {
                availabilityLoading = false;
                refreshRoomResults();
            }
        }
    });

    const accountTrigger = document.getElementById('guest-account-trigger');
    const profileMenu = document.getElementById('guest-profile-menu');
    const authModal = document.getElementById('guest-auth-modal');
    const authMessage = document.getElementById('guest-auth-message');
    const profileIcon = document.getElementById('guest-profile-icon');
    const profileInitials = document.getElementById('guest-profile-initials');
    const profilePhoto = document.getElementById('guest-profile-photo');

    const getProfileInitials = user => {
        const name = user.displayName || user.email || '';
        return name.split(/[\s@._-]+/).filter(Boolean).slice(0, 2).map(part => part[0]).join('').toUpperCase();
    };

    const updateAccountUI = user => {
        const signedInUser = user && !user.isAnonymous ? user : null;
        if (accountTrigger) {
            const label = signedInUser ? `Profile for ${signedInUser.displayName || signedInUser.email}` : 'Login or profile';
            accountTrigger.setAttribute('aria-label', label);
            accountTrigger.title = label;
            accountTrigger.setAttribute('aria-expanded', 'false');
        }
        if (profileMenu) profileMenu.classList.add('hidden');
        const name = document.getElementById('guest-profile-name');
        const email = document.getElementById('guest-profile-email');
        if (name) name.textContent = signedInUser?.displayName || signedInUser?.email || 'Guest';
        if (email) email.textContent = signedInUser?.email || '';
        profilePhoto?.classList.add('hidden');
        profileInitials?.classList.add('hidden');
        profileIcon?.classList.toggle('hidden', Boolean(signedInUser));
        if (signedInUser?.photoURL && profilePhoto) {
            profilePhoto.src = signedInUser.photoURL;
            profilePhoto.classList.remove('hidden');
        } else if (signedInUser && profileInitials) {
            profileInitials.textContent = getProfileInitials(signedInUser);
            profileInitials.classList.remove('hidden');
        }
    };

    profilePhoto?.addEventListener('error', () => {
        profilePhoto.classList.add('hidden');
        if (auth.currentUser && !auth.currentUser.isAnonymous && profileInitials) {
            profileInitials.textContent = getProfileInitials(auth.currentUser);
            profileInitials.classList.remove('hidden');
        } else {
            profileIcon?.classList.remove('hidden');
        }
    });

    const closeGuestAuth = () => {
        authModal?.classList.add('hidden');
        if (authMessage) authMessage.textContent = '';
    };

    const showGuestAuthMessage = error => {
        if (authMessage) authMessage.textContent = error.message || 'Unable to sign in. Please try again.';
    };

    const setGuestAuthBusy = busy => {
        document.querySelectorAll('.guest-auth-form button[type="submit"], #guest-google-login').forEach(button => {
            button.disabled = busy;
        });
    };

    accountTrigger?.addEventListener('click', () => {
        if (!auth.currentUser || auth.currentUser.isAnonymous) {
            authModal?.classList.remove('hidden');
            document.getElementById('guest-login-email')?.focus();
            return;
        }
        profileMenu?.classList.toggle('hidden');
        accountTrigger.setAttribute('aria-expanded', String(!profileMenu?.classList.contains('hidden')));
    });

    document.getElementById('guest-auth-close')?.addEventListener('click', closeGuestAuth);
    authModal?.addEventListener('click', event => {
        if (event.target === authModal) closeGuestAuth();
    });
    document.getElementById('show-guest-signup')?.addEventListener('click', () => {
        document.getElementById('guest-login-form')?.classList.add('hidden');
        document.getElementById('guest-signup-form')?.classList.remove('hidden');
        document.getElementById('guest-auth-title').textContent = 'Create your account';
        if (authMessage) authMessage.textContent = '';
    });
    document.getElementById('show-guest-login')?.addEventListener('click', () => {
        document.getElementById('guest-signup-form')?.classList.add('hidden');
        document.getElementById('guest-login-form')?.classList.remove('hidden');
        document.getElementById('guest-auth-title').textContent = 'Welcome back';
        if (authMessage) authMessage.textContent = '';
    });

    document.getElementById('guest-login-form')?.addEventListener('submit', async event => {
        event.preventDefault();
        setGuestAuthBusy(true);
        try {
            await signInWithEmail(
                document.getElementById('guest-login-email').value.trim(),
                document.getElementById('guest-login-password').value
            );
            closeGuestAuth();
        } catch (error) {
            console.error('Guest email login failed:', error);
            showGuestAuthMessage(error);
        } finally {
            setGuestAuthBusy(false);
        }
    });

    document.getElementById('guest-signup-form')?.addEventListener('submit', async event => {
        event.preventDefault();
        setGuestAuthBusy(true);
        try {
            const credential = await createEmailAccount(
                document.getElementById('guest-signup-email').value.trim(),
                document.getElementById('guest-signup-password').value
            );
            try {
                await credential.user.updateProfile({
                    displayName: document.getElementById('guest-signup-name').value.trim()
                });
            } catch (error) {
                console.error('Guest profile name update failed:', error);
                showGuestAuthMessage(`Account created, but the profile name could not be saved: ${error.message}`);
                return;
            }
            closeGuestAuth();
            updateAccountUI(credential.user);
        } catch (error) {
            console.error('Guest account creation failed:', error);
            showGuestAuthMessage(error);
        } finally {
            setGuestAuthBusy(false);
        }
    });

    document.getElementById('guest-google-login')?.addEventListener('click', async () => {
        setGuestAuthBusy(true);
        try {
            await signInWithGoogle();
            closeGuestAuth();
        } catch (error) {
            console.error('Guest Google login failed:', error);
            showGuestAuthMessage(error);
        } finally {
            setGuestAuthBusy(false);
        }
    });

    document.getElementById('guest-sign-out')?.addEventListener('click', async () => {
        try {
            await signOut();
            await signInAnonymously();
            profileMenu?.classList.add('hidden');
        } catch (error) {
            console.error('Guest sign out failed:', error);
            if (authMessage) {
                authMessage.textContent = `Unable to sign out: ${error.message}`;
                authModal?.classList.remove('hidden');
            }
        }
    });

    auth.onAuthStateChanged(updateAccountUI);
    updateAccountUI(auth.currentUser);

    window.openBookingModal = (roomType, price, roomCategoryId, roomQuantity, availableUnits, guestCount, hotelId, hotelName) => {
        if (price === undefined || price === null || price === '' ||
            !Number.isFinite(Number(price)) || Number(price) < 0) {
            alert('Room pricing is not configured yet. Please contact the property.');
            return;
        }
        const quantity = Number(roomQuantity);
        const available = Number(availableUnits);
        if (!Number.isInteger(quantity) || quantity < 1 || !Number.isInteger(available) || quantity > available) {
            alert('Please check availability again before booking this room.');
            return;
        }
        selectedRoomType = roomType || "Deluxe Room";
        selectedRoomPrice = Number(price);
        selectedRoomCategoryId = roomCategoryId || roomType;
        selectedHotelId = hotelId || getHotelId();
        selectedHotelName = hotelName || hotelsById[selectedHotelId]?.hotelName || '';
        if (hotelsById[selectedHotelId]?.taxSettings) {
            currentTaxSettings = normalizeTaxSettings(hotelsById[selectedHotelId]);
        }
        selectedRoomQuantity = quantity;
        selectedGuestCount = Math.max(1, Number(guestCount) || guestOccupancy.adults + guestOccupancy.children);

        const typeEl = document.getElementById('modal-room-type');
        if (typeEl) {
            const roomLabel = selectedRoomQuantity === 1 ? 'room' : 'rooms';
            const hotelPrefix = selectedHotelName ? `${selectedHotelName} · ` : '';
            typeEl.textContent = `${hotelPrefix}${selectedRoomType} × ${selectedRoomQuantity} ${roomLabel} (₹${selectedRoomPrice}/night each)`;
        }

        const heroCheckIn = document.getElementById('hero-check-in')?.value || '';
        const heroCheckOut = document.getElementById('hero-check-out')?.value || '';
        const bookingCheckIn = document.getElementById('check-in-date');
        const bookingCheckOut = document.getElementById('check-out-date');
        if (bookingCheckIn) bookingCheckIn.value = heroCheckIn;
        if (bookingCheckOut) bookingCheckOut.value = heroCheckOut;
        if (bookingCheckIn) bookingCheckIn.min = localDateInputValue(new Date());
        if (bookingCheckOut && heroCheckIn) {
            const minCheckOut = addDateInputDays(heroCheckIn, 1);
            bookingCheckOut.min = minCheckOut;
        }

        const modal = document.getElementById('booking-modal');
        if (modal) modal.classList.remove('hidden');
        updateBookingEstimate();
    };

    window.closeBookingModal = () => {
        const modal = document.getElementById('booking-modal');
        if (modal) modal.classList.add('hidden');
    };

    const confirmBtn = document.getElementById('btn-confirm-booking');
    if (confirmBtn) {
        confirmBtn.onclick = async () => {
            const guestName = document.getElementById('guest-name')?.value.trim();
            const guestPhone = document.getElementById('guest-phone')?.value.trim();
            const checkInVal = document.getElementById('check-in-date')?.value;
            const checkOutVal = document.getElementById('check-out-date')?.value;

            if (!guestName || !guestPhone) {
                alert("Please enter your name and phone number.");
                return;
            }

            if (!taxSettingsReady) {
                alert('Hotel tax settings are still loading. Please try again in a moment.');
                return;
            }

            const checkInTime = parseDateValue(checkInVal);
            const checkOutTime = parseDateValue(checkOutVal);
            const today = localDateInputValue(new Date());
            if (!Number.isFinite(checkInTime) || !Number.isFinite(checkOutTime) ||
                checkInVal < today || checkOutTime <= checkInTime) {
                alert('Select valid check-in and check-out dates before booking.');
                return;
            }
            const diffDays = Math.round((checkOutTime - checkInTime) / 86400000);
            try {
                calculateBookingAmounts({
                    roomRent: selectedRoomPrice,
                    nights: diffDays,
                    roomQuantity: selectedRoomQuantity,
                    taxSettings: currentTaxSettings
                });
            } catch (error) {
                console.error('Guest booking amount calculation failed:', error);
                alert(`Unable to calculate booking total: ${error.message}`);
                return;
            }

            const hotelId = selectedHotelId || getHotelId();
            confirmBtn.disabled = true;
            try {
                const bookingResult = await createGuestBooking({
                    hotelId,
                    roomCategoryId: selectedRoomCategoryId || selectedRoomType,
                    expectedRoomPrice: selectedRoomPrice,
                    roomQuantity: selectedRoomQuantity,
                    checkInDate: checkInVal,
                    checkOutDate: checkOutVal,
                    adults: guestOccupancy.adults,
                    children: guestOccupancy.children,
                    guestName,
                    guestPhone,
                    travellingForWork: document.getElementById('travelling-for-work')?.checked === true,
                    travellingWithPets: document.getElementById('travelling-with-pets')?.checked === true
                });
                window.closeBookingModal();
                const formatCurrency = amount => `₹${Number(amount).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
                const idSpan = document.getElementById('success-booking-id');
                if (idSpan) idSpan.innerText = `#${bookingResult.bookingNumber}`;
                const totalEl = document.getElementById('success-booking-total');
                if (totalEl) totalEl.textContent = `Total: ${formatCurrency(bookingResult.totalAmount)}`;
                const taxSummaryEl = document.getElementById('success-booking-tax-summary');
                if (taxSummaryEl) {
                    const taxMode = bookingResult.priceIncludesTax ? 'included' : 'added';
                    taxSummaryEl.textContent =
                        `${bookingResult.gstRate}% GST ${taxMode}: ${formatCurrency(bookingResult.gstAmount)}. ` +
                        `Service charge: ${formatCurrency(bookingResult.otherChargeAmount)}.`;
                }
                const successModal = document.getElementById('success-modal');
                if (successModal) successModal.classList.remove('hidden');
            } catch (error) {
                console.error('Guest reservation failed:', error);
                alert(`Reservation failed: ${error.message}`);
            } finally {
                confirmBtn.disabled = !taxSettingsReady;
            }
        };
    }

    document.getElementById('check-in-date')?.addEventListener('change', () => {
        const checkInValue = document.getElementById('check-in-date').value;
        const checkOutInput = document.getElementById('check-out-date');
        const checkInTime = parseDateValue(checkInValue);
        if (checkOutInput && Number.isFinite(checkInTime)) {
            const minCheckOut = addDateInputDays(checkInValue, 1);
            checkOutInput.min = minCheckOut;
            if (checkOutInput.value && checkOutInput.value < minCheckOut) checkOutInput.value = minCheckOut;
        }
        updateBookingEstimate();
    });
    document.getElementById('check-out-date')?.addEventListener('change', updateBookingEstimate);
}

import { db, getHotelId } from '../services/firebaseService.js?v=rates-suite-39';
import { ROOM_AMENITIES, normalizeRoomAmenities } from '../utils/roomAmenities.js?v=room-amenities';
import { getEffectiveBookingStatus } from '../utils/availabilityUtils.js?v=effective-status';

const EDIT_PENCIL_SVG = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 20h9"></path><path d="M16.5 3.5a2.12 2.12 0 1 1 3 3L7 19l-4 1 1-4Z"></path></svg>`;

const escapeRoomField = value => String(value ?? '').replace(/[&<>"']/g, char => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
})[char]);

export const UI = {
    badge: (bookingOrText) => {
        let text = typeof bookingOrText === 'string' ? bookingOrText : '';
        let isUnpaid = false;

        if (bookingOrText && typeof bookingOrText === 'object') {
            text = getEffectiveBookingStatus(bookingOrText);
            const total = Number(bookingOrText.totalAmount) || 0;
            const paid = Number(bookingOrText.advancePaid) || 0;
            if (total - paid > 0) isUnpaid = true;
        }

        const normalized = String(text ?? '').trim().toUpperCase();
        let colorClass = 'status-gray';
        let displayText = text || 'Unknown';

        if (normalized === 'CONFIRMED') {
            colorClass = 'status-blue';
            displayText = 'Confirmed';
        } else if (normalized === 'CHECK-IN' || normalized === 'CHECK_IN') {
            colorClass = 'status-green';
            displayText = 'Check-In';
        } else if (normalized === 'STAYOVER') {
            colorClass = 'status-indigo';
            displayText = 'Stayover';
        } else if (normalized === 'CHECK-OUT' || normalized === 'CHECK_OUT') {
            colorClass = 'status-orange';
            displayText = 'Check-Out';
        } else if (normalized === 'COMPLETED') {
            colorClass = 'status-gray';
            displayText = 'Completed';
        } else if (normalized === 'CANCELLED' || normalized === 'CANCELED' || normalized === 'CANCEL') {
            colorClass = 'status-red';
            displayText = 'Cancelled';
        } else if (normalized === 'NO-SHOW' || normalized === 'NO_SHOW' || normalized === 'NOSHOW') {
            colorClass = 'status-red';
            displayText = 'No-Show';
        }

        let badgeHtml = `<span class="status-badge-v2 ${colorClass}">${escapeRoomField(displayText)}</span>`;
        if (isUnpaid && (normalized === 'COMPLETED' || normalized === 'CHECK-OUT')) {
            badgeHtml += ` <span class="status-badge-v2 status-red">Unpaid</span>`;
        }

        let badgeHtml = `<span class="status-badge-v2 ${colorClass}">${escapeRoomField(displayText)}</span>`;
        if (isUnpaid && (normalized === 'AUTO_CHECKED_OUT' || normalized === 'CHECKED_OUT' || normalized === 'CHECK_OUT_DUE')) {
            badgeHtml += ` <span class="status-badge-v2 status-red">Unpaid</span>`;
        }
        return badgeHtml;
    },
    sourceBadge: (booking) => {
        const raw = String(booking?.externalChannel || booking?.source || booking?.bookingSource || booking?.bookingAgent || '').trim();
        const key = raw.toLowerCase().replace(/[^a-z0-9]/g, '');
        let label = 'Direct';
        let color = '#1976D2';
        if (key.includes('airbnb')) { label = 'Airbnb'; color = '#FF5A5F'; }
        else if (key.includes('booking')) { label = 'Booking.com'; color = '#003580'; }
        else if (key.includes('agoda')) { label = 'Agoda'; color = '#5392F9'; }
        else if (key.includes('google')) { label = 'Google Calendar'; color = '#0F9D58'; }
        else if (key.includes('makemytrip') || key === 'mmt') { label = 'MakeMyTrip'; color = '#E7352B'; }
        else if (key.includes('goibibo')) { label = 'Goibibo'; color = '#EA580C'; }
        else if (booking?.isExternalSync === true) { label = raw || 'External iCal'; color = '#64748B'; }
        else if (!key || key.includes('direct') || key.includes('website') || key.includes('walk')) { label = 'Direct'; color = '#1976D2'; }
        else { label = raw.slice(0, 18); color = '#475569'; }
        return `<span style="display:inline-flex;align-items:center;padding:2px 7px;border-radius:999px;font-size:0.7rem;font-weight:700;letter-spacing:0.01em;color:#fff;background:${color};white-space:nowrap;">${escapeRoomField(label)}</span>`;
    }
};

export function getNoShowEligibility(booking) {
    const status = String(booking?.status || 'BOOKED').toUpperCase();
    const isPendingArrival = status === 'BOOKED' || status === 'CONFIRMED';
    const rawCheckIn = Number(booking?.checkInDate) || Date.parse(booking?.checkInDate || '');
    if (!Number.isFinite(rawCheckIn) || rawCheckIn <= 0) {
        return { allowed: false, reason: 'Check-in date not set.' };
    }
    const d = new Date(rawCheckIn);
    const noonOnCheckIn = new Date(d.getFullYear(), d.getMonth(), d.getDate(), 12, 0, 0, 0).getTime();
    const dateLabel = d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
    if (!isPendingArrival) {
        return { allowed: false, reason: `Status is ${status.replace(/_/g, ' ')}.` };
    }
    if (Date.now() <= noonOnCheckIn) {
        return { allowed: false, reason: `Available after 12:00 PM on check-in date (${dateLabel}).` };
    }
    return { allowed: true, reason: `Check-in 12:00 PM passed (${dateLabel}) — eligible to mark as no-show.` };
}

export function getDashboardStayBuckets(bookings) {
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    const todayTime = today.getTime();
    const tomorrowTime = todayTime + 86400000;

    const checkInBookings = [];
    const stayoverBookings = [];
    const checkOutBookings = [];

    (bookings || []).forEach(b => {
        const checkIn = Number(b.checkInDate) || 0;
        const checkOut = Number(b.checkOutDate) || 0;
        const status = String(b.status || 'BOOKED').toUpperCase();
        if (status === 'CANCELLED' || status === 'CANCELED' || status === 'NO_SHOW') return;

        if (checkIn >= todayTime && checkIn < tomorrowTime) {
            checkInBookings.push(b);
        }
        if (checkOut >= todayTime && checkOut < tomorrowTime) {
            checkOutBookings.push(b);
        }
        if (status === 'CHECKED_IN' && checkOut >= tomorrowTime) {
            stayoverBookings.push(b);
        }
    });

    return { checkInBookings, stayoverBookings, checkOutBookings, todayTime, tomorrowTime };
}

export function renderDashboardStats(bookings, rooms) {
    const { checkInBookings, stayoverBookings, checkOutBookings, todayTime } = getDashboardStayBuckets(bookings);

    let occupiedRooms = 0;
    let totalRevenue = 0;
    let totalCollected = 0;
    let pendingPayments = 0;
    let activeBookingCount = 0;

    (bookings || []).forEach(b => {
        const checkIn = Number(b.checkInDate) || 0;
        const checkOut = Number(b.checkOutDate) || 0;
        const status = String(b.status || 'BOOKED').toUpperCase();

        if (status !== 'CANCELLED' && status !== 'CANCELED') {
            activeBookingCount++;
            if (checkIn <= todayTime && checkOut >= todayTime) {
                occupiedRooms += (Number(b.roomQuantity) || 1);
            }
            const amount = Number(b.totalAmount) || 0;
            const paid = Number(b.advancePaid) || 0;
            totalRevenue += amount;
            totalCollected += paid;
            const pending = amount - paid;
            if (pending > 0) pendingPayments += pending;
        }
    });

    let totalUnits = 0;
    (rooms || []).forEach(r => totalUnits += (Number(r.totalUnits) || 1));
    const vacantRooms = Math.max(0, totalUnits - occupiedRooms);

    const setText = (id, text) => {
        const el = document.getElementById(id);
        if (el) el.textContent = text;
    };

    setText('apk-metric-checkin', String(checkInBookings.length));
    setText('apk-metric-stayover', String(stayoverBookings.length));
    setText('apk-metric-checkout', String(checkOutBookings.length));

    setText('stat-occupied-rooms', occupiedRooms.toString().padStart(2, '0'));
    setText('stat-vacant-rooms', vacantRooms.toString().padStart(2, '0'));
    setText('stat-pending-payments', `₹ ${Math.round(pendingPayments).toLocaleString('en-IN')}`);
    setText('stat-total-bookings', activeBookingCount.toString().padStart(2, '0'));

    setText('dash-revenue-total', `₹ ${Math.round(totalRevenue).toLocaleString('en-IN')}`);
    setText('dash-collected-sub', `Collected: ₹ ${Math.round(totalCollected).toLocaleString('en-IN')}`);
    setText('dash-room-revenue', `₹ ${Math.round(totalRevenue).toLocaleString('en-IN')}`);
    setText('dash-paid-revenue', `₹ ${Math.round(totalCollected).toLocaleString('en-IN')}`);
    setText('dash-pending-revenue', `₹ ${Math.round(pendingPayments).toLocaleString('en-IN')}`);
}

export function renderDashBookings(container, bookings, rooms = [], activeFilter = 'ALL', searchQuery = '') {
    if (!container) return;

    const { checkInBookings, stayoverBookings, checkOutBookings } = getDashboardStayBuckets(bookings);
    let source = activeFilter === 'CHECK_IN'
        ? checkInBookings
        : activeFilter === 'STAYOVER'
            ? stayoverBookings
            : activeFilter === 'CHECK_OUT'
                ? checkOutBookings
                : [...(bookings || [])];

    const query = String(searchQuery || '').trim().toLowerCase();
    if (query) {
        source = source.filter(b =>
            String(b.guestName || '').toLowerCase().includes(query) ||
            String(b.guestPhone || '').toLowerCase().includes(query) ||
            String(b.bookingNumber || '').toLowerCase().includes(query) ||
            String(b.roomNumber || '').toLowerCase().includes(query) ||
            String(b.roomType || '').toLowerCase().includes(query)
        );
    }

    const sorted = [...source].sort((a, b) => {
        const tA = Math.max(Number(a.timestamp) || 0, Number(a.paymentDate) || 0, Number(a.checkInDate) || 0);
        const tB = Math.max(Number(b.timestamp) || 0, Number(b.paymentDate) || 0, Number(b.checkInDate) || 0);
        return tB - tA;
    });

    const isCardFeed = container.id === 'dash-recent-bookings-cards' || container.tagName !== 'TBODY';
    if (!isCardFeed) {
        const recent = sorted.slice(0, 8);
        if (recent.length === 0) {
            container.innerHTML = `<tr><td colspan="6" style="text-align:center; padding: 20px; color: #888;">No recent bookings available</td></tr>`;
            return;
        }
        container.innerHTML = recent.map(b => {
            const bid = escapeRoomField(b.id || '');
            return `
            <tr>
                <td><span class="booking-ref-row"><b>${escapeRoomField(b.bookingNumber || (b.id ? b.id.slice(-8) : '—'))}</b><button type="button" class="booking-edit-icon-btn" title="Edit booking" aria-label="Edit booking" onclick="window.openEditBooking('${bid}')">${EDIT_PENCIL_SVG}</button></span></td>
                <td><b>${escapeRoomField(b.guestName || 'Guest')}</b></td>
                <td>${escapeRoomField(b.roomType || b.roomCategoryId || 'Standard')}</td>
                <td>${b.checkInDate ? new Date(b.checkInDate).toLocaleDateString('en-GB', { day: '2-digit', month: 'short' }) : '—'}</td>
                <td>${b.checkOutDate ? new Date(b.checkOutDate).toLocaleDateString('en-GB', { day: '2-digit', month: 'short' }) : '—'}</td>
                <td>${UI.badge(b.status || 'BOOKED')}</td>
            </tr>
        `;
        }).join('');
        return;
    }

    if (sorted.length === 0) {
        const emptyText = activeFilter === 'CHECK_IN'
            ? 'No check-ins today'
            : activeFilter === 'CHECK_OUT'
                ? 'No check-outs today'
                : activeFilter === 'STAYOVER'
                    ? 'No stayovers today'
                    : query
                        ? 'No bookings match your search'
                        : 'No bookings yet';
        container.innerHTML = `<div class="apk-empty-glass">${emptyText}</div>`;
        return;
    }

    const formatShortDate = ts => ts
        ? new Date(Number(ts)).toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' })
        : '—';

    container.innerHTML = sorted.slice(0, 20).map(b => {
        const id = escapeRoomField(b.id || '');
        const status = String(b.status || 'BOOKED').toUpperCase();
        const isCancelled = status === 'CANCELLED' || status === 'CANCELED';
        const roomLabel = escapeRoomField(
            b.roomNumber
                ? `Room ${b.roomNumber}${b.roomType ? ` · ${b.roomType}` : ''}`
                : (b.roomType || b.roomCategoryId || 'Room')
        );
        const total = Number(b.totalAmount) || 0;
        const paid = Number(b.advancePaid) || 0;
        const balance = Math.max(0, total - paid);
        const bkNum = escapeRoomField(b.bookingNumber || (b.id ? b.id.slice(-8) : 'BK1001'));
        const bookedDate = formatShortDate(b.timestamp);
        const isClosed = isCancelled || status === 'COMPLETED' || status === 'CHECKED_OUT' || status === 'NO_SHOW';
        const noShow = getNoShowEligibility(b);

        return `
            <article class="apk-booking-card${isCancelled ? ' is-cancelled' : ''}">
                <div class="apk-booking-card-top">
                    <div class="apk-bk-meta">
                        <span class="apk-bk-chip">BK# ${bkNum}</span>
                        ${UI.sourceBadge(b)}
                        <span class="apk-bk-date">Booked: ${bookedDate}</span>
                    </div>
                    <div class="apk-card-top-right">
                        <button type="button" class="booking-edit-icon-btn" title="Edit booking" aria-label="Edit booking" onclick="window.openEditBooking('${id}')">${EDIT_PENCIL_SVG}</button>
                        ${UI.badge(b)}
                    </div>
                </div>
                <div class="apk-booking-card-main">
                    <div>
                        <h3>${escapeRoomField(b.guestName || 'Guest')}</h3>
                        <p>${escapeRoomField(b.guestPhone || b.guestEmail || 'No contact added')} · <strong>${roomLabel}</strong></p>
                    </div>
                    <div class="apk-booking-dates">
                        <span>${formatShortDate(b.checkInDate)} → ${formatShortDate(b.checkOutDate)}</span>
                        <small>${Math.max(1, Number(b.roomQuantity) || 1)} room(s)</small>
                    </div>
                </div>
                <div class="apk-booking-card-footer">
                    <div class="apk-booking-amounts">
                        <span>Total: <strong>₹${total.toLocaleString('en-IN')}</strong></span>
                        <span>Paid: <strong class="is-paid">₹${paid.toLocaleString('en-IN')}</strong></span>
                        <span>Due: <strong class="${balance > 0 ? 'is-due' : 'is-paid'}">₹${balance.toLocaleString('en-IN')}</strong></span>
                    </div>
                    <div class="apk-booking-actions">
                        ${(effStatus === 'CONFIRMED' || effStatus === 'CHECK_IN_DUE') ? `<button class="btn btn-primary btn-sm" type="button" onclick="window.updateBookingStatus('${id}', 'CHECKED_IN', true)">Check In</button>` : ''}
                        ${(effStatus === 'CHECKED_IN' || effStatus === 'STAYOVER' || effStatus === 'CHECK_OUT_DUE') ? `<button class="btn btn-outline btn-sm" type="button" onclick="window.updateBookingStatus('${id}', 'COMPLETED', true)">Check Out</button>` : ''}
                    </div>
                </div>
                <div class="apk-card-reservation-actions">
                    <div class="apk-card-ra-title">Reservation actions</div>
                    <div class="apk-card-ra-buttons">
                        <button type="button" class="ba-action-btn ba-action-btn-compact" ${isClosed ? 'disabled' : ''} onclick="window.openBookingActionsModal('${id}', 'date-change')">Request date change</button>
                        <button type="button" class="ba-action-btn ba-action-btn-compact" ${isClosed ? 'disabled' : ''} onclick="window.openBookingActionsModal('${id}', 'cancel')">Request to cancel reservation</button>
                        <button type="button" class="ba-action-btn ba-action-btn-compact" ${noShow.allowed ? '' : 'disabled'} title="${escapeRoomField(noShow.reason)}" onclick="window.submitBookingNoShowDirect('${id}')">Mark as a no-show</button>
                    </div>
                    ${(status === 'BOOKED' || status === 'CONFIRMED') ? `<div class="apk-card-ra-hint">${escapeRoomField(noShow.reason)}</div>` : ''}
                </div>
            </article>
        `;
    }).join('');
}

export function renderReservationsTable(container, bookings, searchFilter = '', statusFilter = '', options = {}) {
    if (!container) return;

    let filtered = [...(bookings || [])];

    if (searchFilter) {
        const query = searchFilter.toLowerCase();
        filtered = filtered.filter(b =>
            (b.guestName && b.guestName.toLowerCase().includes(query)) ||
            (b.bookingNumber && b.bookingNumber.toLowerCase().includes(query)) ||
            (b.invoiceNumber && b.invoiceNumber.toLowerCase().includes(query)) ||
            (b.guestPhone && b.guestPhone.toLowerCase().includes(query)) ||
            (b.roomType && b.roomType.toLowerCase().includes(query)) ||
            (b.roomNumber && String(b.roomNumber).toLowerCase().includes(query))
        );
    }

    if (statusFilter && statusFilter !== 'ALL') {
        filtered = filtered.filter(b => (b.status || 'BOOKED').toUpperCase() === statusFilter.toUpperCase());
    }

    if (options.fromMs || options.toMs) {
        const field = options.dateField || 'checkInDate';
        filtered = filtered.filter(b => {
            const val = Number(b[field]) || 0;
            if (options.fromMs && val < options.fromMs) return false;
            if (options.toMs && val > options.toMs) return false;
            return true;
        });
    }

    filtered.sort((a, b) => (Number(b.timestamp) || 0) - (Number(a.timestamp) || 0));

    if (filtered.length === 0) {
        container.innerHTML = `<tr><td colspan="9" style="text-align:center; padding: 30px; color: #888;">No reservations matching criteria</td></tr>`;
        return;
    }

    container.innerHTML = filtered.map(b => {
        const id = escapeRoomField(b.id || '');
        const effStatus = getEffectiveBookingStatus(b);
        const status = (b.status || 'BOOKED').toUpperCase();

        const bookingNo = String(b.bookingNumber || (id ? id.slice(-8) : '—')).trim();
        const invoiceNo = String(b.invoiceNumber || (bookingNo && bookingNo !== '—' ? `INV-${bookingNo.slice(-6).toUpperCase()}` : '—')).trim();
        return `
            <tr>
                <td>
                    <strong>${escapeRoomField(b.guestName || 'Guest')}</strong> ${UI.sourceBadge(b)}<br>
                    <small style="color:#666">${escapeRoomField(b.guestPhone || 'No contact')}</small>
                </td>
                <td>${b.checkInDate ? new Date(b.checkInDate).toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' }) : '—'}${b.checkInTimeLabel ? `<br><small style="color:#64748B;">${escapeRoomField(b.checkInTimeLabel)}</small>` : ''}</td>
                <td>${b.checkOutDate ? new Date(b.checkOutDate).toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' }) : '—'}${b.checkOutTimeLabel ? `<br><small style="color:#64748B;">${escapeRoomField(b.checkOutTimeLabel)}</small>` : ''}</td>
                <td>${escapeRoomField(b.roomType || b.roomCategoryId || 'Deluxe Room')}</td>
                <td>${b.timestamp ? new Date(b.timestamp).toLocaleDateString('en-GB', { day: '2-digit', month: 'short' }) : '—'}</td>
                <td>${UI.badge(b)}</td>
                <td><strong>₹${(b.totalAmount || 0).toLocaleString('en-IN')}</strong><br><small style="color:${b.advancePaid >= b.totalAmount ? 'green' : 'red'}">${b.advancePaid >= b.totalAmount ? 'Paid' : 'Due: ₹' + ((b.totalAmount || 0) - (b.advancePaid || 0))}</small></td>
                <td>₹${Math.round((b.totalAmount || 0) * 0.1)}</td>
                <td>
                    <div style="line-height:1.35;">
                        <div class="booking-ref-row">
                            <span><small style="color:#64748B; font-weight:600;">BK#</small> <b>${escapeRoomField(bookingNo)}</b></span>
                            <button type="button" class="booking-edit-icon-btn" title="Edit booking" aria-label="Edit booking" onclick="window.openEditBooking('${id}')">${EDIT_PENCIL_SVG}</button>
                        </div>
                        <div><small style="color:#64748B;">INV# ${escapeRoomField(invoiceNo)}</small></div>
                    </div>
                    <div style="margin-top: 6px; display: flex; gap: 4px; flex-wrap: wrap;">
                        ${(effStatus === 'CONFIRMED' || effStatus === 'CHECK_IN_DUE') ? `<button class="btn btn-primary btn-sm" type="button" onclick="window.updateBookingStatus('${id}', 'CHECKED_IN', true)">Check In</button>` : ''}
                        ${(effStatus === 'CHECKED_IN' || effStatus === 'STAYOVER' || effStatus === 'CHECK_OUT_DUE') ? `<button class="btn btn-outline btn-sm" type="button" onclick="window.updateBookingStatus('${id}', 'COMPLETED', true)">Check Out</button>` : ''}
                        ${status !== 'CANCELLED' && status !== 'CANCELED' && status !== 'COMPLETED' && status !== 'CHECKED_OUT' && status !== 'NO_SHOW' ? `<button class="btn btn-outline btn-sm" type="button" onclick="window.openBookingActionsModal('${id}')">Booking actions</button>` : ''}
                    </div>
                </td>
            </tr>
        `;
    }).join('');
}

export function renderGuestLedger(bookings, searchFilter = '', statusFilter = 'ALL') {
    const container = document.getElementById('guest-ledger-table-body');
    if (!container) return;

    const escapeHtml = value => String(value ?? '').replace(/[&<>"']/g, char => ({
        '&': '&amp;',
        '<': '&lt;',
        '>': '&gt;',
        '"': '&quot;',
        "'": '&#39;'
    })[char]);
    const getStatus = booking => String(booking.status || 'BOOKED').toUpperCase();
    const isCancelled = status => status === 'CANCELLED' || status === 'CANCELED';
    const isCheckedOut = status => status === 'COMPLETED' || status === 'CHECKED_OUT';
    const statusLabels = {
        BOOKED: ['Confirmed', 'confirmed'],
        CONFIRMED: ['Confirmed', 'confirmed'],
        CHECKED_IN: ['Checked in', 'checked-in'],
        COMPLETED: ['Checked out', 'checked-out'],
        CHECKED_OUT: ['Checked out', 'checked-out'],
        CANCELLED: ['Cancelled', 'cancelled'],
        CANCELED: ['Cancelled', 'cancelled'],
        NO_SHOW: ['No-show', 'cancelled']
    };
    const formatDate = timestamp => {
        if (!timestamp) return '—';
        const date = new Date(Number(timestamp));
        return Number.isNaN(date.getTime())
            ? '—'
            : date.toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' });
    };
    const formatCurrency = amount => `₹${amount.toLocaleString('en-IN')}`;
    const allBookings = Array.isArray(bookings) ? bookings : [];

    const activeCount = allBookings.filter(booking => {
        const status = getStatus(booking);
        return status === 'BOOKED' || status === 'CONFIRMED' || status === 'CHECKED_IN';
    }).length;
    const checkedInCount = allBookings.filter(booking => getStatus(booking) === 'CHECKED_IN').length;
    const outstandingBalance = allBookings.reduce((balance, booking) => {
        if (isCancelled(getStatus(booking))) return balance;
        const total = Number(booking.totalAmount) || 0;
        const paid = Number(booking.advancePaid) || 0;
        return balance + Math.max(total - paid, 0);
    }, 0);

    const activeElement = document.getElementById('ledger-active-count');
    const checkedInElement = document.getElementById('ledger-checked-in-count');
    const balanceElement = document.getElementById('ledger-balance-total');
    if (activeElement) activeElement.textContent = String(activeCount);
    if (checkedInElement) checkedInElement.textContent = String(checkedInCount);
    if (balanceElement) balanceElement.textContent = formatCurrency(outstandingBalance);

    const query = String(searchFilter || '').trim().toLowerCase();
    const selectedStatus = String(statusFilter || 'ALL').toUpperCase();
    const filtered = allBookings.filter(booking => {
        const status = getStatus(booking);
        const statusMatches = selectedStatus === 'ALL' ||
            (selectedStatus === 'BOOKED' && (status === 'BOOKED' || status === 'CONFIRMED')) ||
            (selectedStatus === 'CHECKED_OUT' && isCheckedOut(status)) ||
            (selectedStatus === 'CANCELLED' && isCancelled(status)) ||
            status === selectedStatus;
        const searchable = [
            booking.guestName,
            booking.guestPhone,
            booking.guestEmail,
            booking.bookingNumber,
            booking.roomType,
            booking.roomCategoryId
        ].filter(Boolean).join(' ').toLowerCase();
        return statusMatches && (!query || searchable.includes(query));
    }).sort((a, b) => (Number(b.timestamp) || 0) - (Number(a.timestamp) || 0));

    if (filtered.length === 0) {
        const hasFilters = query || selectedStatus !== 'ALL';
        container.innerHTML = `<tr><td colspan="8" class="ledger-empty-state">${hasFilters ? 'No guest records match your filters.' : 'No guest records yet.'}</td></tr>`;
        return;
    }

    container.innerHTML = filtered.map(booking => {
        const effStatus = getEffectiveBookingStatus(booking);
        const status = getStatus(booking);

        let statusLabel = 'Confirmed';
        let statusClass = 'pending';

        if (effStatus === 'CONFIRMED') { statusLabel = 'Confirmed'; statusClass = 'confirmed'; }
        else if (effStatus === 'CHECK_IN_DUE') { statusLabel = 'Check-In Due'; statusClass = 'pending'; }
        else if (effStatus === 'CHECKED_IN') { statusLabel = 'Checked In'; statusClass = 'active'; }
        else if (effStatus === 'STAYOVER') { statusLabel = 'Stayover'; statusClass = 'active'; }
        else if (effStatus === 'CHECK_OUT_DUE') { statusLabel = 'Check-Out Due'; statusClass = 'pending'; }
        else if (effStatus === 'AUTO_CHECKED_OUT' || effStatus === 'CHECKED_OUT') { statusLabel = 'Checked Out'; statusClass = 'confirmed'; }
        else if (effStatus === 'CANCELLED') { statusLabel = 'Cancelled'; statusClass = 'cancelled'; }
        else if (effStatus === 'NO_SHOW') { statusLabel = 'No-show'; statusClass = 'cancelled'; }
        else { statusLabel = effStatus; statusClass = 'pending'; }

        const total = Number(booking.totalAmount) || 0;
        const paid = Number(booking.advancePaid) || 0;
        const due = Math.max(total - paid, 0);
        const nights = booking.checkInDate && booking.checkOutDate
            ? Math.max(1, Math.round((Number(booking.checkOutDate) - Number(booking.checkInDate)) / 86400000))
            : null;
        const bookingId = escapeHtml(booking.id || '');
        const canCheckIn = effStatus === 'CONFIRMED' || effStatus === 'CHECK_IN_DUE';
        const canCheckOut = effStatus === 'CHECKED_IN' || effStatus === 'STAYOVER' || effStatus === 'CHECK_OUT_DUE';

        return `
            <tr>
                <td>
                    <div class="ledger-guest-name">${escapeHtml(booking.guestName || 'Guest')}</div>
                    <small class="ledger-muted">${escapeHtml(booking.guestPhone || booking.guestEmail || 'No contact added')}</small>
                    <small class="ledger-booking-ref">BK# ${escapeHtml(booking.bookingNumber || booking.id || '—')} · INV# ${escapeHtml(booking.invoiceNumber || ((booking.bookingNumber || booking.id) ? `INV-${String(booking.bookingNumber || booking.id).slice(-6).toUpperCase()}` : '—'))}</small>
                </td>
                <td><span class="ledger-room">${escapeHtml(booking.roomType || '—')}</span></td>
                <td>
                    <div class="ledger-stay-dates">${formatDate(booking.checkInDate)} – ${formatDate(booking.checkOutDate)}</div>
                    <small class="ledger-muted">${nights ? `${nights} night${nights === 1 ? '' : 's'}` : 'Dates not set'}${booking.checkInTimeLabel || booking.checkOutTimeLabel ? ` · ${escapeHtml(booking.checkInTimeLabel || '12:00 PM')} → ${escapeHtml(booking.checkOutTimeLabel || '12:00 PM')}` : ''}</small>
                </td>
                <td><span class="ledger-status ledger-status-${statusClass}">${escapeHtml(statusLabel)}${due > 0 && (effStatus === 'AUTO_CHECKED_OUT' || effStatus === 'CHECKED_OUT' || effStatus === 'CHECK_OUT_DUE') ? ' <span style="color:#DC2626;">(Unpaid)</span>' : ''}</span></td>
                <td>${formatCurrency(total)}</td>
                <td>${formatCurrency(paid)}</td>
                <td class="${due > 0 ? 'ledger-due' : 'ledger-paid'}">${formatCurrency(due)}</td>
                <td>
                    <div class="ledger-actions">
                        <button type="button" class="booking-edit-icon-btn" title="Edit booking" aria-label="Edit booking" data-ledger-action="edit" data-booking-id="${bookingId}">${EDIT_PENCIL_SVG}</button>
                        <button type="button" class="ledger-action-primary" style="background:#1E3A8A; color:#ffffff; border-color:#1E3A8A; border-radius:8px; font-weight:700;" data-ledger-action="add-service" data-booking-id="${bookingId}">+ Service</button>
                        <button type="button" class="ledger-action-primary" style="background:#1E3A8A; color:#ffffff; border-color:#1E3A8A; border-radius:8px; font-weight:700;" data-ledger-action="pay" data-booking-id="${bookingId}">Pay</button>
                        <button type="button" class="ledger-action-primary" style="background:#1E3A8A; color:#ffffff; border-color:#1E3A8A; border-radius:8px; font-weight:700;" data-ledger-action="print-bill" data-booking-id="${bookingId}">Print Bill</button>
                    </div>
                </td>
            </tr>
        `;
    }).join('');
}

export function renderRoomDetails(allRooms, container) {
    if (!container) return;

    if (allRooms.length === 0) {
        container.innerHTML = `
            <div style="grid-column: 1/-1; text-align: center; padding: 40px; background: white; border-radius: 12px;">
                <p style="color: #666; margin-bottom: 16px;">No rooms registered yet.</p>
                <button class="btn btn-primary" onclick="window.openAddRoomModal()">+ Add Your First Room</button>
            </div>
        `;
        return;
    }

    container.innerHTML = allRooms.map(room => {
        const roomImg = escapeRoomField(room.imageUrl || 'https://images.unsplash.com/photo-1611892440504-42a792e24d32?q=80&w=800');
        const roomName = escapeRoomField(room.roomType || 'Standard Room');
        const roomCategoryId = String(room.roomCategoryId || room.roomNumber || '');
        const roomCategoryArgument = escapeRoomField(JSON.stringify(roomCategoryId));
        const available = room.isAvailable !== false;
        const bedType = escapeRoomField(room.bedType || 'Not set');
        const amenities = normalizeRoomAmenities(room.amenities);
        const amenityMarkup = ROOM_AMENITIES
            .filter(amenity => amenities[amenity.id])
            .map(amenity => `<span class="room-detail-amenity" title="${amenity.label}">${amenity.icon} ${amenity.label}</span>`)
            .join('') || '<span class="room-detail-amenity-empty">No room amenities selected</span>';

        return `
            <div class="room-card-v2" style="background: white; border-radius: 16px; overflow: hidden; border: 1px solid #E2E8F0; box-shadow: 0 4px 6px -1px rgba(0,0,0,0.05);">
                <div class="room-card-header" style="position: relative;">
                    <img src="${roomImg}" alt="${roomName}" style="width: 100%; height: 180px; object-fit: cover;">
                    <div class="room-title-overlay" style="position: absolute; bottom: 0; left: 0; right: 0; background: linear-gradient(transparent, rgba(0,0,0,0.8)); padding: 12px 16px; color: white;">
                        <h4 style="margin: 0; font-size: 1.1rem;">${roomName}</h4>
                    </div>
                </div>
                <div class="room-card-content" style="padding: 16px;">
                    ${room.roomNumber && room.roomNumber !== roomCategoryId ? `<div class="stat-row" style="margin-bottom: 6px;">Room No: <b>${escapeRoomField(room.roomNumber)}</b></div>` : ''}
                    ${Number(room.basePrice ?? room.price) > 0 ? `<div class="stat-row" style="margin-bottom: 6px;">Base Price: <b>₹${Number(room.basePrice ?? room.price).toLocaleString('en-IN')}/night</b></div>` : ''}
                    <div class="stat-row" style="margin-bottom: 6px;">Total Units: <b>${room.totalUnits || 1} rooms</b></div>
                    <div class="stat-row" style="margin-bottom: 6px;">Max Guests: <b>${room.maxGuests || 2} guests per room</b></div>
                    <div class="stat-row" style="margin-bottom: 6px;">Bed Type: <b>${bedType}</b></div>
                    <div class="stat-row" style="margin-bottom: 6px;">Room Size: <b>${room.roomSize ? `${room.roomSize} sq. ft.` : 'Not set'}</b></div>
                    <div class="stat-row" style="margin-bottom: 6px;">Bathrooms: <b>${room.numberOfBathrooms ?? room.numBathrooms ?? 'Not set'}${(room.bathroomPrivate ?? room.isBathroomPrivate) ? ' (private)' : ''}</b></div>
                    <div class="room-detail-amenities">${amenityMarkup}</div>
                    <div class="stat-row" style="margin-bottom: 12px;">Status: <b style="color: ${available ? '#10B981' : '#EF4444'}">${available ? 'Available' : 'Closed/Blocked'}</b></div>

                    <div class="room-card-actions-v2" style="display: flex; gap: 8px; flex-wrap: wrap;">
                        <button type="button" class="btn btn-primary btn-sm" style="flex: 1;" onclick="window.openEditRoomModal(${roomCategoryArgument})">Edit</button>
                        <button type="button" class="btn btn-danger btn-sm" style="flex: 1;" onclick="window.deleteRoom(${roomCategoryArgument})">Delete</button>
                    </div>
                </div>
            </div>
        `;
    }).join('') + `
        <div class="create-room-card" onclick="window.openAddRoomModal()" style="background: #F8FAFC; border: 2px dashed #CBD5E1; border-radius: 16px; display: flex; flex-direction: column; align-items: center; justify-content: center; min-height: 280px; cursor: pointer; transition: 0.2s;">
            <h3 style="color: #475569; font-size: 1rem; margin-bottom: 8px;">Create a new room</h3>
            <div class="plus-circle" style="width: 44px; height: 44px; border-radius: 50%; background: #1976D2; color: white; display: flex; align-items: center; justify-content: center; font-size: 1.5rem; font-weight: bold;">+</div>
        </div>
    `;
}

export function renderPmsGrid(container, rooms, bookings, startDate = new Date()) {
    const monthsHeader = document.getElementById('pms-months-header');
    const daysHeader = document.getElementById('pms-days-header');
    const timelineContent = document.getElementById('pms-timeline-content');

    if (!daysHeader || !timelineContent) return;

    const daysCount = 14;
    const dates = [];
    const base = new Date(startDate);
    base.setHours(0,0,0,0);

    for (let i = 0; i < daysCount; i++) {
        const d = new Date(base.getTime() + i * 86400000);
        dates.push(d);
    }

    if (monthsHeader) {
        const monthName = base.toLocaleDateString('en-US', { month: 'long', year: 'numeric' });
        monthsHeader.innerHTML = `<div style="padding: 8px; font-weight: bold; color: #1E293B; background: #E2E8F0; text-align: center; border-radius: 4px;">${monthName}</div>`;
    }

    daysHeader.innerHTML = dates.map(d => `
        <div class="day-col-header" style="flex: 1; min-width: 60px; text-align: center; padding: 6px; border-right: 1px solid #E2E8F0; font-size: 0.75rem; background: #F8FAFC;">
            <b>${d.getDate()}</b><br>
            <span style="color: #64748B;">${d.toLocaleDateString('en-US', { weekday: 'short' })}</span>
        </div>
    `).join('');

    const displayRooms = rooms;

    timelineContent.innerHTML = displayRooms.map(r => {
        const roomCategoryId = r.roomCategoryId || r.roomNumber;
        const roomBookings = bookings.filter(b =>
            b.roomCategoryId
                ? b.roomCategoryId === roomCategoryId
                : b.roomNumber === r.roomNumber || b.roomType === r.roomType
        );

        return `
            <div class="pms-row" style="display: flex; height: 50px; border-bottom: 1px solid #E2E8F0; align-items: center;">
                <div class="pms-room-title" style="width: 140px; padding: 8px 12px; font-weight: bold; font-size: 0.85rem; border-right: 1px solid #E2E8F0; background: #F8FAFC;">
                    ${escapeRoomField(r.roomType || 'Standard Room')} (${r.totalUnits || 1})
                </div>
                <div class="pms-days-cells" style="flex: 1; display: flex; position: relative; height: 100%;">
                    ${dates.map(d => {
                        const bookedUnits = roomBookings.reduce((total, b) => {
                            const inTime = b.checkInDate || 0;
                            const outTime = b.checkOutDate || 0;
                            const isBooked = d.getTime() >= inTime && d.getTime() < outTime &&
                                !['CANCELLED', 'CANCELED'].includes(String(b.status || 'BOOKED').toUpperCase());
                            return total + (isBooked ? Math.max(1, Number(b.roomQuantity) || 1) : 0);
                        }, 0);
                        const capacity = Number(r.totalUnits) || 1;
                        const isBooked = bookedUnits >= capacity;

                        return `
                            <div class="pms-cell" style="flex: 1; min-width: 60px; border-right: 1px solid #E2E8F0; background: ${isBooked ? '#FEE2E2' : bookedUnits > 0 ? '#FEF3C7' : '#FFFFFF'}; display: flex; align-items: center; justify-content: center;">
                                ${bookedUnits > 0 ? `<span style="font-size: 0.7rem; color: ${isBooked ? '#DC2626' : '#92400E'}; font-weight: bold;">${bookedUnits}/${capacity}</span>` : ''}
                            </div>
                        `;
                    }).join('')}
                </div>
            </div>
        `;
    }).join('');
}

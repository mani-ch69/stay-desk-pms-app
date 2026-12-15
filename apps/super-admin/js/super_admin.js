import { FIREBASE_CONFIG } from './config.js';

if (!firebase.apps.length) {
    firebase.initializeApp(FIREBASE_CONFIG);
}

const auth = firebase.auth();
const db = firebase.database();

const state = {
    admins: [],
    hotels: [],
    bookings: [],
    activeTab: 'overview',
    searchQuery: '',
    bookingStatusFilter: 'ALL'
};

let adminsRef = null;
let hotelsRef = null;

const escapeHtml = value => String(value ?? '').replace(/[&<>"']/g, char => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
})[char]);

const formatInr = value => `₹${Math.round(Number(value) || 0).toLocaleString('en-IN')}`;
const formatDate = millis => {
    const n = Number(millis);
    if (!Number.isFinite(n) || n <= 0) return '—';
    return new Date(n).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
};

function badgeClassForStatus(status) {
    const s = String(status || 'BOOKED').toUpperCase();
    if (s === 'CANCELLED' || s === 'CANCELED') return 'badge-red';
    if (s === 'CHECKED_IN') return 'badge-green';
    if (s === 'COMPLETED') return 'badge-navy';
    return 'badge-amber';
}

function attachRealtimeListeners() {
    detachListeners();

    adminsRef = db.ref('admins');
    adminsRef.on('value', snapshot => {
        const raw = snapshot.val() || {};
        state.admins = Object.entries(raw)
            .filter(([, v]) => v && typeof v === 'object')
            .map(([uid, v]) => ({
                uid: v.id || uid,
                name: v.name || 'Admin',
                email: v.email || '',
                phone: v.phone || '',
                photo: v.photo || '',
                hotelId: v.hotelId || 'Ganga_Homes_001',
                role: v.role || 'ADMIN'
            }));
        renderDashboard();
    }, err => {
        console.error('Admins read failed:', err);
        setStatusError(err.message);
    });

    hotelsRef = db.ref('hotels');
    hotelsRef.on('value', snapshot => {
        const raw = snapshot.val() || {};
        const hotelList = [];
        const bookingList = [];

        for (const [hotelId, hotelObj] of Object.entries(raw)) {
            if (!hotelObj || typeof hotelObj !== 'object') continue;
            const details = hotelObj.business_details || {};
            const isOpen = details.isPropertyOpen !== false && details.propertyOpen !== false;
            const hotelName = (typeof details.hotelName === 'string' && details.hotelName.trim())
                ? details.hotelName.trim()
                : hotelId;
            const address = [details.address, details.city, details.state]
                .filter(p => typeof p === 'string' && p.trim())
                .join(', ');
            const photosObj = hotelObj.property_photos?.main_gallery || {};
            const photos = Object.values(photosObj)
                .filter(p => p && typeof p.downloadURL === 'string')
                .map(p => p.downloadURL);

            const roomsObj = hotelObj.rooms || {};
            const rooms = Object.entries(roomsObj)
                .filter(([, r]) => r && typeof r === 'object')
                .map(([key, r]) => ({
                    id: r.roomCategoryId || key,
                    roomNumber: r.roomNumber || key,
                    roomType: r.roomType || 'Room',
                    price: Number(r.basePrice ?? r.price ?? 0),
                    totalUnits: Number(r.totalUnits || 1),
                    imageUrl: r.imageUrl || ''
                }));

            const bookingsObj = hotelObj.bookings || {};
            const hotelBookings = Object.entries(bookingsObj)
                .filter(([, b]) => b && typeof b === 'object')
                .map(([bId, b]) => {
                    const entry = {
                        id: b.id || bId,
                        bookingNumber: b.bookingNumber || bId.slice(-6),
                        hotelId,
                        hotelName,
                        guestName: b.guestName || 'Guest',
                        guestPhone: b.guestPhone || '',
                        guestEmail: b.guestEmail || '',
                        roomLabel: b.roomType || b.roomNumber || 'Room',
                        roomQuantity: Number(b.roomQuantity || 1),
                        checkInDate: Number(b.checkInDate || 0),
                        checkOutDate: Number(b.checkOutDate || 0),
                        totalAmount: Number(b.totalAmount || 0),
                        status: b.status || 'BOOKED',
                        timestamp: Number(b.timestamp || 0)
                    };
                    bookingList.push(entry);
                    return entry;
                });

            hotelList.push({
                hotelId,
                hotelName,
                address,
                isOpen,
                adminUid: hotelObj.adminUid || '',
                adminEmail: hotelObj.adminEmail || details.email || '',
                adminPhone: hotelObj.adminPhone || details.phone || '',
                coverPhoto: photos[0] || rooms.find(r => r.imageUrl)?.imageUrl || 'https://images.unsplash.com/photo-1566073771259-6a8506099945?q=80&w=800',
                rooms,
                bookingsCount: hotelBookings.length,
                revenue: hotelBookings
                    .filter(b => !String(b.status).toUpperCase().includes('CANCEL'))
                    .reduce((sum, b) => sum + b.totalAmount, 0)
            });
        }

        state.hotels = hotelList;
        state.bookings = bookingList.sort((a, b) => b.timestamp - a.timestamp);
        renderDashboard();
    }, err => {
        console.error('Hotels read failed:', err);
        setStatusError(err.message);
    });
}

function detachListeners() {
    if (adminsRef) adminsRef.off();
    if (hotelsRef) hotelsRef.off();
    adminsRef = null;
    hotelsRef = null;
}

function setStatusError(msg) {
    const el = document.getElementById('live-status');
    if (el) {
        el.textContent = `● Read error: ${msg}`;
        el.style.color = '#fca5a5';
    }
}

window.toggleHotelOpenStatus = async (hotelId, nextOpen) => {
    try {
        await db.ref(`hotels/${hotelId}/business_details/isPropertyOpen`).set(Boolean(nextOpen));
    } catch (err) {
        alert(`Failed to update property status: ${err.message}`);
    }
};

function matchesQuery(fields) {
    const q = state.searchQuery.trim().toLowerCase();
    if (!q) return true;
    return fields.some(f => String(f ?? '').toLowerCase().includes(q));
}

function renderDashboard() {
    const hotelsById = Object.fromEntries(state.hotels.map(h => [h.hotelId, h]));
    const totalRooms = state.hotels.reduce((s, h) => s + h.rooms.length, 0);
    const openHotels = state.hotels.filter(h => h.isOpen).length;
    const closedHotels = state.hotels.length - openHotels;
    const grossRevenue = state.bookings
        .filter(b => !String(b.status).toUpperCase().includes('CANCEL'))
        .reduce((s, b) => s + b.totalAmount, 0);

    document.getElementById('kpi-admins').textContent = state.admins.length;
    document.getElementById('kpi-admins-sub').textContent = `${new Set(state.admins.map(a => a.hotelId)).size} unique property IDs`;
    document.getElementById('kpi-hotels').textContent = state.hotels.length;
    document.getElementById('kpi-hotels-sub').textContent = `${openHotels} open · ${closedHotels} closed`;
    document.getElementById('kpi-rooms').textContent = totalRooms;
    document.getElementById('kpi-bookings').textContent = state.bookings.length;
    document.getElementById('kpi-revenue-sub').textContent = `${formatInr(grossRevenue)} gross volume`;

    document.getElementById('count-tab-admins').textContent = state.admins.length;
    document.getElementById('count-tab-hotels').textContent = state.hotels.length;
    document.getElementById('count-tab-bookings').textContent = state.bookings.length;

    // Overview hotels
    const overviewHotels = document.getElementById('overview-hotels-list');
    overviewHotels.innerHTML = state.hotels.slice(0, 6).map(h => `
        <div class="stack-item">
            <div>
                <strong>${escapeHtml(h.hotelName)}</strong>
                <div class="hint">${escapeHtml(h.hotelId)} · ${h.rooms.length} room categories · ${h.bookingsCount} bookings</div>
            </div>
            <span class="badge ${h.isOpen ? 'badge-green' : 'badge-red'}">${h.isOpen ? 'OPEN' : 'CLOSED'}</span>
        </div>
    `).join('') || '<p class="hint">No properties registered yet.</p>';

    // Overview recent bookings
    const overviewBookings = document.getElementById('overview-bookings-list');
    overviewBookings.innerHTML = state.bookings.slice(0, 6).map(b => `
        <div class="stack-item">
            <div>
                <strong>#${escapeHtml(b.bookingNumber)} · ${escapeHtml(b.guestName)}</strong>
                <div class="hint">${escapeHtml(b.hotelName)} · ${escapeHtml(b.roomLabel)} · ${formatInr(b.totalAmount)}</div>
            </div>
            <span class="badge ${badgeClassForStatus(b.status)}">${escapeHtml(b.status)}</span>
        </div>
    `).join('') || '<p class="hint">No bookings yet.</p>';

    // Admins Table
    const filteredAdmins = state.admins.filter(a => {
        const hotel = hotelsById[a.hotelId];
        return matchesQuery([a.name, a.email, a.phone, a.hotelId, hotel?.hotelName]);
    });
    document.getElementById('admins-table-body').innerHTML = filteredAdmins.map(a => {
        const hotel = hotelsById[a.hotelId];
        const statusBadge = hotel
            ? `<span class="badge ${hotel.isOpen ? 'badge-green' : 'badge-red'}">${hotel.isOpen ? 'LIVE' : 'CLOSED'}</span>`
            : `<span class="badge badge-amber">NO HOTEL</span>`;
        return `
            <tr>
                <td><strong>${escapeHtml(a.name)}</strong></td>
                <td>${escapeHtml(a.email || '—')}</td>
                <td>${escapeHtml(a.phone || '—')}</td>
                <td>
                    <strong>${escapeHtml(hotel?.hotelName || 'Unconfigured')}</strong><br>
                    <span class="hint">${escapeHtml(a.hotelId)}</span>
                </td>
                <td>${statusBadge}</td>
                <td>${hotel ? hotel.rooms.length : 0}</td>
                <td>${hotel ? hotel.bookingsCount : 0}</td>
            </tr>
        `;
    }).join('') || '<tr><td colspan="7" class="hint">No matching admins found.</td></tr>';

    // Hotels & Rooms Cards
    const filteredHotels = state.hotels.filter(h =>
        matchesQuery([h.hotelName, h.hotelId, h.address, h.adminEmail, h.adminPhone])
    );
    document.getElementById('hotels-cards-grid').innerHTML = filteredHotels.map(h => `
        <article class="hotel-card">
            <img class="hotel-cover" src="${escapeHtml(h.coverPhoto)}" alt="${escapeHtml(h.hotelName)}">
            <div class="hotel-body">
                <div style="display:flex;justify-content:space-between;align-items:flex-start;gap:10px;">
                    <div>
                        <h3 style="color:var(--navy);">${escapeHtml(h.hotelName)}</h3>
                        <p class="hint">${escapeHtml(h.address || h.hotelId)}</p>
                    </div>
                    <span class="badge ${h.isOpen ? 'badge-green' : 'badge-red'}">${h.isOpen ? 'OPEN' : 'CLOSED'}</span>
                </div>
                <div class="hint">
                    ID: <strong>${escapeHtml(h.hotelId)}</strong> · Admin: ${escapeHtml(h.adminEmail || h.adminPhone || '—')}
                </div>
                <div style="display:flex;justify-content:space-between;align-items:center;">
                    <span style="font-size:0.85rem;font-weight:700;color:var(--navy);">Revenue: ${formatInr(h.revenue)}</span>
                    <button
                        class="btn-toggle ${h.isOpen ? 'is-open' : 'is-closed'}"
                        type="button"
                        onclick="window.toggleHotelOpenStatus('${escapeHtml(h.hotelId)}', ${!h.isOpen})">
                        ${h.isOpen ? 'Pause Property' : 'Reopen Property'}
                    </button>
                </div>
                <div class="hotel-rooms-mini">
                    ${h.rooms.length ? h.rooms.map(r => `
                        <div class="room-mini-row">
                            <span>${escapeHtml(r.roomType)} (${r.totalUnits} units)</span>
                            <strong>${formatInr(r.price)}/day</strong>
                        </div>
                    `).join('') : '<span class="hint">No rooms listed yet.</span>'}
                </div>
            </div>
        </article>
    `).join('') || '<p class="hint">No matching hotels found.</p>';

    // Bookings Table
    const filteredBookings = state.bookings.filter(b => {
        if (state.bookingStatusFilter !== 'ALL' &&
            String(b.status).toUpperCase() !== state.bookingStatusFilter) {
            return false;
        }
        return matchesQuery([b.bookingNumber, b.guestName, b.guestPhone, b.guestEmail, b.hotelName, b.roomLabel]);
    });
    document.getElementById('bookings-table-body').innerHTML = filteredBookings.map(b => `
        <tr>
            <td><strong>#${escapeHtml(b.bookingNumber)}</strong></td>
            <td>
                <strong>${escapeHtml(b.guestName)}</strong><br>
                <span class="hint">${escapeHtml(b.guestPhone || b.guestEmail || '—')}</span>
            </td>
            <td>${escapeHtml(b.hotelName)}</td>
            <td>${escapeHtml(b.roomLabel)} × ${b.roomQuantity}</td>
            <td>${formatDate(b.checkInDate)} → ${formatDate(b.checkOutDate)}</td>
            <td><strong>${formatInr(b.totalAmount)}</strong></td>
            <td><span class="badge ${badgeClassForStatus(b.status)}">${escapeHtml(b.status)}</span></td>
        </tr>
    `).join('') || '<tr><td colspan="7" class="hint">No matching bookings found.</td></tr>';
}

// Navigation & Auth Bindings
document.querySelectorAll('.tab-btn').forEach(btn => {
    btn.addEventListener('click', () => {
        state.activeTab = btn.dataset.tab;
        document.querySelectorAll('.tab-btn').forEach(b => b.classList.toggle('is-active', b === btn));
        document.querySelectorAll('.tab-panel').forEach(panel => {
            panel.classList.toggle('hidden', panel.id !== `tab-${state.activeTab}`);
        });
    });
});

document.getElementById('global-search')?.addEventListener('input', e => {
    state.searchQuery = e.target.value || '';
    renderDashboard();
});

document.getElementById('booking-status-filter')?.addEventListener('change', e => {
    state.bookingStatusFilter = e.target.value;
    renderDashboard();
});

document.getElementById('btn-google-signin')?.addEventListener('click', async () => {
    const provider = new firebase.auth.GoogleAuthProvider();
    provider.setCustomParameters({ prompt: 'select_account' });
    try {
        await auth.signInWithPopup(provider);
    } catch (err) {
        const el = document.getElementById('auth-error');
        if (el) {
            el.textContent = err.message;
            el.classList.remove('hidden');
        }
    }
});

document.getElementById('email-login-form')?.addEventListener('submit', async e => {
    e.preventDefault();
    const email = document.getElementById('login-email').value.trim();
    const password = document.getElementById('login-password').value;
    try {
        await auth.signInWithEmailAndPassword(email, password);
    } catch (err) {
        const el = document.getElementById('auth-error');
        if (el) {
            el.textContent = err.message;
            el.classList.remove('hidden');
        }
    }
});

document.getElementById('btn-signout')?.addEventListener('click', () => auth.signOut());

auth.onAuthStateChanged(user => {
    const gate = document.getElementById('auth-gate');
    const shell = document.getElementById('dashboard-shell');
    if (user && !user.isAnonymous) {
        gate.classList.add('hidden');
        shell.classList.remove('hidden');
        document.getElementById('operator-email').textContent = user.email || user.displayName || 'Super Admin';
        attachRealtimeListeners();
    } else {
        detachListeners();
        gate.classList.remove('hidden');
        shell.classList.add('hidden');
    }
});

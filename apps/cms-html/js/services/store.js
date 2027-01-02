import { DEFAULT_TEAMS } from '../utils/helpers.js';

export const state = {
    mode: 'LIVE', // 'LIVE' | 'PREVIEW'
    route: 'overview',
    actor: null,
    theme: (() => {
        try { return localStorage.getItem('staydesk_cms_theme') || 'light'; } catch { return 'light'; }
    })(),
    hotels: {},
    admins: {},
    cms: {
        teams: {},
        staff: {},
        tickets: {},
        templates: {},
        audit_logs: {}
    },
    selectedMsgKey: '', // `${hotelId}::${msgId}`
    msgFilter: 'ALL',
    msgSearch: '',
    composerMode: 'reply', // 'reply' | 'note'
    hotelSearch: '',
    hotelStatusFilter: 'ALL',
    ticketFilter: 'ALL',
    bookingSearch: '',
    bookingHotelFilter: 'ALL',
    auditSearch: ''
};

export function getTeams() {
    const custom = Object.values(state.cms?.teams || {});
    return custom.length ? custom : [...DEFAULT_TEAMS];
}

export function getTeamName(teamId) {
    return getTeams().find(t => t.id === teamId)?.name || teamId || 'Unassigned';
}

export function getTemplates() {
    return Object.entries(state.cms?.templates || {}).map(([id, t]) => ({ id, ...t }));
}

export function getHotelsList() {
    const adminsByHotel = {};
    for (const [uid, a] of Object.entries(state.admins || {})) {
        if (!a || !a.hotelId) continue;
        if (!adminsByHotel[a.hotelId]) adminsByHotel[a.hotelId] = [];
        adminsByHotel[a.hotelId].push({ uid, ...a });
    }

    return Object.entries(state.hotels || {})
        .filter(([, h]) => h && typeof h === 'object')
        .map(([hotelId, h]) => {
            const d = h.business_details || {};
            const isOpen = d.isPropertyOpen !== false && d.propertyOpen !== false;
            const cmsStatus = d.cmsStatus || (isOpen ? 'LIVE' : 'OFF');
            const roomsObj = h.rooms && typeof h.rooms === 'object' ? h.rooms : {};
            const bookingsCount = h.bookings && typeof h.bookings === 'object' ? Object.keys(h.bookings).length : 0;
            const msgsCount = h.messages && typeof h.messages === 'object' ? Object.keys(h.messages).length : 0;
            return {
                hotelId,
                hotelName: d.hotelName || hotelId,
                city: d.city || d.state || '—',
                address: d.address || '',
                contact: d.contact || d.phone || '',
                email: d.email || '',
                isOpen,
                cmsStatus,
                cmsReason: d.cmsReason || '',
                cmsResumeAt: Number(d.cmsResumeAt || 0),
                roomsCount: Object.keys(roomsObj).length,
                bookingsCount,
                msgsCount,
                admins: adminsByHotel[hotelId] || []
            };
        })
        .sort((a, b) => a.hotelName.localeCompare(b.hotelName));
}

export function getAllMessages() {
    const out = [];
    for (const [hotelId, h] of Object.entries(state.hotels || {})) {
        const hotelName = h?.business_details?.hotelName || hotelId;
        const msgs = h?.messages || {};
        for (const [id, m] of Object.entries(msgs)) {
            if (!m || typeof m !== 'object') continue;
            out.push({
                key: `${hotelId}::${id}`,
                id,
                hotelId,
                hotelName,
                senderName: m.senderName || m.guestName || m.name || 'Guest',
                senderPhone: m.senderPhone || m.guestPhone || m.phone || '',
                bookingNumber: m.bookingNumber || '',
                text: m.text || m.message || '',
                status: String(m.status || 'OPEN').toUpperCase(),
                priority: String(m.priority || 'NORMAL').toUpperCase(),
                assignedTeam: m.assignedTeam || '',
                assignedTo: m.assignedTo || '',
                unread: m.unread === true || (m.status || 'OPEN') === 'OPEN',
                timestamp: Number(m.timestamp || m.createdAt || 0),
                replies: m.replies && typeof m.replies === 'object' ? Object.values(m.replies).sort((a, b) => Number(a.timestamp || 0) - Number(b.timestamp || 0)) : [],
                internalNotes: m.internalNotes && typeof m.internalNotes === 'object' ? Object.values(m.internalNotes).sort((a, b) => Number(a.timestamp || 0) - Number(b.timestamp || 0)) : []
            });
        }
    }
    return out.sort((a, b) => b.timestamp - a.timestamp);
}

export function getAllBookings() {
    const out = [];
    for (const [hotelId, h] of Object.entries(state.hotels || {})) {
        const hotelName = h?.business_details?.hotelName || hotelId;
        const bookings = h?.bookings || {};
        for (const [id, b] of Object.entries(bookings)) {
            if (!b || typeof b !== 'object') continue;
            out.push({
                id,
                hotelId,
                hotelName,
                bookingNumber: b.bookingNumber || id,
                guestName: b.guestName || 'Guest',
                guestPhone: b.guestPhone || '',
                roomType: b.roomType || 'Room',
                totalAmount: Number(b.totalAmount || 0),
                status: String(b.status || 'BOOKED').toUpperCase(),
                checkInDate: Number(b.checkInDate || 0),
                checkOutDate: Number(b.checkOutDate || 0),
                timestamp: Number(b.timestamp || 0)
            });
        }
    }
    return out.sort((a, b) => b.timestamp - a.timestamp);
}

export function getAllTickets() {
    return Object.entries(state.cms?.tickets || {})
        .map(([id, t]) => ({ id, ...t, status: String(t.status || 'OPEN').toUpperCase(), priority: String(t.priority || 'NORMAL').toUpperCase() }))
        .sort((a, b) => Number(b.createdAt || 0) - Number(a.createdAt || 0));
}

export function getAllStaff() {
    return Object.entries(state.cms?.staff || {})
        .map(([uid, s]) => ({
            uid,
            ...s,
            teamList: s.teams && typeof s.teams === 'object' ? Object.keys(s.teams).filter(k => s.teams[k]) : []
        }))
        .sort((a, b) => String(a.name || a.userId || '').localeCompare(String(b.name || b.userId || '')));
}

export function getAllAuditLogs() {
    return Object.entries(state.cms?.audit_logs || {})
        .map(([id, l]) => ({ id, ...l }))
        .sort((a, b) => Number(b.timestamp || 0) - Number(a.timestamp || 0));
}

export function isSlaBreached(ticket) {
    if (!ticket || ['RESOLVED', 'CLOSED'].includes(ticket.status)) return false;
    return Number(ticket.dueAt || 0) > 0 && Date.now() > Number(ticket.dueAt);
}

export function getMetrics() {
    const hotels = getHotelsList();
    const msgs = getAllMessages();
    const tickets = getAllTickets();
    const bookings = getAllBookings();
    return {
        totalHotels: hotels.length,
        liveHotels: hotels.filter(h => h.cmsStatus === 'LIVE').length,
        pausedHotels: hotels.filter(h => h.cmsStatus === 'PAUSED').length,
        suspendedHotels: hotels.filter(h => h.cmsStatus === 'SUSPENDED' || h.cmsStatus === 'OFF').length,
        openMsgs: msgs.filter(m => m.status !== 'RESOLVED' && m.status !== 'CLOSED').length,
        unassignedMsgs: msgs.filter(m => !m.assignedTeam && m.status !== 'RESOLVED').length,
        openTickets: tickets.filter(t => !['RESOLVED', 'CLOSED'].includes(t.status)).length,
        slaBreached: tickets.filter(isSlaBreached).length,
        totalBookings: bookings.length,
        totalRevenue: bookings.filter(b => b.status !== 'CANCELLED').reduce((s, b) => s + b.totalAmount, 0)
    };
}

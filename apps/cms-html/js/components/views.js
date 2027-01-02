import { esc, formatINR, formatDateTime, relativeTime, badgeClass } from '../utils/helpers.js';
import {
    state, getTeams, getTeamName, getTemplates, getHotelsList,
    getAllMessages, getAllBookings, getAllTickets, getAllStaff,
    getAllAuditLogs, getMetrics, isSlaBreached
} from '../services/store.js';
import { icon } from './icons.js';
import { emptyHtml } from './ui.js';

export function renderOverview() {
    const m = getMetrics();
    const msgs = getAllMessages();
    const hotels = getHotelsList();
    const teams = getTeams();
    const tickets = getAllTickets();
    const logs = getAllAuditLogs();

    const loadByTeam = {};
    msgs.filter(x => x.status !== 'RESOLVED').forEach(x => { if (x.assignedTeam) loadByTeam[x.assignedTeam] = (loadByTeam[x.assignedTeam] || 0) + 1; });
    tickets.filter(x => !['RESOLVED', 'CLOSED'].includes(x.status)).forEach(x => { if (x.assignedTeam) loadByTeam[x.assignedTeam] = (loadByTeam[x.assignedTeam] || 0) + 1; });
    const maxLoad = Math.max(1, ...Object.values(loadByTeam));

    return `
        <div class="page-hero">
            <div>
                <h2>Central Operations Overview</h2>
                <p>Live pulse of guest conversations, hotel availability switches, admin support tickets, and team assignments.</p>
            </div>
            <div class="hero-actions">
                <button type="button" class="btn btn-secondary" data-go="messages">${icon('message-square', 15)}<span>Open Guest Inbox</span></button>
                <button type="button" class="btn btn-primary" data-open-new-ticket>${icon('plus', 15)}<span>New Support Ticket</span></button>
            </div>
        </div>

        <section class="kpi-grid">
            <div class="kpi-card">
                <div class="kpi-top"><span class="kpi-label">Active Guest Messages</span><span class="kpi-ico">${icon('message-square', 16)}</span></div>
                <div class="kpi-val">${m.openMsgs}</div>
                <div class="kpi-sub">${m.unassignedMsgs} unassigned waiting</div>
            </div>
            <div class="kpi-card">
                <div class="kpi-top"><span class="kpi-label">Hotels Online</span><span class="kpi-ico green">${icon('power', 16)}</span></div>
                <div class="kpi-val">${m.liveHotels} <span style="font-size:15px; color:var(--muted);">/ ${m.totalHotels}</span></div>
                <div class="kpi-sub">${m.pausedHotels} paused &bull; ${m.suspendedHotels} suspended/off</div>
            </div>
            <div class="kpi-card">
                <div class="kpi-top"><span class="kpi-label">Admin Support Tickets</span><span class="kpi-ico ${m.slaBreached ? 'red' : 'amber'}">${icon('life-buoy', 16)}</span></div>
                <div class="kpi-val">${m.openTickets}</div>
                <div class="kpi-sub" style="${m.slaBreached ? 'color:var(--danger); font-weight:700;' : ''}">${m.slaBreached} SLA overdue</div>
            </div>
            <div class="kpi-card">
                <div class="kpi-top"><span class="kpi-label">Total Bookings GMV</span><span class="kpi-ico teal">${icon('calendar', 16)}</span></div>
                <div class="kpi-val">${esc(formatINR(m.totalRevenue))}</div>
                <div class="kpi-sub">${m.totalBookings} reservations across StayDesk</div>
            </div>
        </section>

        <div class="grid-asym">
            <div class="panel">
                <div class="panel-head">
                    <div class="panel-title">${icon('message-square', 16)}<span>Recent Guest Conversations</span></div>
                    <button type="button" class="btn btn-secondary btn-sm" data-go="messages">Open 3-Pane Inbox</button>
                </div>
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Guest</th><th>Hotel</th><th>Message</th><th>Team</th><th>Status</th></tr></thead>
                        <tbody>
                            ${msgs.slice(0, 6).map(x => `
                                <tr class="is-click" data-jump-msg="${esc(x.key)}">
                                    <td><div class="cell-primary">${esc(x.senderName)}</div><div class="cell-sub">${esc(x.senderPhone || relativeTime(x.timestamp))}</div></td>
                                    <td>${esc(x.hotelName)}</td>
                                    <td style="max-width:260px;"><div class="muted-sm" style="overflow:hidden; text-overflow:ellipsis; white-space:nowrap;">${esc(x.text)}</div></td>
                                    <td><span class="badge">${esc(x.assignedTeam ? getTeamName(x.assignedTeam).split(' ')[0] : 'Unassigned')}</span></td>
                                    <td><span class="badge ${badgeClass(x.status)}">${esc(x.status)}</span></td>
                                </tr>
                            `).join('') || `<tr><td colspan="5" style="text-align:center; padding:26px;" class="muted-sm">No guest messages yet.</td></tr>`}
                        </tbody>
                    </table>
                </div>
            </div>

            <div style="display:grid; gap:16px; align-content:start;">
                <div class="panel" style="margin:0;">
                    <div class="panel-head">
                        <div class="panel-title">${icon('users', 16)}<span>Team Workload</span></div>
                        <button type="button" class="btn btn-secondary btn-sm" data-go="teams">Manage</button>
                    </div>
                    <div class="panel-body" style="display:grid; gap:12px;">
                        ${teams.map(t => {
                            const c = loadByTeam[t.id] || 0;
                            const pct = Math.round((c / maxLoad) * 100);
                            return `
                                <div class="bar-row">
                                    <div style="display:flex; justify-content:space-between; font-size:12px;"><strong>${esc(t.name)}</strong><span class="tabular muted-sm">${c} open</span></div>
                                    <div class="bar-track"><div class="bar-fill" style="width:${c ? Math.max(10, pct) : 0}%; background:${esc(t.color || '#2563EB')};"></div></div>
                                </div>`;
                        }).join('')}
                    </div>
                </div>

                <div class="panel" style="margin:0;">
                    <div class="panel-head">
                        <div class="panel-title">${icon('power', 16)}<span>Hotel Status Alerts</span></div>
                        <button type="button" class="btn btn-secondary btn-sm" data-go="hotels">Control</button>
                    </div>
                    <div class="panel-body" style="padding:8px 18px;">
                        ${hotels.filter(h => h.cmsStatus !== 'LIVE').map(h => `
                            <div style="display:flex; justify-content:space-between; align-items:center; gap:8px; padding:10px 0; border-bottom:1px solid var(--border); cursor:pointer;" data-open-hotel="${esc(h.hotelId)}">
                                <div><div class="cell-primary">${esc(h.hotelName)}</div><div class="cell-sub">${esc(h.cmsReason || h.city)}</div></div>
                                <span class="badge ${badgeClass(h.cmsStatus)}">${esc(h.cmsStatus)}</span>
                            </div>
                        `).join('') || `<p class="muted-sm" style="padding:14px 0; text-align:center;">All hotels are LIVE.</p>`}
                    </div>
                </div>
            </div>
        </div>

        <div class="panel">
            <div class="panel-head">
                <div class="panel-title">${icon('file-text', 16)}<span>Recent HQ Activity</span></div>
                <button type="button" class="btn btn-secondary btn-sm" data-go="audit">View All</button>
            </div>
            <div class="panel-body" style="padding:6px 20px;">
                ${logs.slice(0, 5).map(l => `
                    <div style="display:flex; justify-content:space-between; align-items:center; gap:10px; padding:9px 0; border-bottom:1px solid var(--border); flex-wrap:wrap;">
                        <div><span class="badge badge-info" style="margin-right:6px;">${esc(l.action)}</span> <strong>${esc(l.actor)}</strong> <span class="muted-sm">→ ${esc(l.target)}${l.reason ? ` (${esc(l.reason)})` : ''}</span></div>
                        <span class="cell-sub">${esc(relativeTime(l.timestamp))}</span>
                    </div>
                `).join('') || `<p class="muted-sm" style="padding:16px 0; text-align:center;">No actions logged yet.</p>`}
            </div>
        </div>
    `;
}

export function renderMessagesInbox() {
    const all = getAllMessages();
    const teams = getTeams();
    const templates = getTemplates();

    const filtered = all.filter(m => {
        if (state.msgFilter === 'UNASSIGNED' && m.assignedTeam) return false;
        if (state.msgFilter === 'OPEN' && m.status !== 'OPEN') return false;
        if (state.msgFilter === 'IN_PROGRESS' && m.status !== 'IN_PROGRESS') return false;
        if (state.msgFilter === 'RESOLVED' && m.status !== 'RESOLVED') return false;
        if (state.msgSearch) {
            return `${m.senderName} ${m.senderPhone} ${m.hotelName} ${m.text} ${m.bookingNumber}`.toLowerCase().includes(state.msgSearch.toLowerCase());
        }
        return true;
    });

    if (!state.selectedMsgKey && filtered.length) {
        state.selectedMsgKey = filtered[0].key;
    }
    const active = all.find(m => m.key === state.selectedMsgKey) || filtered[0] || null;

    const timeline = active ? [
        { kind: 'guest', author: active.senderName, text: active.text, ts: active.timestamp },
        ...active.replies.map(r => ({ kind: 'cms', author: r.author || 'CMS Team', text: r.text, ts: Number(r.timestamp || 0) })),
        ...active.internalNotes.map(n => ({ kind: 'note', author: n.author || 'Staff', text: n.text, ts: Number(n.timestamp || 0) }))
    ].sort((a, b) => a.ts - b.ts) : [];

    return `
        <div class="inbox-layout">
            <!-- LEFT: CONVERSATION LIST -->
            <div class="inbox-col">
                <div class="inbox-list-head">
                    <div class="search-wrap">
                        ${icon('search', 14)}
                        <input id="msg-search-inp" class="input" type="search" placeholder="Search guest, hotel, BK#…" value="${esc(state.msgSearch)}">
                    </div>
                    <div class="inbox-filter-pills">
                        ${[['ALL', `All (${all.length})`], ['UNASSIGNED', 'Unassigned'], ['OPEN', 'Open'], ['IN_PROGRESS', 'Active'], ['RESOLVED', 'Resolved']].map(([k, lbl]) => `
                            <button type="button" class="pill-tab ${state.msgFilter === k ? 'active' : ''}" data-msg-filter="${k}">${lbl}</button>
                        `).join('')}
                    </div>
                </div>
                <div class="inbox-list">
                    ${filtered.map(m => `
                        <button type="button" class="msg-item ${active?.key === m.key ? 'active' : ''}" data-select-msg="${esc(m.key)}">
                            <div class="msg-item-top">
                                <span class="msg-item-name">${esc(m.senderName)}</span>
                                <span style="display:flex; align-items:center; gap:6px;">
                                    ${m.unread && m.status !== 'RESOLVED' ? '<span class="unread-dot"></span>' : ''}
                                    <span class="cell-sub" style="margin:0;">${esc(relativeTime(m.timestamp))}</span>
                                </span>
                            </div>
                            <div class="msg-item-preview">${esc(m.text)}</div>
                            <div style="display:flex; gap:5px; flex-wrap:wrap; margin-top:2px;">
                                <span class="badge">${esc(m.hotelName)}</span>
                                <span class="badge ${badgeClass(m.priority)}">${esc(m.priority)}</span>
                                ${m.assignedTeam ? `<span class="badge badge-teal">${esc(getTeamName(m.assignedTeam).split(' ')[0])}</span>` : `<span class="badge badge-warning">Unassigned</span>`}
                            </div>
                        </button>
                    `).join('') || emptyHtml('inbox', 'No messages', 'Guest messages from hotels appear here in real time.')}
                </div>
            </div>

            <!-- CENTER: CHAT THREAD & COMPOSER -->
            <div class="inbox-col chat-main-col">
                ${active ? `
                    <div class="chat-head">
                        <div style="min-width:0;">
                            <div style="font-weight:800; font-size:15px;">${esc(active.senderName)} <span class="badge ${badgeClass(active.status)}" style="margin-left:6px;">${esc(active.status)}</span></div>
                            <div class="cell-sub">${esc(active.hotelName)}${active.senderPhone ? ` &bull; ${esc(active.senderPhone)}` : ''}${active.bookingNumber ? ` &bull; BK#${esc(active.bookingNumber)}` : ''}</div>
                        </div>
                        <div style="display:flex; gap:8px; flex-wrap:wrap;">
                            ${active.status !== 'RESOLVED' ? `<button type="button" class="btn btn-success btn-sm" id="btn-resolve-msg">${icon('check', 14)}<span>Mark Resolved</span></button>` : `<button type="button" class="btn btn-secondary btn-sm" id="btn-reopen-msg">Reopen</button>`}
                        </div>
                    </div>

                    <div class="chat-thread">
                        ${timeline.map(item => `
                            <div class="bubble ${item.kind}">
                                ${item.kind === 'note' ? `<div style="font-size:10.5px; font-weight:800; color:var(--warning); text-transform:uppercase; margin-bottom:3px; display:flex; align-items:center; gap:5px;">${icon('lock', 12)}<span>Private Internal Note (Hidden from Guest)</span></div>` : ''}
                                <div>${esc(item.text)}</div>
                                <div class="bubble-meta">${esc(item.author)} &bull; ${esc(formatDateTime(item.ts))}</div>
                            </div>
                        `).join('')}
                    </div>

                    <div class="composer ${state.composerMode === 'note' ? 'is-note' : ''}">
                        <div class="composer-mode">
                            <div class="segmented">
                                <button type="button" class="seg-btn ${state.composerMode === 'reply' ? 'active' : ''}" data-comp-mode="reply">Reply to Guest</button>
                                <button type="button" class="seg-btn ${state.composerMode === 'note' ? 'active' : ''}" data-comp-mode="note">Internal Note</button>
                            </div>
                            ${state.composerMode === 'reply' && templates.length ? `
                                <div class="quick-replies">
                                    ${templates.map(tp => `<button type="button" class="qr-chip" data-tpl-text="${esc(tp.text)}">${esc(tp.title)}</button>`).join('')}
                                </div>
                            ` : ''}
                        </div>
                        <div class="composer-row">
                            <textarea id="msg-composer-text" class="textarea" placeholder="${state.composerMode === 'note' ? 'Write a private note for your team…' : 'Type reply to guest…'}"></textarea>
                            <button type="button" id="btn-send-msg" class="btn ${state.composerMode === 'note' ? 'btn-warning' : 'btn-primary'}" style="height:58px; padding:0 18px;">
                                ${icon(state.composerMode === 'note' ? 'note' : 'send', 16)}
                                <span>${state.composerMode === 'note' ? 'Add Note' : 'Send'}</span>
                            </button>
                        </div>
                    </div>
                ` : emptyHtml('message-square', 'Select a conversation', 'Pick any guest message from the left panel to reply, add internal notes, or assign to a team.')}
            </div>

            <!-- RIGHT: CONTEXT & ASSIGNMENT RAIL -->
            <div class="inbox-col inbox-rail-col">
                ${active ? `
                    <div class="inbox-rail">
                        <div class="rail-box">
                            <div class="rail-label">Assignment &amp; Routing</div>
                            <div class="field">
                                <label>Assign to Team</label>
                                <select id="rail-team" class="select">
                                    <option value="">Unassigned</option>
                                    ${teams.map(t => `<option value="${esc(t.id)}" ${active.assignedTeam === t.id ? 'selected' : ''}>${esc(t.name)}</option>`).join('')}
                                </select>
                            </div>
                            <div class="field">
                                <label>Assigned Person</label>
                                <input id="rail-person" class="input" value="${esc(active.assignedTo)}" placeholder="Staff name…">
                            </div>
                            <div class="field">
                                <label>Priority</label>
                                <select id="rail-priority" class="select">
                                    ${['LOW', 'NORMAL', 'HIGH', 'URGENT'].map(p => `<option value="${p}" ${active.priority === p ? 'selected' : ''}>${p}</option>`).join('')}
                                </select>
                            </div>
                            <div class="field">
                                <label>Status</label>
                                <select id="rail-status" class="select">
                                    ${['OPEN', 'IN_PROGRESS', 'WAITING_HOTEL', 'RESOLVED'].map(s => `<option value="${s}" ${active.status === s ? 'selected' : ''}>${s}</option>`).join('')}
                                </select>
                            </div>
                            <button type="button" id="rail-save-btn" class="btn btn-primary btn-sm">Update Assignment</button>
                        </div>

                        <div class="rail-box">
                            <div class="rail-label">Hotel Context</div>
                            <div class="cell-primary">${esc(active.hotelName)}</div>
                            <div class="cell-sub">${esc(active.hotelId)}</div>
                            <button type="button" class="btn btn-secondary btn-sm" data-open-hotel="${esc(active.hotelId)}">${icon('power', 14)}<span>Hotel Power Control</span></button>
                            <button type="button" class="btn btn-secondary btn-sm" data-open-new-ticket data-preset-hotel="${esc(active.hotelId)}">${icon('life-buoy', 14)}<span>Escalate to Ticket</span></button>
                        </div>
                    </div>
                ` : ''}
            </div>
        </div>
    `;
}

export function renderHotelsView() {
    const all = getHotelsList();
    const filtered = all.filter(h => {
        if (state.hotelStatusFilter !== 'ALL' && h.cmsStatus !== state.hotelStatusFilter) return false;
        if (state.hotelSearch) {
            const adminText = h.admins.map(a => `${a.name} ${a.email} ${a.phone}`).join(' ');
            return `${h.hotelName} ${h.hotelId} ${h.city} ${h.email} ${adminText}`.toLowerCase().includes(state.hotelSearch.toLowerCase());
        }
        return true;
    });

    return `
        <div class="page-hero">
            <div>
                <h2>Hotels &amp; Admin ID Control Center</h2>
                <p>Instantly set any Hotel ID to <strong>LIVE</strong>, <strong>PAUSED</strong>, <strong>SUSPENDED</strong>, or <strong>OFF</strong>. Changes update <code>isPropertyOpen</code> directly in Firebase.</p>
            </div>
            <div class="hero-actions">
                <button type="button" class="btn btn-secondary" data-export-hotels>${icon('download', 15)}<span>Export CSV</span></button>
            </div>
        </div>

        <div class="panel">
            <div class="toolbar">
                <div class="search-wrap">
                    ${icon('search', 14)}
                    <input id="hotel-search-inp" class="input" type="search" placeholder="Search hotel name, Hotel ID, city, or admin email…" value="${esc(state.hotelSearch)}">
                </div>
                <select id="hotel-status-filter" class="select">
                    <option value="ALL" ${state.hotelStatusFilter === 'ALL' ? 'selected' : ''}>All (${all.length})</option>
                    <option value="LIVE" ${state.hotelStatusFilter === 'LIVE' ? 'selected' : ''}>LIVE</option>
                    <option value="PAUSED" ${state.hotelStatusFilter === 'PAUSED' ? 'selected' : ''}>PAUSED</option>
                    <option value="SUSPENDED" ${state.hotelStatusFilter === 'SUSPENDED' ? 'selected' : ''}>SUSPENDED</option>
                    <option value="OFF" ${state.hotelStatusFilter === 'OFF' ? 'selected' : ''}>OFF</option>
                </select>
            </div>

            ${filtered.length ? `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Hotel</th><th>Status</th><th>Linked Admin(s)</th><th>Rooms / Bookings</th><th>Quick Switch</th><th style="text-align:right;">Manage</th></tr></thead>
                        <tbody>
                            ${filtered.map(h => `
                                <tr>
                                    <td>
                                        <div class="cell-primary">${esc(h.hotelName)}</div>
                                        <div class="cell-sub">${esc(h.hotelId)} &bull; ${esc(h.city)}</div>
                                        ${h.cmsReason ? `<div class="cell-sub" style="color:var(--warning);">${esc(h.cmsReason)}</div>` : ''}
                                    </td>
                                    <td><span class="badge ${badgeClass(h.cmsStatus)}">${esc(h.cmsStatus)}</span></td>
                                    <td>
                                        ${h.admins.length ? h.admins.map(a => `<div class="cell-sub" style="margin:0;"><strong>${esc(a.name || a.email)}</strong> (${esc(a.email || a.phone || '')})</div>`).join('') : `<span class="cell-sub">${esc(h.email || '—')}</span>`}
                                    </td>
                                    <td class="tabular">${h.roomsCount} rooms &bull; ${h.bookingsCount} bkgs</td>
                                    <td style="white-space:nowrap;">
                                        ${h.cmsStatus !== 'LIVE' ? `<button type="button" class="btn btn-success btn-sm" data-hotel-power="LIVE" data-hotel-id="${esc(h.hotelId)}">Turn ON</button>` : ''}
                                        ${h.cmsStatus !== 'PAUSED' ? `<button type="button" class="btn btn-warning btn-sm" data-hotel-power="PAUSED" data-hotel-id="${esc(h.hotelId)}">Pause</button>` : ''}
                                        ${h.cmsStatus !== 'SUSPENDED' ? `<button type="button" class="btn btn-danger btn-sm" data-hotel-power="SUSPENDED" data-hotel-id="${esc(h.hotelId)}">Suspend</button>` : ''}
                                    </td>
                                    <td style="text-align:right;">
                                        <button type="button" class="btn btn-secondary btn-sm" data-open-hotel="${esc(h.hotelId)}">Details</button>
                                    </td>
                                </tr>
                            `).join('')}
                        </tbody>
                    </table>
                </div>
            ` : emptyHtml('building', 'No hotels matched', 'Try clearing your search or status filter.')}
        </div>
    `;
}

export function renderSupportView() {
    const all = getAllTickets();
    const hotels = getHotelsList();
    const hName = id => hotels.find(h => h.hotelId === id)?.hotelName || id || 'General';
    const filtered = state.ticketFilter === 'ALL' ? all : all.filter(t => t.status === state.ticketFilter);

    return `
        <div class="page-hero">
            <div>
                <h2>Hotel Admin Help &amp; Support Desk</h2>
                <p>Track owner requests, technical bugs, billing issues, and status appeals with team assignment and SLA timers.</p>
            </div>
            <div class="hero-actions">
                <button type="button" class="btn btn-primary" data-open-new-ticket>${icon('plus', 15)}<span>Create Ticket</span></button>
            </div>
        </div>

        <div class="panel">
            <div class="toolbar">
                <div class="segmented">
                    ${['ALL', 'OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'].map(s => `
                        <button type="button" class="seg-btn ${state.ticketFilter === s ? 'active' : ''}" data-tk-filter="${s}">${s === 'ALL' ? `All (${all.length})` : s.replace('_', ' ')}</button>
                    `).join('')}
                </div>
            </div>
            ${filtered.length ? `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Ticket</th><th>Hotel</th><th>Category</th><th>Team</th><th>Priority</th><th>Status</th><th>SLA</th></tr></thead>
                        <tbody>
                            ${filtered.map(t => {
                                const late = isSlaBreached(t);
                                return `
                                    <tr class="is-click" data-open-ticket="${esc(t.id)}">
                                        <td><div class="cell-primary">${esc(t.subject)}</div><div class="cell-sub">${esc(t.createdBy || 'Hotel Admin')} &bull; ${esc(relativeTime(t.createdAt))}</div></td>
                                        <td>${esc(hName(t.hotelId))}</td>
                                        <td><span class="badge">${esc(t.category || 'Support')}</span></td>
                                        <td><span class="badge badge-teal">${esc(t.assignedTeam ? getTeamName(t.assignedTeam).split(' ')[0] : 'Unassigned')}</span></td>
                                        <td><span class="badge ${badgeClass(t.priority)}">${esc(t.priority)}</span></td>
                                        <td><span class="badge ${badgeClass(t.status)}">${esc(t.status)}</span></td>
                                        <td style="${late ? 'color:var(--danger); font-weight:700;' : ''}">${late ? 'OVERDUE' : esc(relativeTime(t.dueAt))}</td>
                                    </tr>`;
                            }).join('')}
                        </tbody>
                    </table>
                </div>
            ` : emptyHtml('life-buoy', 'No support tickets', 'Create a ticket to track and assign hotel admin issues.')}
        </div>
    `;
}

export function renderBookingsView() {
    const all = getAllBookings();
    const hotels = getHotelsList();
    const filtered = all.filter(b => {
        if (state.bookingHotelFilter !== 'ALL' && b.hotelId !== state.bookingHotelFilter) return false;
        if (state.bookingSearch) {
            return `${b.guestName} ${b.guestPhone} ${b.bookingNumber} ${b.hotelName} ${b.roomType}`.toLowerCase().includes(state.bookingSearch.toLowerCase());
        }
        return true;
    });

    return `
        <div class="page-hero">
            <div>
                <h2>Cross-Hotel Bookings &amp; Guest Lookup</h2>
                <p>Instantly search any guest reservation across all StayDesk hotels to resolve calls, check-in issues, or create support tickets.</p>
            </div>
            <div class="hero-actions">
                <button type="button" class="btn btn-secondary" data-export-bookings>${icon('download', 15)}<span>Export CSV</span></button>
            </div>
        </div>

        <div class="panel">
            <div class="toolbar">
                <div class="search-wrap">
                    ${icon('search', 14)}
                    <input id="bk-search-inp" class="input" type="search" placeholder="Search BK#, guest name, phone, or room…" value="${esc(state.bookingSearch)}">
                </div>
                <select id="bk-hotel-filter" class="select">
                    <option value="ALL">All Hotels (${all.length})</option>
                    ${hotels.map(h => `<option value="${esc(h.hotelId)}" ${state.bookingHotelFilter === h.hotelId ? 'selected' : ''}>${esc(h.hotelName)}</option>`).join('')}
                </select>
            </div>
            ${filtered.length ? `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Booking #</th><th>Guest</th><th>Hotel</th><th>Room</th><th>Amount</th><th>Status</th><th>Created</th></tr></thead>
                        <tbody>
                            ${filtered.slice(0, 120).map(b => `
                                <tr>
                                    <td class="cell-primary tabular">#${esc(b.bookingNumber)}</td>
                                    <td><div class="cell-primary">${esc(b.guestName)}</div><div class="cell-sub">${esc(b.guestPhone || '—')}</div></td>
                                    <td>${esc(b.hotelName)}</td>
                                    <td>${esc(b.roomType)}</td>
                                    <td class="cell-money">${esc(formatINR(b.totalAmount))}</td>
                                    <td><span class="badge ${badgeClass(b.status)}">${esc(b.status)}</span></td>
                                    <td class="cell-sub">${esc(relativeTime(b.timestamp))}</td>
                                </tr>
                            `).join('')}
                        </tbody>
                    </table>
                </div>
            ` : emptyHtml('calendar', 'No bookings found', 'Adjust your search or hotel filter.')}
        </div>
    `;
}

export function renderTeamsView() {
    const teams = getTeams();
    const staff = getAllStaff();
    const templates = getTemplates();

    return `
        <div class="page-hero">
            <div>
                <h2>Teams, Special User IDs &amp; Quick Replies</h2>
                <p>Manage support teams, issue special CMS User ID staff entries (email mapped to <code>@cms.staydesk.in</code> — zero Google login), and edit canned reply templates.</p>
            </div>
            <div class="hero-actions">
                <button type="button" class="btn btn-secondary" data-open-new-template>${icon('plus', 15)}<span>Quick Reply</span></button>
                <button type="button" class="btn btn-primary" data-open-new-staff>${icon('plus', 15)}<span>Add Staff ID</span></button>
            </div>
        </div>

        <div class="grid-2">
            <div class="panel">
                <div class="panel-head"><div class="panel-title">${icon('users', 16)}<span>Special CMS Staff IDs (${staff.length})</span></div></div>
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Staff</th><th>User ID</th><th>Team(s)</th><th>Status</th></tr></thead>
                        <tbody>
                            ${staff.map(s => `
                                <tr>
                                    <td><div class="cell-primary">${esc(s.name || s.userId)}</div><div class="cell-sub">${esc(s.email || s.uid)}</div></td>
                                    <td class="cell-sub" style="font-family:monospace; font-weight:700;">${esc(s.userId || s.uid.slice(0, 8))}</td>
                                    <td>${s.teamList.map(t => `<span class="badge badge-teal">${esc(getTeamName(t).split(' ')[0])}</span>`).join(' ') || '<span class="cell-sub">—</span>'}</td>
                                    <td><span class="badge ${badgeClass(s.status || 'ACTIVE')}">${esc(s.status || 'ACTIVE')}</span></td>
                                </tr>
                            `).join('') || `<tr><td colspan="4" style="text-align:center; padding:24px;" class="muted-sm">No staff registered yet.</td></tr>`}
                        </tbody>
                    </table>
                </div>
            </div>

            <div class="panel">
                <div class="panel-head"><div class="panel-title">${icon('message-square', 16)}<span>Quick Reply Templates (${templates.length})</span></div></div>
                <div class="panel-body" style="display:grid; gap:10px;">
                    ${templates.map(tp => `
                        <div style="padding:11px 13px; border:1px solid var(--border); border-radius:10px; background:var(--bg-subtle);">
                            <div class="cell-primary">${esc(tp.title)}</div>
                            <div class="cell-sub" style="margin-top:3px;">${esc(tp.text)}</div>
                        </div>
                    `).join('') || `<p class="muted-sm">No quick replies yet.</p>`}
                </div>
            </div>
        </div>

        <div class="panel">
            <div class="panel-head"><div class="panel-title">${icon('shield', 16)}<span>Active Support Teams (${teams.length})</span></div></div>
            <div class="panel-body" style="display:flex; gap:10px; flex-wrap:wrap;">
                ${teams.map(t => `<span class="badge" style="padding:7px 14px; font-size:12.5px;"><span style="width:8px; height:8px; border-radius:99px; background:${esc(t.color || '#2563EB')};"></span>${esc(t.name)} (${esc(t.id)})</span>`).join('')}
            </div>
        </div>
    `;
}

export function renderBroadcastView() {
    const hotels = getHotelsList();
    const cities = [...new Set(hotels.map(h => h.city).filter(c => c && c !== '—'))];

    return `
        <div class="page-hero">
            <div>
                <h2>Send Announcement / Broadcast</h2>
                <p>Push an instant notice straight to Hotel Admin notifications (visible in <strong>admin-html</strong> and <strong>admin-apk</strong>).</p>
            </div>
        </div>

        <div class="panel" style="max-width:720px;">
            <div class="panel-head"><div class="panel-title">${icon('megaphone', 16)}<span>Compose Hotel Notice</span></div></div>
            <form id="broadcast-form" class="panel-body" style="display:grid; gap:14px;">
                <div class="field">
                    <label for="bc-target">Target Audience</label>
                    <select id="bc-target" class="select">
                        <option value="ALL">All Hotels (${hotels.length})</option>
                        ${cities.map(c => `<option value="CITY:${esc(c)}">City: ${esc(c)}</option>`).join('')}
                        ${hotels.map(h => `<option value="HOTEL:${esc(h.hotelId)}">Hotel: ${esc(h.hotelName)}</option>`).join('')}
                    </select>
                </div>
                <div class="field">
                    <label for="bc-title">Title</label>
                    <input id="bc-title" class="input" placeholder="e.g. Weekend Maintenance Notice" required>
                </div>
                <div class="field">
                    <label for="bc-msg">Message</label>
                    <textarea id="bc-msg" class="textarea" placeholder="Write announcement shown to Hotel Admin…" required></textarea>
                </div>
                <div style="display:flex; justify-content:flex-end;">
                    <button type="submit" class="btn btn-primary">${icon('send', 15)}<span>Send Broadcast</span></button>
                </div>
            </form>
        </div>
    `;
}

export function renderAuditView() {
    const all = getAllAuditLogs();
    const filtered = state.auditSearch
        ? all.filter(l => `${l.action} ${l.actor} ${l.target} ${l.reason}`.toLowerCase().includes(state.auditSearch.toLowerCase()))
        : all;

    return `
        <div class="page-hero">
            <div>
                <h2>CMS Activity &amp; Audit Log</h2>
                <p>Complete history of every Hotel Pause/Suspend/Resume, Guest Message assignment, Ticket update, and Broadcast.</p>
            </div>
            <div class="hero-actions">
                <button type="button" class="btn btn-secondary" data-export-audit>${icon('download', 15)}<span>Export CSV</span></button>
            </div>
        </div>

        <div class="panel">
            <div class="toolbar">
                <div class="search-wrap">
                    ${icon('search', 14)}
                    <input id="audit-search-inp" class="input" type="search" placeholder="Search action, actor, hotel, or reason…" value="${esc(state.auditSearch)}">
                </div>
                <span class="cell-sub">${filtered.length} logs</span>
            </div>
            ${filtered.length ? `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Time</th><th>Action</th><th>Actor</th><th>Target</th><th>Reason</th></tr></thead>
                        <tbody>
                            ${filtered.map(l => `
                                <tr class="is-click" data-open-audit="${esc(l.id)}">
                                    <td class="cell-sub">${esc(formatDateTime(l.timestamp))}</td>
                                    <td><span class="badge ${badgeClass(l.action.includes('SUSPEND') || l.action.includes('PAUSE') ? 'PAUSED' : 'OPEN')}">${esc(l.action)}</span></td>
                                    <td class="cell-primary">${esc(l.actor)}</td>
                                    <td class="cell-sub" style="font-family:monospace;">${esc(l.target)}</td>
                                    <td class="cell-sub">${esc(l.reason || '—')}</td>
                                </tr>
                            `).join('')}
                        </tbody>
                    </table>
                </div>
            ` : emptyHtml('file-text', 'No audit logs yet', 'Actions performed inside CMS appear here automatically.')}
        </div>
    `;
}

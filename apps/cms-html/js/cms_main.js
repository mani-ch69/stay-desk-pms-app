import { esc, initials, formatDateTime, downloadCsv, badgeClass, userIdToAuthEmail } from './utils/helpers.js';
import { buildPreviewData } from './utils/previewData.js';
import { ensureFirebase, signInWithSpecialId, signOutCms, onAuthChanged, resolveCmsAccess, subscribePath, getDb, writeAudit } from './services/firebaseService.js';
import { state, getTeams, getHotelsList, getAllMessages, getAllBookings, getAllTickets, getAllAuditLogs, getMetrics } from './services/store.js';
import { icon } from './components/icons.js';
import { toast, openDrawer, openModal, confirmReason, openCommandPalette } from './components/ui.js';
import {
    renderOverview, renderMessagesInbox, renderHotelsView, renderSupportView,
    renderBookingsView, renderTeamsView, renderBroadcastView, renderAuditView
} from './components/views.js';

let unsubs = [];
const clearSubs = () => { unsubs.forEach(u => { try { u(); } catch {} }); unsubs = []; };

// ---- 1-SECOND ROTATING QR LOGIN STATE ----
let qrInterval = null;
let qrSessionRef = null;
let qrSessionHandler = null;
let qrSessionId = '';
let qrTickCount = 0;

function generateRandomCode(len = 6) {
    const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    let out = '';
    if (window.crypto?.getRandomValues) {
        const arr = new Uint8Array(len);
        window.crypto.getRandomValues(arr);
        for (let i = 0; i < len; i++) out += chars[arr[i] % chars.length];
    } else {
        for (let i = 0; i < len; i++) out += chars[Math.floor(Math.random() * chars.length)];
    }
    return out;
}

function renderCmsQrSvg(payload) {
    const box = document.getElementById('cms-qr-box');
    if (!box) return;
    if (typeof window.qrcode === 'function') {
        const qr = window.qrcode(0, 'M');
        qr.addData(payload);
        qr.make();
        box.innerHTML = qr.createSvgTag({ cellSize: 4, margin: 1, scalable: true });
    } else {
        box.innerHTML = `<span class="muted-sm" style="font-size:10px; text-align:center;">QR library loading…</span>`;
    }
}

function stopQrLogin() {
    if (qrInterval) { clearInterval(qrInterval); qrInterval = null; }
    if (qrSessionRef && qrSessionHandler) {
        try { qrSessionRef.off('value', qrSessionHandler); } catch {}
    }
    qrSessionRef = null;
    qrSessionHandler = null;
}

function startQrLogin() {
    stopQrLogin();
    const box = document.getElementById('cms-qr-box');
    const nonceEl = document.getElementById('cms-qr-nonce');
    const tickEl = document.getElementById('cms-qr-tick');
    const statusEl = document.getElementById('cms-qr-status');
    if (!box) return;

    qrSessionId = `cms_${Date.now().toString(36)}_${generateRandomCode(6).toLowerCase()}`;
    qrTickCount = 0;

    const refreshQrFrame = () => {
        const nonce = generateRandomCode(6);
        qrTickCount += 1;
        const payload = JSON.stringify({
            app: 'STAYDESK_CMS',
            sid: qrSessionId,
            nonce,
            ts: Date.now()
        });
        renderCmsQrSvg(payload);
        if (nonceEl) nonceEl.textContent = nonce;
        if (tickEl) tickEl.textContent = `1s LIVE · #${qrTickCount}`;
    };

    refreshQrFrame();
    qrInterval = setInterval(refreshQrFrame, 1000);

    // Listen on existing web_sessions/{sessionId} for scanner approval
    try {
        const db = getDb();
        qrSessionRef = db.ref(`web_sessions/${qrSessionId}`);
        qrSessionHandler = async snap => {
            const val = snap.val();
            if (!val || val.status !== 'AUTHORIZED') return;
            if (statusEl) {
                statusEl.textContent = 'QR scanned! Signing in…';
                statusEl.className = 'auth-qr-status is-ok';
            }
            stopQrLogin();
            try {
                if (val.customToken) {
                    await firebase.auth().signInWithCustomToken(val.customToken);
                } else if (val.email && val.sessionPassword) {
                    await signInWithSpecialId(val.email, val.sessionPassword);
                } else {
                    if (statusEl) {
                        statusEl.textContent = 'Scan verified — awaiting server auth token (customToken).';
                        statusEl.className = 'auth-qr-status is-err';
                    }
                    return;
                }
                // One-time cleanup after successful sign-in
                await db.ref(`web_sessions/${qrSessionId}`).remove().catch(() => {});
            } catch (err) {
                if (statusEl) {
                    statusEl.textContent = err?.message || 'QR sign-in failed.';
                    statusEl.className = 'auth-qr-status is-err';
                }
            }
        };
        qrSessionRef.on('value', qrSessionHandler, err => {
            if (statusEl) statusEl.textContent = `Waiting for scan… (${err.message || 'offline'})`;
        });
    } catch {
        if (statusEl) statusEl.textContent = 'Waiting for scan… (preview ready)';
    }
}

function applyTheme(t) {
    state.theme = t === 'dark' ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', state.theme);
    try { localStorage.setItem('staydesk_cms_theme', state.theme); } catch {}
    const btn = document.getElementById('theme-toggle-btn');
    if (btn) btn.innerHTML = icon(state.theme === 'dark' ? 'sun' : 'moon', 17);
}

function showScreen(id) {
    ['auth-screen', 'denied-screen', 'cms-shell'].forEach(s => {
        document.getElementById(s)?.classList.toggle('hidden', s !== id);
    });
    if (id === 'auth-screen') startQrLogin();
    else stopQrLogin();
}

function go(route) {
    state.route = route;
    document.getElementById('cms-shell')?.classList.remove('mobile-open');
    renderApp();
}

function renderSidebar() {
    const nav = document.getElementById('sidebar-nav');
    if (!nav) return;
    const m = getMetrics();
    const groups = [
        {
            label: 'Operations',
            items: [
                { r: 'overview', lbl: 'Overview', ico: 'layout-dashboard' },
                { r: 'messages', lbl: 'Guest Messages', ico: 'message-square', badge: m.openMsgs, alert: m.unassignedMsgs > 0 },
                { r: 'hotels', lbl: 'Hotels & IDs', ico: 'building', badge: m.totalHotels },
                { r: 'support', lbl: 'Admin Support', ico: 'life-buoy', badge: m.openTickets, alert: m.slaBreached > 0 },
                { r: 'bookings', lbl: 'Bookings Lookup', ico: 'calendar' }
            ]
        },
        {
            label: 'Management',
            items: [
                { r: 'teams', lbl: 'Teams & User IDs', ico: 'users' },
                { r: 'broadcast', lbl: 'Broadcasts', ico: 'megaphone' },
                { r: 'audit', lbl: 'Audit Log', ico: 'file-text' }
            ]
        }
    ];
    nav.innerHTML = groups.map(g => `
        <div class="nav-section-label">${esc(g.label)}</div>
        ${g.items.map(it => `
            <button type="button" class="nav-item ${state.route === it.r ? 'active' : ''}" data-go="${it.r}">
                ${icon(it.ico, 17)}
                <span class="nav-label">${esc(it.lbl)}</span>
                ${it.badge ? `<span class="nav-badge ${it.alert ? 'is-alert' : ''}">${it.badge}</span>` : ''}
            </button>
        `).join('')}
    `).join('');
}

function renderTopbar() {
    const titles = {
        overview: ['StayDesk CMS', 'Overview'],
        messages: ['StayDesk CMS / Inbox', 'Guest Messages'],
        hotels: ['StayDesk CMS / Properties', 'Hotels & Admin ID Control'],
        support: ['StayDesk CMS / Helpdesk', 'Hotel Admin Support'],
        bookings: ['StayDesk CMS / Lookup', 'Bookings & Guests'],
        teams: ['StayDesk CMS / Access', 'Teams & Special User IDs'],
        broadcast: ['StayDesk CMS / Alerts', 'Broadcast Announcements'],
        audit: ['StayDesk CMS / Compliance', 'Activity & Audit Log']
    };
    const [crumb, title] = titles[state.route] || titles.overview;
    document.getElementById('topbar-crumb').textContent = crumb;
    document.getElementById('topbar-title').textContent = title;
    document.getElementById('preview-ribbon')?.classList.toggle('hidden', state.mode !== 'PREVIEW');
    if (state.actor) {
        document.getElementById('sidebar-avatar').textContent = initials(state.actor.name || state.actor.userId);
        document.getElementById('sidebar-user-name').textContent = state.actor.name || state.actor.userId;
        document.getElementById('sidebar-user-role').textContent = state.actor.roleLabel;
    }
}

function renderApp() {
    renderSidebar();
    renderTopbar();
    const ws = document.getElementById('workspace');
    const isFlush = state.route === 'messages';
    ws.classList.toggle('is-flush', isFlush);

    const map = {
        overview: renderOverview,
        messages: renderMessagesInbox,
        hotels: renderHotelsView,
        support: renderSupportView,
        bookings: renderBookingsView,
        teams: renderTeamsView,
        broadcast: renderBroadcastView,
        audit: renderAuditView
    };
    ws.innerHTML = (map[state.route] || renderOverview)();
    bindEvents();
}

// ---- PERSISTENCE HELPERS ----
async function applyHotelPower(hotelId, nextStatus, reason, resumeAt = 0) {
    const h = getHotelsList().find(x => x.hotelId === hotelId);
    if (!h) return;
    const isOpen = nextStatus === 'LIVE';
    const patch = {
        isPropertyOpen: isOpen,
        propertyOpen: isOpen,
        cmsStatus: nextStatus,
        cmsReason: isOpen ? '' : reason,
        cmsResumeAt: nextStatus === 'PAUSED' ? resumeAt : 0,
        cmsUpdatedAt: Date.now(),
        cmsUpdatedBy: state.actor?.userId || 'CMS'
    };
    if (state.mode === 'PREVIEW') {
        state.hotels[hotelId].business_details = { ...(state.hotels[hotelId].business_details || {}), ...patch };
        const lid = `al_${Date.now()}`;
        state.cms.audit_logs[lid] = { id: lid, actor: state.actor.userId, action: `HOTEL_${nextStatus}`, target: hotelId, reason, before: { cmsStatus: h.cmsStatus }, after: { cmsStatus: nextStatus }, timestamp: Date.now() };
        renderApp();
        toast(`${h.hotelName} set to ${nextStatus} (Preview).`, 'success');
        return;
    }
    try {
        await getDb().ref(`hotels/${hotelId}/business_details`).update(patch);
        await writeAudit({ actor: state.actor.userId, action: `HOTEL_${nextStatus}`, target: hotelId, reason, before: { isPropertyOpen: h.isOpen, cmsStatus: h.cmsStatus }, after: { isPropertyOpen: isOpen, cmsStatus: nextStatus } });
        toast(`${h.hotelName} updated to ${nextStatus}.`, 'success');
    } catch (err) {
        toast(err.message || 'Update failed.', 'error');
    }
}

function openHotelDrawer(hotelId) {
    const h = getHotelsList().find(x => x.hotelId === hotelId);
    if (!h) return;
    openDrawer({
        title: h.hotelName,
        subtitle: `${h.hotelId} · ${h.city}`,
        bodyHtml: `
            <div style="display:flex; gap:8px; flex-wrap:wrap;">
                <span class="badge ${badgeClass(h.cmsStatus)}">${esc(h.cmsStatus)}</span>
                <span class="badge">${h.roomsCount} rooms</span>
                <span class="badge">${h.bookingsCount} bookings</span>
                <span class="badge">${h.msgsCount} messages</span>
            </div>
            ${h.cmsReason ? `<div class="code-box"><strong>Current Status Note:</strong> ${esc(h.cmsReason)}${h.cmsResumeAt ? `\nAuto-resume target: ${formatDateTime(h.cmsResumeAt)}` : ''}</div>` : ''}
            <div class="code-box"><strong>Address:</strong> ${esc(h.address || '—')}\n<strong>Contact:</strong> ${esc(h.contact || '—')}\n<strong>Email:</strong> ${esc(h.email || '—')}</div>
            <div>
                <div style="font-size:12px; font-weight:800; color:var(--muted); text-transform:uppercase; margin-bottom:6px;">Linked Admin Account(s)</div>
                ${h.admins.map(a => `<div class="code-box" style="margin-bottom:6px;"><strong>${esc(a.name || 'Admin')}</strong>\n${esc(a.email || '')} ${a.phone ? `· ${esc(a.phone)}` : ''}</div>`).join('') || `<div class="muted-sm">No linked admin records found.</div>`}
            </div>
            <div style="display:grid; gap:8px;">
                <div style="font-size:12px; font-weight:800; color:var(--muted); text-transform:uppercase;">Power Controls</div>
                <div style="display:flex; gap:8px; flex-wrap:wrap;">
                    <button type="button" class="btn btn-success btn-sm" id="hd-on">Turn LIVE</button>
                    <button type="button" class="btn btn-warning btn-sm" id="hd-pause">Pause Hotel</button>
                    <button type="button" class="btn btn-danger btn-sm" id="hd-suspend">Suspend</button>
                    <button type="button" class="btn btn-secondary btn-sm" id="hd-off">Close / OFF</button>
                </div>
            </div>
        `,
        footerHtml: `<button type="button" class="btn btn-primary btn-sm" id="hd-ticket">Create Support Ticket</button>`,
        onMount: (root, close) => {
            const trigger = async st => {
                const res = await confirmReason({
                    title: `Set ${h.hotelName} → ${st}`,
                    message: st === 'LIVE' ? 'Re-open bookings for this Hotel ID?' : `This sets isPropertyOpen = false in Firebase (${st}).`,
                    confirmLabel: `Set ${st}`,
                    danger: st === 'SUSPENDED' || st === 'OFF',
                    extraHtml: st === 'PAUSED' ? `<div class="field"><label for="cr-resume">Optional Auto-Resume Date</label><input id="cr-resume" class="input" type="datetime-local"></div>` : ''
                });
                if (!res.confirmed) return;
                await applyHotelPower(hotelId, st, res.reason, res.resumeAt);
                close();
            };
            root.querySelector('#hd-on').onclick = () => trigger('LIVE');
            root.querySelector('#hd-pause').onclick = () => trigger('PAUSED');
            root.querySelector('#hd-suspend').onclick = () => trigger('SUSPENDED');
            root.querySelector('#hd-off').onclick = () => trigger('OFF');
            root.querySelector('#hd-ticket').onclick = () => { close(); openNewTicketModal(hotelId); };
        }
    });
}

function openNewTicketModal(presetHotelId = '') {
    const hotels = getHotelsList();
    const teams = getTeams();
    openModal({
        title: 'Create Hotel Admin Support Ticket',
        confirmLabel: 'Create Ticket',
        bodyHtml: `
            <div class="form-grid">
                <div class="field span-2"><label>Subject</label><input id="nt-sub" class="input" placeholder="Short summary of issue"></div>
                <div class="field"><label>Hotel</label><select id="nt-hotel" class="select"><option value="">General HQ</option>${hotels.map(h => `<option value="${esc(h.hotelId)}" ${h.hotelId === presetHotelId ? 'selected' : ''}>${esc(h.hotelName)}</option>`).join('')}</select></div>
                <div class="field"><label>Category</label><select id="nt-cat" class="select"><option>Booking Issue</option><option>Payment / Billing</option><option>OTA / Calendar Sync</option><option>Account / Status</option><option>Technical Bug</option><option>Other</option></select></div>
                <div class="field"><label>Assign Team</label><select id="nt-team" class="select">${teams.map(t => `<option value="${esc(t.id)}">${esc(t.name)}</option>`).join('')}</select></div>
                <div class="field"><label>Priority</label><select id="nt-prio" class="select"><option value="NORMAL">Normal (24h SLA)</option><option value="HIGH">High (6h SLA)</option><option value="URGENT">Urgent (2h SLA)</option></select></div>
                <div class="field span-2"><label>Description</label><textarea id="nt-desc" class="textarea" placeholder="Details, booking #, or hotel request…"></textarea></div>
            </div>
        `,
        onConfirm: async root => {
            const subject = root.querySelector('#nt-sub').value.trim();
            if (!subject) { toast('Subject required.', 'warning'); return false; }
            const prio = root.querySelector('#nt-prio').value;
            const hrs = { URGENT: 2, HIGH: 6, NORMAL: 24 }[prio] || 24;
            const now = Date.now();
            const item = {
                id: `tk_${now}`,
                subject,
                hotelId: root.querySelector('#nt-hotel').value,
                category: root.querySelector('#nt-cat').value,
                assignedTeam: root.querySelector('#nt-team').value,
                priority: prio,
                status: 'OPEN',
                description: root.querySelector('#nt-desc').value.trim(),
                createdBy: state.actor?.name || state.actor?.userId || 'CMS',
                createdAt: now,
                dueAt: now + hrs * 3600000,
                replies: {}
            };
            if (state.mode === 'PREVIEW') {
                state.cms.tickets[item.id] = item;
                renderApp();
                toast('Ticket created (Preview).', 'success');
            } else {
                await getDb().ref(`cms/tickets/${item.id}`).set(item);
                await writeAudit({ actor: state.actor.userId, action: 'TICKET_CREATED', target: item.id, reason: subject });
                toast('Support ticket created.', 'success');
            }
            return true;
        }
    });
}

function openTicketDrawer(ticketId) {
    const t = getAllTickets().find(x => x.id === ticketId);
    if (!t) return;
    const teams = getTeams();
    const replies = Object.values(t.replies || {}).sort((a, b) => Number(a.timestamp || 0) - Number(b.timestamp || 0));
    openDrawer({
        title: t.subject,
        subtitle: `${t.category || 'Support'} · Due ${formatDateTime(t.dueAt)}`,
        bodyHtml: `
            <p style="font-size:13px; color:var(--text-2);">${esc(t.description || '—')}</p>
            <div class="form-grid">
                <div class="field"><label>Status</label><select id="tkd-st" class="select">${['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'].map(s => `<option value="${s}" ${t.status === s ? 'selected' : ''}>${s}</option>`).join('')}</select></div>
                <div class="field"><label>Assign Team</label><select id="tkd-tm" class="select">${teams.map(tm => `<option value="${esc(tm.id)}" ${t.assignedTeam === tm.id ? 'selected' : ''}>${esc(tm.name)}</option>`).join('')}</select></div>
            </div>
            <div class="field"><label>Add Reply / Resolution Update</label><textarea id="tkd-rep" class="textarea" placeholder="Write update…"></textarea></div>
            ${replies.length ? replies.map(r => `<div class="code-box"><strong>${esc(r.author)}</strong> · ${formatDateTime(r.timestamp)}\n${esc(r.text)}</div>`).join('') : ''}
        `,
        footerHtml: `<button type="button" class="btn btn-primary btn-sm" id="tkd-save">Save Update</button>`,
        onMount: (root, close) => {
            root.querySelector('#tkd-save').onclick = async () => {
                const status = root.querySelector('#tkd-st').value;
                const assignedTeam = root.querySelector('#tkd-tm').value;
                const rep = root.querySelector('#tkd-rep').value.trim();
                if (state.mode === 'PREVIEW') {
                    state.cms.tickets[ticketId].status = status;
                    state.cms.tickets[ticketId].assignedTeam = assignedTeam;
                    if (rep) state.cms.tickets[ticketId].replies[`r_${Date.now()}`] = { author: state.actor.name, text: rep, timestamp: Date.now() };
                    renderApp();
                    toast('Ticket updated (Preview).', 'success');
                } else {
                    const ref = getDb().ref(`cms/tickets/${ticketId}`);
                    await ref.update({ status, assignedTeam, updatedAt: Date.now() });
                    if (rep) await ref.child('replies').push({ author: state.actor.name || state.actor.userId, text: rep, timestamp: Date.now() });
                    await writeAudit({ actor: state.actor.userId, action: 'TICKET_UPDATED', target: ticketId, after: { status, assignedTeam } });
                    toast('Ticket saved.', 'success');
                }
                close();
            };
        }
    });
}

function openNewStaffModal() {
    const teams = getTeams();
    openModal({
        title: 'Register Special CMS Staff User ID',
        confirmLabel: 'Save Staff Entry',
        bodyHtml: `
            <p class="muted-sm">Create the matching login account in Firebase Console → Authentication using email <code>{user-id}@cms.staydesk.in</code> and a strong password, then paste its UID here.</p>
            <div class="form-grid">
                <div class="field"><label>Special User ID</label><input id="ns-uid-slug" class="input" placeholder="e.g. cc-rohit"></div>
                <div class="field"><label>Full Name</label><input id="ns-name" class="input" placeholder="Staff full name"></div>
                <div class="field span-2"><label>Firebase Auth UID</label><input id="ns-fb-uid" class="input" placeholder="Paste UID from Firebase Authentication"></div>
                <div class="field span-2"><label>Team</label><select id="ns-team" class="select">${teams.map(t => `<option value="${esc(t.id)}">${esc(t.name)}</option>`).join('')}</select></div>
            </div>
        `,
        onConfirm: async root => {
            const userId = root.querySelector('#ns-uid-slug').value.trim().toLowerCase();
            const uid = root.querySelector('#ns-fb-uid').value.trim() || `staff_${Date.now()}`;
            const name = root.querySelector('#ns-name').value.trim() || userId;
            const team = root.querySelector('#ns-team').value;
            if (!userId) { toast('User ID required.', 'warning'); return false; }
            const rec = { uid, userId, name, email: userIdToAuthEmail(userId), teams: { [team]: true }, role: 'STAFF', status: 'ACTIVE', createdAt: Date.now() };
            if (state.mode === 'PREVIEW') {
                state.cms.staff[uid] = rec;
                renderApp();
                toast('Staff added (Preview).', 'success');
            } else {
                await getDb().ref(`cms/staff/${uid}`).set(rec);
                await writeAudit({ actor: state.actor.userId, action: 'STAFF_ADDED', target: uid, after: { userId, team } });
                toast(`Staff ID "${userId}" saved.`, 'success');
            }
            return true;
        }
    });
}

function openNewTemplateModal() {
    openModal({
        title: 'Add Quick Reply Template',
        confirmLabel: 'Save Template',
        bodyHtml: `
            <div class="field"><label>Title</label><input id="tp-title" class="input" placeholder="e.g. Check-out Extension"></div>
            <div class="field"><label>Reply Text</label><textarea id="tp-text" class="textarea" placeholder="Write reusable response…"></textarea></div>
        `,
        onConfirm: async root => {
            const title = root.querySelector('#tp-title').value.trim();
            const text = root.querySelector('#tp-text').value.trim();
            if (!title || !text) { toast('Title and text required.', 'warning'); return false; }
            const rec = { id: `tp_${Date.now()}`, title, text };
            if (state.mode === 'PREVIEW') { state.cms.templates[rec.id] = rec; renderApp(); }
            else await getDb().ref(`cms/templates/${rec.id}`).set(rec);
            toast('Template saved.', 'success');
            return true;
        }
    });
}

// ---- EVENT BINDING ----
function bindEvents() {
    document.querySelectorAll('[data-go]').forEach(el => {
        el.onclick = () => go(el.getAttribute('data-go'));
    });
    document.querySelectorAll('[data-jump-msg]').forEach(el => {
        el.onclick = () => { state.selectedMsgKey = el.getAttribute('data-jump-msg'); go('messages'); };
    });
    document.querySelectorAll('[data-open-hotel]').forEach(el => {
        el.onclick = e => { e.stopPropagation(); openHotelDrawer(el.getAttribute('data-open-hotel')); };
    });
    document.querySelectorAll('[data-hotel-power]').forEach(btn => {
        btn.onclick = async () => {
            const hid = btn.getAttribute('data-hotel-id');
            const st = btn.getAttribute('data-hotel-power');
            const res = await confirmReason({
                title: `Set Hotel → ${st}`,
                message: `Change status for ${hid} to ${st}?`,
                confirmLabel: `Confirm ${st}`,
                danger: st === 'SUSPENDED'
            });
            if (res.confirmed) await applyHotelPower(hid, st, res.reason, res.resumeAt);
        };
    });
    document.querySelectorAll('[data-open-new-ticket]').forEach(el => {
        el.onclick = () => openNewTicketModal(el.getAttribute('data-preset-hotel') || '');
    });
    document.querySelectorAll('[data-open-ticket]').forEach(el => {
        el.onclick = () => openTicketDrawer(el.getAttribute('data-open-ticket'));
    });
    document.querySelector('[data-open-new-staff]')?.addEventListener('click', openNewStaffModal);
    document.querySelector('[data-open-new-template]')?.addEventListener('click', openNewTemplateModal);

    // Inbox controls
    document.getElementById('msg-search-inp')?.addEventListener('input', e => {
        state.msgSearch = e.target.value;
        renderApp();
        const el = document.getElementById('msg-search-inp');
        if (el) { el.focus(); el.setSelectionRange(state.msgSearch.length, state.msgSearch.length); }
    });
    document.querySelectorAll('[data-msg-filter]').forEach(b => {
        b.onclick = () => { state.msgFilter = b.getAttribute('data-msg-filter'); renderApp(); };
    });
    document.querySelectorAll('[data-select-msg]').forEach(b => {
        b.onclick = () => { state.selectedMsgKey = b.getAttribute('data-select-msg'); renderApp(); };
    });
    document.querySelectorAll('[data-comp-mode]').forEach(b => {
        b.onclick = () => { state.composerMode = b.getAttribute('data-comp-mode'); renderApp(); };
    });
    document.querySelectorAll('[data-tpl-text]').forEach(b => {
        b.onclick = () => { const ta = document.getElementById('msg-composer-text'); if (ta) { ta.value = b.getAttribute('data-tpl-text'); ta.focus(); } };
    });

    const activeMsg = getAllMessages().find(m => m.key === state.selectedMsgKey);
    document.getElementById('btn-send-msg')?.addEventListener('click', async () => {
        const text = document.getElementById('msg-composer-text')?.value.trim();
        if (!activeMsg || !text) return;
        const entry = { sender: state.composerMode === 'note' ? 'NOTE' : 'CMS', author: state.actor?.name || state.actor?.userId, text, timestamp: Date.now() };
        const field = state.composerMode === 'note' ? 'internalNotes' : 'replies';
        if (state.mode === 'PREVIEW') {
            const target = state.hotels[activeMsg.hotelId].messages[activeMsg.id];
            if (!target[field]) target[field] = {};
            target[field][`e_${Date.now()}`] = entry;
            if (field === 'replies') { target.status = 'IN_PROGRESS'; target.unread = false; }
            renderApp();
            toast(field === 'internalNotes' ? 'Internal note added.' : 'Reply sent (Preview).', 'success');
        } else {
            const mRef = getDb().ref(`hotels/${activeMsg.hotelId}/messages/${activeMsg.id}`);
            await mRef.child(field).push(entry);
            if (field === 'replies') await mRef.update({ status: 'IN_PROGRESS', unread: false });
            toast(field === 'internalNotes' ? 'Internal note saved.' : 'Reply sent.', 'success');
        }
    });

    document.getElementById('rail-save-btn')?.addEventListener('click', async () => {
        if (!activeMsg) return;
        const patch = {
            assignedTeam: document.getElementById('rail-team').value,
            assignedTo: document.getElementById('rail-person').value.trim(),
            priority: document.getElementById('rail-priority').value,
            status: document.getElementById('rail-status').value
        };
        if (state.mode === 'PREVIEW') {
            Object.assign(state.hotels[activeMsg.hotelId].messages[activeMsg.id], patch);
            renderApp();
            toast('Assignment updated (Preview).', 'success');
        } else {
            await getDb().ref(`hotels/${activeMsg.hotelId}/messages/${activeMsg.id}`).update(patch);
            await writeAudit({ actor: state.actor.userId, action: 'MSG_ASSIGNED', target: `${activeMsg.hotelId}/${activeMsg.id}`, after: patch });
            toast('Assignment saved.', 'success');
        }
    });

    const toggleResolve = async nextStatus => {
        if (!activeMsg) return;
        if (state.mode === 'PREVIEW') {
            state.hotels[activeMsg.hotelId].messages[activeMsg.id].status = nextStatus;
            state.hotels[activeMsg.hotelId].messages[activeMsg.id].unread = false;
            renderApp();
        } else {
            await getDb().ref(`hotels/${activeMsg.hotelId}/messages/${activeMsg.id}`).update({ status: nextStatus, unread: false });
        }
        toast(`Message marked ${nextStatus}.`, 'success');
    };
    document.getElementById('btn-resolve-msg')?.addEventListener('click', () => toggleResolve('RESOLVED'));
    document.getElementById('btn-reopen-msg')?.addEventListener('click', () => toggleResolve('OPEN'));

    // Filters
    const bindSearch = (id, key) => {
        document.getElementById(id)?.addEventListener('input', e => {
            state[key] = e.target.value;
            renderApp();
            const el = document.getElementById(id);
            if (el) { el.focus(); el.setSelectionRange(state[key].length, state[key].length); }
        });
    };
    bindSearch('hotel-search-inp', 'hotelSearch');
    bindSearch('bk-search-inp', 'bookingSearch');
    bindSearch('audit-search-inp', 'auditSearch');
    document.getElementById('hotel-status-filter')?.addEventListener('change', e => { state.hotelStatusFilter = e.target.value; renderApp(); });
    document.getElementById('bk-hotel-filter')?.addEventListener('change', e => { state.bookingHotelFilter = e.target.value; renderApp(); });
    document.querySelectorAll('[data-tk-filter]').forEach(b => { b.onclick = () => { state.ticketFilter = b.getAttribute('data-tk-filter'); renderApp(); }; });

    // Broadcast form
    document.getElementById('broadcast-form')?.addEventListener('submit', async e => {
        e.preventDefault();
        const target = document.getElementById('bc-target').value;
        const title = document.getElementById('bc-title').value.trim();
        const message = document.getElementById('bc-msg').value.trim();
        const hotels = getHotelsList();
        const targets = target === 'ALL' ? hotels
            : target.startsWith('CITY:') ? hotels.filter(h => h.city === target.slice(5))
            : hotels.filter(h => h.hotelId === target.slice(6));
        if (!targets.length) { toast('No target hotels found.', 'warning'); return; }
        const note = { title, message, type: 'CMS_BROADCAST', isRead: false, timestamp: Date.now() };
        if (state.mode === 'PREVIEW') {
            state.cms.audit_logs[`al_${Date.now()}`] = { id: `al_${Date.now()}`, actor: state.actor.userId, action: 'BROADCAST_SENT', target: `${targets.length} hotel(s)`, reason: title, timestamp: Date.now() };
            toast(`Broadcast sent to ${targets.length} hotel(s) (Preview).`, 'success');
            e.target.reset();
        } else {
            const updates = {};
            targets.forEach(h => {
                const key = getDb().ref(`hotels/${h.hotelId}/notifications`).push().key;
                updates[`hotels/${h.hotelId}/notifications/${key}`] = { id: key, ...note };
            });
            await getDb().ref().update(updates);
            await writeAudit({ actor: state.actor.userId, action: 'BROADCAST_SENT', target: `${targets.length} hotel(s)`, reason: title });
            toast(`Broadcast delivered to ${targets.length} hotel(s).`, 'success');
            e.target.reset();
        }
    });

    // Audit diff drawer
    document.querySelectorAll('[data-open-audit]').forEach(el => {
        el.onclick = () => {
            const l = getAllAuditLogs().find(x => x.id === el.getAttribute('data-open-audit'));
            if (!l) return;
            openDrawer({
                title: l.action,
                subtitle: `${l.actor} · ${formatDateTime(l.timestamp)}`,
                bodyHtml: `
                    <div class="code-box"><strong>Target:</strong> ${esc(l.target)}${l.reason ? `\n<strong>Reason:</strong> ${esc(l.reason)}` : ''}</div>
                    <div><div class="cell-primary" style="margin-bottom:5px;">Before</div><pre class="code-box">${esc(JSON.stringify(l.before ?? null, null, 2))}</pre></div>
                    <div><div class="cell-primary" style="margin-bottom:5px;">After</div><pre class="code-box">${esc(JSON.stringify(l.after ?? null, null, 2))}</pre></div>
                `
            });
        };
    });

    // Exports
    document.querySelector('[data-export-hotels]')?.addEventListener('click', () => {
        downloadCsv('staydesk-hotels.csv', ['Hotel ID', 'Name', 'City', 'Status', 'Reason', 'Rooms', 'Bookings'], getHotelsList().map(h => [h.hotelId, h.hotelName, h.city, h.cmsStatus, h.cmsReason, h.roomsCount, h.bookingsCount]));
    });
    document.querySelector('[data-export-bookings]')?.addEventListener('click', () => {
        downloadCsv('staydesk-bookings.csv', ['Booking #', 'Guest', 'Phone', 'Hotel', 'Room', 'Amount', 'Status'], getAllBookings().map(b => [b.bookingNumber, b.guestName, b.guestPhone, b.hotelName, b.roomType, b.totalAmount, b.status]));
    });
    document.querySelector('[data-export-audit]')?.addEventListener('click', () => {
        downloadCsv('staydesk-cms-audit.csv', ['Time', 'Action', 'Actor', 'Target', 'Reason'], getAllAuditLogs().map(l => [formatDateTime(l.timestamp), l.action, l.actor, l.target, l.reason]));
    });
}

function startLiveSync() {
    clearSubs();
    const map = [
        ['hotels', v => { state.hotels = v; renderApp(); }],
        ['admins', v => { state.admins = v; renderApp(); }],
        ['cms/teams', v => { state.cms.teams = v; renderApp(); }],
        ['cms/staff', v => { state.cms.staff = v; renderApp(); }],
        ['cms/tickets', v => { state.cms.tickets = v; renderApp(); }],
        ['cms/templates', v => { state.cms.templates = v; renderApp(); }],
        ['cms/audit_logs', v => { state.cms.audit_logs = v; renderApp(); }]
    ];
    for (const [path, cb] of map) {
        unsubs.push(subscribePath(path, cb, err => console.warn(`CMS sync warning (${path}):`, err.message)));
    }
}

function enterPreview() {
    clearSubs();
    const d = buildPreviewData();
    state.mode = 'PREVIEW';
    state.hotels = d.hotels;
    state.admins = d.admins;
    state.cms = d.cms;
    state.actor = { uid: 'preview', userId: 'hq-admin', name: 'Founder HQ (Preview)', roleLabel: 'Super Admin' };
    showScreen('cms-shell');
    renderApp();
}

function init() {
    applyTheme(state.theme);
    ensureFirebase();

    // Password eye toggle
    const pwInp = document.getElementById('login-password');
    const pwBtn = document.getElementById('toggle-pw-btn');
    pwBtn?.addEventListener('click', () => {
        const show = pwInp.type === 'password';
        pwInp.type = show ? 'text' : 'password';
        pwBtn.innerHTML = icon(show ? 'eye-off' : 'eye', 16);
    });

    // Special User ID + Password Login (NO Google Sign-In)
    const errEl = document.getElementById('auth-error');
    document.getElementById('cms-login-form')?.addEventListener('submit', async e => {
        e.preventDefault();
        errEl.classList.add('hidden');
        const btn = document.getElementById('login-submit-btn');
        btn.disabled = true;
        try {
            await signInWithSpecialId(document.getElementById('login-userid').value, pwInp.value);
        } catch (err) {
            errEl.textContent = err?.code === 'auth/invalid-credential' || err?.code === 'auth/wrong-password' || err?.code === 'auth/user-not-found'
                ? 'Invalid User ID or Password.'
                : (err?.message || 'Unable to sign in.');
            errEl.classList.remove('hidden');
        } finally {
            btn.disabled = false;
        }
    });

    document.getElementById('btn-preview-mode')?.addEventListener('click', enterPreview);
    document.getElementById('btn-exit-preview')?.addEventListener('click', () => { state.mode = 'LIVE'; showScreen('auth-screen'); });
    document.getElementById('btn-signout')?.addEventListener('click', async () => {
        clearSubs();
        if (state.mode === 'PREVIEW') { state.mode = 'LIVE'; showScreen('auth-screen'); return; }
        await signOutCms();
    });
    document.getElementById('btn-denied-logout')?.addEventListener('click', () => signOutCms());
    document.getElementById('btn-copy-uid')?.addEventListener('click', () => {
        navigator.clipboard?.writeText(document.getElementById('denied-uid-box').textContent || '').then(() => toast('UID copied!', 'success'));
    });

    document.getElementById('theme-toggle-btn')?.addEventListener('click', () => applyTheme(state.theme === 'dark' ? 'light' : 'dark'));
    document.getElementById('sidebar-collapse-btn')?.addEventListener('click', () => document.getElementById('cms-shell').classList.toggle('collapsed'));
    document.getElementById('brand-home')?.addEventListener('click', () => {
        const s = document.getElementById('cms-shell');
        if (s.classList.contains('collapsed')) s.classList.remove('collapsed'); else go('overview');
    });
    document.getElementById('mobile-menu-btn')?.addEventListener('click', () => document.getElementById('cms-shell').classList.toggle('mobile-open'));
    document.getElementById('sidebar-backdrop')?.addEventListener('click', () => document.getElementById('cms-shell').classList.remove('mobile-open'));
    document.getElementById('quick-ticket-btn')?.addEventListener('click', () => openNewTicketModal());
    document.getElementById('cmd-trigger-btn')?.addEventListener('click', () => openCommandPalette({ hotels: getHotelsList(), msgs: getAllMessages(), tickets: getAllTickets(), onGo: go }));
    window.addEventListener('keydown', e => {
        if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
            e.preventDefault();
            if (!document.getElementById('cms-shell').classList.contains('hidden')) {
                openCommandPalette({ hotels: getHotelsList(), msgs: getAllMessages(), tickets: getAllTickets(), onGo: go });
            }
        }
    });

    onAuthChanged(async user => {
        if (state.mode === 'PREVIEW') return;
        if (!user) { clearSubs(); state.actor = null; showScreen('auth-screen'); return; }
        try {
            const access = await resolveCmsAccess(user);
            if (!access.allowed) {
                clearSubs();
                document.getElementById('denied-uid-box').textContent = user.uid;
                showScreen('denied-screen');
                return;
            }
            state.mode = 'LIVE';
            const uidLabel = access.staff?.userId || user.email?.split('@')[0] || user.uid.slice(0, 8);
            state.actor = {
                uid: user.uid,
                userId: uidLabel,
                name: access.staff?.name || uidLabel,
                roleLabel: access.isSuperAdmin ? 'Super Admin (Owner)' : (access.staff?.role || 'CMS Staff')
            };
            showScreen('cms-shell');
            startLiveSync();
            renderApp();
        } catch (err) {
            errEl.textContent = err?.message || 'Access check failed.';
            errEl.classList.remove('hidden');
            showScreen('auth-screen');
        }
    });
}

init();

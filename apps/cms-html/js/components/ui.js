import { esc } from '../utils/helpers.js';
import { icon } from './icons.js';

export function toast(message, type = 'info') {
    const root = document.getElementById('toast-root');
    if (!root) return;
    const el = document.createElement('div');
    el.className = `toast is-${type}`;
    el.innerHTML = `${icon(type === 'success' ? 'check' : type === 'error' ? 'alert' : 'shield', 15)}<span>${esc(message)}</span>`;
    root.appendChild(el);
    setTimeout(() => {
        el.style.opacity = '0';
        el.style.transform = 'translateY(8px)';
        el.style.transition = 'all 180ms ease';
        setTimeout(() => el.remove(), 200);
    }, 3400);
}

export function openDrawer({ title, subtitle = '', bodyHtml = '', footerHtml = '', onMount }) {
    const root = document.getElementById('drawer-root');
    if (!root) return;
    root.innerHTML = `
        <div class="drawer-overlay" data-close-bg>
            <aside class="drawer-panel" role="dialog" aria-modal="true" aria-label="${esc(title)}">
                <div class="drawer-head">
                    <div style="min-width:0;">
                        <div style="font-size:16px; font-weight:800;">${esc(title)}</div>
                        ${subtitle ? `<div class="cell-sub">${esc(subtitle)}</div>` : ''}
                    </div>
                    <button type="button" class="btn-icon" data-close aria-label="Close">${icon('x', 16)}</button>
                </div>
                <div class="drawer-body">${bodyHtml}</div>
                ${footerHtml ? `<div class="drawer-foot">${footerHtml}</div>` : ''}
            </aside>
        </div>
    `;
    const close = () => { root.innerHTML = ''; };
    root.querySelector('[data-close]').onclick = close;
    root.querySelector('[data-close-bg]').onclick = e => { if (e.target.hasAttribute('data-close-bg')) close(); };
    if (typeof onMount === 'function') onMount(root, close);
    return close;
}

export function openModal({ title, bodyHtml = '', confirmLabel = 'Confirm', confirmClass = 'btn-primary', onConfirm }) {
    const root = document.getElementById('modal-root');
    if (!root) return;
    root.innerHTML = `
        <div class="modal-overlay" data-close-bg>
            <div class="modal-card" role="dialog" aria-modal="true" aria-label="${esc(title)}">
                <div class="drawer-head">
                    <div style="font-size:16px; font-weight:800;">${esc(title)}</div>
                    <button type="button" class="btn-icon" data-close aria-label="Close">${icon('x', 16)}</button>
                </div>
                <div class="modal-body">${bodyHtml}</div>
                <div class="drawer-foot">
                    <button type="button" class="btn btn-secondary" data-close>Cancel</button>
                    <button type="button" class="btn ${confirmClass}" data-confirm>${esc(confirmLabel)}</button>
                </div>
            </div>
        </div>
    `;
    const close = () => { root.innerHTML = ''; };
    root.querySelectorAll('[data-close]').forEach(b => { b.onclick = close; });
    root.querySelector('[data-close-bg]').onclick = e => { if (e.target.hasAttribute('data-close-bg')) close(); };
    root.querySelector('[data-confirm]').onclick = async () => {
        if (typeof onConfirm === 'function') {
            const ok = await onConfirm(root, close);
            if (ok !== false) close();
        } else {
            close();
        }
    };
}

export function confirmReason({ title, message, confirmLabel = 'Confirm', danger = false, extraHtml = '' }) {
    return new Promise(resolve => {
        let done = false;
        const finish = v => { if (!done) { done = true; resolve(v); } };
        openModal({
            title,
            confirmLabel,
            confirmClass: danger ? 'btn-danger' : 'btn-primary',
            bodyHtml: `
                <p style="font-size:13px; color:var(--text-2);">${esc(message)}</p>
                ${extraHtml}
                <div class="field">
                    <label for="cr-reason">Reason (saved in Audit Log)</label>
                    <textarea id="cr-reason" class="textarea" placeholder="Enter short clear reason…"></textarea>
                </div>
            `,
            onConfirm: root => {
                const reason = root.querySelector('#cr-reason')?.value.trim() || '';
                if (!reason) { toast('Please enter a reason.', 'warning'); return false; }
                const resumeAtRaw = root.querySelector('#cr-resume')?.value || '';
                finish({ confirmed: true, reason, resumeAt: resumeAtRaw ? new Date(resumeAtRaw).getTime() : 0 });
                return true;
            }
        });
        document.querySelectorAll('#modal-root [data-close]').forEach(b => {
            b.addEventListener('click', () => finish({ confirmed: false }), { once: true });
        });
    });
}

export function openCommandPalette({ hotels = [], msgs = [], tickets = [], onGo }) {
    const root = document.getElementById('cmd-root');
    if (!root) return;
    const items = [
        { label: 'Overview Dashboard', sub: 'Live KPIs & workload', route: 'overview', ico: 'layout-dashboard' },
        { label: 'Guest Messages Inbox', sub: 'Reply, notes & team assign', route: 'messages', ico: 'message-square' },
        { label: 'Hotels & Admin ID Control', sub: 'LIVE / PAUSE / SUSPEND / OFF', route: 'hotels', ico: 'building' },
        { label: 'Admin Help & Support Tickets', sub: 'SLA timers & escalations', route: 'support', ico: 'life-buoy' },
        { label: 'Bookings & Guest Lookup', sub: 'Cross-hotel booking search', route: 'bookings', ico: 'calendar' },
        { label: 'Teams, Staff IDs & Templates', sub: 'Manage assignments & quick replies', route: 'teams', ico: 'users' },
        { label: 'Broadcast Notifications', sub: 'Send alerts to hotel admins', route: 'broadcast', ico: 'megaphone' },
        { label: 'Audit Log', sub: 'Before / after activity history', route: 'audit', ico: 'file-text' },
        ...hotels.map(h => ({ label: h.hotelName, sub: `Hotel · ${h.city} · ${h.cmsStatus}`, route: 'hotels', ico: 'building' })),
        ...msgs.slice(0, 8).map(m => ({ label: `${m.senderName} — ${m.hotelName}`, sub: `Message · ${m.status}`, route: 'messages', ico: 'message-square' })),
        ...tickets.slice(0, 8).map(t => ({ label: t.subject, sub: `Ticket · ${t.status}`, route: 'support', ico: 'life-buoy' }))
    ];
    root.innerHTML = `
        <div class="cmd-overlay" data-bg>
            <div class="cmd-dialog">
                <div class="cmd-input-row">
                    ${icon('search', 17)}
                    <input id="cmd-inp" class="cmd-input" placeholder="Search pages, hotels, guests, or tickets…">
                    <span class="badge">ESC</span>
                </div>
                <div id="cmd-res" class="cmd-list"></div>
            </div>
        </div>
    `;
    const close = () => { root.innerHTML = ''; };
    const res = root.querySelector('#cmd-res');
    const inp = root.querySelector('#cmd-inp');
    const draw = q => {
        const ql = String(q || '').trim().toLowerCase();
        const list = ql ? items.filter(i => `${i.label} ${i.sub}`.toLowerCase().includes(ql)) : items.slice(0, 12);
        res.innerHTML = list.map((it, idx) => `
            <button type="button" class="cmd-item ${idx === 0 ? 'active' : ''}" data-go="${esc(it.route)}">
                ${icon(it.ico, 16)}
                <div><div class="cell-primary" style="font-size:13px;">${esc(it.label)}</div><div class="cell-sub">${esc(it.sub)}</div></div>
            </button>
        `).join('') || `<div class="empty-state" style="padding:24px;">No matching items.</div>`;
        res.querySelectorAll('[data-go]').forEach(b => { b.onclick = () => { onGo(b.getAttribute('data-go')); close(); }; });
    };
    draw('');
    inp.focus();
    inp.oninput = e => draw(e.target.value);
    inp.onkeydown = e => { if (e.key === 'Escape') close(); if (e.key === 'Enter') res.querySelector('.cmd-item')?.click(); };
    root.querySelector('[data-bg]').onclick = e => { if (e.target.hasAttribute('data-bg')) close(); };
}

export function emptyHtml(ico, title, sub, action = '') {
    return `<div class="empty-state"><div class="empty-ico">${icon(ico, 22)}</div><h3 style="font-size:14.5px; color:var(--text); margin-bottom:4px;">${esc(title)}</h3><p class="muted-sm" style="max-width:380px; margin:0 auto 12px;">${esc(sub)}</p>${action}</div>`;
}

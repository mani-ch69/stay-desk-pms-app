export const CMS_AUTH_DOMAIN = 'cms.staydesk.in';

export const DEFAULT_TEAMS = Object.freeze([
    { id: 'CALL_CENTER', name: 'Call Center & Support', color: '#2563EB' },
    { id: 'HOTEL_DESK', name: 'Hotel Coordination', color: '#0D9488' },
    { id: 'FINANCE', name: 'Finance & Billing', color: '#16A34A' },
    { id: 'IT_TECH', name: 'IT / Technical', color: '#7C3AED' },
    { id: 'MARKETING', name: 'Marketing & Growth', color: '#D97706' },
    { id: 'OPERATIONS', name: 'Operations & Management', color: '#1E3A8A' }
]);

export function userIdToAuthEmail(raw) {
    const clean = String(raw || '').trim().toLowerCase();
    if (!clean) return '';
    if (clean.includes('@')) return clean;
    const slug = clean.replace(/[^a-z0-9._-]/g, '');
    return slug ? `${slug}@${CMS_AUTH_DOMAIN}` : '';
}

export function esc(v) {
    return String(v ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

export function formatINR(amount) {
    const n = Number(amount || 0);
    if (!Number.isFinite(n)) return '₹0';
    return new Intl.NumberFormat('en-IN', {
        style: 'currency',
        currency: 'INR',
        maximumFractionDigits: n % 1 === 0 ? 0 : 2
    }).format(n);
}

export function formatDateTime(ts) {
    const n = Number(ts || 0);
    if (!n) return '—';
    return new Intl.DateTimeFormat('en-IN', {
        day: '2-digit', month: 'short', year: 'numeric',
        hour: '2-digit', minute: '2-digit'
    }).format(new Date(n));
}

export function relativeTime(ts) {
    const n = Number(ts || 0);
    if (!n) return '—';
    const min = Math.round((Date.now() - n) / 60000);
    if (Math.abs(min) < 1) return 'Just now';
    if (min > 0 && min < 60) return `${min}m ago`;
    if (min > 0 && min < 1440) return `${Math.round(min / 60)}h ago`;
    if (min > 0 && min < 10080) return `${Math.round(min / 1440)}d ago`;
    if (min < 0 && Math.abs(min) < 60) return `In ${Math.abs(min)}m`;
    if (min < 0 && Math.abs(min) < 1440) return `In ${Math.round(Math.abs(min) / 60)}h`;
    return formatDateTime(n);
}

export function initials(name) {
    const p = String(name || 'HQ').trim().split(/\s+/).filter(Boolean);
    return ((p[0]?.[0] || '') + (p[1]?.[0] || p[0]?.[1] || '')).toUpperCase() || 'HQ';
}

export function badgeClass(status) {
    const s = String(status || '').toUpperCase();
    if (['LIVE', 'ACTIVE', 'RESOLVED', 'CLOSED', 'CONFIRMED', 'BOOKED', 'CHECKED_IN', 'CHECKED_OUT', 'OK'].includes(s)) return 'badge-success';
    if (['PAUSED', 'WAITING_HOTEL', 'IN_PROGRESS', 'PENDING', 'NORMAL', 'MEDIUM'].includes(s)) return 'badge-warning';
    if (['SUSPENDED', 'OFF', 'URGENT', 'HIGH', 'CANCELLED', 'INACTIVE'].includes(s)) return 'badge-danger';
    if (['OPEN', 'NEW'].includes(s)) return 'badge-info';
    return '';
}

export function downloadCsv(filename, headers, rows) {
    const cell = v => `"${String(v ?? '').replace(/"/g, '""')}"`;
    const csv = [headers.map(cell).join(','), ...rows.map(r => r.map(cell).join(','))].join('\r\n');
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
}

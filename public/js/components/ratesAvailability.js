// Rates & Availability Suite Module for StayDesk Admin Portal
// Implements: Calendar (List / Monthly / Yearly), Open/Close Rooms, Rate Plans, Pricing per Guest
// Syncs directly with existing Firebase RTDB schema under hotels/{hotelId}/property_config/*

const MONTH_SHORT = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const MONTH_LONG = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
const DAY_SHORT = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

const DEFAULT_RATE_PLANS = [
    {
        id: 'standard',
        name: 'Standard rate',
        code: '53218900',
        badge: 'Flexible',
        cancellationPolicy: 'Flexible - 5 days',
        discountPct: 0,
        priceMode: 'calendar',
        mealPlan: 'No meals',
        valueAdds: 'No value adds',
        minNights: 1,
        minAdvanceDays: 0,
        refundable: true,
        isActive: true,
        isDefault: true
    },
    {
        id: 'early_booker',
        name: 'Early booker rate plan (15+ days)',
        code: '71594877',
        badge: 'Early booker',
        cancellationPolicy: 'Flexible - 5 days',
        discountPct: 10,
        priceMode: 'derived',
        mealPlan: 'No meals',
        valueAdds: 'No value adds',
        minNights: 1,
        minAdvanceDays: 15,
        refundable: true,
        isActive: true,
        isDefault: false
    }
];

function escapeHtml(val) {
    return String(val ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

function formatDateKey(date) {
    const y = date.getFullYear();
    const m = String(date.getMonth() + 1).padStart(2, '0');
    const d = String(date.getDate()).padStart(2, '0');
    return `${y}-${m}-${d}`;
}

function parseDateKey(str) {
    if (!str) return null;
    const parts = String(str).split('-').map(Number);
    if (parts.length !== 3 || parts.some(n => !Number.isFinite(n))) return null;
    return new Date(parts[0], parts[1] - 1, parts[2]);
}

function addDays(date, days) {
    const d = new Date(date.getFullYear(), date.getMonth(), date.getDate());
    d.setDate(d.getDate() + days);
    return d;
}

function formatPriceNum(val) {
    const n = Number(val);
    if (!Number.isFinite(n)) return '0';
    if (Math.abs(n - Math.round(n)) < 0.001) return String(Math.round(n));
    return Number(n.toFixed(3)).toString();
}

function formatCurrencyINR(val) {
    const n = Number(val) || 0;
    return `INR${n.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

function stableHashCode(str) {
    let h = 5381;
    const s = String(str || 'plan');
    for (let i = 0; i < s.length; i++) {
        h = ((h << 5) + h) + s.charCodeAt(i);
    }
    return String(Math.abs(h % 90000000) + 10000000);
}

function normalizeBookingDateMs(raw) {
    if (!raw) return null;
    if (typeof raw === 'number' && Number.isFinite(raw)) return raw;
    const s = String(raw).trim();
    if (/^\d{4}-\d{2}-\d{2}/.test(s)) {
        const d = parseDateKey(s.slice(0, 10));
        return d ? d.getTime() : null;
    }
    const parsed = Date.parse(s);
    return Number.isFinite(parsed) ? parsed : null;
}

function getRoomIdKey(room, fallbackIdx = 0) {
    return String(room?.roomCategoryId || room?.id || room?.roomNumber || `room_${fallbackIdx}`);
}

function getRoomDisplayName(room, fallbackIdx = 0) {
    return String(room?.roomType || room?.name || room?.categoryName || `Room ${fallbackIdx + 1}`);
}

function getRoomMaxOccupancy(room) {
    const raw = Number(room?.maxOccupancy || room?.maxGuests || room?.capacity || room?.adults || 4);
    return Math.max(2, Math.min(10, Number.isFinite(raw) ? Math.round(raw) : 4));
}

function getRoomBasePrice(room, fallbackPrice = 795) {
    const p = Number(room?.basePrice ?? room?.pricePerNight ?? room?.price ?? room?.rate);
    return Number.isFinite(p) && p > 0 ? p : fallbackPrice;
}

function getRoomTotalUnits(room) {
    const u = Number(room?.totalUnits ?? room?.quantity ?? room?.units ?? 1);
    return Math.max(1, Number.isFinite(u) ? Math.round(u) : 1);
}

function getRoomsBookedForDay(room, allBookings, dayStartMs, dayEndMs) {
    const rId = getRoomIdKey(room);
    const rName = getRoomDisplayName(room).toLowerCase();
    let count = 0;
    for (const b of (allBookings || [])) {
        if (b?.isCancelled === true || b?.isCanceled === true || Number(b?.cancelledAt) > 0) continue;
        const status = String(b?.status ?? 'BOOKED').trim().toUpperCase();
        if (['CANCELLED', 'CANCELED', 'CANCEL', 'NO_SHOW', 'NOSHOW', 'DELETED', 'REMOVED', 'COMPLETED', 'CHECKED_OUT'].includes(status)) continue;
        const ci = normalizeBookingDateMs(b.checkInDate ?? b.checkIn ?? (typeof b.checkInTime === 'number' ? b.checkInTime : null));
        const co = normalizeBookingDateMs(b.checkOutDate ?? b.checkOut ?? (typeof b.checkOutTime === 'number' ? b.checkOutTime : null));
        if (!ci || !co) continue;

        const ciDate = new Date(ci);
        ciDate.setHours(0, 0, 0, 0);
        const ci0 = ciDate.getTime();

        const coDate = new Date(co);
        coDate.setHours(0, 0, 0, 0);
        const co0 = coDate.getTime();

        const isSingleDay = (co0 <= ci0);
        const occupiesNight = isSingleDay ? (ci0 === dayStartMs) : (ci0 <= dayStartMs && dayStartMs < co0);

        if (!occupiesNight) continue;
        const bCat = String(b.roomCategoryId || b.roomId || '');
        const bType = String(b.roomType || b.roomName || '').toLowerCase();
        if ((bCat && bCat === rId) || (bType && (bType === rName || bType.includes(rName) || rName.includes(bType))) || (!bCat && !bType)) {
            const qty = Math.max(1, Number(b.roomQuantity || b.roomsCount || b.numRooms || 1));
            count += qty;
        }
    }
    return count;
}

export function createRatesAvailabilityController(ctx) {
    const state = {
        calendarView: 'list', // 'list' | 'monthly' | 'yearly'
        listStartDate: (() => {
            const d = new Date();
            d.setHours(0, 0, 0, 0);
            return d;
        })(),
        listDays: 31,
        showPpg: true,
        showRestrictions: true,
        collapsedPlans: new Set(),
        yearlyMode: 'next12', // 'next12' | '2026' | '2027' | '2028'
        yearlyFilter: 'all', // 'all' | 'bookable' | 'soldout' | 'closed'
        rpPeriodDays: 30,
        expandedRatePlans: new Set(['standard', 'early_booker']),
        activePpgRoomKey: '',
        collapsedPpgCards: new Set(),
        ppgDrafts: {}, // { `${roomKey}::${planId}`: { baseOccupancy, mode, tiers, dirty } }
        ocrExpandedRooms: new Set(),
        editingCellKey: null,
        toastTimer: null
    };

    const showToast = (msg, isError = false) => {
        const el = document.getElementById('ra-toast');
        if (!el) return;
        el.textContent = msg;
        el.classList.toggle('is-error', Boolean(isError));
        el.classList.remove('hidden');
        clearTimeout(state.toastTimer);
        state.toastTimer = setTimeout(() => el.classList.add('hidden'), 3200);
    };

    const getRooms = () => {
        const rooms = ctx.getRooms() || [];
        return rooms;
    };

    const getBookings = () => ctx.getBookings() || [];

    const getPropertyConfig = () => ctx.getPropertyConfig() || {};

    const getCalendarDates = () => ctx.getCalendarDates() || {};

    const getRatePlans = () => {
        const raw = getPropertyConfig()?.ratePlans;
        let list = [];
        if (Array.isArray(raw) && raw.length > 0) list = raw.filter(Boolean);
        else if (raw && typeof raw === 'object') list = Object.values(raw).filter(Boolean);

        if (list.length === 0) {
            return DEFAULT_RATE_PLANS.map(p => ({ ...p }));
        }

        return list.map((p, idx) => {
            const isStd = idx === 0 || p.id === 'standard' || p.isDefault === true;
            const name = p.name || (isStd ? 'Standard rate' : `Rate Plan ${idx + 1}`);
            const id = p.id || (isStd ? 'standard' : `rp_${idx}`);
            const disc = isStd ? 0 : Math.max(0, Math.min(80, Number(p.discountPct) || 0));
            const minAdv = Number.isFinite(Number(p.minAdvanceDays))
                ? Number(p.minAdvanceDays)
                : (name.toLowerCase().includes('15+') || name.toLowerCase().includes('early') ? 15 : 0);
            const refundable = p.refundable !== false;
            const cancellationPolicy = p.cancellationPolicy || (refundable ? 'Flexible - 5 days' : 'Non-refundable');
            const badge = p.badge || (minAdv > 0 ? 'Early booker' : (refundable ? 'Flexible' : 'Non-refundable'));
            return {
                ...p,
                id,
                name,
                code: p.code || stableHashCode(id + name),
                badge,
                cancellationPolicy,
                discountPct: disc,
                priceMode: isStd ? 'calendar' : (p.priceMode || (disc > 0 ? 'derived' : 'calendar')),
                mealPlan: p.mealPlan || 'No meals',
                valueAdds: p.valueAdds || 'No value adds',
                minNights: Math.max(1, Number(p.minNights) || 1),
                minAdvanceDays: minAdv,
                refundable,
                isActive: p.isActive !== false,
                isDefault: isStd
            };
        });
    };

    const getGuestPricingRule = (room, plan) => {
        const roomKey = getRoomIdKey(room);
        const planId = plan.id;
        const draftKey = `${roomKey}::${planId}`;
        if (state.ppgDrafts[draftKey]) return state.ppgDrafts[draftKey];

        const maxOcc = getRoomMaxOccupancy(room);
        const gp = getPropertyConfig()?.guestPricing || {};
        const stored = gp?.byRoomRate?.[roomKey]?.[planId];

        if (stored && typeof stored === 'object') {
            const baseOcc = Math.max(1, Math.min(maxOcc, Number(stored.baseOccupancy) || 1));
            const tiers = {};
            for (let g = 2; g <= maxOcc; g++) {
                const t = stored.tiers?.[g];
                const stepIdx = Math.max(1, g - baseOcc);
                tiers[g] = {
                    value: t && Number.isFinite(Number(t.value)) ? Number(t.value) : (stepIdx * 5),
                    unit: t?.unit === '₹' ? '₹' : '%',
                    enabled: t ? t.enabled !== false : true
                };
            }
            return {
                baseOccupancy: baseOcc,
                mode: stored.mode === 'recommended' ? 'recommended' : 'custom',
                tiers,
                dirty: false
            };
        }

        // Legacy fallback from flat twoGuestsPct/threeGuestsPct/fourGuestsPct
        const defaultPct = (g) => {
            if (g === 2 && gp.twoGuestsPct !== undefined) return Number(gp.twoGuestsPct) || 5;
            if (g === 3 && gp.threeGuestsPct !== undefined) return Number(gp.threeGuestsPct) || 10;
            if (g === 4 && gp.fourGuestsPct !== undefined) return Number(gp.fourGuestsPct) || 15;
            return (g - 1) * 5;
        };

        const tiers = {};
        for (let g = 2; g <= maxOcc; g++) {
            tiers[g] = { value: defaultPct(g), unit: '%', enabled: true };
        }
        return {
            baseOccupancy: 1,
            mode: 'custom',
            tiers,
            dirty: false
        };
    };

    const computeGuestPrice = (basePrice, rule, guestCount) => {
        if (guestCount <= rule.baseOccupancy) return basePrice;
        const tier = rule.tiers?.[guestCount];
        if (!tier || !tier.enabled) return null;
        if (tier.unit === '₹') {
            return basePrice + (Number(tier.value) || 0);
        }
        return basePrice * (1 + (Number(tier.value) || 0) / 100);
    };

    const getDayRoomPlanState = (room, plan, dateKey, calDates, bookings) => {
        const roomKey = getRoomIdKey(room);
        const cfg = calDates?.[dateKey] || {};
        const totalUnits = getRoomTotalUnits(room);
        const roomBaseDefault = getRoomBasePrice(room, ctx.getDefaultRoomBasePrice?.() || 795);
        const dayObj = parseDateKey(dateKey);
        const dayStartMs = dayObj ? dayObj.getTime() : 0;
        const dayEndMs = dayObj ? addDays(dayObj, 1).getTime() : 0;

        const dayClosed = cfg.isOpen === false;
        const roomClosed = dayClosed || cfg.closedRooms?.[roomKey] === true;
        const planClosed = roomClosed
            || cfg.closedRatePlans?.[roomKey]?.[plan?.id] === true
            || cfg.closedRatePlans?.ALL?.[plan?.id] === true;

        const roomsLimitRaw = cfg.roomsToSellByRoom?.[roomKey] ?? cfg.roomsToSell;
        const hasRoomsLimit = roomsLimitRaw !== undefined && roomsLimitRaw !== null && roomsLimitRaw !== '';
        const configuredLimit = hasRoomsLimit ? Math.max(0, Number(roomsLimitRaw)) : totalUnits;
        const netBooked = getRoomsBookedForDay(room, bookings, dayStartMs, dayEndMs);
        const roomsToSell = Math.max(0, configuredLimit - netBooked);

        let status = 'bookable';
        let statusLabel = 'Bookable';
        if (roomClosed) {
            status = 'noinv';
            statusLabel = cfg.isOpen === false ? 'No inventory' : 'Closed';
        } else if (roomsToSell <= 0 && netBooked > 0) {
            status = 'soldout';
            statusLabel = 'Sold out';
        } else if (roomsToSell <= 0) {
            status = 'noinv';
            statusLabel = 'No inventory';
        }

        const stdBasePrice = Number(cfg.ratePlanPricesByRoom?.[roomKey]?.['standard'])
            || Number(cfg.ratePlanPrices?.['Standard Rate'])
            || Number(cfg.ratePlanPrices?.['Standard rate'])
            || Number(cfg.basePrice)
            || roomBaseDefault;

        let planPrice = stdBasePrice;
        if (plan && !plan.isDefault) {
            const explicitByRoom = Number(cfg.ratePlanPricesByRoom?.[roomKey]?.[plan.id]);
            const explicitLegacy = Number(cfg.ratePlanPrices?.[plan.name]);
            if (Number.isFinite(explicitByRoom) && explicitByRoom > 0) {
                planPrice = explicitByRoom;
            } else if (Number.isFinite(explicitLegacy) && explicitLegacy > 0 && plan.priceMode !== 'derived') {
                planPrice = explicitLegacy;
            } else if (plan.discountPct > 0) {
                planPrice = Math.round(stdBasePrice * (1 - plan.discountPct / 100) * 100) / 100;
            }
        }

        const minStay = cfg.minStayByPlan?.[plan?.id]
            ?? cfg.minStay
            ?? (plan?.minNights > 1 ? plan.minNights : '');
        const minAdv = cfg.minAdvanceByPlan?.[plan?.id]
            ?? (plan?.minAdvanceDays > 0 ? plan.minAdvanceDays : '');

        return {
            cfg,
            status,
            statusLabel,
            roomClosed,
            planClosed,
            roomsToSell,
            netBooked,
            configuredLimit,
            totalUnits,
            stdBasePrice,
            planPrice,
            minStay,
            minAdv
        };
    };

    // ---------------- CALENDAR VIEW SWITCHER ----------------
    const setCalendarView = (view = 'list') => {
        state.calendarView = ['list', 'monthly', 'yearly'].includes(view) ? view : 'list';
        const sel = document.getElementById('ra-calendar-view-select');
        if (sel && sel.value !== state.calendarView) sel.value = state.calendarView;

        document.getElementById('cal-list-workspace')?.classList.toggle('hidden', state.calendarView !== 'list');
        document.getElementById('cal-monthly-workspace')?.classList.toggle('hidden', state.calendarView !== 'monthly');
        document.getElementById('cal-yearly-workspace')?.classList.toggle('hidden', state.calendarView !== 'yearly');

        document.getElementById('ra-list-controls')?.classList.toggle('hidden', state.calendarView !== 'list');
        document.getElementById('ra-monthly-controls')?.classList.toggle('hidden', state.calendarView !== 'monthly');
        document.getElementById('ra-yearly-controls')?.classList.toggle('hidden', state.calendarView !== 'yearly');
        document.getElementById('ra-manage-cal-btn')?.classList.toggle('hidden', state.calendarView !== 'monthly');

        if (state.calendarView === 'list') {
            renderListView();
        } else if (state.calendarView === 'monthly') {
            ctx.renderMonthlyCalendar?.();
        } else {
            renderYearlyView();
        }
    };

    // ---------------- CALENDAR: LIST VIEW ----------------
    const buildStatusMergedSegments = (statuses) => {
        const segs = [];
        for (let i = 0; i < statuses.length; i++) {
            const cur = statuses[i];
            if (segs.length > 0 && segs[segs.length - 1].status === cur.status) {
                segs[segs.length - 1].span++;
            } else {
                segs.push({ status: cur.status, label: cur.label, span: 1 });
            }
        }
        return segs;
    };

    const renderListView = () => {
        const container = document.getElementById('ra-list-container');
        if (!container) return;

        const rooms = getRooms();
        const plans = getRatePlans().filter(p => p.isActive !== false);
        const calDates = getCalendarDates();
        const bookings = getBookings();

        const startDate = state.listStartDate;
        const endDate = addDays(startDate, state.listDays - 1);
        const rangeLabel = document.getElementById('ra-list-range-label');
        if (rangeLabel) {
            rangeLabel.textContent = `${MONTH_SHORT[startDate.getMonth()]} ${startDate.getDate()}, ${startDate.getFullYear()} – ${MONTH_SHORT[endDate.getMonth()]} ${endDate.getDate()}, ${endDate.getFullYear()}`;
        }
        const startInput = document.getElementById('ra-list-start-input');
        if (startInput) startInput.value = formatDateKey(startDate);
        const daysInput = document.getElementById('ra-list-days-input');
        if (daysInput) daysInput.value = String(state.listDays);

        const ppgChk = document.getElementById('ra-toggle-ppg');
        if (ppgChk) ppgChk.checked = state.showPpg;
        const resChk = document.getElementById('ra-toggle-restrictions');
        if (resChk) resChk.checked = state.showRestrictions;

        const days = [];
        for (let i = 0; i < state.listDays; i++) {
            const d = addDays(startDate, i);
            days.push({
                date: d,
                key: formatDateKey(d),
                dayName: DAY_SHORT[d.getDay()],
                dayNum: String(d.getDate()).padStart(2, '0'),
                monthLabel: `${MONTH_SHORT[d.getMonth()]} ${d.getFullYear()}`,
                monthKey: `${d.getFullYear()}-${d.getMonth()}`,
                isWeekend: d.getDay() === 0 || d.getDay() === 6
            });
        }

        // Group months for header row
        const monthGroups = [];
        for (const d of days) {
            if (monthGroups.length > 0 && monthGroups[monthGroups.length - 1].key === d.monthKey) {
                monthGroups[monthGroups.length - 1].span++;
            } else {
                monthGroups.push({ key: d.monthKey, label: d.monthLabel, span: 1 });
            }
        }

        if (rooms.length === 0) {
            container.innerHTML = `
                <div class="ra-empty-state">
                    <strong>No rooms configured yet</strong>
                    <p>Add your rooms inside <em>Property Detail → Room Setup</em> to manage calendar availability, rate plans, and guest pricing.</p>
                </div>`;
            return;
        }

        const headerColsHtml = monthGroups.map(g => `<th colspan="${g.span}" class="ra-month-group-th">${escapeHtml(g.label)}</th>`).join('');
        const dayColsHtml = days.map(d => `
            <th class="ra-day-th ${d.isWeekend ? 'is-weekend' : ''}">
                <span class="ra-day-dow">${d.dayName}</span>
                <span class="ra-day-num">${d.dayNum}</span>
            </th>`).join('');

        const roomCardsHtml = rooms.map((room, rIdx) => {
            const roomKey = getRoomIdKey(room, rIdx);
            const roomName = getRoomDisplayName(room, rIdx);
            const maxOcc = getRoomMaxOccupancy(room);

            const daySnapshots = days.map(d => getDayRoomPlanState(room, plans[0], d.key, calDates, bookings));
            const statusSegs = buildStatusMergedSegments(daySnapshots.map(s => ({ status: s.status, label: s.statusLabel })));

            const statusRowCells = statusSegs.map(seg => `
                <td colspan="${seg.span}" class="ra-status-td">
                    <div class="ra-status-pill is-${seg.status}">${escapeHtml(seg.label)}</div>
                </td>`).join('');

            const sellRowCells = days.map((d, i) => {
                const s = daySnapshots[i];
                const isRed = s.status === 'noinv' || s.status === 'soldout';
                const valDisplay = s.roomClosed || s.roomsToSell <= 0 ? '' : String(s.roomsToSell);
                return `
                    <td class="ra-val-td ra-editable-cell ${isRed ? 'is-red-tint' : ''} ${d.isWeekend ? 'is-weekend-col' : ''}"
                        title="Click to edit rooms to sell on ${d.key}"
                        onclick="raInlineEditRooms('${escapeHtml(roomKey)}', '${d.key}', ${s.configuredLimit}, this)">
                        ${valDisplay}
                    </td>`;
            }).join('');

            const bookedRowCells = days.map((d, i) => {
                const s = daySnapshots[i];
                const isRed = s.status === 'noinv' || s.status === 'soldout';
                return `
                    <td class="ra-val-td ${isRed ? 'is-red-tint' : ''} ${d.isWeekend ? 'is-weekend-col' : ''}">
                        ${s.netBooked > 0 ? `<span class="ra-net-booked-pill">${s.netBooked}</span>` : ''}
                    </td>`;
            }).join('');

            const ratePlansHtml = plans.map(plan => {
                const collapseKey = `${roomKey}::${plan.id}`;
                const isCollapsed = state.collapsedPlans.has(collapseKey);
                const rule = getGuestPricingRule(room, plan);

                const basePriceRowCells = days.map((d, i) => {
                    const snap = getDayRoomPlanState(room, plan, d.key, calDates, bookings);
                    const isRed = snap.status === 'noinv' || snap.status === 'soldout' || snap.planClosed;
                    return `
                        <td class="ra-price-td ra-editable-cell ${isRed ? 'is-red-tint' : ''} ${d.isWeekend ? 'is-weekend-col' : ''}"
                            title="Click to edit ${escapeHtml(plan.name)} price on ${d.key}"
                            onclick="raInlineEditPrice('${escapeHtml(roomKey)}', '${escapeHtml(plan.id)}', '${d.key}', ${snap.planPrice}, this)">
                            <span class="ra-price-sym">₹</span>
                            <span class="ra-price-val">${formatPriceNum(snap.planPrice)}</span>
                        </td>`;
                }).join('');

                let guestRowsHtml = '';
                if (state.showPpg && !isCollapsed) {
                    const occList = [];
                    for (let g = maxOcc; g > rule.baseOccupancy; g--) {
                        const tier = rule.tiers?.[g];
                        if (tier && tier.enabled) occList.push(g);
                    }
                    guestRowsHtml = occList.map(g => {
                        const cells = days.map((d, i) => {
                            const snap = getDayRoomPlanState(room, plan, d.key, calDates, bookings);
                            const isRed = snap.status === 'noinv' || snap.status === 'soldout' || snap.planClosed;
                            const p = computeGuestPrice(snap.planPrice, rule, g);
                            return `<td class="ra-occ-td ${isRed ? 'is-red-tint' : ''} ${d.isWeekend ? 'is-weekend-col' : ''}">${p !== null ? formatPriceNum(p) : '—'}</td>`;
                        }).join('');
                        return `
                            <tr class="ra-occ-row">
                                <th class="ra-sticky-col ra-occ-label">
                                    <span class="ra-guest-icon">👤</span> × ${g}
                                </th>
                                ${cells}
                            </tr>`;
                    }).join('');
                }

                let restrictionRowsHtml = '';
                if (state.showRestrictions && !isCollapsed) {
                    const minStayCells = days.map((d) => {
                        const snap = getDayRoomPlanState(room, plan, d.key, calDates, bookings);
                        const isRed = snap.status === 'noinv' || snap.status === 'soldout';
                        return `
                            <td class="ra-res-td ra-editable-cell ${d.isWeekend ? 'is-weekend-col' : ''}"
                                title="Click to set minimum stay on ${d.key}"
                                onclick="raInlineEditRestriction('${escapeHtml(roomKey)}', '${escapeHtml(plan.id)}', '${d.key}', 'minStay', '${snap.minStay}', this)">
                                ${snap.minStay ? `${snap.minStay}` : ''}
                            </td>`;
                    }).join('');

                    const minAdvCells = days.map((d) => {
                        const snap = getDayRoomPlanState(room, plan, d.key, calDates, bookings);
                        return `
                            <td class="ra-res-td ra-editable-cell ${d.isWeekend ? 'is-weekend-col' : ''}"
                                title="Click to set min advance reservation (days) on ${d.key}"
                                onclick="raInlineEditRestriction('${escapeHtml(roomKey)}', '${escapeHtml(plan.id)}', '${d.key}', 'minAdvance', '${snap.minAdv}', this)">
                                ${snap.minAdv ? `${snap.minAdv}D` : ''}
                            </td>`;
                    }).join('');

                    restrictionRowsHtml = `
                        <tr class="ra-res-row">
                            <th class="ra-sticky-col ra-res-label">
                                Minimum length of stay <span class="ra-help-dot" title="Minimum nights required to book">?</span>
                            </th>
                            ${minStayCells}
                        </tr>
                        <tr class="ra-res-row">
                            <th class="ra-sticky-col ra-res-label">
                                <div>Min. advance reservation <span class="ra-help-dot" title="Minimum days before check-in">?</span></div>
                                ${!plan.isDefault ? `<button type="button" class="ra-mini-link" onclick="openRaBulkEdit('${escapeHtml(roomKey)}', '${escapeHtml(plan.id)}')">Create dynamic restriction</button>` : ''}
                            </th>
                            ${minAdvCells}
                        </tr>`;
                }

                return `
                    <tr class="ra-plan-head-row">
                        <th class="ra-sticky-col ra-plan-label">
                            <button type="button" class="ra-plan-toggle" onclick="raTogglePlanCollapse('${escapeHtml(collapseKey)}')">
                                <span class="ra-chevron ${isCollapsed ? 'is-collapsed' : ''}">^</span>
                                <span class="ra-plan-name">${escapeHtml(plan.name)}</span>
                            </button>
                            <div class="ra-plan-sub">
                                <span class="ra-guest-icon">👤</span> × ${rule.baseOccupancy}
                                <button type="button" class="ra-mini-link" onclick="openRaBulkEdit('${escapeHtml(roomKey)}', '${escapeHtml(plan.id)}')">Edit</button>
                            </div>
                        </th>
                        ${basePriceRowCells}
                    </tr>
                    ${guestRowsHtml}
                    ${restrictionRowsHtml}
                `;
            }).join('');

            return `
                <div class="ra-room-card">
                    <div class="ra-room-card-head">
                        <div class="ra-room-title">
                            <strong>${escapeHtml(roomName)}</strong>
                            <span>(Room ID: ${escapeHtml(roomKey)})</span>
                        </div>
                        <button type="button" class="ra-blue-primary-btn ra-btn-sm" onclick="openRaBulkEdit('${escapeHtml(roomKey)}', '')">Bulk edit</button>
                    </div>
                    <div class="ra-matrix-scroll">
                        <table class="ra-matrix-table">
                            <tbody>
                                <tr class="ra-row-status">
                                    <th class="ra-sticky-col ra-label-col">Room status</th>
                                    ${statusRowCells}
                                </tr>
                                <tr class="ra-row-sell">
                                    <th class="ra-sticky-col ra-label-col">
                                        <div>Rooms to Sell</div>
                                        <button type="button" class="ra-mini-link" onclick="openRaBulkEdit('${escapeHtml(roomKey)}', '')">Bulk edit</button>
                                    </th>
                                    ${sellRowCells}
                                </tr>
                                <tr class="ra-row-booked">
                                    <th class="ra-sticky-col ra-label-col">Net Booked</th>
                                    ${bookedRowCells}
                                </tr>
                                ${ratePlansHtml}
                            </tbody>
                        </table>
                    </div>
                </div>`;
        }).join('');

        container.innerHTML = `
            <div class="ra-timeline-header-wrap">
                <div class="ra-matrix-scroll" id="ra-header-scroll">
                    <table class="ra-matrix-table ra-header-table">
                        <thead>
                            <tr>
                                <th class="ra-sticky-col ra-corner-th" rowspan="2"></th>
                                ${headerColsHtml}
                            </tr>
                            <tr>
                                ${dayColsHtml}
                            </tr>
                        </thead>
                    </table>
                </div>
            </div>
            <div class="ra-room-cards-stack">
                ${roomCardsHtml}
            </div>`;

        // Sync horizontal scroll between date header and every room matrix
        const scrollers = container.querySelectorAll('.ra-matrix-scroll');
        let syncing = false;
        scrollers.forEach(s => {
            s.addEventListener('scroll', () => {
                if (syncing) return;
                syncing = true;
                const left = s.scrollLeft;
                scrollers.forEach(other => {
                    if (other !== s) other.scrollLeft = left;
                });
                requestAnimationFrame(() => { syncing = false; });
            }, { passive: true });
        });
    };

    // Inline editing helpers for List View
    const saveDatePatch = async (dateKey, updater, successMsg) => {
        const hotelId = ctx.getHotelId?.();
        const db = ctx.getDb?.();
        if (!hotelId || !db) return;
        const existing = getCalendarDates()?.[dateKey] || {};
        const nextCfg = updater({ ...existing });
        try {
            await db.ref(`hotels/${hotelId}/property_config/calendarDates/${dateKey}`).set(nextCfg);
            if (successMsg) showToast(successMsg);
        } catch (err) {
            showToast(`Save failed: ${err.message}`, true);
        }
    };

    const inlineEditRooms = (roomKey, dateKey, currentLimit, td) => {
        if (!td || td.querySelector('input')) return;
        const input = document.createElement('input');
        input.type = 'number';
        input.min = '0';
        input.max = '99';
        input.value = String(currentLimit);
        input.className = 'ra-inline-input';
        td.innerHTML = '';
        td.appendChild(input);
        input.focus();
        input.select();

        let saved = false;
        const commit = async () => {
            if (saved) return;
            saved = true;
            const val = Math.max(0, Math.round(Number(input.value) || 0));
            await saveDatePatch(dateKey, (existing) => {
                const roomsToSellByRoom = { ...(existing.roomsToSellByRoom || {}) };
                roomsToSellByRoom[roomKey] = val;
                const closedRooms = { ...(existing.closedRooms || {}) };
                if (val === 0) closedRooms[roomKey] = true;
                else delete closedRooms[roomKey];
                return {
                    ...existing,
                    roomsToSell: val,
                    roomsToSellByRoom,
                    closedRooms,
                    isOpen: val > 0 ? true : existing.isOpen
                };
            }, `Rooms to sell updated to ${val} for ${dateKey}`);
            renderListView();
        };

        input.addEventListener('blur', commit);
        input.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') { e.preventDefault(); input.blur(); }
            if (e.key === 'Escape') { saved = true; renderListView(); }
        });
    };

    const inlineEditPrice = (roomKey, planId, dateKey, currentPrice, td) => {
        if (!td || td.querySelector('input')) return;
        const input = document.createElement('input');
        input.type = 'number';
        input.min = '0';
        input.step = '1';
        input.value = String(formatPriceNum(currentPrice));
        input.className = 'ra-inline-input';
        td.innerHTML = '';
        td.appendChild(input);
        input.focus();
        input.select();

        const plan = getRatePlans().find(p => p.id === planId);
        let saved = false;
        const commit = async () => {
            if (saved) return;
            saved = true;
            const val = Math.max(0, Number(input.value) || 0);
            if (val <= 0) { renderListView(); return; }
            await saveDatePatch(dateKey, (existing) => {
                const byRoom = { ...(existing.ratePlanPricesByRoom || {}) };
                byRoom[roomKey] = { ...(byRoom[roomKey] || {}), [planId]: val };
                const legacyPrices = { ...(existing.ratePlanPrices || {}) };
                if (plan?.name) legacyPrices[plan.name] = val;
                if (plan?.isDefault) {
                    legacyPrices['Standard Rate'] = val;
                    legacyPrices['Standard rate'] = val;
                }
                return {
                    ...existing,
                    basePrice: plan?.isDefault ? val : (existing.basePrice || val),
                    ratePlanPrices: legacyPrices,
                    ratePlanPricesByRoom: byRoom
                };
            }, `Updated price to ₹${formatPriceNum(val)} on ${dateKey}`);
            renderListView();
        };

        input.addEventListener('blur', commit);
        input.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') { e.preventDefault(); input.blur(); }
            if (e.key === 'Escape') { saved = true; renderListView(); }
        });
    };

    const inlineEditRestriction = (roomKey, planId, dateKey, field, currentVal, td) => {
        if (!td || td.querySelector('input')) return;
        const input = document.createElement('input');
        input.type = 'number';
        input.min = field === 'minStay' ? '1' : '0';
        input.max = '365';
        input.value = String(currentVal || '');
        input.className = 'ra-inline-input';
        td.innerHTML = '';
        td.appendChild(input);
        input.focus();
        input.select();

        let saved = false;
        const commit = async () => {
            if (saved) return;
            saved = true;
            const raw = input.value.trim();
            const val = raw === '' ? null : Math.max(0, Math.round(Number(raw) || 0));
            await saveDatePatch(dateKey, (existing) => {
                if (field === 'minStay') {
                    const map = { ...(existing.minStayByPlan || {}) };
                    if (val === null) delete map[planId];
                    else map[planId] = Math.max(1, val);
                    return { ...existing, minStayByPlan: map };
                }
                const map = { ...(existing.minAdvanceByPlan || {}) };
                if (val === null) delete map[planId];
                else map[planId] = val;
                return { ...existing, minAdvanceByPlan: map };
            }, `Updated restriction on ${dateKey}`);
            renderListView();
        };

        input.addEventListener('blur', commit);
        input.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') { e.preventDefault(); input.blur(); }
            if (e.key === 'Escape') { saved = true; renderListView(); }
        });
    };

    // ---------------- CALENDAR: YEARLY VIEW ----------------
    const renderYearlyView = () => {
        const grid = document.getElementById('ra-yearly-grid');
        if (!grid) return;

        const rooms = getRooms();
        const plans = getRatePlans();
        const calDates = getCalendarDates();
        const bookings = getBookings();
        const primaryRoom = rooms[0] || null;
        const primaryPlan = plans[0] || DEFAULT_RATE_PLANS[0];

        const yearSel = document.getElementById('ra-year-select');
        if (yearSel) yearSel.value = state.yearlyMode;

        document.querySelectorAll('[data-yearly-filter]').forEach(btn => {
            btn.classList.toggle('active', btn.dataset.yearlyFilter === state.yearlyFilter);
        });

        const now = new Date();
        let startYear = now.getFullYear();
        let startMonth = now.getMonth();
        if (state.yearlyMode !== 'next12') {
            startYear = Number(state.yearlyMode) || now.getFullYear();
            startMonth = 0;
        }

        const todayKey = formatDateKey(now);
        const cards = [];

        for (let mOff = 0; mOff < 12; mOff++) {
            const first = new Date(startYear, startMonth + mOff, 1);
            const y = first.getFullYear();
            const m = first.getMonth();
            const daysInMonth = new Date(y, m + 1, 0).getDate();
            const firstDow = first.getDay();

            const cells = [];
            for (let b = 0; b < firstDow; b++) {
                cells.push(`<div class="ra-ym-day is-empty"></div>`);
            }
            for (let dNum = 1; dNum <= daysInMonth; dNum++) {
                const key = formatDateKey(new Date(y, m, dNum));
                const isPast = key < todayKey;
                let cls = 'is-neutral';
                let title = `${MONTH_SHORT[m]} ${dNum}, ${y}`;

                if (!isPast && primaryRoom) {
                    const snap = getDayRoomPlanState(primaryRoom, primaryPlan, key, calDates, bookings);
                    const stateTag = snap.status === 'bookable' ? 'bookable' : (snap.status === 'soldout' ? 'soldout' : 'closed');
                    if (state.yearlyFilter === 'all' || state.yearlyFilter === stateTag) {
                        cls = `is-${stateTag}`;
                    } else {
                        cls = 'is-muted';
                    }
                    title = `${MONTH_SHORT[m]} ${dNum}, ${y} — ${snap.statusLabel} · ${snap.roomsToSell} left · ₹${formatPriceNum(snap.planPrice)}`;
                } else if (isPast) {
                    cls = 'is-past';
                }

                cells.push(`
                    <button type="button" class="ra-ym-day ${cls}" title="${escapeHtml(title)}"
                        onclick="raJumpToMonthlyDate('${key}')">
                        ${dNum}
                    </button>`);
            }

            cards.push(`
                <div class="ra-ym-card">
                    <div class="ra-ym-title">${MONTH_LONG[m]} ${y}</div>
                    <div class="ra-ym-weekdays">
                        <span>Sun</span><span>Mon</span><span>Tue</span><span>Wed</span><span>Thu</span><span>Fri</span><span>Sat</span>
                    </div>
                    <div class="ra-ym-grid">${cells.join('')}</div>
                </div>`);
        }

        grid.innerHTML = cards.join('');
    };

    // ---------------- OPEN / CLOSE ROOMS ----------------
    const renderOpenCloseRooms = () => {
        const fromEl = document.getElementById('ocr-from-date');
        const toEl = document.getElementById('ocr-to-date');
        if (fromEl && !fromEl.value) fromEl.value = formatDateKey(new Date());
        if (toEl && !toEl.value) toEl.value = formatDateKey(addDays(new Date(), 30));

        const container = document.getElementById('ocr-rooms-selection');
        if (!container) return;

        const rooms = getRooms();
        const plans = getRatePlans().filter(p => p.isActive !== false);

        if (rooms.length === 0) {
            container.innerHTML = `<p class="ra-muted-note">No rooms found yet. Add rooms in Property Detail first.</p>`;
            return;
        }

        container.innerHTML = rooms.map((room, idx) => {
            const roomKey = getRoomIdKey(room, idx);
            const roomName = getRoomDisplayName(room, idx);
            const showPlans = state.ocrExpandedRooms.has(roomKey);
            const planChecks = plans.map(p => `
                <label class="ra-ocr-plan-check">
                    <input type="checkbox" class="ocr-plan-cb" data-room="${escapeHtml(roomKey)}" value="${escapeHtml(p.id)}">
                    <span>${escapeHtml(p.name)}</span>
                </label>`).join('');

            return `
                <div class="ra-ocr-room-item">
                    <div class="ra-ocr-room-name">${escapeHtml(roomName)}</div>
                    <div class="ra-ocr-room-choices">
                        <label>
                            <input type="checkbox" class="ocr-entire-cb" data-room="${escapeHtml(roomKey)}"
                                onchange="raOcrToggleScope('${escapeHtml(roomKey)}', 'entire', this.checked)">
                            <span>Entire room</span>
                        </label>
                        <label>
                            <input type="checkbox" class="ocr-specific-cb" data-room="${escapeHtml(roomKey)}" ${showPlans ? 'checked' : ''}
                                onchange="raOcrToggleScope('${escapeHtml(roomKey)}', 'specific', this.checked)">
                            <span>Specific rate plans</span>
                        </label>
                    </div>
                    <div id="ocr-plans-${escapeHtml(roomKey)}" class="ra-ocr-plans-sub ${showPlans ? '' : 'hidden'}">
                        ${planChecks}
                    </div>
                </div>`;
        }).join('');
    };

    const saveOpenCloseRooms = async () => {
        const statusEl = document.getElementById('ocr-save-status');
        const fromStr = document.getElementById('ocr-from-date')?.value;
        const toStr = document.getElementById('ocr-to-date')?.value;
        const startDate = parseDateKey(fromStr);
        const endDate = parseDateKey(toStr);

        if (!startDate || !endDate || endDate < startDate) {
            if (statusEl) statusEl.textContent = 'Please select a valid From and To date range.';
            return;
        }

        const weekdays = new Set(
            [...document.querySelectorAll('#ocr-weekdays-row input:checked')].map(el => Number(el.value))
        );
        if (weekdays.size === 0) {
            if (statusEl) statusEl.textContent = 'Select at least one day of the week.';
            return;
        }

        const targetRadio = document.querySelector('input[name="ocr-target-status"]:checked');
        if (!targetRadio) {
            if (statusEl) statusEl.textContent = 'Choose Open or Closed before saving.';
            return;
        }
        const setOpen = targetRadio.value === 'open';

        const entireRooms = [...document.querySelectorAll('.ocr-entire-cb:checked')].map(el => el.dataset.room);
        const specificPlans = {};
        document.querySelectorAll('.ocr-plan-cb:checked').forEach(el => {
            const rKey = el.dataset.room;
            if (!specificPlans[rKey]) specificPlans[rKey] = [];
            specificPlans[rKey].push(el.value);
        });

        if (entireRooms.length === 0 && Object.keys(specificPlans).length === 0) {
            if (statusEl) statusEl.textContent = 'Select at least one room or specific rate plan.';
            return;
        }

        const hotelId = ctx.getHotelId?.();
        const db = ctx.getDb?.();
        if (!hotelId || !db) return;

        const allRooms = getRooms();
        const allRoomKeys = allRooms.map((r, i) => getRoomIdKey(r, i));
        const calDates = getCalendarDates();
        const patch = {};
        const iter = new Date(startDate.getTime());
        let updatedCount = 0;

        while (iter.getTime() <= endDate.getTime() && updatedCount < 366) {
            if (weekdays.has(iter.getDay())) {
                const key = formatDateKey(iter);
                const existing = calDates?.[key] || {};
                const closedRooms = { ...(existing.closedRooms || {}) };
                const closedRatePlans = { ...(existing.closedRatePlans || {}) };

                entireRooms.forEach(rKey => {
                    if (setOpen) delete closedRooms[rKey];
                    else closedRooms[rKey] = true;
                });

                Object.entries(specificPlans).forEach(([rKey, pIds]) => {
                    const map = { ...(closedRatePlans[rKey] || {}) };
                    pIds.forEach(pid => {
                        if (setOpen) delete map[pid];
                        else map[pid] = true;
                    });
                    if (Object.keys(map).length > 0) closedRatePlans[rKey] = map;
                    else delete closedRatePlans[rKey];
                });

                const everyRoomClosed = allRoomKeys.length > 0 && allRoomKeys.every(rk => closedRooms[rk] === true);
                patch[`hotels/${hotelId}/property_config/calendarDates/${key}`] = {
                    ...existing,
                    isOpen: !everyRoomClosed,
                    closedRooms,
                    closedRatePlans
                };
                updatedCount++;
            }
            iter.setDate(iter.getDate() + 1);
        }

        if (updatedCount === 0) {
            if (statusEl) statusEl.textContent = 'No dates matched your selected weekdays.';
            return;
        }

        const btn = document.getElementById('ocr-save-btn');
        if (btn) btn.disabled = true;
        if (statusEl) statusEl.textContent = 'Saving changes…';

        try {
            await db.ref().update(patch);
            if (statusEl) statusEl.textContent = `Saved! ${updatedCount} date(s) set to ${setOpen ? 'Open' : 'Closed'}.`;
            showToast(`Updated ${updatedCount} date(s) to ${setOpen ? 'Open' : 'Closed'}.`);
        } catch (err) {
            if (statusEl) statusEl.textContent = `Save failed: ${err.message}`;
            showToast(`Failed: ${err.message}`, true);
        } finally {
            if (btn) btn.disabled = false;
        }
    };

    // ---------------- RATE PLANS ----------------
    const computeRatePlanStats = (plan, periodDays) => {
        const bookings = getBookings();
        const cutoffMs = Date.now() - periodDays * 86400000;
        const planNameLower = plan.name.toLowerCase();

        const matched = bookings.filter(b => {
            const bTime = normalizeBookingDateMs(b.createdAt ?? b.bookedAt ?? b.timestamp ?? b.checkInDate ?? (typeof b.checkInTime === 'number' ? b.checkInTime : null));
            if (bTime && bTime < cutoffMs) return false;
            const bp = String(b.ratePlan || b.ratePlanName || b.planName || '').toLowerCase();
            if (!bp) return plan.isDefault;
            return bp === planNameLower || bp.includes(plan.id.replace('_', ' ')) || (plan.isDefault && bp.includes('standard'));
        });

        if (matched.length === 0) {
            return { cancelRate: 'Not enough data', netRevenue: 'Not enough data' };
        }
        const cancelled = matched.filter(b => {
            const st = String(b.status || '').toUpperCase();
            return st === 'CANCELLED' || st === 'CANCELED';
        }).length;
        const activeRevenue = matched
            .filter(b => {
                const st = String(b.status || '').toUpperCase();
                return st !== 'CANCELLED' && st !== 'CANCELED';
            })
            .reduce((sum, b) => sum + (Number(b.totalAmount ?? b.grandTotal ?? b.price ?? 0) || 0), 0);

        const pct = Math.round((cancelled / matched.length) * 100);
        return {
            cancelRate: `${pct}%`,
            netRevenue: formatCurrencyINR(activeRevenue)
        };
    };

    const renderRatePlans = () => {
        const wrap = document.getElementById('ra-rp-table-wrap');
        if (!wrap) return;

        const plans = getRatePlans();
        const rooms = getRooms();
        const defaultRoomNames = rooms.length > 0 ? rooms.map((r, i) => getRoomDisplayName(r, i)) : ['All room types'];

        document.querySelectorAll('[data-rp-period]').forEach(btn => {
            btn.classList.toggle('active', Number(btn.dataset.rpPeriod) === state.rpPeriodDays);
        });

        const rowsHtml = plans.map((plan, idx) => {
            const isExpanded = state.expandedRatePlans.has(plan.id);
            const stats = computeRatePlanStats(plan, state.rpPeriodDays);
            const priceLabel = plan.priceMode === 'calendar' || plan.isDefault
                ? `Managed by your <strong>Calendar</strong>`
                : `${plan.discountPct}% cheaper than <strong>Standard rate</strong>`;
            const minStayLabel = plan.minNights > 1 ? `${plan.minNights} nights minimum` : 'No minimum length of stay';
            const bookableLabel = plan.minAdvanceDays > 0
                ? `${plan.minAdvanceDays} days or more before check-in`
                : 'Any time';
            const roomList = Array.isArray(plan.roomTypes) && plan.roomTypes.length > 0 ? plan.roomTypes : defaultRoomNames;

            return `
                <div class="ra-rp-item ${isExpanded ? 'is-expanded' : ''}">
                    <div class="ra-rp-row" onclick="raToggleRatePlanExpand('${escapeHtml(plan.id)}')">
                        <div class="ra-rp-col-chev">
                            <span class="ra-chevron ${isExpanded ? '' : 'is-collapsed'}">^</span>
                        </div>
                        <div class="ra-rp-col-name">
                            <strong>${escapeHtml(plan.name)}</strong>
                            <span class="ra-rp-id">ID ${escapeHtml(plan.code)}</span>
                            <span class="ra-rp-badge">${escapeHtml(plan.badge)}</span>
                        </div>
                        <div class="ra-rp-col-cancel">${escapeHtml(plan.cancellationPolicy)}</div>
                        <div class="ra-rp-col-price">${priceLabel}</div>
                        <div class="ra-rp-col-stat">${escapeHtml(stats.cancelRate)}</div>
                        <div class="ra-rp-col-stat">${escapeHtml(stats.netRevenue)}</div>
                    </div>
                    ${isExpanded ? `
                    <div class="ra-rp-detail">
                        <div class="ra-rp-detail-grid">
                            <div>
                                <div class="ra-rp-detail-label">Room types</div>
                                <ul class="ra-rp-room-ul">${roomList.map(rn => `<li>${escapeHtml(rn)}</li>`).join('')}</ul>
                            </div>
                            <div>
                                <div class="ra-rp-detail-label">Meal plan</div>
                                <div>${escapeHtml(plan.mealPlan)}</div>
                            </div>
                            <div>
                                <div class="ra-rp-detail-label">Value adds</div>
                                <div>${escapeHtml(plan.valueAdds)}</div>
                            </div>
                            <div>
                                <div class="ra-rp-detail-label">Minimum stay</div>
                                <div>${escapeHtml(minStayLabel)}</div>
                            </div>
                            <div>
                                <div class="ra-rp-detail-label">Bookable</div>
                                <div>${escapeHtml(bookableLabel)}</div>
                            </div>
                        </div>
                        <div class="ra-rp-detail-actions">
                            <button type="button" class="ra-outline-blue-btn" onclick="openRaRatePlanModal(${idx})">Edit</button>
                            <button type="button" class="ra-red-danger-btn" onclick="raDeleteRatePlan(${idx})">Delete</button>
                        </div>
                    </div>` : ''}
                </div>`;
        }).join('');

        wrap.innerHTML = `
            <div class="ra-rp-head-row">
                <div class="ra-rp-col-chev"></div>
                <div class="ra-rp-col-name">Rate plan name</div>
                <div class="ra-rp-col-cancel">Cancellation policy</div>
                <div class="ra-rp-col-price">Price</div>
                <div class="ra-rp-col-stat">Cancellation rate</div>
                <div class="ra-rp-col-stat">Net revenue</div>
            </div>
            ${rowsHtml}`;
    };

    const RATE_PLAN_TEMPLATES = {
        flexible: {
            title: 'Add Flexible rate plan',
            name: 'Flexible rate',
            cancellationPolicy: 'Flexible - 5 days',
            badge: 'Flexible',
            priceMode: 'calendar',
            discountPct: 0,
            mealPlan: 'No meals',
            valueAdds: 'No value adds',
            minNights: 1,
            minAdvanceDays: 0
        },
        firm: {
            title: 'Add Firm rate plan',
            name: 'Firm rate (14 days)',
            cancellationPolicy: 'Flexible - 14 days',
            badge: 'Firm',
            priceMode: 'derived',
            discountPct: 5,
            mealPlan: 'No meals',
            valueAdds: 'No value adds',
            minNights: 1,
            minAdvanceDays: 0
        },
        non_refundable: {
            title: 'Add Non-refundable rate plan',
            name: 'Non-refundable rate',
            cancellationPolicy: 'Non-refundable',
            badge: 'Non-refundable',
            priceMode: 'derived',
            discountPct: 10,
            mealPlan: 'No meals',
            valueAdds: 'No value adds',
            minNights: 1,
            minAdvanceDays: 0
        },
        weekly: {
            title: 'Add Weekly rate plan',
            name: 'Weekly rate plan (7+ nights)',
            cancellationPolicy: 'Flexible - 5 days',
            badge: 'Weekly stay',
            priceMode: 'derived',
            discountPct: 15,
            mealPlan: 'No meals',
            valueAdds: 'No value adds',
            minNights: 7,
            minAdvanceDays: 0
        },
        monthly: {
            title: 'Add Monthly rate plan',
            name: 'Monthly rate plan (28+ nights)',
            cancellationPolicy: 'Flexible - 7 days',
            badge: 'Monthly stay',
            priceMode: 'derived',
            discountPct: 25,
            mealPlan: 'No meals',
            valueAdds: 'No value adds',
            minNights: 28,
            minAdvanceDays: 0
        },
        early_booker: {
            title: 'Add Early booker rate plan',
            name: 'Early booker rate plan (15+ days)',
            cancellationPolicy: 'Flexible - 5 days',
            badge: 'Early booker',
            priceMode: 'derived',
            discountPct: 10,
            mealPlan: 'No meals',
            valueAdds: 'No value adds',
            minNights: 1,
            minAdvanceDays: 15
        },
        custom: {
            title: 'Create custom rate plan',
            name: '',
            cancellationPolicy: 'Flexible - 5 days',
            badge: 'Custom',
            priceMode: 'derived',
            discountPct: 10,
            mealPlan: 'No meals',
            valueAdds: 'No value adds',
            minNights: 1,
            minAdvanceDays: 0
        }
    };

    // Draft state for full-page Edit a rate plan view (matching Booking.com layout)
    let rpDraft = null;
    let rpEditIdx = -1;
    let rpEditReturnTo = 'list'; // 'list' | 'add'
    let rpActiveEditField = null; // 'policy' | 'meals' | 'valueAdds' | 'minStay' | 'bookable' | 'price' | 'rooms' | 'name' | null

    const showAddRatePlanView = () => {
        rpActiveEditField = null;
        document.getElementById('ra-rp-list-view')?.classList.add('hidden');
        document.getElementById('ra-rp-edit-view')?.classList.add('hidden');
        document.getElementById('ra-rp-add-view')?.classList.remove('hidden');
    };

    const hideAddRatePlanView = () => {
        rpActiveEditField = null;
        document.getElementById('ra-rp-add-view')?.classList.add('hidden');
        document.getElementById('ra-rp-edit-view')?.classList.add('hidden');
        document.getElementById('ra-rp-list-view')?.classList.remove('hidden');
    };

    const renderRpEditView = () => {
        const container = document.getElementById('ra-rp-edit-rows');
        if (!container || !rpDraft) return;
        const rooms = getRooms();
        const allRoomNames = rooms.map((r, i) => getRoomDisplayName(r, i));
        const selectedRooms = new Set(Array.isArray(rpDraft.roomTypes) && rpDraft.roomTypes.length > 0 ? rpDraft.roomTypes : allRoomNames);

        const summaryRooms = selectedRooms.size > 0 ? [...selectedRooms].join(', ') : (allRoomNames.length > 0 ? allRoomNames.join(', ') : 'All room types');
        const summaryMinStay = rpDraft.minNights > 1 ? `${rpDraft.minNights} nights minimum` : 'No minimum length of stay';
        const summaryBookable = rpDraft.minAdvanceDays > 0 ? `${rpDraft.minAdvanceDays} days or more before check-in` : 'Any time';
        const summaryPrice = (rpDraft.isDefault || rpDraft.priceMode === 'calendar')
            ? 'Managed by your Calendar'
            : `${rpDraft.discountPct}% cheaper than Standard rate`;

        const rowHtml = (fieldKey, label, valueText, editorHtml) => {
            const isEditing = rpActiveEditField === fieldKey;
            return `
                <div class="ra-rp-edit-row ${isEditing ? 'is-editing' : ''}">
                    <div class="ra-rp-edit-label">${label}</div>
                    <div class="ra-rp-edit-val">
                        ${isEditing ? editorHtml : `<span>${escapeHtml(valueText)}</span>`}
                    </div>
                    <div class="ra-rp-edit-btn-col">
                        <button type="button" class="ra-outline-blue-btn ra-rp-row-edit-btn"
                            onclick="raToggleRpEditField('${fieldKey}')">
                            ${isEditing ? 'Done' : 'Edit'}
                        </button>
                    </div>
                </div>`;
        };

        const policyOptions = ['Flexible - 5 days', 'Flexible - 7 days', 'Flexible - 14 days', 'Flexible - 1 day', 'Non-refundable'];
        const badgeOptions = ['Flexible', 'Firm', 'Non-refundable', 'Weekly stay', 'Monthly stay', 'Early booker', 'Custom', 'Promo'];
        const mealOptions = ['No meals', 'Breakfast included', 'Half board (Breakfast & Dinner)', 'Full board (All meals)'];

        container.innerHTML = [
            rowHtml('policy', 'Policy', rpDraft.cancellationPolicy, `
                <div class="ra-rp-inline-group">
                    <select class="ra-bulk-select" onchange="raUpdateRpDraft('cancellationPolicy', this.value)">
                        ${policyOptions.map(o => `<option value="${escapeHtml(o)}" ${rpDraft.cancellationPolicy === o ? 'selected' : ''}>${escapeHtml(o)}</option>`).join('')}
                    </select>
                    <select class="ra-bulk-select" onchange="raUpdateRpDraft('badge', this.value)">
                        ${badgeOptions.map(o => `<option value="${escapeHtml(o)}" ${rpDraft.badge === o ? 'selected' : ''}>Badge: ${escapeHtml(o)}</option>`).join('')}
                    </select>
                </div>`),
            rowHtml('meals', 'Meals', rpDraft.mealPlan, `
                <select class="ra-bulk-select" style="max-width:300px;" onchange="raUpdateRpDraft('mealPlan', this.value)">
                    ${mealOptions.map(o => `<option value="${escapeHtml(o)}" ${rpDraft.mealPlan === o ? 'selected' : ''}>${escapeHtml(o)}</option>`).join('')}
                </select>`),
            rowHtml('valueAdds', 'Value adds', rpDraft.valueAdds || 'No value adds', `
                <input type="text" class="ra-bulk-date-input" style="max-width:340px;"
                    value="${escapeHtml(rpDraft.valueAdds || '')}"
                    placeholder="e.g. Free airport pickup, welcome drink"
                    oninput="raUpdateRpDraft('valueAdds', this.value)">`),
            rowHtml('minStay', 'Minimum Stay', summaryMinStay, `
                <div class="ra-rp-inline-group">
                    <input type="number" min="1" max="365" step="1" class="ra-bulk-date-input" style="max-width:120px;"
                        value="${escapeHtml(rpDraft.minNights)}"
                        oninput="raUpdateRpDraft('minNights', this.value)">
                    <span class="ra-muted-note">nights (1 = No minimum)</span>
                </div>`),
            rowHtml('bookable', 'Bookable', summaryBookable, `
                <div class="ra-rp-inline-group">
                    <input type="number" min="0" max="365" step="1" class="ra-bulk-date-input" style="max-width:120px;"
                        value="${escapeHtml(rpDraft.minAdvanceDays)}"
                        oninput="raUpdateRpDraft('minAdvanceDays', this.value)">
                    <span class="ra-muted-note">days before check-in (0 = Any time)</span>
                </div>`),
            rowHtml('price', 'Price', summaryPrice, rpDraft.isDefault ? `
                <span class="ra-muted-note">Standard rate price is always managed by your Calendar.</span>` : `
                <div class="ra-rp-inline-group">
                    <select class="ra-bulk-select" style="max-width:240px;" onchange="raUpdateRpDraft('priceMode', this.value)">
                        <option value="derived" ${rpDraft.priceMode !== 'calendar' ? 'selected' : ''}>Cheaper than Standard rate (%)</option>
                        <option value="calendar" ${rpDraft.priceMode === 'calendar' ? 'selected' : ''}>Managed by your Calendar</option>
                    </select>
                    ${rpDraft.priceMode !== 'calendar' ? `
                        <div class="ra-bulk-combo-input" style="width:110px;">
                            <input type="number" min="0" max="80" step="1" value="${escapeHtml(rpDraft.discountPct)}"
                                oninput="raUpdateRpDraft('discountPct', this.value)">
                            <span class="ra-bulk-input-suffix">%</span>
                        </div>` : ''}
                </div>`),
            rowHtml('rooms', 'Rooms', summaryRooms, allRoomNames.length > 0 ? `
                <div class="ra-ocr-weekdays">
                    ${allRoomNames.map(rn => `
                        <label><input type="checkbox" ${selectedRooms.has(rn) ? 'checked' : ''}
                            onchange="raToggleRpDraftRoom('${escapeHtml(rn)}', this.checked)"> ${escapeHtml(rn)}</label>`).join('')}
                </div>` : `<span class="ra-muted-note">Applies to all room types</span>`),
            rowHtml('name', 'Rate plan name', rpDraft.name || '—', `
                <input type="text" class="ra-bulk-date-input" style="max-width:340px;"
                    value="${escapeHtml(rpDraft.name || '')}"
                    placeholder="e.g. Early booker rate plan (15+ days)"
                    oninput="raUpdateRpDraft('name', this.value)">`)
        ].join('');
    };

    const openRatePlanModal = (editIdx = -1, preset = null) => {
        const plans = getRatePlans();
        const source = editIdx >= 0 ? plans[editIdx] : preset;
        const rooms = getRooms();
        const allRoomNames = rooms.map((r, i) => getRoomDisplayName(r, i));

        rpEditIdx = editIdx;
        rpEditReturnTo = editIdx >= 0 ? 'list' : 'add';
        rpActiveEditField = editIdx < 0 && !source?.name ? 'name' : null;
        rpDraft = {
            id: editIdx >= 0 ? source.id : `rp_${Date.now()}`,
            code: editIdx >= 0 ? source.code : stableHashCode((source?.name || 'plan') + Date.now()),
            name: source?.name || '',
            badge: source?.badge || 'Flexible',
            cancellationPolicy: source?.cancellationPolicy || 'Flexible - 5 days',
            priceMode: source?.isDefault ? 'calendar' : (source?.priceMode || 'derived'),
            discountPct: source?.isDefault ? 0 : (Number(source?.discountPct) || 0),
            mealPlan: source?.mealPlan || 'No meals',
            valueAdds: source?.valueAdds || 'No value adds',
            minNights: Math.max(1, Number(source?.minNights) || 1),
            minAdvanceDays: Math.max(0, Number(source?.minAdvanceDays) || 0),
            roomTypes: Array.isArray(source?.roomTypes) && source.roomTypes.length > 0 ? [...source.roomTypes] : allRoomNames,
            isActive: true,
            isDefault: Boolean(editIdx >= 0 && source?.isDefault === true)
        };

        const titleEl = document.getElementById('ra-rp-edit-title');
        if (titleEl) titleEl.textContent = editIdx >= 0 ? 'Edit a rate plan' : (preset?.title || 'Add a new rate plan');
        const statusEl = document.getElementById('ra-rp-modal-status');
        if (statusEl) statusEl.textContent = '';

        document.getElementById('ra-rp-list-view')?.classList.add('hidden');
        document.getElementById('ra-rp-add-view')?.classList.add('hidden');
        document.getElementById('ra-rp-edit-view')?.classList.remove('hidden');
        renderRpEditView();
    };

    const closeRatePlanEditView = () => {
        rpActiveEditField = null;
        document.getElementById('ra-rp-edit-view')?.classList.add('hidden');
        if (rpEditReturnTo === 'add') {
            document.getElementById('ra-rp-add-view')?.classList.remove('hidden');
        } else {
            document.getElementById('ra-rp-list-view')?.classList.remove('hidden');
        }
    };

    const toggleRpDiscountInput = () => {};

    const saveRatePlanModal = async () => {
        if (!rpDraft) return;
        const statusEl = document.getElementById('ra-rp-modal-status');
        const name = String(rpDraft.name || '').trim();
        if (!name) {
            rpActiveEditField = 'name';
            renderRpEditView();
            if (statusEl) statusEl.textContent = 'Please enter a rate plan name.';
            return;
        }

        const nextPlan = {
            ...rpDraft,
            name,
            valueAdds: String(rpDraft.valueAdds || '').trim() || 'No value adds',
            refundable: !String(rpDraft.cancellationPolicy || '').toLowerCase().includes('non-refundable'),
            priceMode: rpDraft.isDefault ? 'calendar' : rpDraft.priceMode,
            discountPct: rpDraft.isDefault || rpDraft.priceMode === 'calendar'
                ? 0
                : Math.max(0, Math.min(80, Number(rpDraft.discountPct) || 0)),
            minNights: Math.max(1, Math.round(Number(rpDraft.minNights) || 1)),
            minAdvanceDays: Math.max(0, Math.round(Number(rpDraft.minAdvanceDays) || 0))
        };

        const plans = getRatePlans();
        const updated = [...plans];
        if (rpEditIdx >= 0) updated[rpEditIdx] = nextPlan;
        else updated.push(nextPlan);

        const hotelId = ctx.getHotelId?.();
        const db = ctx.getDb?.();
        if (!hotelId || !db) return;

        try {
            await db.ref(`hotels/${hotelId}/property_config/ratePlans`).set(updated);
            state.expandedRatePlans.add(nextPlan.id);
            hideAddRatePlanView();
            showToast(rpEditIdx >= 0 ? 'Rate plan updated.' : 'New rate plan created.');
            renderRatePlans();
        } catch (err) {
            if (statusEl) statusEl.textContent = `Save failed: ${err.message}`;
        }
    };

    const deleteRatePlan = async (idx) => {
        const plans = getRatePlans();
        const plan = plans[idx];
        if (!plan) return;
        if (plan.isDefault || idx === 0) {
            showToast('Standard rate plan cannot be deleted.', true);
            return;
        }
        if (!window.confirm(`Delete rate plan "${plan.name}"?`)) return;

        const updated = plans.filter((_, i) => i !== idx);
        const hotelId = ctx.getHotelId?.();
        const db = ctx.getDb?.();
        if (!hotelId || !db) return;

        try {
            await db.ref(`hotels/${hotelId}/property_config/ratePlans`).set(updated);
            showToast(`Deleted "${plan.name}".`);
            renderRatePlans();
        } catch (err) {
            showToast(`Delete failed: ${err.message}`, true);
        }
    };

    // ---------------- PRICING PER GUEST ----------------
    const renderPricingPerGuest = () => {
        const roomListEl = document.getElementById('ra-ppg-room-list');
        const roomTitleEl = document.getElementById('ra-ppg-active-room-title');
        const cardsEl = document.getElementById('ra-ppg-cards-container');
        if (!roomListEl || !cardsEl) return;

        const rooms = getRooms();
        const plans = getRatePlans().filter(p => p.isActive !== false);

        if (rooms.length === 0) {
            roomListEl.innerHTML = `<div class="ra-muted-note" style="padding:12px;">No rooms yet</div>`;
            if (roomTitleEl) roomTitleEl.textContent = 'Pricing per guest';
            cardsEl.innerHTML = `<div class="ra-empty-state">Add rooms in Property Detail to configure pricing per guest.</div>`;
            return;
        }

        if (!state.activePpgRoomKey || !rooms.some((r, i) => getRoomIdKey(r, i) === state.activePpgRoomKey)) {
            state.activePpgRoomKey = getRoomIdKey(rooms[0], 0);
        }

        roomListEl.innerHTML = rooms.map((room, i) => {
            const rk = getRoomIdKey(room, i);
            const rn = getRoomDisplayName(room, i);
            const isActive = rk === state.activePpgRoomKey;
            return `<button type="button" class="ra-ppg-room-btn ${isActive ? 'active' : ''}" onclick="raSelectPpgRoom('${escapeHtml(rk)}')">${escapeHtml(rn)}</button>`;
        }).join('');

        const activeRoom = rooms.find((r, i) => getRoomIdKey(r, i) === state.activePpgRoomKey) || rooms[0];
        const activeRoomKey = getRoomIdKey(activeRoom);
        const activeRoomName = getRoomDisplayName(activeRoom);
        const maxOcc = getRoomMaxOccupancy(activeRoom);
        const calDates = getCalendarDates();
        const bookings = getBookings();
        const todayKey = formatDateKey(new Date());
        const rangeStartKey = formatDateKey(state.listStartDate || new Date());
        const previewDateKey = calDates?.[todayKey] ? todayKey : (calDates?.[rangeStartKey] ? rangeStartKey : todayKey);
        const hasCalendarOverride = Boolean(
            calDates?.[previewDateKey]?.ratePlanPricesByRoom?.[activeRoomKey]?.['standard']
            || calDates?.[previewDateKey]?.ratePlanPrices?.['Standard Rate']
            || calDates?.[previewDateKey]?.ratePlanPrices?.['Standard rate']
            || calDates?.[previewDateKey]?.basePrice
        );

        if (roomTitleEl) roomTitleEl.textContent = activeRoomName;

        cardsEl.innerHTML = plans.map(plan => {
            const cardKey = `${activeRoomKey}::${plan.id}`;
            const isCollapsed = state.collapsedPpgCards.has(cardKey);
            const rule = getGuestPricingRule(activeRoom, plan);
            const liveSnap = getDayRoomPlanState(activeRoom, plan, previewDateKey, calDates, bookings);
            const planSampleBase = liveSnap.planPrice;
            const baseSourceNote = hasCalendarOverride
                ? `Base: ₹${formatPriceNum(planSampleBase)} · Calendar ${previewDateKey}`
                : `Base: ₹${formatPriceNum(planSampleBase)}`;

            const occRows = [];
            for (let g = maxOcc; g > rule.baseOccupancy; g--) {
                const tier = rule.tiers?.[g] || { value: (g - rule.baseOccupancy) * 5, unit: '%', enabled: true };
                const preview = computeGuestPrice(planSampleBase, rule, g);
                occRows.push(`
                    <div class="ra-ppg-table-row">
                        <div class="ra-ppg-col-occ">${g} guests</div>
                        <div class="ra-ppg-col-price">
                            <span class="ra-ppg-inc-label">Normal price increased by</span>
                            <div class="ra-ppg-input-combo">
                                <input type="number" min="0" max="500" step="1" value="${escapeHtml(tier.value)}"
                                    ${!tier.enabled ? 'disabled' : ''}
                                    onchange="raUpdatePpgTier('${escapeHtml(activeRoomKey)}', '${escapeHtml(plan.id)}', ${g}, 'value', this.value)">
                                <select ${!tier.enabled ? 'disabled' : ''}
                                    onchange="raUpdatePpgTier('${escapeHtml(activeRoomKey)}', '${escapeHtml(plan.id)}', ${g}, 'unit', this.value)">
                                    <option value="%" ${tier.unit === '%' ? 'selected' : ''}>%</option>
                                    <option value="₹" ${tier.unit === '₹' ? 'selected' : ''}>₹</option>
                                </select>
                            </div>
                            ${preview !== null ? `<span class="ra-ppg-preview">≈ ₹${formatPriceNum(preview)}</span>` : `<span class="ra-ppg-preview is-off">Disabled</span>`}
                        </div>
                        <div class="ra-ppg-col-toggle">
                            <label class="ra-switch">
                                <input type="checkbox" ${tier.enabled ? 'checked' : ''}
                                    onchange="raUpdatePpgTier('${escapeHtml(activeRoomKey)}', '${escapeHtml(plan.id)}', ${g}, 'enabled', this.checked)">
                                <span class="ra-switch-slider"></span>
                            </label>
                            <span class="ra-switch-text">${tier.enabled ? 'On' : 'Off'}</span>
                        </div>
                    </div>`);
            }

            occRows.push(`
                <div class="ra-ppg-table-row is-base">
                    <div class="ra-ppg-col-occ">${rule.baseOccupancy} ${rule.baseOccupancy === 1 ? 'guest' : 'guests'}</div>
                    <div class="ra-ppg-col-price">Normal price <span class="ra-ppg-preview">(${escapeHtml(baseSourceNote)})</span></div>
                    <div class="ra-ppg-col-toggle"></div>
                </div>`);

            const baseOptions = [];
            for (let b = 1; b <= maxOcc; b++) {
                baseOptions.push(`<option value="${b}" ${b === rule.baseOccupancy ? 'selected' : ''}>${b}</option>`);
            }

            return `
                <div class="ra-ppg-card">
                    <div class="ra-ppg-card-head" onclick="raTogglePpgCard('${escapeHtml(cardKey)}')">
                        <div>
                            <h4>${escapeHtml(plan.name)}</h4>
                            <div class="ra-ppg-meta">
                                <span>Base occupancy: ${rule.baseOccupancy} ${rule.baseOccupancy === 1 ? 'guest' : 'guests'}</span>
                                <span>Max occupancy: ${maxOcc} guests</span>
                            </div>
                        </div>
                        <span class="ra-chevron ${isCollapsed ? 'is-collapsed' : ''}">^</span>
                    </div>
                    ${!isCollapsed ? `
                    <div class="ra-ppg-card-body">
                        <div class="ra-ppg-block">
                            <h5>What's the base occupancy you want to use for this rate?</h5>
                            <p>Base occupancy is how many guests you want to include for your normal price. The normal price is the baseline for your pricing per guest calculations.</p>
                            <label class="ra-ppg-field-label">Base occupancy</label>
                            <select class="ra-ppg-base-select" onchange="raUpdatePpgBase('${escapeHtml(activeRoomKey)}', '${escapeHtml(plan.id)}', this.value)">
                                ${baseOptions.join('')}
                            </select>
                        </div>

                        <div class="ra-ppg-block">
                            <h5>Set prices per guest</h5>
                            <p>Adjust your prices based on the number of guests in the group. You can manually set your prices for different occupancies, or automate the calculation with a fixed price or percent increase per additional guest.</p>
                            <div class="ra-ppg-radios">
                                <label>
                                    <input type="radio" name="ppg-mode-${escapeHtml(cardKey)}" value="recommended" ${rule.mode === 'recommended' ? 'checked' : ''}
                                        onchange="raUpdatePpgMode('${escapeHtml(activeRoomKey)}', '${escapeHtml(plan.id)}', 'recommended')">
                                    <span>Recommended</span>
                                </label>
                                <label>
                                    <input type="radio" name="ppg-mode-${escapeHtml(cardKey)}" value="custom" ${rule.mode !== 'recommended' ? 'checked' : ''}
                                        onchange="raUpdatePpgMode('${escapeHtml(activeRoomKey)}', '${escapeHtml(plan.id)}', 'custom')">
                                    <span>Custom</span>
                                </label>
                            </div>
                            <small class="ra-ppg-rec-note">Our recommendation is based on data from properties like yours (+5% per additional guest).</small>
                        </div>

                        <div class="ra-ppg-table">
                            <div class="ra-ppg-table-head">
                                <div class="ra-ppg-col-occ">Occupancy</div>
                                <div class="ra-ppg-col-price">Price</div>
                                <div class="ra-ppg-col-toggle"></div>
                            </div>
                            ${occRows.join('')}
                        </div>

                        <div class="ra-ppg-card-footer">
                            <button type="button" class="ra-ppg-save-btn ${rule.dirty ? 'is-active' : ''}"
                                ${rule.dirty ? '' : 'disabled'}
                                onclick="raSavePpgRule('${escapeHtml(activeRoomKey)}', '${escapeHtml(plan.id)}')">
                                Save changes
                            </button>
                        </div>
                    </div>` : ''}
                </div>`;
        }).join('');
    };

    const ensurePpgDraft = (roomKey, planId) => {
        const key = `${roomKey}::${planId}`;
        if (!state.ppgDrafts[key]) {
            const room = getRooms().find((r, i) => getRoomIdKey(r, i) === roomKey);
            const plan = getRatePlans().find(p => p.id === planId);
            if (!room || !plan) return null;
            const rule = getGuestPricingRule(room, plan);
            state.ppgDrafts[key] = JSON.parse(JSON.stringify(rule));
        }
        return state.ppgDrafts[key];
    };

    const savePpgRule = async (roomKey, planId) => {
        const key = `${roomKey}::${planId}`;
        const draft = state.ppgDrafts[key];
        if (!draft) return;

        const hotelId = ctx.getHotelId?.();
        const db = ctx.getDb?.();
        if (!hotelId || !db) return;

        const existingGp = getPropertyConfig()?.guestPricing || {};
        const byRoomRate = { ...(existingGp.byRoomRate || {}) };
        byRoomRate[roomKey] = {
            ...(byRoomRate[roomKey] || {}),
            [planId]: {
                baseOccupancy: draft.baseOccupancy,
                mode: draft.mode,
                tiers: draft.tiers
            }
        };

        // Also sync flat legacy fields if saving standard rate
        const patchPayload = {
            ...existingGp,
            byRoomRate,
            updatedAt: Date.now()
        };
        if (planId === 'standard') {
            patchPayload.twoGuestsPct = Number(draft.tiers?.[2]?.value ?? existingGp.twoGuestsPct ?? 5);
            patchPayload.threeGuestsPct = Number(draft.tiers?.[3]?.value ?? existingGp.threeGuestsPct ?? 10);
            patchPayload.fourGuestsPct = Number(draft.tiers?.[4]?.value ?? existingGp.fourGuestsPct ?? 15);
        }

        const statusEl = document.getElementById('ppg-save-status');
        if (statusEl) statusEl.textContent = 'Saving…';

        try {
            await db.ref(`hotels/${hotelId}/property_config/guestPricing`).set(patchPayload);
            draft.dirty = false;
            if (statusEl) statusEl.textContent = 'Pricing per guest saved.';
            showToast('Pricing per guest saved.');
            renderPricingPerGuest();
        } catch (err) {
            if (statusEl) statusEl.textContent = `Save failed: ${err.message}`;
            showToast(`Save failed: ${err.message}`, true);
        }
    };

    // ---------------- BULK EDIT RIGHT-SIDE DRAWER ----------------
    let bulkRestrictionRows = []; // [{ type: 'minStay' | 'minAdvance', value: '' }]

    const formatBulkRangeLabel = () => {
        const fromDate = parseDateKey(document.getElementById('ra-bulk-from')?.value);
        const toDate = parseDateKey(document.getElementById('ra-bulk-to')?.value);
        if (!fromDate || !toDate) return 'Changes will be made to the selected date range';
        const fmt = d => `${MONTH_SHORT[d.getMonth()]} ${d.getDate()}, ${d.getFullYear()}`;
        return `Changes will be made to the date range: ${fmt(fromDate)} - ${fmt(toDate)}`;
    };

    const updateBulkRangeText = () => {
        const label = formatBulkRangeLabel();
        document.querySelectorAll('[data-bulk-range-note]').forEach(el => {
            el.textContent = label;
        });
    };

    const syncBulkDirty = () => {
        const roomsVal = (document.getElementById('ra-bulk-rooms-to-sell')?.value ?? '').trim();
        const roomsBtn = document.getElementById('ra-bulk-save-rooms');
        if (roomsBtn) roomsBtn.disabled = roomsVal === '';

        const priceVal = (document.getElementById('ra-bulk-price')?.value ?? '').trim();
        const priceBtn = document.getElementById('ra-bulk-save-prices');
        if (priceBtn) priceBtn.disabled = priceVal === '' || !(Number(priceVal) > 0);

        const statusChecked = document.querySelector('input[name="ra-bulk-status-radio"]:checked');
        const statusBtn = document.getElementById('ra-bulk-save-status');
        if (statusBtn) statusBtn.disabled = !statusChecked;

        const resPlan = document.getElementById('ra-bulk-res-plan')?.value || '';
        const hasValidRow = bulkRestrictionRows.some(r => String(r.value).trim() !== '');
        const resBtn = document.getElementById('ra-bulk-save-restrictions');
        if (resBtn) resBtn.disabled = !resPlan || !hasValidRow;
    };

    const renderBulkRestrictionRows = () => {
        const wrap = document.getElementById('ra-bulk-res-rows');
        if (!wrap) return;
        if (bulkRestrictionRows.length === 0) {
            wrap.innerHTML = '';
            syncBulkDirty();
            return;
        }
        wrap.innerHTML = bulkRestrictionRows.map((row, idx) => `
            <div class="ra-bulk-res-row">
                <select class="ra-bulk-select" aria-label="Restriction type"
                    onchange="raBulkUpdateRestrictionRow(${idx}, 'type', this.value)">
                    <option value="minStay" ${row.type === 'minStay' ? 'selected' : ''}>Minimum length of stay (nights)</option>
                    <option value="minAdvance" ${row.type === 'minAdvance' ? 'selected' : ''}>Min. advance reservation (days)</option>
                </select>
                <div class="ra-bulk-combo-input ra-bulk-res-val">
                    <input type="number" min="${row.type === 'minStay' ? '1' : '0'}" max="365" step="1"
                        value="${escapeHtml(row.value)}"
                        placeholder="${row.type === 'minStay' ? '1' : '0'}"
                        oninput="raBulkUpdateRestrictionRow(${idx}, 'value', this.value)">
                    <span class="ra-bulk-input-suffix">${row.type === 'minStay' ? 'N' : 'D'}</span>
                </div>
                <button type="button" class="ra-bulk-remove-row" title="Remove" aria-label="Remove restriction" onclick="raBulkRemoveRestrictionRow(${idx})">&times;</button>
            </div>`).join('');
        syncBulkDirty();
    };

    const resetBulkCard = (card) => {
        if (card === 'rooms') {
            const el = document.getElementById('ra-bulk-rooms-to-sell');
            if (el) el.value = '';
        } else if (card === 'prices') {
            const el = document.getElementById('ra-bulk-price');
            if (el) el.value = '';
        } else if (card === 'status') {
            document.querySelectorAll('input[name="ra-bulk-status-radio"]').forEach(r => { r.checked = false; });
        } else if (card === 'restrictions') {
            const sel = document.getElementById('ra-bulk-res-plan');
            if (sel) sel.value = '';
            bulkRestrictionRows = [];
            renderBulkRestrictionRows();
        }
        const msg = document.getElementById('ra-bulk-status-msg');
        if (msg) msg.textContent = '';
        syncBulkDirty();
    };

    const toggleBulkCard = (card) => {
        const el = document.querySelector(`[data-bulk-card="${card}"]`);
        if (el) el.classList.toggle('is-collapsed');
    };

    const openBulkEdit = (roomKey = '', planId = '') => {
        const overlay = document.getElementById('ra-bulk-edit-modal');
        if (!overlay) return;
        const rooms = getRooms();
        const plans = getRatePlans().filter(p => p.isActive !== false);

        const roomCtx = document.getElementById('ra-bulk-room-ctx');
        const roomSel = document.getElementById('ra-bulk-room');
        if (roomSel) {
            roomSel.innerHTML = rooms.map((r, i) => {
                const rk = getRoomIdKey(r, i);
                return `<option value="${escapeHtml(rk)}" ${rk === roomKey ? 'selected' : ''}>${escapeHtml(getRoomDisplayName(r, i))}</option>`;
            }).join('');
            if (!roomKey && rooms.length > 0) roomSel.value = getRoomIdKey(rooms[0], 0);
        }
        roomCtx?.classList.toggle('hidden', rooms.length <= 1);

        const pricePlanSel = document.getElementById('ra-bulk-rate-plan');
        if (pricePlanSel) {
            pricePlanSel.innerHTML = plans.map(p => {
                const baseOcc = rooms[0] ? getGuestPricingRule(rooms[0], p).baseOccupancy : 1;
                const guestLabel = `${baseOcc} ${baseOcc === 1 ? 'guest' : 'guests'}`;
                return `<option value="${escapeHtml(p.id)}" ${p.id === planId ? 'selected' : ''}>${escapeHtml(p.name)} (${guestLabel})</option>`;
            }).join('');
        }

        const resPlanSel = document.getElementById('ra-bulk-res-plan');
        if (resPlanSel) {
            resPlanSel.innerHTML = `<option value="">Select a rate plan</option>` +
                plans.map(p => `<option value="${escapeHtml(p.id)}" ${p.id === planId ? 'selected' : ''}>${escapeHtml(p.name)}</option>`).join('');
        }

        const startDate = state.listStartDate;
        const endDate = addDays(startDate, Math.max(0, state.listDays - 1));
        document.getElementById('ra-bulk-from').value = formatDateKey(startDate);
        document.getElementById('ra-bulk-to').value = formatDateKey(endDate);
        document.querySelectorAll('#ra-bulk-weekdays input[type="checkbox"]').forEach(cb => { cb.checked = true; });
        document.querySelectorAll('[data-bulk-card]').forEach(c => c.classList.remove('is-collapsed'));

        resetBulkCard('rooms');
        resetBulkCard('prices');
        resetBulkCard('status');
        bulkRestrictionRows = planId ? [{ type: 'minAdvance', value: '' }] : [];
        renderBulkRestrictionRows();
        if (resPlanSel && planId) resPlanSel.value = planId;

        updateBulkRangeText();
        syncBulkDirty();
        overlay.classList.remove('hidden');
        document.body.classList.add('ra-drawer-open');
    };

    const closeBulkEdit = () => {
        document.getElementById('ra-bulk-edit-modal')?.classList.add('hidden');
        document.body.classList.remove('ra-drawer-open');
    };

    const saveBulkSection = async (section) => {
        const msgEl = document.getElementById('ra-bulk-status-msg');
        const fromDate = parseDateKey(document.getElementById('ra-bulk-from')?.value);
        const toDate = parseDateKey(document.getElementById('ra-bulk-to')?.value);
        if (!fromDate || !toDate || toDate < fromDate) {
            if (msgEl) msgEl.textContent = 'Please select a valid date range.';
            return;
        }
        const weekdays = new Set([...document.querySelectorAll('#ra-bulk-weekdays input:checked')].map(el => Number(el.value)));
        if (weekdays.size === 0) {
            if (msgEl) msgEl.textContent = 'Select at least one day of the week.';
            return;
        }

        const rooms = getRooms();
        const roomKey = document.getElementById('ra-bulk-room')?.value || (rooms[0] ? getRoomIdKey(rooms[0], 0) : '');
        const plans = getRatePlans().filter(p => p.isActive !== false);
        const hotelId = ctx.getHotelId?.();
        const db = ctx.getDb?.();
        if (!hotelId || !db || !roomKey) return;

        const calDates = getCalendarDates();
        const patch = {};
        const iter = new Date(fromDate.getTime());
        let count = 0;

        const roomsVal = Number(document.getElementById('ra-bulk-rooms-to-sell')?.value);
        const pricePlanId = document.getElementById('ra-bulk-rate-plan')?.value || plans[0]?.id;
        const pricePlan = plans.find(p => p.id === pricePlanId) || plans[0];
        const priceVal = Number(document.getElementById('ra-bulk-price')?.value);
        const statusVal = document.querySelector('input[name="ra-bulk-status-radio"]:checked')?.value;
        const resPlanId = document.getElementById('ra-bulk-res-plan')?.value;

        while (iter.getTime() <= toDate.getTime() && count < 366) {
            if (weekdays.has(iter.getDay())) {
                const key = formatDateKey(iter);
                const existing = calDates?.[key] || {};
                const next = {
                    ...existing,
                    closedRooms: { ...(existing.closedRooms || {}) },
                    closedRatePlans: { ...(existing.closedRatePlans || {}) },
                    roomsToSellByRoom: { ...(existing.roomsToSellByRoom || {}) },
                    ratePlanPrices: { ...(existing.ratePlanPrices || {}) },
                    ratePlanPricesByRoom: { ...(existing.ratePlanPricesByRoom || {}) },
                    minStayByPlan: { ...(existing.minStayByPlan || {}) },
                    minAdvanceByPlan: { ...(existing.minAdvanceByPlan || {}) }
                };

                if (section === 'rooms') {
                    const v = Math.max(0, Math.round(roomsVal || 0));
                    next.roomsToSell = v;
                    next.roomsToSellByRoom[roomKey] = v;
                    if (v === 0) next.closedRooms[roomKey] = true;
                    else delete next.closedRooms[roomKey];
                } else if (section === 'prices' && pricePlan && priceVal > 0) {
                    next.ratePlanPricesByRoom[roomKey] = { ...(next.ratePlanPricesByRoom[roomKey] || {}), [pricePlan.id]: priceVal };
                    next.ratePlanPrices[pricePlan.name] = priceVal;
                    if (pricePlan.isDefault) {
                        next.basePrice = priceVal;
                        next.ratePlanPrices['Standard Rate'] = priceVal;
                        next.ratePlanPrices['Standard rate'] = priceVal;
                    }
                } else if (section === 'status' && (statusVal === 'open' || statusVal === 'closed')) {
                    if (statusVal === 'closed') next.closedRooms[roomKey] = true;
                    else delete next.closedRooms[roomKey];
                    const allRoomKeys = rooms.map((r, i) => getRoomIdKey(r, i));
                    next.isOpen = !allRoomKeys.every(rk => next.closedRooms[rk] === true);
                } else if (section === 'restrictions' && resPlanId) {
                    bulkRestrictionRows.forEach(row => {
                        const raw = String(row.value ?? '').trim();
                        if (raw === '') return;
                        const num = Math.max(row.type === 'minStay' ? 1 : 0, Math.round(Number(raw) || 0));
                        if (row.type === 'minStay') next.minStayByPlan[resPlanId] = num;
                        else next.minAdvanceByPlan[resPlanId] = num;
                    });
                }

                patch[`hotels/${hotelId}/property_config/calendarDates/${key}`] = next;
                count++;
            }
            iter.setDate(iter.getDate() + 1);
        }

        if (count === 0) {
            if (msgEl) msgEl.textContent = 'No dates matched your selected weekdays.';
            return;
        }

        const btn = document.getElementById(`ra-bulk-save-${section}`);
        if (btn) btn.disabled = true;
        if (msgEl) msgEl.textContent = 'Saving changes…';

        try {
            await db.ref().update(patch);
            const labelMap = {
                rooms: 'Rooms to sell',
                prices: 'Prices',
                status: 'Room status',
                restrictions: 'Restrictions'
            };
            showToast(`${labelMap[section] || 'Changes'} saved for ${count} date(s).`);
            if (msgEl) msgEl.textContent = `${labelMap[section] || 'Changes'} updated for ${count} date(s).`;
            resetBulkCard(section);
            renderListView();
            ctx.renderMonthlyCalendar?.();
        } catch (err) {
            if (msgEl) msgEl.textContent = `Save failed: ${err.message}`;
            showToast(`Save failed: ${err.message}`, true);
            syncBulkDirty();
        }
    };

    const openAvailabilitySettings = () => {
        const modal = document.getElementById('ra-availability-settings-modal');
        if (!modal) return;
        const drr = getPropertyConfig()?.dynamicRestrictions || {};
        const avail = getPropertyConfig()?.availabilitySettings || {};
        document.getElementById('ra-set-min-stay').value = String(drr.minStay ?? avail.defaultMinStay ?? 1);
        document.getElementById('ra-set-max-stay').value = String(drr.maxStay ?? avail.defaultMaxStay ?? 30);
        document.getElementById('ra-set-cutoff').value = String(drr.cutoffHours ?? avail.defaultCutoffHours ?? 2);
        document.getElementById('ra-set-lead-days').value = String(drr.leadDays ?? avail.defaultLeadDays ?? 0);
        document.getElementById('ra-set-auto-close').checked = drr.autoCloseOnZero !== false;
        document.getElementById('ra-set-show-bookings').checked = avail.showBookingsOnCalendar !== false;
        document.getElementById('ra-set-status').textContent = '';
        modal.classList.remove('hidden');
    };

    const saveAvailabilitySettings = async () => {
        const hotelId = ctx.getHotelId?.();
        const db = ctx.getDb?.();
        if (!hotelId || !db) return;

        const minStay = Math.max(1, Number(document.getElementById('ra-set-min-stay')?.value) || 1);
        const maxStay = Math.max(minStay, Number(document.getElementById('ra-set-max-stay')?.value) || 30);
        const cutoffHours = Math.max(0, Number(document.getElementById('ra-set-cutoff')?.value) || 0);
        const leadDays = Math.max(0, Number(document.getElementById('ra-set-lead-days')?.value) || 0);
        const autoCloseOnZero = Boolean(document.getElementById('ra-set-auto-close')?.checked);
        const showBookingsOnCalendar = Boolean(document.getElementById('ra-set-show-bookings')?.checked);

        try {
            await db.ref().update({
                [`hotels/${hotelId}/property_config/dynamicRestrictions`]: {
                    ...(getPropertyConfig()?.dynamicRestrictions || {}),
                    minStay, maxStay, cutoffHours, leadDays, autoCloseOnZero
                },
                [`hotels/${hotelId}/property_config/availabilitySettings`]: {
                    defaultMinStay: minStay,
                    defaultMaxStay: maxStay,
                    defaultCutoffHours: cutoffHours,
                    defaultLeadDays: leadDays,
                    autoCloseOnZero,
                    showBookingsOnCalendar,
                    updatedAt: Date.now()
                }
            });
            document.getElementById('ra-availability-settings-modal')?.classList.add('hidden');
            showToast('Availability settings saved.');
        } catch (err) {
            document.getElementById('ra-set-status').textContent = `Save failed: ${err.message}`;
        }
    };

    // Refresh whatever sub-tab is active when live Firebase data updates
    const refreshActiveTool = (activeTool = 'calendar') => {
        if (activeTool === 'calendar') {
            setCalendarView(state.calendarView);
        } else if (activeTool === 'open-close') {
            renderOpenCloseRooms();
        } else if (activeTool === 'rate-plans') {
            renderRatePlans();
        } else if (activeTool === 'pricing-per-guest') {
            renderPricingPerGuest();
        }
    };

    // Bind global window handlers for inline HTML events
    const bindWindowHandlers = () => {
        window.raSetCalendarView = (v) => setCalendarView(v);
        window.toggleRaRangePopover = () => {
            document.getElementById('ra-list-range-popover')?.classList.toggle('hidden');
        };
        window.toggleRaLegendPopover = () => {
            document.getElementById('ra-legend-popover')?.classList.toggle('hidden');
        };
        window.raShiftListRange = (days) => {
            state.listStartDate = addDays(state.listStartDate, days);
            renderListView();
        };
        window.raResetListRangeToday = () => {
            const d = new Date();
            d.setHours(0, 0, 0, 0);
            state.listStartDate = d;
            document.getElementById('ra-list-range-popover')?.classList.add('hidden');
            renderListView();
        };
        window.raApplyListRange = () => {
            const start = parseDateKey(document.getElementById('ra-list-start-input')?.value);
            const span = Number(document.getElementById('ra-list-days-input')?.value) || 31;
            if (start) state.listStartDate = start;
            state.listDays = span;
            document.getElementById('ra-list-range-popover')?.classList.add('hidden');
            renderListView();
        };
        window.raToggleListOption = (opt, val) => {
            if (opt === 'showPpg') state.showPpg = Boolean(val);
            if (opt === 'showRestrictions') state.showRestrictions = Boolean(val);
            renderListView();
        };
        window.raTogglePlanCollapse = (key) => {
            if (state.collapsedPlans.has(key)) state.collapsedPlans.delete(key);
            else state.collapsedPlans.add(key);
            renderListView();
        };
        window.raInlineEditRooms = inlineEditRooms;
        window.raInlineEditPrice = inlineEditPrice;
        window.raInlineEditRestriction = inlineEditRestriction;

        window.raSetYearlyMode = (mode) => {
            state.yearlyMode = mode;
            renderYearlyView();
        };
        window.raSetYearlyFilter = (f) => {
            state.yearlyFilter = f;
            renderYearlyView();
        };
        window.raJumpToMonthlyDate = (dateKey) => {
            const d = parseDateKey(dateKey);
            if (!d) return;
            ctx.jumpToMonthlyDate?.(d, dateKey);
            setCalendarView('monthly');
        };

        window.raOcrToggleScope = (roomKey, scope, checked) => {
            if (scope === 'entire' && checked) {
                const sp = document.querySelector(`.ocr-specific-cb[data-room="${roomKey}"]`);
                if (sp) sp.checked = false;
                state.ocrExpandedRooms.delete(roomKey);
                document.getElementById(`ocr-plans-${roomKey}`)?.classList.add('hidden');
            }
            if (scope === 'specific') {
                if (checked) {
                    const en = document.querySelector(`.ocr-entire-cb[data-room="${roomKey}"]`);
                    if (en) en.checked = false;
                    state.ocrExpandedRooms.add(roomKey);
                    document.getElementById(`ocr-plans-${roomKey}`)?.classList.remove('hidden');
                } else {
                    state.ocrExpandedRooms.delete(roomKey);
                    document.getElementById(`ocr-plans-${roomKey}`)?.classList.add('hidden');
                }
            }
        };
        window.raSaveOpenCloseRooms = saveOpenCloseRooms;

        window.raSetRatePlanPeriod = (days) => {
            state.rpPeriodDays = Number(days) || 30;
            renderRatePlans();
        };
        window.raToggleRatePlanExpand = (id) => {
            if (state.expandedRatePlans.has(id)) state.expandedRatePlans.delete(id);
            else state.expandedRatePlans.add(id);
            renderRatePlans();
        };
        window.raShowAddRatePlanView = showAddRatePlanView;
        window.raHideAddRatePlanView = hideAddRatePlanView;
        window.raSelectRatePlanTemplate = (tplKey) => {
            const preset = RATE_PLAN_TEMPLATES[tplKey] || RATE_PLAN_TEMPLATES.custom;
            openRatePlanModal(-1, preset);
        };
        window.openRaRatePlanModal = (idx) => openRatePlanModal(idx, null);
        window.closeRaRatePlanModal = closeRatePlanEditView;
        window.raToggleRpEditField = (fieldKey) => {
            rpActiveEditField = rpActiveEditField === fieldKey ? null : fieldKey;
            renderRpEditView();
        };
        window.raUpdateRpDraft = (field, val) => {
            if (!rpDraft) return;
            if (field === 'minNights') rpDraft.minNights = Math.max(1, Number(val) || 1);
            else if (field === 'minAdvanceDays') rpDraft.minAdvanceDays = Math.max(0, Number(val) || 0);
            else if (field === 'discountPct') rpDraft.discountPct = Math.max(0, Math.min(80, Number(val) || 0));
            else if (field === 'priceMode') {
                rpDraft.priceMode = val;
                renderRpEditView();
            } else {
                rpDraft[field] = val;
            }
        };
        window.raToggleRpDraftRoom = (roomName, checked) => {
            if (!rpDraft) return;
            const set = new Set(Array.isArray(rpDraft.roomTypes) ? rpDraft.roomTypes : []);
            if (checked) set.add(roomName);
            else set.delete(roomName);
            rpDraft.roomTypes = [...set];
        };
        window.raToggleRpDiscountInput = toggleRpDiscountInput;
        window.raSaveRatePlanModal = saveRatePlanModal;
        window.raDeleteRatePlan = deleteRatePlan;

        window.raSelectPpgRoom = (roomKey) => {
            state.activePpgRoomKey = roomKey;
            renderPricingPerGuest();
        };
        window.raTogglePpgCard = (cardKey) => {
            if (state.collapsedPpgCards.has(cardKey)) state.collapsedPpgCards.delete(cardKey);
            else state.collapsedPpgCards.add(cardKey);
            renderPricingPerGuest();
        };
        window.raUpdatePpgBase = (roomKey, planId, baseVal) => {
            const draft = ensurePpgDraft(roomKey, planId);
            if (!draft) return;
            draft.baseOccupancy = Math.max(1, Number(baseVal) || 1);
            draft.dirty = true;
            renderPricingPerGuest();
        };
        window.raUpdatePpgMode = (roomKey, planId, mode) => {
            const draft = ensurePpgDraft(roomKey, planId);
            const room = getRooms().find((r, i) => getRoomIdKey(r, i) === roomKey);
            if (!draft || !room) return;
            draft.mode = mode;
            if (mode === 'recommended') {
                const maxOcc = getRoomMaxOccupancy(room);
                for (let g = draft.baseOccupancy + 1; g <= maxOcc; g++) {
                    draft.tiers[g] = { value: (g - draft.baseOccupancy) * 5, unit: '%', enabled: true };
                }
            }
            draft.dirty = true;
            renderPricingPerGuest();
        };
        window.raUpdatePpgTier = (roomKey, planId, guestCount, field, val) => {
            const draft = ensurePpgDraft(roomKey, planId);
            if (!draft) return;
            if (!draft.tiers[guestCount]) draft.tiers[guestCount] = { value: 5, unit: '%', enabled: true };
            if (field === 'enabled') draft.tiers[guestCount].enabled = Boolean(val);
            else if (field === 'unit') draft.tiers[guestCount].unit = val === '₹' ? '₹' : '%';
            else draft.tiers[guestCount].value = Math.max(0, Number(val) || 0);
            draft.mode = 'custom';
            draft.dirty = true;
            renderPricingPerGuest();
        };
        window.raSavePpgRule = savePpgRule;
        window.raFeedbackHelpful = (yes) => showToast(yes ? 'Thanks for your feedback!' : 'Thanks — we will keep improving this page.');

        window.openRaBulkEdit = openBulkEdit;
        window.closeRaBulkEdit = closeBulkEdit;
        window.raBulkToggleCard = toggleBulkCard;
        window.raBulkUpdateRangeText = updateBulkRangeText;
        window.raBulkSyncDirty = syncBulkDirty;
        window.raBulkResetCard = resetBulkCard;
        window.raBulkSaveSection = saveBulkSection;
        window.raBulkRestrictionPlanChange = () => {
            const planId = document.getElementById('ra-bulk-res-plan')?.value || '';
            if (planId && bulkRestrictionRows.length === 0) {
                bulkRestrictionRows = [{ type: 'minStay', value: '' }];
            } else if (!planId) {
                bulkRestrictionRows = [];
            }
            renderBulkRestrictionRows();
        };
        window.raBulkAddRestrictionRow = () => {
            const nextType = bulkRestrictionRows.some(r => r.type === 'minStay') ? 'minAdvance' : 'minStay';
            bulkRestrictionRows.push({ type: nextType, value: '' });
            renderBulkRestrictionRows();
        };
        window.raBulkUpdateRestrictionRow = (idx, field, val) => {
            if (!bulkRestrictionRows[idx]) return;
            bulkRestrictionRows[idx][field] = val;
            if (field === 'type') renderBulkRestrictionRows();
            else syncBulkDirty();
        };
        window.raBulkRemoveRestrictionRow = (idx) => {
            bulkRestrictionRows.splice(idx, 1);
            renderBulkRestrictionRows();
        };
        document.addEventListener('keydown', (e) => {
            if (e.key === 'Escape') {
                const ov = document.getElementById('ra-bulk-edit-modal');
                if (ov && !ov.classList.contains('hidden')) closeBulkEdit();
            }
        });

        window.openRaAvailabilitySettings = openAvailabilitySettings;
        window.closeRaAvailabilitySettings = () => document.getElementById('ra-availability-settings-modal')?.classList.add('hidden');
        window.raSaveAvailabilitySettings = saveAvailabilitySettings;

        // Dismiss popovers on outside click
        document.addEventListener('click', (e) => {
            const rp = document.getElementById('ra-list-range-popover');
            const rt = document.getElementById('ra-list-range-trigger');
            if (rp && !rp.classList.contains('hidden') && !rp.contains(e.target) && !rt?.contains(e.target)) {
                rp.classList.add('hidden');
            }
            const lp = document.getElementById('ra-legend-popover');
            if (lp && !lp.classList.contains('hidden') && !lp.contains(e.target) && !e.target.closest?.('.ra-info-btn')) {
                lp.classList.add('hidden');
            }
        });
    };

    bindWindowHandlers();

    return {
        setCalendarView,
        renderListView,
        renderYearlyView,
        renderOpenCloseRooms,
        renderRatePlans,
        renderPricingPerGuest,
        refreshActiveTool,
        getRatePlans
    };
}

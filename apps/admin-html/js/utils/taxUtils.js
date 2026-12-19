export const DEFAULT_TAX_SETTINGS = Object.freeze({
    priceIncludesTax: true,
    otherChargePercent: 0
});

export function normalizeTaxSettings(businessDetails = {}) {
    const taxSettings = businessDetails.taxSettings || {};
    const otherChargePercent = Number(taxSettings.otherChargePercent ?? 0);

    if (!Number.isFinite(otherChargePercent) || otherChargePercent < 0 || otherChargePercent > 100) {
        throw new RangeError('Service charge percentage must be between 0 and 100.');
    }

    // GST is inclusive in total room amount by default (never added separately on bill)
    return {
        priceIncludesTax: taxSettings.priceIncludesTax !== false,
        otherChargePercent
    };
}

export function calculateBookingAmounts({
    roomRent,
    nights,
    roomQuantity = 1,
    discountPercent = 0,
    taxSettings = DEFAULT_TAX_SETTINGS
}) {
    const values = [roomRent, nights, roomQuantity, discountPercent, taxSettings.otherChargePercent];
    if (values.some(value => !Number.isFinite(Number(value)))) {
        throw new TypeError('Booking amount inputs must be valid numbers.');
    }

    const nightlyRent = Number(roomRent);
    const stayNights = Number(nights);
    const quantity = Number(roomQuantity);
    const discount = Number(discountPercent);
    const otherChargePercent = Number(taxSettings.otherChargePercent);

    if (nightlyRent < 0 || !Number.isInteger(stayNights) || stayNights < 1 ||
        !Number.isInteger(quantity) || quantity < 1 || discount < 0 || discount > 100 ||
        otherChargePercent < 0 || otherChargePercent > 100) {
        throw new RangeError('Booking amount inputs are outside the allowed range.');
    }

    const roundCurrency = amount => Math.round((amount + Number.EPSILON) * 100) / 100;
    const roomSubtotal = roundCurrency(nightlyRent * stayNights * quantity);
    const discountAmount = roundCurrency(roomSubtotal * discount / 100);
    const discountedRoomSubtotal = roundCurrency(Math.max(0, roomSubtotal - discountAmount));
    const otherChargeAmount = roundCurrency(discountedRoomSubtotal * otherChargePercent / 100);
    const amountBeforeTax = roundCurrency(discountedRoomSubtotal + otherChargeAmount);
    // India Hotel GST slab (effective 22 Sep 2025): per room, per night
    // Up to ₹7,500/night -> 5% (no ITC); Above ₹7,500/night -> 18% (ITC available)
    const gstRate = nightlyRent <= 7500 ? 5 : 18;
    // Always inclusive in bill total — GST is split out from total, never added separately
    const priceIncludesTax = taxSettings.priceIncludesTax !== false;
    const gstAmount = roundCurrency(
        priceIncludesTax
            ? amountBeforeTax * gstRate / (100 + gstRate)
            : amountBeforeTax * gstRate / 100
    );
    const taxableAmount = priceIncludesTax
        ? roundCurrency(amountBeforeTax - gstAmount)
        : amountBeforeTax;

    return {
        roomSubtotal,
        discountAmount,
        otherChargeAmount,
        otherChargePercent,
        taxableAmount,
        gstRate,
        gstAmount,
        priceIncludesTax,
        itcEligible: gstRate === 18,
        totalAmount: roundCurrency(priceIncludesTax ? amountBeforeTax : amountBeforeTax + gstAmount)
    };
}

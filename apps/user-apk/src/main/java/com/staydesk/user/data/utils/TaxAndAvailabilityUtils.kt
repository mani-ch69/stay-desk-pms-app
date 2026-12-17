package com.staydesk.user.data.utils

import com.staydesk.user.data.model.BookingAmounts
import com.staydesk.user.data.model.DateCalendarRate
import com.staydesk.user.data.model.GuestBookingRecord
import com.staydesk.user.data.model.RoomCategory
import com.staydesk.user.data.model.TaxSettings
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt

object TaxAndAvailabilityUtils {

    private fun roundCurrency(amount: Double): Double =
        ((amount + 1e-9) * 100.0).roundToInt() / 100.0

    fun formatInr(amount: Double): String {
        val formatter = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
            maximumFractionDigits = 2
            minimumFractionDigits = 0
        }
        return "₹${formatter.format(amount)}"
    }

    fun calculateBookingAmounts(
        roomRent: Double,
        nights: Int,
        roomQuantity: Int = 1,
        discountPercent: Double = 0.0,
        taxSettings: TaxSettings = TaxSettings()
    ): BookingAmounts {
        require(roomRent >= 0.0 && nights >= 1 && roomQuantity >= 1) {
            "Booking amount inputs are outside the allowed range."
        }
        require(discountPercent in 0.0..100.0 && taxSettings.otherChargePercent in 0.0..100.0) {
            "Percentage values must be between 0 and 100."
        }

        val roomSubtotal = roundCurrency(roomRent * nights * roomQuantity)
        val discountAmount = roundCurrency(roomSubtotal * discountPercent / 100.0)
        val discountedRoomSubtotal = roundCurrency(max(0.0, roomSubtotal - discountAmount))
        val otherChargeAmount = roundCurrency(discountedRoomSubtotal * taxSettings.otherChargePercent / 100.0)
        val amountBeforeTax = roundCurrency(discountedRoomSubtotal + otherChargeAmount)
        val gstRate = if (roomRent <= 7500.0) 5 else 18
        val priceIncludesTax = taxSettings.priceIncludesTax
        val gstAmount = roundCurrency(
            if (priceIncludesTax) {
                amountBeforeTax * gstRate / (100.0 + gstRate)
            } else {
                amountBeforeTax * gstRate / 100.0
            }
        )
        val taxableAmount = if (priceIncludesTax) {
            roundCurrency(amountBeforeTax - gstAmount)
        } else {
            amountBeforeTax
        }
        val totalAmount = roundCurrency(
            if (priceIncludesTax) amountBeforeTax else amountBeforeTax + gstAmount
        )

        return BookingAmounts(
            roomSubtotal = roomSubtotal,
            discountAmount = discountAmount,
            otherChargeAmount = otherChargeAmount,
            otherChargePercent = taxSettings.otherChargePercent,
            taxableAmount = taxableAmount,
            gstRate = gstRate,
            gstAmount = gstAmount,
            priceIncludesTax = priceIncludesTax,
            itcEligible = gstRate == 18,
            totalAmount = totalAmount
        )
    }

    fun normalizeRoomIdentifier(value: String?): String {
        return (value ?: "")
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("^room\\s*#?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
    }

    fun bookingMatchesRoom(booking: GuestBookingRecord, room: RoomCategory): Boolean {
        val categoryId = normalizeRoomIdentifier(room.roomCategoryId)
        val bookingCategoryId = normalizeRoomIdentifier(booking.roomCategoryId)
        if (categoryId.isNotEmpty() && bookingCategoryId.isNotEmpty()) {
            return categoryId == bookingCategoryId
        }
        val roomIds = listOf(room.roomNumber, room.roomType)
            .map(::normalizeRoomIdentifier)
            .filter { it.isNotEmpty() }
            .toSet()
        return listOf(booking.roomNumber, booking.roomType)
            .map(::normalizeRoomIdentifier)
            .any { it.isNotEmpty() && it in roomIds }
    }

    fun roomCanFitGuests(room: RoomCategory, adults: Int, children: Int, roomQuantity: Int): Boolean {
        val maxA = room.maxAdults
        val maxC = room.maxChildren
        if (maxA != null && maxA >= 0 && maxC != null && maxC >= 0) {
            return adults <= maxA * roomQuantity && children <= maxC * roomQuantity
        }
        return (max(1, room.maxGuests) * roomQuantity) >= (adults + children)
    }

    fun dateToEpochUtcMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /**
     * Check-in and Check-out run strictly from 12:00 PM (Noon) to Next Day 12:00 PM.
     */
    fun dateToCheckInNoonMillis(date: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): Long =
        date.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()

    /**
     * Active 12:00 PM -> Next Day 12:00 PM rate cycle date:
     * From 12:00 PM onward -> today; before 12:00 PM -> previous day (still inside yesterday's 12 PM - today 12 PM window).
     */
    fun resolveActiveRateCycleDate(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): LocalDate {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        return if (zdt.hour >= 12) zdt.toLocalDate() else zdt.toLocalDate().minusDays(1)
    }

    fun resolveRateForCycleDate(
        cycleDate: LocalDate,
        guestsCount: Int,
        defaultBasePrice: Double?,
        calendarDates: Map<String, DateCalendarRate>
    ): Double? {
        val dateRate = calendarDates[cycleDate.toString()]
            ?: return defaultBasePrice
        val rawBase = dateRate.ratePlanPrices["Standard Rate"]
            ?: dateRate.ratePlanPrices["Base Rate"]
            ?: dateRate.basePrice
        if (rawBase <= 0.0) return defaultBasePrice

        val normalizedGuests = guestsCount.coerceAtLeast(1)
        val tier2 = rawBase * (1.0 + dateRate.twoPeopleIncreasePct.coerceAtLeast(0.0) / 100.0)
        val tier3 = tier2 * (1.0 + dateRate.threePeopleIncreasePct.coerceAtLeast(0.0) / 100.0)
        val tier4 = tier3 * (1.0 + dateRate.fourPeopleIncreasePct.coerceAtLeast(0.0) / 100.0)

        val resolved = when (normalizedGuests) {
            1 -> rawBase
            2 -> tier2
            3 -> tier3
            else -> tier4
        }
        return round(resolved)
    }

    fun calculateStayRoomSubtotal(
        checkIn: LocalDate,
        checkOut: LocalDate,
        roomQuantity: Int,
        guestsCount: Int,
        defaultBasePrice: Double?,
        calendarDates: Map<String, DateCalendarRate>
    ): Pair<Double, Double>? {
        val nights = nightsBetween(checkIn, checkOut)
        if (nights < 1) return null
        val guestsPerRoom = max(1, (guestsCount + roomQuantity - 1) / roomQuantity.coerceAtLeast(1))
        var perRoomSum = 0.0
        for (i in 0 until nights) {
            val cycleDate = checkIn.plusDays(i.toLong())
            val rate = resolveRateForCycleDate(
                cycleDate = cycleDate,
                guestsCount = guestsPerRoom,
                defaultBasePrice = defaultBasePrice,
                calendarDates = calendarDates
            ) ?: return null
            perRoomSum += rate
        }
        val roomSubtotal = roundCurrency(perRoomSum * roomQuantity.coerceAtLeast(1))
        val effectiveNightlyRate = roundCurrency(perRoomSum / nights)
        return roomSubtotal to effectiveNightlyRate
    }

    fun isStayOpenOnDates(
        checkIn: LocalDate,
        checkOut: LocalDate,
        calendarDates: Map<String, DateCalendarRate>
    ): Boolean {
        val nights = nightsBetween(checkIn, checkOut).coerceAtLeast(1)
        for (i in 0 until nights) {
            val dateKey = checkIn.plusDays(i.toLong()).toString()
            if (calendarDates[dateKey]?.isOpen == false) {
                return false
            }
        }
        return true
    }

    fun nightsBetween(checkIn: LocalDate, checkOut: LocalDate): Int =
        ChronoUnit.DAYS.between(checkIn, checkOut).toInt()

    fun getRoomAvailableUnits(
        room: RoomCategory,
        bookings: List<GuestBookingRecord>,
        checkInTime: Long,
        checkOutTime: Long
    ): Int {
        val totalUnits = max(1, room.totalUnits)
        if (!room.isAvailable) return 0

        val bookedUnits = bookings.sumOf { booking ->
            val status = booking.status.uppercase(Locale.ROOT)
            if (status == "CANCELLED" || status == "CANCELED" || !bookingMatchesRoom(booking, room)) {
                0
            } else {
                val bIn = booking.checkInDate
                val bOut = booking.checkOutDate
                if (bIn <= 0L || bOut <= 0L || bIn >= checkOutTime || bOut <= checkInTime) {
                    0
                } else {
                    max(1, booking.roomQuantity)
                }
            }
        }
        return max(0, totalUnits - bookedUnits)
    }
}

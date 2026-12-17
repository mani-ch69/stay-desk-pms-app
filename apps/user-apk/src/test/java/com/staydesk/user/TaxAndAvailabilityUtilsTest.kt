package com.staydesk.user

import com.staydesk.user.data.model.DateCalendarRate
import com.staydesk.user.data.model.GuestBookingRecord
import com.staydesk.user.data.model.RoomCategory
import com.staydesk.user.data.model.TaxSettings
import com.staydesk.user.data.utils.TaxAndAvailabilityUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class TaxAndAvailabilityUtilsTest {

    @Test
    fun `calculateBookingAmounts applies 5 percent GST when nightly rent is 7500 or below`() {
        val amounts = TaxAndAvailabilityUtils.calculateBookingAmounts(
            roomRent = 2000.0,
            nights = 2,
            roomQuantity = 1,
            taxSettings = TaxSettings(priceIncludesTax = false, otherChargePercent = 0.0)
        )
        assertEquals(5, amounts.gstRate)
        assertEquals(4000.0, amounts.roomSubtotal, 0.01)
        assertEquals(200.0, amounts.gstAmount, 0.01)
        assertEquals(4200.0, amounts.totalAmount, 0.01)
        assertFalse(amounts.itcEligible)
    }

    @Test
    fun `calculateBookingAmounts applies 18 percent GST and service charge when rent exceeds 7500`() {
        val amounts = TaxAndAvailabilityUtils.calculateBookingAmounts(
            roomRent = 8000.0,
            nights = 1,
            roomQuantity = 1,
            taxSettings = TaxSettings(priceIncludesTax = true, otherChargePercent = 10.0)
        )
        assertEquals(18, amounts.gstRate)
        assertEquals(800.0, amounts.otherChargeAmount, 0.01)
        assertEquals(8800.0, amounts.totalAmount, 0.01)
        assertTrue(amounts.itcEligible)
    }

    @Test
    fun `getRoomAvailableUnits subtracts overlapping non-cancelled bookings`() {
        val room = RoomCategory(
            roomCategoryId = "deluxe",
            roomNumber = "deluxe",
            roomType = "Deluxe Room",
            totalUnits = 3,
            isAvailable = true
        )
        val checkIn = TaxAndAvailabilityUtils.dateToEpochUtcMillis(LocalDate.of(2026, 12, 20))
        val checkOut = TaxAndAvailabilityUtils.dateToEpochUtcMillis(LocalDate.of(2026, 12, 22))

        val bookings = listOf(
            GuestBookingRecord(
                roomCategoryId = "deluxe",
                roomQuantity = 2,
                checkInDate = checkIn,
                checkOutDate = checkOut,
                status = "BOOKED"
            ),
            GuestBookingRecord(
                roomCategoryId = "deluxe",
                roomQuantity = 1,
                checkInDate = checkIn,
                checkOutDate = checkOut,
                status = "CANCELLED"
            )
        )

        val available = TaxAndAvailabilityUtils.getRoomAvailableUnits(room, bookings, checkIn, checkOut)
        assertEquals(1, available)
    }

    @Test
    fun `active rate cycle switches strictly at 12 PM noon`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val beforeNoon = ZonedDateTime.of(2026, 12, 15, 11, 59, 0, 0, zone).toInstant().toEpochMilli()
        val atNoon = ZonedDateTime.of(2026, 12, 15, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

        assertEquals(LocalDate.of(2026, 12, 14), TaxAndAvailabilityUtils.resolveActiveRateCycleDate(beforeNoon, zone))
        assertEquals(LocalDate.of(2026, 12, 15), TaxAndAvailabilityUtils.resolveActiveRateCycleDate(atNoon, zone))

        val noonMillis = TaxAndAvailabilityUtils.dateToCheckInNoonMillis(LocalDate.of(2026, 12, 14), zone)
        val parsed = Instant.ofEpochMilli(noonMillis).atZone(zone)
        assertEquals(12, parsed.hour)
        assertEquals(0, parsed.minute)
    }

    @Test
    fun `calculateStayRoomSubtotal uses 12 PM to next day 12 PM per-date rates`() {
        val calendarDates = mapOf(
            "2026-12-14" to DateCalendarRate(isOpen = true, basePrice = 1000.0, twoPeopleIncreasePct = 20.0),
            "2026-12-15" to DateCalendarRate(isOpen = true, basePrice = 1500.0, twoPeopleIncreasePct = 20.0)
        )
        val result = TaxAndAvailabilityUtils.calculateStayRoomSubtotal(
            checkIn = LocalDate.of(2026, 12, 14),
            checkOut = LocalDate.of(2026, 12, 16),
            roomQuantity = 1,
            guestsCount = 2,
            defaultBasePrice = 1000.0,
            calendarDates = calendarDates
        )
        assertNotNull(result)
        // Night 1 (14 Dec 12 PM -> 15 Dec 12 PM): 1000 + 20% = 1200
        // Night 2 (15 Dec 12 PM -> 16 Dec 12 PM): 1500 + 20% = 1800
        assertEquals(3000.0, result!!.first, 0.01)
        assertEquals(1500.0, result.second, 0.01)
    }
}

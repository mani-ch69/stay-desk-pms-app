package com.staydesk.user

import com.staydesk.user.data.model.GuestBookingRecord
import com.staydesk.user.data.model.RoomCategory
import com.staydesk.user.data.model.UserProfile
import com.staydesk.user.ui.mergeLiveRoomData
import com.staydesk.user.ui.mergeUserBookings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuestBookingFilterTest {

    @Test
    fun `mergeUserBookings returns empty when user is anonymous`() {
        val anonymous = UserProfile(uid = "anon-123", isAnonymous = true)
        val local = listOf(
            GuestBookingRecord(bookingNumber = "1001", guestUid = "anon-123", timestamp = 100L),
            GuestBookingRecord(bookingNumber = "1002", guestUid = "", timestamp = 200L)
        )
        val live = listOf(
            GuestBookingRecord(bookingNumber = "1003", guestUid = "anon-123", timestamp = 300L)
        )

        val result = mergeUserBookings(anonymous, live, local)
        assertTrue(result.isEmpty())
    }

    @Test
    fun `mergeUserBookings returns empty when uid is blank`() {
        val noUid = UserProfile(uid = "", isAnonymous = false)
        val local = listOf(GuestBookingRecord(bookingNumber = "1001", guestUid = "", timestamp = 100L))

        val result = mergeUserBookings(noUid, emptyList(), local)
        assertTrue(result.isEmpty())
    }

    @Test
    fun `mergeUserBookings isolates bookings to signed-in user and prefers live status`() {
        val userA = UserProfile(uid = "user-a", displayName = "A", isAnonymous = false)
        val local = listOf(
            GuestBookingRecord(bookingNumber = "1001", guestUid = "user-a", status = "BOOKED", timestamp = 100L),
            GuestBookingRecord(bookingNumber = "1002", guestUid = "user-b", status = "BOOKED", timestamp = 200L),
            GuestBookingRecord(bookingNumber = "1003", guestUid = "", status = "BOOKED", timestamp = 300L)
        )
        val live = listOf(
            GuestBookingRecord(bookingNumber = "1001", guestUid = "user-a", status = "CHECKED_IN", timestamp = 100L),
            GuestBookingRecord(bookingNumber = "1004", guestUid = "user-a", status = "BOOKED", timestamp = 400L),
            GuestBookingRecord(bookingNumber = "1005", guestUid = "user-b", status = "BOOKED", timestamp = 500L)
        )

        val result = mergeUserBookings(userA, live, local)
        assertEquals(listOf("1004", "1001"), result.map { it.bookingNumber })
        assertEquals("CHECKED_IN", result.first { it.bookingNumber == "1001" }.status)
    }

    @Test
    fun `mergeLiveRoomData updates basePrice from live admin room while preserving availability`() {
        val searchRooms = listOf(
            RoomCategory(
                roomCategoryId = "101",
                roomNumber = "101",
                roomType = "Room 101",
                basePrice = 1500.0,
                availabilityChecked = true,
                availableUnits = 1,
                requestedUnits = 1,
                canFitGuests = true
            )
        )
        val liveRooms = listOf(
            RoomCategory(
                roomCategoryId = "101",
                roomNumber = "101",
                roomType = "Room 101",
                basePrice = 2800.0,
                isAvailable = true
            )
        )

        val merged = mergeLiveRoomData(searchRooms, liveRooms)
        assertEquals(2800.0, merged.first().basePrice!!, 0.01)
        assertTrue(merged.first().availabilityChecked)
        assertEquals(1, merged.first().availableUnits)
    }

    @Test
    fun `mergeLiveRoomData isolates same room number across different hotels`() {
        val searchRooms = listOf(
            RoomCategory(
                roomCategoryId = "101",
                roomNumber = "101",
                roomType = "Deluxe Room",
                basePrice = 1800.0,
                hotelId = "hotel_alpha",
                hotelName = "Hotel Alpha"
            ),
            RoomCategory(
                roomCategoryId = "101",
                roomNumber = "101",
                roomType = "Suite Room",
                basePrice = 2400.0,
                hotelId = "hotel_beta",
                hotelName = "Hotel Beta"
            )
        )
        val liveRooms = listOf(
            RoomCategory(
                roomCategoryId = "101",
                roomNumber = "101",
                roomType = "Deluxe Room",
                basePrice = 1950.0,
                hotelId = "hotel_alpha",
                hotelName = "Hotel Alpha Updated"
            ),
            RoomCategory(
                roomCategoryId = "101",
                roomNumber = "101",
                roomType = "Suite Room",
                basePrice = 3200.0,
                hotelId = "hotel_beta",
                hotelName = "Hotel Beta Updated"
            )
        )

        val merged = mergeLiveRoomData(searchRooms, liveRooms)
        assertEquals(1950.0, merged[0].basePrice!!, 0.01)
        assertEquals("Hotel Alpha Updated", merged[0].hotelName)
        assertEquals(3200.0, merged[1].basePrice!!, 0.01)
        assertEquals("Hotel Beta Updated", merged[1].hotelName)
    }
}

package com.example.staydesk

import com.example.staydesk.data.PropertyConfig
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.data.model.BusinessDetails
import com.example.staydesk.utils.SecurityManager
import org.junit.Assert.*
import org.junit.Test

class StayDeskUnitTests {

    @Test
    fun securityManager_pinHashIsSaltedAndDeterministic() {
        val salt1 = SecurityManager.generateSalt()
        val salt2 = SecurityManager.generateSalt()
        assertNotEquals(salt1, salt2)

        val hash1a = SecurityManager.hashPin("482910", salt1)
        val hash1b = SecurityManager.hashPin("482910", salt1)
        val hashWrong = SecurityManager.hashPin("000000", salt1)
        val hashDifferentSalt = SecurityManager.hashPin("482910", salt2)

        assertEquals(hash1a, hash1b)
        assertNotEquals("482910", hash1a)
        assertNotEquals(hash1a, hashWrong)
        assertNotEquals(hash1a, hashDifferentSalt)
    }

    @Test
    fun businessDetails_defaultsAreValid() {
        val details = BusinessDetails()
        assertTrue(details.isPropertyOpen)
        assertEquals(5.0, details.gstSlabLowPercent, 0.001)
        assertEquals(18.0, details.gstSlabHighPercent, 0.001)
        assertEquals(7500.0, details.gstThresholdAmount, 0.001)
        assertEquals("12:00 PM", details.checkInTime)
        assertEquals("11:00 AM", details.checkOutTime)
    }

    @Test
    fun propertyConfig_defaultPoliciesExist() {
        val config = PropertyConfig()
        assertEquals(2, config.cancellationPolicies.size)
        assertTrue(config.cancellationPolicies.any { it.isNonRefundable })
        assertTrue(config.cancellationPolicies.any { !it.isNonRefundable && it.freeCancelDays == 7 })
        assertTrue(config.sustainabilityPractices.isNotEmpty())
    }

    @Test
    fun booking_defaultStatusIsBooked() {
        val booking = Booking(guestName = "Test Guest", totalAmount = 2500.0)
        assertEquals(BookingStatus.BOOKED, booking.status)
        assertEquals(2500.0, booking.totalAmount, 0.001)
    }

    @Test
    fun bookingSlipParser_extractsLabeledHandwrittenSlip() {
        val raw = """
            Name: Rajesh Verma
            Mobile: 9876543210
            Room: 102
            Check in: 18/12/2026
            Check out: 20/12/2026
            Guests: 3
            Rent: 1800
            Advance: 500 UPI
            Address: Varanasi UP
            Aadhaar: 1234 5678 9012
        """.trimIndent()

        val result = com.example.staydesk.utils.BookingSlipParser.parse(raw)
        val parsed = result.booking

        assertEquals("Rajesh Verma", parsed.guestName)
        assertEquals("+91 9876543210", parsed.guestPhone)
        assertEquals("102", parsed.roomNumber)
        assertEquals(3, parsed.numberOfGuests)
        assertEquals(1800.0, parsed.roomRent, 0.001)
        assertEquals(500.0, parsed.advancePaid, 0.001)
        assertEquals(3600.0, parsed.totalAmount, 0.001)
        assertEquals("UPI", parsed.paymentMode)
        assertEquals("Varanasi UP", parsed.guestAddress)
        assertEquals("123456789012", parsed.guestIdentities.firstOrNull()?.idNumber)
    }

    @Test
    fun bookingSlipParser_extractsCasualShorthandNote() {
        val raw = """
            Anjali Singh
            +91 91234 56789
            R.No 105 Deluxe
            15 Dec - 17 Dec
            2 pax
            2200/night
            adv 1000 cash
        """.trimIndent()

        val result = com.example.staydesk.utils.BookingSlipParser.parse(raw)
        val parsed = result.booking

        assertEquals("Anjali Singh", parsed.guestName)
        assertEquals("+91 9123456789", parsed.guestPhone)
        assertEquals("105", parsed.roomNumber)
        assertEquals("Deluxe", parsed.roomType)
        assertEquals(2, parsed.numberOfGuests)
        assertEquals(2200.0, parsed.roomRent, 0.001)
        assertEquals(1000.0, parsed.advancePaid, 0.001)
        assertEquals(4400.0, parsed.totalAmount, 0.001)
        assertEquals("Cash", parsed.paymentMode)
    }

    @Test
    fun roomRepository_validatesRoomNumbersNotNames() {
        assertTrue(com.example.staydesk.data.RoomRepository.isValidRoomNumber("101"))
        assertTrue(com.example.staydesk.data.RoomRepository.isValidRoomNumber("Room 102"))
        assertTrue(com.example.staydesk.data.RoomRepository.isValidRoomNumber("101A"))
        assertFalse(com.example.staydesk.data.RoomRepository.isValidRoomNumber("Deluxe Room"))
        assertFalse(com.example.staydesk.data.RoomRepository.isValidRoomNumber("Standard"))
        assertFalse(com.example.staydesk.data.RoomRepository.isValidRoomNumber(""))
    }

    @Test
    fun roomRepository_extractRoomNumberLabels_prefersRoomNumbersAndFiltersNames() {
        val rooms = listOf(
            com.example.staydesk.data.model.Room(roomNumber = "105", roomType = "Deluxe Room"),
            com.example.staydesk.data.model.Room(roomNumber = "Deluxe Room", roomType = "Deluxe Room"),
            com.example.staydesk.data.model.Room(roomNumber = "101", roomType = "Room 101"),
            com.example.staydesk.data.model.Room(roomNumber = "Room 102", roomType = "Standard Room")
        )
        val labels = com.example.staydesk.data.RoomRepository.extractRoomNumberLabels(rooms)
        assertEquals(listOf("Room 101", "Room 102", "Room 105"), labels)
    }

    @Test
    fun propertyConfigRepository_calculatesStandardPersonRatesWithStepIncreases() {
        val rates = com.example.staydesk.data.PropertyConfigRepository.calculateStandardPersonRates(
            basePrice = 1000.0,
            twoPeopleIncreasePct = 20.0,
            threePeopleIncreasePct = 15.0,
            fourPeopleIncreasePct = 10.0
        )
        assertEquals(1000, rates.onePersonPrice)
        assertEquals(1200, rates.twoPeoplePrice)
        assertEquals(1380, rates.threePeoplePrice)
        assertEquals(1518, rates.fourPeoplePrice)
    }

    @Test
    fun propertyConfigRepository_generateMatchingDateKeysFiltersByWeekdays() {
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 14, 10, 0, 0) // Monday 14 Dec 2026
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val from = cal.timeInMillis
        val to = (cal.clone() as java.util.Calendar).apply {
            set(2026, java.util.Calendar.DECEMBER, 20, 10, 0, 0) // Sunday 20 Dec 2026
        }.timeInMillis

        val keys = com.example.staydesk.data.PropertyConfigRepository.generateMatchingDateKeys(
            fromMillis = from,
            toMillis = to,
            enabledDaysOfWeek = setOf(java.util.Calendar.MONDAY, java.util.Calendar.FRIDAY)
        )
        assertEquals(listOf("2026-12-14", "2026-12-18"), keys)
    }

    @Test
    fun propertyConfigRepository_resolves12PmToNextDay12PmCycleRates() {
        val dec14BeforeNoon = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 15, 11, 30, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec15AtNoon = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 15, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertEquals("2026-12-14", com.example.staydesk.data.PropertyConfigRepository.resolveActiveRateCycleDateKey(dec14BeforeNoon))
        assertEquals("2026-12-15", com.example.staydesk.data.PropertyConfigRepository.resolveActiveRateCycleDateKey(dec15AtNoon))

        val checkIn = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 14, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val checkOut = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 15, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        val calendarDates = mapOf(
            "2026-12-14" to com.example.staydesk.data.DateCalendarConfig(isOpen = true, basePrice = 2000.0)
        )
        val rate = com.example.staydesk.data.PropertyConfigRepository.calculateStayNightlyRate(
            checkInMillis = checkIn,
            checkOutMillis = checkOut,
            guestsCount = 2,
            defaultBasePrice = 1500.0,
            calendarDates = calendarDates
        )
        assertEquals(2400.0, rate, 0.01)
    }

    @Test
    fun authRepository_normalizesAttachedPhoneTo10Digits() {
        assertEquals("9876543210", com.example.staydesk.data.AuthRepository.normalizePhone10("+91 9876543210"))
        assertEquals("9876543210", com.example.staydesk.data.AuthRepository.normalizePhone10("919876543210"))
        assertEquals("9876543210", com.example.staydesk.data.AuthRepository.normalizePhone10("9876543210"))
        assertEquals("", com.example.staydesk.data.AuthRepository.normalizePhone10("12345"))
        assertEquals("", com.example.staydesk.data.AuthRepository.normalizePhone10(null))
    }

    @Test
    fun authRepository_detectsPhoneConflictAcrossDifferentGoogleAccounts() {
        val records = listOf(
            mapOf("id" to "uid1", "email" to "owner1@gmail.com", "phone" to "+91 9876543210"),
            mapOf("id" to "uid2", "email" to "owner2@gmail.com", "phone" to "")
        )
        // Same Google user is allowed
        assertNull(
            com.example.staydesk.data.AuthRepository.findPhoneOwnerConflict(
                records = records,
                phone = "9876543210",
                currentUid = "uid1",
                currentEmail = "owner1@gmail.com"
            )
        )
        // Different Google user trying to attach same number is rejected
        assertEquals(
            "owner1@gmail.com",
            com.example.staydesk.data.AuthRepository.findPhoneOwnerConflict(
                records = records,
                phone = "9876543210",
                currentUid = "uid2",
                currentEmail = "owner2@gmail.com"
            )
        )
        // Fresh unique number for second Google user is allowed
        assertNull(
            com.example.staydesk.data.AuthRepository.findPhoneOwnerConflict(
                records = records,
                phone = "9123456789",
                currentUid = "uid2",
                currentEmail = "owner2@gmail.com"
            )
        )
    }

    @Test
    fun authRepository_assignsUniqueHotelIdPerAdminAndPreservesExisting() {
        assertEquals(
            "Ganga_Homes_001",
            com.example.staydesk.data.AuthRepository.resolveOrGenerateHotelId(
                existingHotelId = "Ganga_Homes_001",
                uid = "uid_admin_1",
                email = "admin1@gmail.com"
            )
        )
        val hotelA = com.example.staydesk.data.AuthRepository.resolveOrGenerateHotelId(
            existingHotelId = null,
            uid = "adminUidAlpha1234",
            email = "a@gmail.com"
        )
        val hotelB = com.example.staydesk.data.AuthRepository.resolveOrGenerateHotelId(
            existingHotelId = "",
            uid = "adminUidBeta5678",
            email = "b@gmail.com"
        )
        assertTrue(hotelA.startsWith("hotel_"))
        assertTrue(hotelB.startsWith("hotel_"))
        assertNotEquals(hotelA, hotelB)
    }

    @Test
    fun icalChannelMappingAndModelDefaults() {
        assertEquals("Airbnb", com.example.staydesk.data.RoomRepository.channelDisplayLabel("airbnb"))
        assertEquals("Booking.com", com.example.staydesk.data.RoomRepository.channelDisplayLabel("bookingCom"))
        assertEquals("Agoda", com.example.staydesk.data.RoomRepository.channelDisplayLabel("Agoda"))
        assertEquals("Google Calendar", com.example.staydesk.data.RoomRepository.channelDisplayLabel("googleCalendar"))
        assertEquals("MakeMyTrip", com.example.staydesk.data.RoomRepository.channelDisplayLabel("mmt"))
        assertEquals("Direct", com.example.staydesk.data.RoomRepository.channelDisplayLabel("Direct / Walk-in"))
        assertEquals(0xFFFF5A5FL, com.example.staydesk.data.RoomRepository.channelColorHex("airbnb"))
        assertEquals(0xFF003580L, com.example.staydesk.data.RoomRepository.channelColorHex("booking.com"))
        assertEquals(0xFF1976D2L, com.example.staydesk.data.RoomRepository.channelColorHex(""))

        val room = com.example.staydesk.data.model.Room(
            roomNumber = "101",
            externalIcalUrls = mapOf("airbnb" to "https://www.airbnb.com/calendar/ical/123.ics")
        )
        assertEquals("https://www.airbnb.com/calendar/ical/123.ics", room.externalIcalUrls["airbnb"])

        val directBooking = Booking(guestName = "A")
        assertFalse(directBooking.isExternalSync)
        assertEquals("Direct", directBooking.source)
        assertEquals("", directBooking.externalUid)
    }

    @Test
    fun propertyConfig_defaultAgentsIncludesDirectAndBookingCom() {
        val agents = PropertyConfig.defaultAgents()
        assertTrue(agents.isNotEmpty())
        assertTrue(agents.any { it.name == "Direct / Walk-in" && it.isDefault })
        assertTrue(agents.any { it.name == "Booking.com" && it.category == "OTA" })
        assertTrue(agents.all { it.id.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun channelManagerDefaults_matchesWebChannelsAndBuildsExportUrl() {
        val channels = com.example.staydesk.screens.ChannelManagerDefaults.OTA_CHANNELS
        assertEquals(6, channels.size)
        assertEquals(
            listOf("booking_com", "makemytrip", "goibibo", "agoda", "airbnb", "expedia"),
            channels.map { it.key }
        )
        val allUrl = com.example.staydesk.screens.ChannelManagerDefaults.buildExportUrl("hotel_1", "tok123")
        assertTrue(allUrl.contains("hotel=hotel_1"))
        assertTrue(allUrl.contains("token=tok123"))
        assertFalse(allUrl.contains("room="))

        val roomUrl = com.example.staydesk.screens.ChannelManagerDefaults.buildExportUrl("hotel_1", "tok123", "cat_101")
        assertTrue(roomUrl.contains("room=cat_101"))
    }

    @Test
    fun financeCalculations_matchesWebInclusiveGstAndSummary() {
        val booking5 = Booking(
            id = "b1",
            roomRent = 2000.0,
            roomQuantity = 1,
            checkInDate = 1000L,
            checkOutDate = 1000L + 2 * 86400000L,
            totalAmount = 4200.0,
            advancePaid = 1200.0,
            gstAmount = 0.0,
            status = BookingStatus.BOOKED
        )
        val bd5 = com.example.staydesk.screens.FinanceCalculations.calculateBookingBreakdown(booking5)
        assertEquals(5.0, bd5.gstRatePct, 0.01)
        assertEquals(200.0, bd5.gstAmount, 0.01) // 4200 * 5 / 105 = 200 (strictly included)
        assertEquals(3000.0, bd5.due, 0.01)

        val booking18 = Booking(
            id = "b2",
            roomRent = 10000.0,
            roomQuantity = 1,
            checkInDate = 1000L,
            checkOutDate = 1000L + 86400000L,
            totalAmount = 11800.0,
            advancePaid = 11800.0,
            gstAmount = 0.0,
            status = BookingStatus.COMPLETED
        )
        val cancelled = Booking(id = "b3", totalAmount = 9999.0, status = BookingStatus.CANCELLED)

        val filtered = com.example.staydesk.screens.FinanceCalculations.filterBookingsByRange(
            listOf(booking5, booking18, cancelled),
            range = "All Time"
        )
        val summary = com.example.staydesk.screens.FinanceCalculations.calculateSummary(filtered)
        assertEquals(2, summary.count)
        assertEquals(16000.0, summary.totalRevenue, 0.01)
        assertEquals(13000.0, summary.totalCollected, 0.01)
        assertEquals(3000.0, summary.totalPending, 0.01)
        assertEquals(2000.0, summary.totalGst, 0.01) // 200 + 1800

        val upi = com.example.staydesk.screens.FinanceCalculations.buildUpiPayUri("hotel@okaxis", "Ganga Homes", 500.0)
        assertTrue(upi.startsWith("upi://pay?pa=hotel%40okaxis"))
        assertTrue(upi.contains("am=500.00"))
    }
}

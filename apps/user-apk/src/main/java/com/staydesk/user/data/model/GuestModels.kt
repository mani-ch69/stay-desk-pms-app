package com.staydesk.user.data.model

import java.time.LocalDate
import java.util.Locale

data class RoomAmenityDefinition(
    val id: String,
    val label: String,
    val icon: String
)

data class PropertyAmenityConfig(
    val label: String,
    val selection: String = "None", // "All", "Some", "None"
    val selectedRoomTypes: List<String> = emptyList()
)

object RoomAmenitiesCatalog {
    val ALL: List<RoomAmenityDefinition> = listOf(
        RoomAmenityDefinition("wifi", "Free Wi-Fi", "📶"),
        RoomAmenityDefinition("airConditioning", "Air Conditioning", "❄️"),
        RoomAmenityDefinition("television", "Flat-screen TV", "📺"),
        RoomAmenityDefinition("hotWater", "Hot Water", "🚿"),
        RoomAmenityDefinition("privateBathroom", "Private Bathroom", "🛁"),
        RoomAmenityDefinition("roomService", "Room Service", "🛎️"),
        RoomAmenityDefinition("wardrobe", "Wardrobe", "👔"),
        RoomAmenityDefinition("workDesk", "Work Desk", "🖥️"),
        RoomAmenityDefinition("miniFridge", "Mini Fridge", "🧊"),
        RoomAmenityDefinition("electricKettle", "Electric Kettle", "☕"),
        RoomAmenityDefinition("dailyHousekeeping", "Daily Housekeeping", "🧹"),
        RoomAmenityDefinition("balcony", "Balcony", "🌅"),
        RoomAmenityDefinition("view", "View", "🏞️"),
        RoomAmenityDefinition("terrace", "Terrace", "🏡"),
        RoomAmenityDefinition("toiletPaper", "Toilet Paper", "🧻"),
        RoomAmenityDefinition("towels", "Towels", "🧺"),
        RoomAmenityDefinition("linens", "Linens", "🛏️")
    )

    fun normalize(raw: Map<String, Any?>?): Map<String, Boolean> {
        val map = raw ?: emptyMap()
        return ALL.associate { def -> def.id to (map[def.id] == true) }
    }

    fun definitionForAdminLabel(rawLabel: String): RoomAmenityDefinition {
        val trimmed = rawLabel.trim()
        val key = trimmed.lowercase(Locale.ROOT)
        return when {
            "air conditioning" in key || key == "ac" -> RoomAmenityDefinition("airConditioning", trimmed, "❄️")
            "balcony" in key -> RoomAmenityDefinition("balcony", trimmed, "🌅")
            "view" in key -> RoomAmenityDefinition("view", trimmed, "🏞️")
            "tv" in key || "television" in key -> RoomAmenityDefinition("television", trimmed, "📺")
            "terrace" in key -> RoomAmenityDefinition("terrace", trimmed, "🏡")
            "kettle" in key -> RoomAmenityDefinition("electricKettle", trimmed, "☕")
            "toilet paper" in key -> RoomAmenityDefinition("toiletPaper", trimmed, "🧻")
            "towel" in key -> RoomAmenityDefinition("towels", trimmed, "🧺")
            "linen" in key -> RoomAmenityDefinition("linens", trimmed, "🛏️")
            "wi-fi" in key || "wifi" in key -> RoomAmenityDefinition("wifi", trimmed, "📶")
            "hot water" in key || "geyser" in key -> RoomAmenityDefinition("hotWater", trimmed, "🚿")
            "bathroom" in key -> RoomAmenityDefinition("privateBathroom", trimmed, "🛁")
            "room service" in key -> RoomAmenityDefinition("roomService", trimmed, "🛎️")
            "wardrobe" in key -> RoomAmenityDefinition("wardrobe", trimmed, "👔")
            "desk" in key -> RoomAmenityDefinition("workDesk", trimmed, "🖥️")
            "fridge" in key -> RoomAmenityDefinition("miniFridge", trimmed, "🧊")
            "housekeeping" in key -> RoomAmenityDefinition("dailyHousekeeping", trimmed, "🧹")
            else -> RoomAmenityDefinition(
                id = key.replace(Regex("[^a-z0-9]+"), "_"),
                label = trimmed,
                icon = "✨"
            )
        }
    }

    private fun normalizeRoomIdentifier(value: String): String =
        value.trim()
            .replace(Regex("^room\\s*#?\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
            .lowercase(Locale.ROOT)

    fun roomMatchesSelection(room: RoomCategory, selectedRoomTypes: List<String>): Boolean {
        if (selectedRoomTypes.isEmpty()) return false
        val roomIds = listOf(room.roomNumber, room.roomCategoryId, room.roomType)
            .map(::normalizeRoomIdentifier)
            .filter { it.isNotEmpty() }
            .toSet()
        return selectedRoomTypes.any { selected ->
            val clean = normalizeRoomIdentifier(selected)
            clean.isNotEmpty() && clean in roomIds
        }
    }

    fun resolvePropertyAmenities(
        adminAmenities: Map<String, PropertyAmenityConfig>,
        fallbackBusinessAmenities: Map<String, Boolean>
    ): List<RoomAmenityDefinition> {
        if (adminAmenities.isNotEmpty()) {
            return adminAmenities.values
                .filter { !it.selection.equals("None", ignoreCase = true) && it.selection.isNotBlank() }
                .map { definitionForAdminLabel(it.label) }
        }
        return ALL.filter { fallbackBusinessAmenities[it.id] == true }
    }

    fun resolveRoomAmenities(
        room: RoomCategory,
        adminAmenities: Map<String, PropertyAmenityConfig>,
        fallbackBusinessAmenities: Map<String, Boolean>
    ): List<RoomAmenityDefinition> {
        if (adminAmenities.isNotEmpty()) {
            return adminAmenities.values
                .filter { cfg ->
                    when {
                        cfg.selection.equals("All", ignoreCase = true) -> true
                        cfg.selection.equals("Some", ignoreCase = true) ->
                            roomMatchesSelection(room, cfg.selectedRoomTypes)
                        else -> false
                    }
                }
                .map { definitionForAdminLabel(it.label) }
        }
        val effectiveMap = if (room.amenities.values.any { it }) room.amenities else fallbackBusinessAmenities
        return ALL.filter { effectiveMap[it.id] == true }
    }
}

data class TaxSettings(
    val priceIncludesTax: Boolean = false,
    val otherChargePercent: Double = 0.0
)

data class BusinessDetails(
    val hotelName: String = "Stay Desk",
    val hotelType: String = "Home Stay",
    val starCategory: String = "",
    val address: String = "B-1/150, Assi Ghat Road, Varanasi, Uttar Pradesh 221005",
    val nearbyPlace: String = "",
    val city: String = "Varanasi",
    val state: String = "Uttar Pradesh",
    val pinCode: String = "221005",
    val phone: String = "+91 12345 67890",
    val email: String = "info@staydesk.com",
    val whatsappNumber: String = "",
    val website: String = "",
    val gstNumber: String = "",
    val description: String = "A premium hotel in Varanasi offering comfort, luxury and spiritual experience.",
    val checkInTime: String = "12:00 PM",
    val checkOutTime: String = "11:00 AM",
    val isPropertyOpen: Boolean = true,
    val roomAmenities: Map<String, Boolean> = emptyMap(),
    val taxSettings: TaxSettings = TaxSettings()
)

data class PropertyPhoto(
    val url: String,
    val name: String = "Property photo"
)

data class RoomCategory(
    val roomCategoryId: String,
    val roomNumber: String,
    val roomType: String,
    val totalUnits: Int = 1,
    val isAvailable: Boolean = true,
    val maxGuests: Int = 2,
    val maxAdults: Int? = null,
    val maxChildren: Int? = null,
    val numberOfBeds: Int = 1,
    val numberOfBathrooms: Int = 1,
    val bathroomPrivate: Boolean = true,
    val bedType: String = "King Bed",
    val roomSize: String? = null,
    val basePrice: Double? = null,
    val imageUrl: String = "",
    val amenities: Map<String, Boolean> = emptyMap(),
    val availabilityChecked: Boolean = false,
    val availableUnits: Int = totalUnits,
    val requestedUnits: Int = 1,
    val guestCount: Int = 0,
    val canFitGuests: Boolean = true,
    val hotelId: String = "",
    val hotelName: String = "",
    val hotelAddress: String = "",
    val hotelIsOpen: Boolean = true,
    val hotelPhotos: List<PropertyPhoto> = emptyList()
)

data class HotelBundle(
    val hotelId: String,
    val businessDetails: BusinessDetails = BusinessDetails(),
    val rooms: List<RoomCategory> = emptyList(),
    val photos: List<PropertyPhoto> = emptyList(),
    val bookings: List<GuestBookingRecord> = emptyList(),
    val calendarDates: Map<String, DateCalendarRate> = emptyMap(),
    val propertyAmenities: Map<String, PropertyAmenityConfig> = emptyMap()
)

data class GuestBookingRecord(
    val id: String = "",
    val bookingNumber: String = "",
    val hotelId: String = "",
    val hotelName: String = "",
    val roomCategoryId: String = "",
    val roomNumber: String = "",
    val roomType: String = "",
    val roomQuantity: Int = 1,
    val guestName: String = "",
    val guestPhone: String = "",
    val guestEmail: String = "",
    val guestUid: String = "",
    val checkInDate: Long = 0L,
    val checkOutDate: Long = 0L,
    val roomRent: Double = 0.0,
    val otherChargePercent: Double = 0.0,
    val otherChargeAmount: Double = 0.0,
    val taxableAmount: Double = 0.0,
    val gstRate: Int = 5,
    val gstAmount: Double = 0.0,
    val priceIncludesTax: Boolean = false,
    val itcEligible: Boolean = false,
    val totalAmount: Double = 0.0,
    val advancePaid: Double = 0.0,
    val paymentMode: String = "Online / At Desk",
    val numberOfGuests: Int = 2,
    val numberOfAdults: Int = 2,
    val numberOfChildren: Int = 0,
    val travellingForWork: Boolean = false,
    val travellingWithPets: Boolean = false,
    val status: String = "BOOKED",
    val bookingAgent: String = "User APK",
    val timestamp: Long = System.currentTimeMillis()
)

data class BookingAmounts(
    val roomSubtotal: Double,
    val discountAmount: Double,
    val otherChargeAmount: Double,
    val otherChargePercent: Double,
    val taxableAmount: Double,
    val gstRate: Int,
    val gstAmount: Double,
    val priceIncludesTax: Boolean,
    val itcEligible: Boolean,
    val totalAmount: Double
)

data class AvailabilitySearchResult(
    val rooms: List<RoomCategory>,
    val totalAvailable: Int,
    val message: String,
    val state: String // "success" | "error" | ""
)

data class BookingConfirmation(
    val bookingNumber: String,
    val hotelName: String = "",
    val roomType: String,
    val totalAmount: Double,
    val gstRate: Int,
    val gstAmount: Double,
    val priceIncludesTax: Boolean,
    val otherChargeAmount: Double,
    val checkInDate: String,
    val checkOutDate: String,
    val paymentMode: String = "Online / At Desk",
    val advancePaid: Double = 0.0
)

data class PendingBookingCheckout(
    val room: RoomCategory,
    val roomQuantity: Int,
    val guestCount: Int,
    val checkInDate: LocalDate,
    val checkOutDate: LocalDate,
    val guestName: String,
    val guestPhone: String,
    val amounts: BookingAmounts,
    val paymentRef: String
)

data class UserProfile(
    val uid: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val isAnonymous: Boolean = true
) {
    val initials: String
        get() {
            val source = displayName.ifBlank { email }
            return source.split(Regex("[\\s@._-]+"))
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercaseChar().toString() }
        }
}

enum class ConnectionStatus {
    CONNECTING,
    LIVE_REALTIME_DB,
    CLOUD_SYNC_ACTIVE,
    ERROR
}

data class DateCalendarRate(
    val isOpen: Boolean = true,
    val basePrice: Double = 0.0,
    val twoPeopleIncreasePct: Double = 20.0,
    val threePeopleIncreasePct: Double = 15.0,
    val fourPeopleIncreasePct: Double = 10.0,
    val roomsToSell: Int? = null,
    val ratePlanPrices: Map<String, Double> = emptyMap()
)

package com.example.staydesk.data.model

import com.google.firebase.database.IgnoreExtraProperties
import java.net.URLEncoder
import java.util.UUID

@IgnoreExtraProperties
data class BedItem(
    var bedType: String = "Large double bed (King size) / 151-180 cm wide",
    var count: Int = 1
)

@IgnoreExtraProperties
data class Room(
    var roomCategoryId: String = "", // Canonical Firebase node key (matches Admin Web)
    var roomNumber: String = "", // Primary Room Number / ID (e.g. "101")
    var totalUnits: Int = 1,
    var hotelId: String = "Ganga_Homes_001",
    var qrToken: String = UUID.randomUUID().toString(),
    var roomType: String = "",
    var smokingPolicy: String = "Non-smoking",
    var floorLevel: String = "Ground floor",
    var selectedFloors: List<String> = listOf("Ground floor (0)"),
    var bedType: String = "Large double bed (King size) / 151-180 cm wide",
    var numberOfBeds: Int = 1,
    var additionalBeds: List<BedItem> = emptyList(),
    var maxGuests: Int = 2,
    var maxAdults: Int = 2,
    var maxChildren: Int = 0,
    var numBathrooms: Int = 1,
    var isBathroomPrivate: Boolean = true,
    var roomSize: String = "250 sqft",
    var hasAc: Boolean = true,
    var isBathroomInside: Boolean = true,
    var hasGeyser: Boolean = true,
    var hasKettle: Boolean = true,
    var selectedAmenities: List<String> = listOf("Air Conditioning (AC)", "Free High-Speed Wi-Fi", "Geyser / Hot Water", "Private Attached Bathroom"),
    var amenities: Map<String, Boolean> = emptyMap(),
    var basePrice: Double = 1500.0,
    var baseOccupancy: Int = 2,
    var pricingMode: String = "Recommended",
    var priceAdjustmentPct: Double = 10.0,
    var imageUrl: String = "",
    var isAvailable: Boolean = true,
    var externalIcalUrls: Map<String, String> = emptyMap()
) {
    fun generateWebPortalLink(): String {
        val baseUrl = "https://stay-desk-admin.onrender.com/pages/user.html"
        val encodedHotel = URLEncoder.encode(hotelId, "UTF-8")
        val encodedRoom = URLEncoder.encode(roomNumber, "UTF-8")
        return "$baseUrl?hotel=$encodedHotel&room=$encodedRoom"
    }

    fun generateAppSchemeLink(): String {
        return "staydesk://scan?room=$roomNumber&hotel=$hotelId"
    }
}

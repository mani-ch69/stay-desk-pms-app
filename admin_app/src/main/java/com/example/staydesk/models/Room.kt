package com.example.staydesk.data.model

import java.net.URLEncoder
import java.util.UUID

data class Room(
    var roomNumber: String = "", // Used as Category Name/ID now
    var totalUnits: Int = 1,     // NEW: Number of rooms of this type
    var hotelId: String = "StayDesk_001",
    var qrToken: String = UUID.randomUUID().toString(),
    var roomType: String = "Deluxe Room",
    var smokingPolicy: String = "Non-smoking",
    var floorLevel: String = "Ground floor",
    var bedType: String = "King Size",
    var numberOfBeds: Int = 1,
    var maxGuests: Int = 4,
    var maxAdults: Int = 4,
    var maxChildren: Int = 0,
    var numBathrooms: Int = 1,
    var isBathroomPrivate: Boolean = true,
    var roomSize: String = "250 sqft",
    var hasAc: Boolean = true,
    var isBathroomInside: Boolean = true,
    var hasGeyser: Boolean = true,
    var hasKettle: Boolean = true,
    var selectedAmenities: List<String> = listOf("Air Conditioning (AC)", "Free High-Speed Wi-Fi", "Geyser / Hot Water", "Private Attached Bathroom"),
    var basePrice: Double = 500.0,
    var baseOccupancy: Int = 1,
    var pricingMode: String = "Recommended",
    var priceAdjustmentPct: Double = 10.0,
    var imageUrl: String = "",
    var isAvailable: Boolean = true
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

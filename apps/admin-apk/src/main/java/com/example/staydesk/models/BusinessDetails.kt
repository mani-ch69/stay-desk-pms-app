package com.example.staydesk.data.model

import com.google.firebase.database.IgnoreExtraProperties
import com.google.firebase.database.PropertyName

@IgnoreExtraProperties
data class BusinessDetails(
    var hotelName: String = "",
    var hotelType: String = "",
    var starCategory: String = "",
    var address: String = "",
    var nearbyPlace: String = "",
    var city: String = "",
    var gpsLocation: String = "",
    var state: String = "",
    var pinCode: String = "",
    var phone: String = "",
    var email: String = "",
    var secondaryPhone: String = "",
    var secondaryEmail: String = "",
    var isWhatsAppEnabled: Boolean = true,
    var whatsappNumber: String = "",
    var website: String = "",
    var gstNumber: String = "",
    var gstSlabLowPercent: Double = 5.0,
    var gstSlabHighPercent: Double = 18.0,
    var gstThresholdAmount: Double = 7500.0,
    var serviceChargePercent: Double = 0.0,
    @get:PropertyName("isPropertyOpen")
    @set:PropertyName("isPropertyOpen")
    var isPropertyOpen: Boolean = true,
    var imageUrls: List<String> = emptyList(),
    var description: String = "",
    var checkInTime: String = "12:00 PM",
    var checkOutTime: String = "11:00 AM",
    var isSetupComplete: Boolean = false,
    var isSetupSkipped: Boolean = false
) {
    val propertyName: String get() = hotelName
}

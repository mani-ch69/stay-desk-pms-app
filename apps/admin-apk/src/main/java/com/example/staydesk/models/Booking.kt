package com.example.staydesk.data.model

import com.google.firebase.database.IgnoreExtraProperties
import java.util.UUID

@IgnoreExtraProperties
data class Booking(
    val id: String = UUID.randomUUID().toString(),
    val bookingNumber: String = "",
    val invoiceNumber: String = "",
    val hotelId: String = "Ganga_Homes_001",
    val roomCategoryId: String = "",
    val roomNumber: String = "",
    val roomType: String = "",
    val roomQuantity: Int = 1, // Number of rooms booked in this entry
    val guestName: String = "",
    val guestPhone: String = "",
    val guestEmail: String = "",
    val guestAddress: String = "",
    val idType: String = "Aadhaar Card",
    val idNumber: String = "",
    val bookingSource: String = "Direct / Walk-in",
    val commission: String = "0%",
    val checkInDate: Long = 0L,
    val checkOutDate: Long = 0L,
    val checkInTime: String = "13:00",
    val checkOutTime: String = "11:00",
    val checkInTimeLabel: String = "1:00 PM",
    val checkOutTimeLabel: String = "11:00 AM",
    val roomRent: Double = 0.0,
    val roomSubtotal: Double = 0.0,
    val discount: Double = 0.0,
    val discountAmount: Double = 0.0,
    val otherChargePercent: Double = 0.0,
    val otherChargeAmount: Double = 0.0,
    val taxableAmount: Double = 0.0,
    val gstRate: Int = 5,
    val gstAmount: Double = 0.0,
    val priceIncludesTax: Boolean = true,
    val itcEligible: Boolean = false,
    val totalAmount: Double = 0.0,
    val advancePaid: Double = 0.0,
    val paymentMode: String = "Cash",
    val numberOfGuests: Int = 1,
    val numberOfAdults: Int = 2,
    val numberOfChildren: Int = 0,
    val guestIdentities: List<GuestIdentity> = emptyList(),
    val status: BookingStatus = BookingStatus.BOOKED,
    val bookingAgent: String = "Direct / Walk-in",
    val isFullPay: Boolean = false,
    val upiTransactionId: String = "",
    val receiptNumber: String = "",
    val receivedBy: String = "",
    val paymentType: String = "Advance",
    val paymentDate: Long = System.currentTimeMillis(),
    val extraServices: List<FolioServiceCharge> = emptyList(),
    val timestamp: Long = System.currentTimeMillis(),
    val externalUid: String = "",
    val externalChannel: String = "",
    val isExternalSync: Boolean = false,
    val isManualStatus: Boolean = false,
    val startDate: String = "",
    val endDate: String = "",
    val source: String = "Direct"
) {
    val effectiveStatus: String
        get() {
            val raw = status.name
            if (isManualStatus || raw == "CANCELLED" || raw == "COMPLETED" || raw == "CHECKED_OUT" || raw == "NO_SHOW") {
                return if (raw == "COMPLETED") "CHECKED_OUT" else raw
            }
            if (checkInDate == 0L || checkOutDate == 0L) return raw
            
            val nowMs = System.currentTimeMillis()
            val calCi = java.util.Calendar.getInstance().apply { timeInMillis = checkInDate; set(java.util.Calendar.HOUR_OF_DAY, 12); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }
            val calCo = java.util.Calendar.getInstance().apply { timeInMillis = checkOutDate; set(java.util.Calendar.HOUR_OF_DAY, 12); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }
            
            val ci12PM = calCi.timeInMillis
            val co12PM = calCo.timeInMillis
            val co10AM = co12PM - (2 * 60 * 60 * 1000)
            
            return when {
                nowMs >= co12PM -> "AUTO_CHECKED_OUT"
                nowMs in co10AM until co12PM -> "CHECK_OUT_DUE"
                nowMs in ci12PM until co10AM -> {
                    val calToday = java.util.Calendar.getInstance().apply { timeInMillis = nowMs; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
                    val calCiStart = java.util.Calendar.getInstance().apply { timeInMillis = checkInDate; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
                    if (calToday.timeInMillis > calCiStart.timeInMillis) "STAYOVER" else "CHECK_IN_DUE"
                }
                else -> "CONFIRMED"
            }
        }
}

data class FolioServiceCharge(
    val id: String = UUID.randomUUID().toString(),
    val category: String = "Beverages",
    val title: String = "",
    val amount: Double = 0.0,
    val timestamp: Long = System.currentTimeMillis()
)

data class GuestIdentity(
    val idType: String? = null,
    val idNumber: String? = null,
    val frontPhotoUrl: String? = null,
    val backPhotoUrl: String? = null
)

enum class BookingStatus {
    BOOKED,
    CHECKED_IN,
    COMPLETED,
    CANCELLED,
    BLOCKED
}

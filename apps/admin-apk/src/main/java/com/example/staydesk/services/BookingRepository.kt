package com.example.staydesk.data

import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.utils.NotificationHelper
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object BookingRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private var db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels/Ganga_Homes_001/bookings")
    private val _bookings = MutableStateFlow<List<Booking>>(emptyList())
    val bookings: StateFlow<List<Booking>> = _bookings.asStateFlow()
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    private var listener: ValueEventListener? = null
    private var activeHotelId: String? = null

    private val seenBookingIds = ConcurrentHashMap.newKeySet<String>()
    private val locallyCreatedBookingIds = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var hasLoadedInitialSnapshot = false
    @Volatile
    private var listenerStartedAtMs = 0L

    fun startListening(hotelId: String) {
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
        if (activeHotelId == uid && listener != null) return

        stopListening()
        activeHotelId = uid
        seenBookingIds.clear()
        hasLoadedInitialSnapshot = false
        listenerStartedAtMs = System.currentTimeMillis()
        _isLoading.value = true

        db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("bookings")
        db.keepSynced(true)

        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = mutableListOf<Booking>()
                for (child in snapshot.children) {
                    val manual = parseBookingManually(child, uid)
                    if (manual != null) {
                        list.add(manual)
                    }
                }

                if (!hasLoadedInitialSnapshot) {
                    list.forEach { seenBookingIds.add(it.id) }
                    hasLoadedInitialSnapshot = true
                } else {
                    list.forEach { booking ->
                        if (seenBookingIds.add(booking.id) && shouldNotifyForIncomingBooking(booking)) {
                            NotificationHelper.showNewBookingNotification(booking)
                        }
                    }
                }

                _bookings.value = list
                _isLoading.value = false
            }
            override fun onCancelled(error: DatabaseError) {
                _isLoading.value = false
            }
        }
        db.addValueEventListener(listener!!)
    }

    private fun shouldNotifyForIncomingBooking(booking: Booking): Boolean {
        if (locallyCreatedBookingIds.contains(booking.id)) return false
        val agent = booking.bookingAgent.lowercase(Locale.ROOT)
        val isGuestOrExternal = agent.contains("user") ||
            agent.contains("guest") ||
            agent.contains("online") ||
            agent.contains("web") ||
            agent.contains("apk")
        val isRecentBooked = booking.status == BookingStatus.BOOKED &&
            booking.timestamp >= (listenerStartedAtMs - 120_000L)
        return isGuestOrExternal || isRecentBooked
    }

    private fun readLongFlexible(snap: DataSnapshot, fallback: Long = 0L): Long {
        val raw = snap.value ?: return fallback
        return when (raw) {
            is Number -> raw.toLong()
            is String -> {
                val trimmed = raw.trim()
                trimmed.toLongOrNull()
                    ?: trimmed.toDoubleOrNull()?.toLong()
                    ?: runCatching {
                        java.time.LocalDate.parse(trimmed.take(10))
                            .atTime(12, 0)
                            .atZone(java.time.ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                    }.getOrDefault(fallback)
            }
            else -> fallback
        }
    }

    private fun readDoubleFlexible(snap: DataSnapshot, fallback: Double = 0.0): Double {
        val raw = snap.value ?: return fallback
        return when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.trim().replace(",", "").toDoubleOrNull() ?: fallback
            else -> fallback
        }
    }

    private fun readIntFlexible(snap: DataSnapshot, fallback: Int = 0): Int {
        val raw = snap.value ?: return fallback
        return when (raw) {
            is Number -> raw.toInt()
            is String -> raw.trim().toIntOrNull() ?: raw.trim().toDoubleOrNull()?.toInt() ?: fallback
            else -> fallback
        }
    }

    private fun parseBookingManually(child: DataSnapshot, fallbackHotelId: String): Booking? {
        return try {
            val key = child.key ?: return null
            val guestName = child.child("guestName").getValue(String::class.java)
                ?: child.child("name").getValue(String::class.java) ?: "Guest"
            val guestPhone = child.child("guestPhone").getValue(String::class.java)
                ?: child.child("phone").getValue(String::class.java) ?: ""
            val guestEmail = child.child("guestEmail").getValue(String::class.java) ?: ""
            val guestAddress = child.child("guestAddress").getValue(String::class.java) ?: ""
            val bookingNumber = child.child("bookingNumber").getValue(String::class.java)
                ?: child.child("bookingNo").getValue(String::class.java) ?: ""
            val invoiceNumber = child.child("invoiceNumber").getValue(String::class.java)
                ?: if (bookingNumber.isNotBlank()) "INV-${bookingNumber.takeLast(6).uppercase(Locale.ROOT)}" else ""
            val hotelId = child.child("hotelId").getValue(String::class.java)?.ifBlank { fallbackHotelId } ?: fallbackHotelId
            val roomCategoryId = child.child("roomCategoryId").getValue(String::class.java) ?: ""
            val roomType = child.child("roomType").getValue(String::class.java) ?: ""
            val roomNumber = child.child("roomNumber").getValue(String::class.java)?.ifBlank { "" }
                ?: child.child("roomId").getValue(String::class.java)?.ifBlank { "" }
                ?: roomCategoryId.ifBlank { roomType.ifBlank { "Room" } }
            val roomQuantity = readIntFlexible(child.child("roomQuantity"), 1).coerceAtLeast(1)

            val checkInDate = readLongFlexible(child.child("checkInDate"), readLongFlexible(child.child("checkIn"), 0L))
            val checkOutDate = readLongFlexible(child.child("checkOutDate"), readLongFlexible(child.child("checkOut"), 0L))
            val checkInTime = child.child("checkInTime").getValue(String::class.java)?.ifBlank { "13:00" } ?: "13:00"
            val checkOutTime = child.child("checkOutTime").getValue(String::class.java)?.ifBlank { "11:00" } ?: "11:00"
            val checkInTimeLabel = child.child("checkInTimeLabel").getValue(String::class.java)?.ifBlank { "1:00 PM" } ?: "1:00 PM"
            val checkOutTimeLabel = child.child("checkOutTimeLabel").getValue(String::class.java)?.ifBlank { "11:00 AM" } ?: "11:00 AM"

            val roomRent = readDoubleFlexible(child.child("roomRent"), readDoubleFlexible(child.child("price"), 0.0))
            val roomSubtotal = readDoubleFlexible(child.child("roomSubtotal"), 0.0)
            val discount = readDoubleFlexible(child.child("discount"), 0.0)
            val discountAmount = readDoubleFlexible(child.child("discountAmount"), 0.0)
            val otherChargePercent = readDoubleFlexible(child.child("otherChargePercent"), 0.0)
            val otherChargeAmount = readDoubleFlexible(child.child("otherChargeAmount"), 0.0)
            val taxableAmount = readDoubleFlexible(child.child("taxableAmount"), 0.0)
            val gstRate = readIntFlexible(child.child("gstRate"), if (roomRent <= 7500.0) 5 else 18)
            val gstAmount = readDoubleFlexible(child.child("gstAmount"), 0.0)
            val priceIncludesTax = child.child("priceIncludesTax").getValue(Boolean::class.java) ?: true
            val itcEligible = child.child("itcEligible").getValue(Boolean::class.java) ?: (gstRate == 18)
            val totalAmount = readDoubleFlexible(child.child("totalAmount"), 0.0)
            val advancePaid = readDoubleFlexible(child.child("advancePaid"), 0.0)
            val paymentMode = child.child("paymentMode").getValue(String::class.java) ?: "Cash"
            val isFullPay = child.child("isFullPay").getValue(Boolean::class.java) ?: (totalAmount > 0 && advancePaid >= totalAmount)

            val numberOfAdults = readIntFlexible(child.child("numberOfAdults"), 0)
            val numberOfChildren = readIntFlexible(child.child("numberOfChildren"), 0)
            val rawGuests = readIntFlexible(child.child("numberOfGuests"), (numberOfAdults + numberOfChildren).coerceAtLeast(1))
            val resolvedAdults = if (numberOfAdults > 0) numberOfAdults else rawGuests.coerceAtLeast(1)

            val rootIdType = child.child("idType").getValue(String::class.java) ?: "Aadhaar Card"
            val rootIdNumber = child.child("idNumber").getValue(String::class.java) ?: ""
            val identities = child.child("guestIdentities").children.mapNotNull { idSnap ->
                runCatching {
                    com.example.staydesk.data.model.GuestIdentity(
                        idType = idSnap.child("idType").getValue(String::class.java),
                        idNumber = idSnap.child("idNumber").getValue(String::class.java),
                        frontPhotoUrl = idSnap.child("frontPhotoUrl").getValue(String::class.java),
                        backPhotoUrl = idSnap.child("backPhotoUrl").getValue(String::class.java)
                    )
                }.getOrNull()
            }.ifEmpty {
                if (rootIdNumber.isNotBlank() || rootIdType.isNotBlank()) {
                    listOf(com.example.staydesk.data.model.GuestIdentity(idType = rootIdType, idNumber = rootIdNumber))
                } else emptyList()
            }

            val extraServices = child.child("extraServices").children.mapNotNull { svcSnap ->
                runCatching {
                    com.example.staydesk.data.model.FolioServiceCharge(
                        id = svcSnap.child("id").getValue(String::class.java) ?: (svcSnap.key ?: java.util.UUID.randomUUID().toString()),
                        category = svcSnap.child("category").getValue(String::class.java) ?: "Service",
                        title = svcSnap.child("title").getValue(String::class.java) ?: "",
                        amount = readDoubleFlexible(svcSnap.child("amount"), 0.0),
                        timestamp = readLongFlexible(svcSnap.child("timestamp"), System.currentTimeMillis())
                    )
                }.getOrNull()
            }

            val rawStatus = child.child("status").getValue(String::class.java) ?: "BOOKED"
            val status = parseStatus(rawStatus)
            val bookingSource = child.child("bookingSource").getValue(String::class.java)?.ifBlank { "" }
                ?: child.child("source").getValue(String::class.java)?.ifBlank { "" }
                ?: child.child("bookingAgent").getValue(String::class.java)?.ifBlank { "Direct / Walk-in" }
                ?: "Direct / Walk-in"
            val bookingAgent = child.child("bookingAgent").getValue(String::class.java)?.ifBlank { bookingSource } ?: bookingSource
            val commission = child.child("commission").getValue(String::class.java)?.ifBlank { "0%" } ?: "0%"
            val timestamp = readLongFlexible(child.child("timestamp"), readLongFlexible(child.child("createdAt"), System.currentTimeMillis()))
            val paymentDate = readLongFlexible(child.child("paymentDate"), timestamp)
            val externalUid = child.child("externalUid").getValue(String::class.java)?.trim().orEmpty()
                .ifBlank { child.child("uid").getValue(String::class.java)?.trim().orEmpty() }
            val externalChannel = child.child("externalChannel").getValue(String::class.java)?.trim().orEmpty()
            val isExternalSync = child.child("isExternalSync").getValue(Boolean::class.java)
                ?: externalChannel.isNotBlank()
            val startDate = child.child("startDate").getValue(String::class.java)?.trim().orEmpty()
            val endDate = child.child("endDate").getValue(String::class.java)?.trim().orEmpty()
            val source = child.child("source").getValue(String::class.java)?.trim().orEmpty()
                .ifBlank { bookingSource }

            Booking(
                id = child.child("id").getValue(String::class.java)?.ifBlank { key } ?: key,
                bookingNumber = bookingNumber,
                invoiceNumber = invoiceNumber,
                hotelId = hotelId,
                roomCategoryId = roomCategoryId,
                roomNumber = roomNumber,
                roomType = roomType,
                roomQuantity = roomQuantity,
                guestName = guestName,
                guestPhone = guestPhone,
                guestEmail = guestEmail,
                guestAddress = guestAddress,
                idType = rootIdType.ifBlank { identities.firstOrNull()?.idType ?: "Aadhaar Card" },
                idNumber = rootIdNumber.ifBlank { identities.firstOrNull()?.idNumber ?: "" },
                bookingSource = bookingSource,
                commission = commission,
                checkInDate = checkInDate,
                checkOutDate = checkOutDate,
                checkInTime = checkInTime,
                checkOutTime = checkOutTime,
                checkInTimeLabel = checkInTimeLabel,
                checkOutTimeLabel = checkOutTimeLabel,
                roomRent = roomRent,
                roomSubtotal = roomSubtotal,
                discount = discount,
                discountAmount = discountAmount,
                otherChargePercent = otherChargePercent,
                otherChargeAmount = otherChargeAmount,
                taxableAmount = taxableAmount,
                gstRate = gstRate,
                gstAmount = gstAmount,
                priceIncludesTax = priceIncludesTax,
                itcEligible = itcEligible,
                totalAmount = totalAmount,
                advancePaid = advancePaid,
                paymentMode = paymentMode,
                numberOfGuests = rawGuests.coerceAtLeast(1),
                numberOfAdults = resolvedAdults,
                numberOfChildren = numberOfChildren.coerceAtLeast(0),
                guestIdentities = identities,
                status = status,
                bookingAgent = bookingAgent,
                isFullPay = isFullPay,
                upiTransactionId = child.child("upiTransactionId").getValue(String::class.java) ?: "",
                receiptNumber = child.child("receiptNumber").getValue(String::class.java) ?: "",
                receivedBy = child.child("receivedBy").getValue(String::class.java) ?: "",
                paymentType = child.child("paymentType").getValue(String::class.java) ?: "Advance",
                paymentDate = paymentDate,
                extraServices = extraServices,
                timestamp = timestamp,
                externalUid = externalUid,
                externalChannel = externalChannel,
                isExternalSync = isExternalSync,
                startDate = startDate,
                endDate = endDate,
                source = source
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun parseStatus(statusStr: String): BookingStatus {
        return try {
            val upper = statusStr.uppercase(Locale.ROOT).trim()
            when (upper) {
                "BOOKED", "CONFIRMED", "RESERVED", "PENDING" -> BookingStatus.BOOKED
                "CHECKED_IN", "CHECKEDIN", "OCCUPIED" -> BookingStatus.CHECKED_IN
                "COMPLETED", "CHECKED_OUT", "CHECKEDOUT" -> BookingStatus.COMPLETED
                "CANCELLED", "CANCELED" -> BookingStatus.CANCELLED
                "BLOCKED" -> BookingStatus.BLOCKED
                else -> BookingStatus.valueOf(upper)
            }
        } catch (e: Exception) {
            BookingStatus.BOOKED
        }
    }

    private fun stopListening() {
        listener?.let { db.removeEventListener(it) }
        listener = null
        activeHotelId = null
        seenBookingIds.clear()
        hasLoadedInitialSnapshot = false
    }

    fun addBooking(booking: Booking) {
        val sessionHotelId = HotelSession.hotelId.value?.takeIf { it.isNotBlank() }
        val hId = when {
            booking.hotelId.isNotBlank() &&
                !(booking.hotelId == "Ganga_Homes_001" && sessionHotelId != null && sessionHotelId != "Ganga_Homes_001") ->
                booking.hotelId
            sessionHotelId != null -> sessionHotelId
            else -> "Ganga_Homes_001"
        }
        val bookingId = if (booking.id.isBlank()) java.util.UUID.randomUUID().toString() else booking.id
        val randomNum = if (booking.bookingNumber.isBlank()) (1_000_000_000L..9_999_999_999L).random().toString() else booking.bookingNumber
        val rNum = if (booking.roomNumber.isBlank()) booking.roomType.ifBlank { "101" } else booking.roomNumber

        val finalBooking = booking.copy(
            id = bookingId,
            hotelId = hId,
            bookingNumber = randomNum,
            roomNumber = rNum
        )

        locallyCreatedBookingIds.add(finalBooking.id)
        seenBookingIds.add(finalBooking.id)

        // Write to Firebase Realtime Database
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("bookings")
        targetDb.child(finalBooking.id).setValue(finalBooking)
        
        // Log event to Google Analytics
        com.example.staydesk.utils.AnalyticsHelper.logBookingCreated(finalBooking.id, finalBooking.totalAmount, finalBooking.roomType)
        
        // Optimistic UI update
        val currentList = _bookings.value.toMutableList()
        val index = currentList.indexOfFirst { it.id == finalBooking.id }
        if (index >= 0) {
            currentList[index] = finalBooking
        } else {
            currentList.add(0, finalBooking)
        }
        _bookings.value = currentList
    }

    fun updateBookingStatus(id: String, status: BookingStatus) {
        val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("bookings")
        targetDb.child(id).child("status").setValue(status.name)
        
        // Optimistic UI update
        _bookings.value = _bookings.value.map { b ->
            if (b.id == id) b.copy(status = status) else b
        }
    }

    fun checkInGuest(bookingId: String, idPhotoUrl: String) {
        val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("bookings")
        val updates = mapOf(
            "status" to BookingStatus.CHECKED_IN.name,
            "guestIdentities/0/frontPhotoUrl" to idPhotoUrl
        )
        targetDb.child(bookingId).updateChildren(updates)
    }

    fun deleteBooking(id: String) {
        val hId = HotelSession.hotelId.value?.takeIf { it.isNotBlank() } ?: return
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("bookings")
        targetDb.child(id).removeValue()
        _bookings.value = _bookings.value.filter { it.id != id }
    }

    fun deleteAllBookings() {
        val hId = HotelSession.hotelId.value?.takeIf { it.isNotBlank() } ?: return
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("bookings")
        targetDb.removeValue()
        _bookings.value = emptyList()
    }

    fun clearData() {
        stopListening()
        _bookings.value = emptyList()
        _isLoading.value = false
    }
}

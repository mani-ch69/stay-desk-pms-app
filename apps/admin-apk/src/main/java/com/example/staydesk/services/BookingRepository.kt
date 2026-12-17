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

        db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("bookings")
        db.keepSynced(true)

        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = mutableListOf<Booking>()
                for (child in snapshot.children) {
                    try {
                        var booking = child.getValue(Booking::class.java)
                        if (booking != null) {
                            val key = child.key ?: ""
                            val validId = if (booking.id.isNotBlank()) booking.id else key
                            val validHotel = if (booking.hotelId.isNotBlank()) booking.hotelId else uid
                            val sourceFallback = child.child("source").getValue(String::class.java)
                            val resolvedAgent = when {
                                booking.bookingAgent.isNotBlank() && booking.bookingAgent != "Manual Booking" -> booking.bookingAgent
                                !sourceFallback.isNullOrBlank() -> sourceFallback
                                else -> booking.bookingAgent
                            }
                            booking = booking.copy(
                                id = validId,
                                hotelId = validHotel,
                                bookingAgent = resolvedAgent
                            )
                            list.add(booking)
                        } else {
                            val manual = parseBookingManually(child, uid)
                            if (manual != null) list.add(manual)
                        }
                    } catch (e: Exception) {
                        val manual = parseBookingManually(child, uid)
                        if (manual != null) list.add(manual)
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
            }
            override fun onCancelled(error: DatabaseError) {}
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

    private fun parseBookingManually(child: DataSnapshot, fallbackHotelId: String): Booking? {
        return try {
            val key = child.key ?: return null
            val guestName = child.child("guestName").getValue(String::class.java)
                ?: child.child("name").getValue(String::class.java) ?: "Guest"
            val guestPhone = child.child("guestPhone").getValue(String::class.java)
                ?: child.child("phone").getValue(String::class.java) ?: ""
            val guestAddress = child.child("guestAddress").getValue(String::class.java) ?: ""
            val bookingNumber = child.child("bookingNumber").getValue(String::class.java)
                ?: child.child("bookingNo").getValue(String::class.java) ?: ""
            val hotelId = child.child("hotelId").getValue(String::class.java) ?: fallbackHotelId
            val roomNumber = child.child("roomNumber").getValue(String::class.java)
                ?: child.child("roomId").getValue(String::class.java) ?: "101"
            val roomType = child.child("roomType").getValue(String::class.java) ?: ""
            val roomQuantity = (child.child("roomQuantity").getValue(Long::class.java) ?: 1L).toInt()

            val checkInDate = child.child("checkInDate").getValue(Long::class.java)
                ?: child.child("checkIn").getValue(Long::class.java) ?: 0L
            val checkOutDate = child.child("checkOutDate").getValue(Long::class.java)
                ?: child.child("checkOut").getValue(Long::class.java) ?: 0L

            val roomRent = (child.child("roomRent").getValue(Double::class.java)
                ?: child.child("price").getValue(Double::class.java) ?: 0.0)
            val totalAmount = (child.child("totalAmount").getValue(Double::class.java) ?: 0.0)
            val advancePaid = (child.child("advancePaid").getValue(Double::class.java) ?: 0.0)
            val paymentMode = child.child("paymentMode").getValue(String::class.java) ?: "Cash"
            val numberOfGuests = (child.child("numberOfGuests").getValue(Long::class.java) ?: 1L).toInt()

            val rawStatus = child.child("status").getValue(String::class.java) ?: "BOOKED"
            val status = parseStatus(rawStatus)
            val bookingAgent = child.child("bookingAgent").getValue(String::class.java)
                ?: child.child("source").getValue(String::class.java) ?: "Manual Booking"
            val discount = (child.child("discount").getValue(Double::class.java) ?: 0.0)
            val timestamp = child.child("timestamp").getValue(Long::class.java)
                ?: child.child("createdAt").getValue(Long::class.java) ?: System.currentTimeMillis()

            Booking(
                id = key,
                bookingNumber = bookingNumber,
                hotelId = hotelId,
                roomNumber = roomNumber,
                roomType = roomType,
                roomQuantity = roomQuantity,
                guestName = guestName,
                guestPhone = guestPhone,
                guestAddress = guestAddress,
                checkInDate = checkInDate,
                checkOutDate = checkOutDate,
                roomRent = roomRent,
                totalAmount = totalAmount,
                advancePaid = advancePaid,
                paymentMode = paymentMode,
                numberOfGuests = numberOfGuests,
                status = status,
                bookingAgent = bookingAgent,
                discount = discount,
                timestamp = timestamp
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
        val hId = if (booking.hotelId.isNotBlank()) booking.hotelId else (HotelSession.hotelId.value ?: "Ganga_Homes_001")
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
    }
}

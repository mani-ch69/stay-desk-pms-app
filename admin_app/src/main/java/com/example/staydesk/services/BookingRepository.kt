package com.example.staydesk.data

import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object BookingRepository {
    private val dbUrl = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app/"
    private var db = com.google.firebase.database.FirebaseDatabase.getInstance(dbUrl).getReference("hotels/StayDesk_001/bookings")
    private val _bookings = MutableStateFlow<List<Booking>>(emptyList())
    val bookings: StateFlow<List<Booking>> = _bookings.asStateFlow()
    private var listener: ValueEventListener? = null

    fun startListening(hotelId: String) {
        stopListening()
        db = FirebaseDatabase.getInstance(dbUrl).getReference("hotels").child(hotelId).child("bookings")
        // Optimization: Enable offline persistence for faster subsequent loads
        db.keepSynced(true)
        
        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                // Optimization: Efficient mapping using sequence for large datasets
                val list = snapshot.children.asSequence()
                    .mapNotNull { child ->
                        val b = child.getValue(Booking::class.java)
                        b?.let {
                            val key = child.key ?: ""
                            val validId = if (it.id.isNotBlank()) it.id else key
                            it.copy(id = validId)
                        }
                    }
                    .toList()
                _bookings.value = list
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        db.addValueEventListener(listener!!)
    }

    private fun stopListening() {
        listener?.let { db.removeEventListener(it) }
        listener = null
    }

    fun addBooking(booking: Booking) {
        val hId = if (booking.hotelId.isNotBlank()) booking.hotelId else (HotelSession.hotelId.value ?: "StayDesk_001")
        val bookingId = if (booking.id.isBlank()) java.util.UUID.randomUUID().toString() else booking.id
        val randomNum = if (booking.bookingNumber.isBlank()) (1_000_000_000L..9_999_999_999L).random().toString() else booking.bookingNumber
        val rNum = if (booking.roomNumber.isBlank()) booking.roomType.ifBlank { "101" } else booking.roomNumber
        
        val finalBooking = booking.copy(
            id = bookingId,
            hotelId = hId,
            bookingNumber = randomNum,
            roomNumber = rNum
        )

        // Write to Firebase Realtime Database
        val targetDb = FirebaseDatabase.getInstance(dbUrl).getReference("hotels").child(hId).child("bookings")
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
        val hId = HotelSession.hotelId.value ?: "StayDesk_001"
        val targetDb = FirebaseDatabase.getInstance(dbUrl).getReference("hotels").child(hId).child("bookings")
        targetDb.child(id).child("status").setValue(status)
        
        // Optimistic UI update
        _bookings.value = _bookings.value.map { b ->
            if (b.id == id) b.copy(status = status) else b
        }
    }

    fun checkInGuest(bookingId: String, idPhotoUrl: String) {
        val hId = HotelSession.hotelId.value ?: "StayDesk_001"
        val targetDb = FirebaseDatabase.getInstance(dbUrl).getReference("hotels").child(hId).child("bookings")
        val updates = mapOf(
            "status" to BookingStatus.CHECKED_IN,
            "guestIdentities/0/frontPhotoUrl" to idPhotoUrl
        )
        targetDb.child(bookingId).updateChildren(updates)
    }

    fun deleteBooking(id: String) {
        val hId = HotelSession.hotelId.value ?: "StayDesk_001"
        val targetDb = FirebaseDatabase.getInstance(dbUrl).getReference("hotels").child(hId).child("bookings")
        targetDb.child(id).removeValue()

        // Also clean up default fallback path if different
        if (hId != "StayDesk_001") {
            FirebaseDatabase.getInstance(dbUrl).getReference("hotels/StayDesk_001/bookings").child(id).removeValue()
        }
        
        // Optimistic UI update so Calendar, Guest Ledger, Dashboard & Bookings all update instantly!
        _bookings.value = _bookings.value.filter { it.id != id }
    }

    fun deleteAllBookings() {
        val hId = HotelSession.hotelId.value ?: "StayDesk_001"
        val targetDb = FirebaseDatabase.getInstance(dbUrl).getReference("hotels").child(hId).child("bookings")
        targetDb.removeValue()

        if (hId != "StayDesk_001") {
            FirebaseDatabase.getInstance(dbUrl).getReference("hotels/StayDesk_001/bookings").removeValue()
        }

        _bookings.value = emptyList()
    }

    fun clearData() {
        stopListening()
        _bookings.value = emptyList()
    }
}

package com.example.staydesk.data

import com.example.staydesk.data.model.Staff
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object StaffRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private var db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels/Ganga_Homes_001/staff")
    private val _staffList = MutableStateFlow<List<Staff>>(emptyList())
    val staffList: StateFlow<List<Staff>> = _staffList.asStateFlow()
    private var listener: ValueEventListener? = null

    fun startListening(hotelId: String) {
        stopListening()
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
        db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("staff")
        db.keepSynced(true)

        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = mutableListOf<Staff>()
                for (child in snapshot.children) {
                    try {
                        val staff = child.getValue(Staff::class.java)
                        if (staff != null) {
                            val validId = if (staff.id.isNotBlank()) staff.id else (child.key ?: "")
                            list.add(staff.copy(id = validId, hotelId = uid))
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                _staffList.value = list.sortedBy { it.name }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        db.addValueEventListener(listener!!)
    }

    private fun stopListening() {
        listener?.let { db.removeEventListener(it) }
        listener = null
    }

    fun addStaff(staff: Staff) {
        val hId = if (staff.hotelId.isNotBlank()) staff.hotelId else (HotelSession.hotelId.value ?: "Ganga_Homes_001")
        val staffId = if (staff.id.isBlank()) java.util.UUID.randomUUID().toString() else staff.id
        val finalStaff = staff.copy(id = staffId, hotelId = hId)

        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("staff")
        targetDb.child(finalStaff.id).setValue(finalStaff)

        val current = _staffList.value.toMutableList()
        val idx = current.indexOfFirst { it.id == finalStaff.id }
        if (idx >= 0) current[idx] = finalStaff else current.add(0, finalStaff)
        _staffList.value = current
    }

    fun updateStaff(staff: Staff) {
        addStaff(staff)
    }

    fun deleteStaff(id: String) {
        val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("staff")
        targetDb.child(id).removeValue()

        _staffList.value = _staffList.value.filter { it.id != id }
    }

    fun clearData() {
        stopListening()
        _staffList.value = emptyList()
    }
}

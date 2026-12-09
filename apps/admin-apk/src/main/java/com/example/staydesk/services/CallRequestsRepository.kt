package com.example.staydesk.data

import com.example.staydesk.data.model.CallRequest
import com.example.staydesk.data.model.CallStatus
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object CallRequestsRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private var db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels/Ganga_Homes_001/call_requests")
    private val _callRequests = MutableStateFlow<List<CallRequest>>(emptyList())
    val callRequests: StateFlow<List<CallRequest>> = _callRequests.asStateFlow()
    private var listener: ValueEventListener? = null

    fun startListening(hotelId: String) {
        stopListening()
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
        db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("call_requests")
        db.keepSynced(true)

        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = mutableListOf<CallRequest>()
                for (child in snapshot.children) {
                    try {
                        val call = child.getValue(CallRequest::class.java)
                        if (call != null) {
                            val validId = if (call.id.isNotBlank()) call.id else (child.key ?: "")
                            list.add(call.copy(id = validId))
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                _callRequests.value = list.sortedByDescending { it.timestamp }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        db.addValueEventListener(listener!!)
    }

    private fun stopListening() {
        listener?.let { db.removeEventListener(it) }
        listener = null
    }

    fun updateCallStatus(callId: String, newStatus: CallStatus) {
        val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("call_requests")
        targetDb.child(callId).child("status").setValue(newStatus.name)

        _callRequests.value = _callRequests.value.map { call ->
            if (call.id == callId) call.copy(status = newStatus) else call
        }
    }

    fun clearData() {
        stopListening()
        _callRequests.value = emptyList()
    }
}

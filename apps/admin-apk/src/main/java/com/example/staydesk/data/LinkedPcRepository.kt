package com.example.staydesk.data

import com.example.staydesk.data.model.LinkedPc
import com.google.firebase.database.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object LinkedPcRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private val _linkedPcs = MutableStateFlow<List<LinkedPc>>(emptyList())
    val linkedPcs: StateFlow<List<LinkedPc>> = _linkedPcs.asStateFlow()

    private var currentHotelId: String = "Ganga_Homes_001"
    private var pcListener: ValueEventListener? = null
    private var pcRef: DatabaseReference? = null

    fun startListening(hotelId: String) {
        currentHotelId = hotelId.ifBlank { "Ganga_Homes_001" }
        pcRef = FirebaseDatabase.getInstance(DB_URL)
            .getReference("hotels")
            .child(currentHotelId)
            .child("linked_pcs")

        pcListener?.let { pcRef?.removeEventListener(it) }

        pcListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = mutableListOf<LinkedPc>()
                for (child in snapshot.children) {
                    val pc = child.getValue(LinkedPc::class.java)
                    if (pc != null) {
                        list.add(pc.copy(id = child.key ?: pc.id))
                    }
                }
                _linkedPcs.value = list.sortedByDescending { it.connectedAt }
            }

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("LinkedPcRepo", "Error: ${error.message}")
            }
        }
        pcRef?.addValueEventListener(pcListener!!)
    }

    fun addPc(pcName: String, adminName: String) {
        val ref = pcRef ?: FirebaseDatabase.getInstance(DB_URL)
            .getReference("hotels")
            .child(currentHotelId)
            .child("linked_pcs")

        val newId = ref.push().key ?: System.currentTimeMillis().toString()
        val pc = LinkedPc(
            id = newId,
            pcName = pcName,
            connectedAt = System.currentTimeMillis(),
            adminName = adminName
        )
        ref.child(newId).setValue(pc)
    }

    fun removePc(pcId: String) {
        pcRef?.child(pcId)?.removeValue()
    }

    fun clearData() {
        pcListener?.let { pcRef?.removeEventListener(it) }
        pcListener = null
        pcRef = null
        _linkedPcs.value = emptyList()
    }
}

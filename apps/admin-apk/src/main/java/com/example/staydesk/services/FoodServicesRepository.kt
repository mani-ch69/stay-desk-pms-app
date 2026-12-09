package com.example.staydesk.data

import com.example.staydesk.data.model.MenuItem
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object FoodServicesRepository {
    private val rootDb by lazy { FirebaseDatabase.getInstance().getReference("food_services") }
    private var db = rootDb
    private val _foodItems = MutableStateFlow<List<MenuItem>>(emptyList())
    val foodItems: StateFlow<List<MenuItem>> = _foodItems.asStateFlow()
    private var listener: ValueEventListener? = null

    fun startListening(hotelId: String) {
        stopListening()
        db = FirebaseDatabase.getInstance().getReference("hotels").child(hotelId).child("food_services")
        db.keepSynced(true)
        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.asSequence()
                    .mapNotNull { it.getValue(MenuItem::class.java) }
                    .toList()
                _foodItems.value = list
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        db.addValueEventListener(listener!!)
    }

    private fun stopListening() {
        listener?.let { db.removeEventListener(it) }
        listener = null
    }

    fun addFoodItem(item: MenuItem) {
        val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance().getReference("hotels").child(hId).child("food_services")
        targetDb.child(item.id).setValue(item)
    }

    fun updateFoodItem(item: MenuItem) {
        val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance().getReference("hotels").child(hId).child("food_services")
        targetDb.child(item.id).setValue(item)
    }

    fun deleteFoodItem(id: String) {
        val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance().getReference("hotels").child(hId).child("food_services")
        targetDb.child(id).removeValue()
    }

    fun toggleAvailability(id: String) {
        val item = _foodItems.value.find { it.id == id }
        item?.let {
            val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
            val targetDb = FirebaseDatabase.getInstance().getReference("hotels").child(hId).child("food_services")
            targetDb.child(id).child("isAvailable").setValue(!it.isAvailable)
        }
    }

    fun clearData() {
        stopListening()
        _foodItems.value = emptyList()
    }
}

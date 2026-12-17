package com.example.staydesk.data

import com.example.staydesk.data.model.Order
import com.example.staydesk.data.model.OrderStatus
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object OrdersRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private var db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels/Ganga_Homes_001/orders")
    private val _orders = MutableStateFlow<List<Order>>(emptyList())
    val orders: StateFlow<List<Order>> = _orders.asStateFlow()
    private var listener: ValueEventListener? = null

    fun startListening(hotelId: String) {
        stopListening()
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
        db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("orders")
        db.keepSynced(true)

        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = mutableListOf<Order>()
                for (child in snapshot.children) {
                    try {
                        val order = child.getValue(Order::class.java)
                        if (order != null) {
                            val validId = if (order.id.isNotBlank()) order.id else (child.key ?: "")
                            list.add(order.copy(id = validId))
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                _orders.value = list.sortedByDescending { it.timestamp }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        db.addValueEventListener(listener!!)
    }

    private fun stopListening() {
        listener?.let { db.removeEventListener(it) }
        listener = null
    }

    fun addOrder(order: Order, onComplete: (Boolean) -> Unit = {}) {
        val hId = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        val finalOrder = if (order.id.isBlank()) {
            order.copy(id = java.util.UUID.randomUUID().toString())
        } else order

        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("orders")
        targetDb.child(finalOrder.id).setValue(finalOrder)
            .addOnCompleteListener { task -> onComplete(task.isSuccessful) }

        val updated = (_orders.value.filterNot { it.id == finalOrder.id } + finalOrder)
            .sortedByDescending { it.timestamp }
        _orders.value = updated
    }

    fun updateOrderStatus(orderId: String, newStatus: OrderStatus) {
        val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("orders")
        targetDb.child(orderId).child("status").setValue(newStatus.name)

        _orders.value = _orders.value.map { order ->
            if (order.id == orderId) order.copy(status = newStatus) else order
        }
    }

    fun clearData() {
        stopListening()
        _orders.value = emptyList()
    }
}

package com.example.staydesk.data

import com.example.staydesk.data.model.BusinessDetails
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object BusinessDetailsRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private val rootDb by lazy { com.google.firebase.database.FirebaseDatabase.getInstance(DB_URL).getReference("business_details") }
    private var db = rootDb
    private val _details = MutableStateFlow(BusinessDetails())
    val details: StateFlow<BusinessDetails> = _details.asStateFlow()
    private var listener: ValueEventListener? = null
    private var appContext: android.content.Context? = null

    fun init(context: android.content.Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences("StayDeskBusinessPrefs", android.content.Context.MODE_PRIVATE)
        val hotelName = prefs.getString("hotelName", "") ?: ""
        val hotelType = prefs.getString("hotelType", "Hotel") ?: "Hotel"
        val starCategory = prefs.getString("starCategory", "3 Star") ?: "3 Star"
        val address = prefs.getString("address", "") ?: ""
        val nearbyPlace = prefs.getString("nearbyPlace", "") ?: ""
        val city = prefs.getString("city", "") ?: ""
        val state = prefs.getString("state", "UP") ?: "UP"
        val pinCode = prefs.getString("pinCode", "") ?: ""
        val phone = prefs.getString("phone", "") ?: ""
        val email = prefs.getString("email", "") ?: ""
        val isWhatsAppEnabled = prefs.getBoolean("isWhatsAppEnabled", true)
        val whatsappNumber = prefs.getString("whatsappNumber", "") ?: ""
        val website = prefs.getString("website", "") ?: ""
        val gstNumber = prefs.getString("gstNumber", "") ?: ""
        val checkInTime = prefs.getString("checkInTime", "12:00 PM") ?: "12:00 PM"
        val checkOutTime = prefs.getString("checkOutTime", "11:00 AM") ?: "11:00 AM"
        val isSetupComplete = prefs.getBoolean("isSetupComplete", false)

        if (hotelName.isNotEmpty() || address.isNotEmpty() || phone.isNotEmpty() || email.isNotEmpty()) {
            _details.value = BusinessDetails(
                hotelName = hotelName,
                hotelType = hotelType,
                starCategory = starCategory,
                address = address,
                nearbyPlace = nearbyPlace,
                city = city,
                state = state,
                pinCode = pinCode,
                phone = phone,
                email = email,
                isWhatsAppEnabled = isWhatsAppEnabled,
                whatsappNumber = whatsappNumber,
                website = website,
                gstNumber = gstNumber,
                checkInTime = checkInTime,
                checkOutTime = checkOutTime,
                isSetupComplete = isSetupComplete
            )
        }
    }

    private fun saveToLocal(d: BusinessDetails) {
        appContext?.let { ctx ->
            val prefs = ctx.getSharedPreferences("StayDeskBusinessPrefs", android.content.Context.MODE_PRIVATE)
            prefs.edit()
                .putString("hotelName", d.hotelName)
                .putString("hotelType", d.hotelType)
                .putString("starCategory", d.starCategory)
                .putString("address", d.address)
                .putString("nearbyPlace", d.nearbyPlace)
                .putString("city", d.city)
                .putString("state", d.state)
                .putString("pinCode", d.pinCode)
                .putString("phone", d.phone)
                .putString("email", d.email)
                .putBoolean("isWhatsAppEnabled", d.isWhatsAppEnabled)
                .putString("whatsappNumber", d.whatsappNumber)
                .putString("website", d.website)
                .putString("gstNumber", d.gstNumber)
                .putString("checkInTime", d.checkInTime)
                .putString("checkOutTime", d.checkOutTime)
                .putBoolean("isSetupComplete", d.isSetupComplete)
                .apply()
        }
    }

    fun startListening(hotelId: String) {
        stopListening()
        val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: currentUser?.uid ?: "StayDesk_001" }
        
        db = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("business_details")
        db.keepSynced(true)
        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.getValue(BusinessDetails::class.java)?.let {
                    _details.value = it
                    saveToLocal(it)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        db.addValueEventListener(listener!!)
    }

    private fun stopListening() {
        listener?.let { db.removeEventListener(it) }
        listener = null
    }

    fun clearData() {
        stopListening()
        _details.value = BusinessDetails()
    }

    fun updateDetails(newDetails: BusinessDetails, onComplete: (Boolean) -> Unit = {}) {
        _details.value = newDetails
        saveToLocal(newDetails)
        
        val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        val hId = HotelSession.hotelId.value?.ifBlank { currentUser?.uid } ?: currentUser?.uid ?: "StayDesk_001"
        
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("business_details")
        targetDb.setValue(newDetails).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                _details.value = newDetails
                saveToLocal(newDetails)
                onComplete(true)
            } else {
                onComplete(false)
            }
        }
    }
}

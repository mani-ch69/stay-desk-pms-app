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
    private var db: com.google.firebase.database.DatabaseReference? = null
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
        val isPropertyOpen = prefs.getBoolean("isPropertyOpen", true)
        val gpsLocation = prefs.getString("gpsLocation", "") ?: ""
        val gstSlabLowPercent = prefs.getFloat("gstSlabLowPercent", 5.0f).toDouble()
        val gstSlabHighPercent = prefs.getFloat("gstSlabHighPercent", 18.0f).toDouble()
        val gstThresholdAmount = prefs.getFloat("gstThresholdAmount", 7500.0f).toDouble()
        val serviceChargePercent = prefs.getFloat("serviceChargePercent", 0.0f).toDouble()

        if (hotelName.isNotEmpty() || address.isNotEmpty() || phone.isNotEmpty() || email.isNotEmpty()) {
            _details.value = BusinessDetails(
                hotelName = hotelName,
                hotelType = hotelType,
                starCategory = starCategory,
                address = address,
                nearbyPlace = nearbyPlace,
                city = city,
                gpsLocation = gpsLocation,
                state = state,
                pinCode = pinCode,
                phone = phone,
                email = email,
                isWhatsAppEnabled = isWhatsAppEnabled,
                whatsappNumber = whatsappNumber,
                website = website,
                gstNumber = gstNumber,
                gstSlabLowPercent = gstSlabLowPercent,
                gstSlabHighPercent = gstSlabHighPercent,
                gstThresholdAmount = gstThresholdAmount,
                serviceChargePercent = serviceChargePercent,
                isPropertyOpen = isPropertyOpen,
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
                .putString("gpsLocation", d.gpsLocation)
                .putString("state", d.state)
                .putString("pinCode", d.pinCode)
                .putString("phone", d.phone)
                .putString("email", d.email)
                .putBoolean("isWhatsAppEnabled", d.isWhatsAppEnabled)
                .putString("whatsappNumber", d.whatsappNumber)
                .putString("website", d.website)
                .putString("gstNumber", d.gstNumber)
                .putFloat("gstSlabLowPercent", d.gstSlabLowPercent.toFloat())
                .putFloat("gstSlabHighPercent", d.gstSlabHighPercent.toFloat())
                .putFloat("gstThresholdAmount", d.gstThresholdAmount.toFloat())
                .putFloat("serviceChargePercent", d.serviceChargePercent.toFloat())
                .putBoolean("isPropertyOpen", d.isPropertyOpen)
                .putString("checkInTime", d.checkInTime)
                .putString("checkOutTime", d.checkOutTime)
                .putBoolean("isSetupComplete", d.isSetupComplete)
                .apply()
        }
    }

    fun startListening(hotelId: String) {
        stopListening()
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
        
        val ref = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("business_details")
        db = ref
        ref.keepSynced(true)
        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                try {
                    val base = runCatching { snapshot.getValue(BusinessDetails::class.java) }.getOrNull()
                        ?: _details.value
                    val openFlag = snapshot.child("isPropertyOpen").getValue(Boolean::class.java)
                        ?: snapshot.child("propertyOpen").getValue(Boolean::class.java)
                        ?: base.isPropertyOpen
                    val serviceCharge = (snapshot.child("taxSettings").child("otherChargePercent").value as? Number)?.toDouble()
                        ?: base.serviceChargePercent
                    val finalDetails = base.copy(
                        hotelName = snapshot.child("hotelName").getValue(String::class.java)?.ifBlank { base.hotelName } ?: base.hotelName,
                        hotelType = snapshot.child("hotelType").getValue(String::class.java)?.ifBlank { base.hotelType } ?: base.hotelType,
                        address = snapshot.child("address").getValue(String::class.java)?.ifBlank { base.address } ?: base.address,
                        city = snapshot.child("city").getValue(String::class.java)?.ifBlank { base.city } ?: base.city,
                        state = snapshot.child("state").getValue(String::class.java)?.ifBlank { base.state } ?: base.state,
                        pinCode = snapshot.child("pinCode").value?.toString()?.ifBlank { base.pinCode } ?: base.pinCode,
                        phone = snapshot.child("phone").value?.toString()?.ifBlank { base.phone } ?: base.phone,
                        email = snapshot.child("email").getValue(String::class.java)?.ifBlank { base.email } ?: base.email,
                        gstNumber = snapshot.child("gstNumber").getValue(String::class.java)?.ifBlank { base.gstNumber } ?: base.gstNumber,
                        checkInTime = snapshot.child("checkInTime").getValue(String::class.java)?.ifBlank { base.checkInTime } ?: base.checkInTime,
                        checkOutTime = snapshot.child("checkOutTime").getValue(String::class.java)?.ifBlank { base.checkOutTime } ?: base.checkOutTime,
                        serviceChargePercent = serviceCharge,
                        isPropertyOpen = openFlag
                    )
                    _details.value = finalDetails
                    saveToLocal(finalDetails)
                } catch (e: Exception) {
                    android.util.Log.e("BusinessDetailsRepo", "Failed to parse business_details", e)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener!!)
    }

    private fun stopListening() {
        listener?.let { db?.removeEventListener(it) }
        listener = null
    }

    fun clearData() {
        stopListening()
        _details.value = BusinessDetails()
    }

    fun updateDetails(newDetails: BusinessDetails, onComplete: (Boolean) -> Unit = {}) {
        _details.value = newDetails
        saveToLocal(newDetails)
        
        val hId = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        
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

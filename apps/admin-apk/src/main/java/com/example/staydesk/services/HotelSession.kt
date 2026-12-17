package com.example.staydesk.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

object HotelSession {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val _hotelId = MutableStateFlow<String?>(null)
    val hotelId: StateFlow<String?> = _hotelId

    fun setHotelId(id: String?) {
        val targetId = id?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        _hotelId.value = targetId
        com.example.staydesk.utils.AnalyticsHelper.setUserHotelProperty(targetId)
        scope.launch {
            BusinessDetailsRepository.startListening(targetId)
            delay(30)
            RoomRepository.startListening(targetId)
            delay(30)
            BookingRepository.startListening(targetId)
            delay(30)
            NotificationRepository.startListening(targetId)
            delay(30)
            FoodServicesRepository.startListening(targetId)
            delay(30)
            OrdersRepository.startListening(targetId)
            delay(30)
            CallRequestsRepository.startListening(targetId)
            delay(30)
            StaffRepository.startListening(targetId)
            delay(30)
            PropertyConfigRepository.startListening(targetId)
        }
    }

    fun clear() {
        _hotelId.value = null
        BusinessDetailsRepository.clearData()
        RoomRepository.clearData()
        BookingRepository.clearData()
        NotificationRepository.clearData()
        FoodServicesRepository.clearData()
        OrdersRepository.clearData()
        CallRequestsRepository.clearData()
        StaffRepository.clearData()
        PropertyConfigRepository.clearData()
    }
}

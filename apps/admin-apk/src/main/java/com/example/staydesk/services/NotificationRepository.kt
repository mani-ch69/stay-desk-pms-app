package com.example.staydesk.data

import com.example.staydesk.data.model.Notification
import com.example.staydesk.data.model.NotificationType
import com.example.staydesk.utils.NotificationHelper
import com.google.firebase.database.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object NotificationRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private val repoScope = CoroutineScope(Dispatchers.IO)
    private var db: DatabaseReference? = null
    private val _notifications = MutableStateFlow<List<Notification>>(emptyList())
    val notifications: StateFlow<List<Notification>> = _notifications
    private var listener: ValueEventListener? = null
    private var activeQuery: Query? = null
    private var activeHotelId: String? = null
    private val seenNotificationIds = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var hasLoadedInitialSnapshot = false

    fun startListening(hotelId: String) {
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
        if (activeHotelId == uid && listener != null) return

        stopListening()
        activeHotelId = uid
        val ref = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("notifications")
        db = ref
        val query = ref.orderByChild("timestamp").limitToLast(50)
        activeQuery = query

        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = mutableListOf<Notification>()
                for (child in snapshot.children) {
                    val item = parseNotificationSafely(child)
                    if (item != null) list.add(item)
                }
                if (!hasLoadedInitialSnapshot) {
                    seenNotificationIds.clear()
                    list.forEach { seenNotificationIds.add(it.id) }
                    hasLoadedInitialSnapshot = true
                } else {
                    list.forEach { item ->
                        if (seenNotificationIds.add(item.id) && !item.isRead) {
                            if (item.type == NotificationType.BOOKING) {
                                // Prefer rich booking alert from BookingRepository; fallback only if absent
                                repoScope.launch {
                                    delay(400)
                                    if (!NotificationHelper.wasBookingRecentlyNotified("${item.title} ${item.message}")) {
                                        NotificationHelper.showSystemNotification(
                                            title = if (item.title.contains("New Booking", ignoreCase = true)) {
                                                item.title
                                            } else {
                                                "New Booking • ${item.title}"
                                            },
                                            message = item.message,
                                            notificationKey = item.id
                                        )
                                    }
                                }
                            } else {
                                NotificationHelper.showSystemNotification(
                                    title = item.title,
                                    message = item.message,
                                    notificationKey = item.id
                                )
                            }
                        }
                    }
                }
                _notifications.value = list
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        query.addValueEventListener(listener!!)
    }

    private fun parseNotificationSafely(child: DataSnapshot): Notification? {
        return try {
            val rawType = child.child("type").getValue(String::class.java)
            val parsedType = try {
                if (!rawType.isNullOrBlank()) {
                    NotificationType.valueOf(rawType.trim().uppercase(Locale.ROOT))
                } else {
                    NotificationType.GENERAL
                }
            } catch (_: Exception) {
                NotificationType.GENERAL
            }

            val id = child.child("id").getValue(String::class.java)?.ifBlank { child.key ?: "" } ?: (child.key ?: "")
            val title = child.child("title").getValue(String::class.java) ?: ""
            val message = child.child("message").getValue(String::class.java) ?: ""
            val roomNumber = child.child("roomNumber").getValue(String::class.java) ?: ""
            val timestamp = child.child("timestamp").getValue(Long::class.java) ?: System.currentTimeMillis()
            val isRead = (child.child("read").getValue(Boolean::class.java)
                ?: child.child("isRead").getValue(Boolean::class.java)) ?: false

            Notification(
                id = id,
                title = title,
                message = message,
                type = parsedType,
                roomNumber = roomNumber,
                timestamp = timestamp,
                isRead = isRead
            )
        } catch (e: Exception) {
            android.util.Log.e("NotificationRepo", "Failed to parse notification ${child.key}", e)
            null
        }
    }

    private fun stopListening() {
        listener?.let {
            activeQuery?.removeEventListener(it) ?: db?.removeEventListener(it)
        }
        listener = null
        activeQuery = null
        activeHotelId = null
        seenNotificationIds.clear()
        hasLoadedInitialSnapshot = false
    }

    fun addNotification(hotelId: String, title: String, type: NotificationType, message: String, roomNumber: String = "") {
        val id = UUID.randomUUID().toString()
        val notif = Notification(id, title, message, type, roomNumber, System.currentTimeMillis())
        FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hotelId).child("notifications").child(id).setValue(notif)
    }

    fun markAsRead(id: String) {
        db?.child(id)?.child("read")?.setValue(true)
    }

    fun markAllAsRead() {
        _notifications.value.filter { !it.isRead }.forEach { markAsRead(it.id) }
    }

    fun deleteNotification(id: String) {
        db?.child(id)?.removeValue()
    }

    fun clearNotifications() {
        db?.removeValue()
    }

    fun clearData() {
        stopListening()
        seenNotificationIds.clear()
        hasLoadedInitialSnapshot = false
        _notifications.value = emptyList()
    }
}

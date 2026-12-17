package com.example.staydesk.data

import com.example.staydesk.data.model.Room
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object RoomRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private var db: DatabaseReference? = null
    private val _rooms = MutableStateFlow<List<Room>>(emptyList())
    val rooms: StateFlow<List<Room>> = _rooms.asStateFlow()
    private var listener: ValueEventListener? = null

    private fun activeRef(): DatabaseReference {
        val existing = db
        if (existing != null) return existing
        val uid = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        return FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("rooms").also {
            db = it
        }
    }

    fun startListening(hotelId: String) {
        stopListening()
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }

        val ref = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("rooms")
        db = ref
        ref.keepSynced(true)
        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { child ->
                    try {
                        val parsed = child.getValue(Room::class.java)
                        parsed?.let {
                            val key = child.key ?: ""
                            if (it.roomNumber.isBlank() && key.isNotBlank()) {
                                it.copy(roomNumber = key)
                            } else {
                                it
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("RoomRepository", "Failed to parse room ${child.key}", e)
                        null
                    }
                }.sortedWith(
                    compareBy(
                        { it.roomNumber.removePrefix("Room ").trim().toIntOrNull() ?: Int.MAX_VALUE },
                        { it.roomNumber }
                    )
                )
                _rooms.value = list
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener!!)
    }

    private fun stopListening() {
        listener?.let { db?.removeEventListener(it) }
        listener = null
    }

    fun isValidRoomNumber(raw: String): Boolean {
        val clean = sanitizeRoomKey(raw)
        return clean.isNotBlank() && clean.any { it.isDigit() } && !clean.any { it.isWhitespace() }
    }

    fun extractRoomNumberLabels(rooms: List<Room>): List<String> {
        return rooms.mapNotNull { room ->
            val cleanNum = sanitizeRoomKey(room.roomNumber)
            if (isValidRoomNumber(cleanNum)) {
                "Room $cleanNum"
            } else {
                val cleanTypeNum = sanitizeRoomKey(room.roomType)
                if (isValidRoomNumber(cleanTypeNum)) "Room $cleanTypeNum" else null
            }
        }
            .distinct()
            .sortedWith(
                compareBy(
                    { it.removePrefix("Room ").trim().toIntOrNull() ?: Int.MAX_VALUE },
                    { it }
                )
            )
    }

    fun addRoom(room: Room) {
        val cleanKey = sanitizeRoomKey(room.roomNumber)
        if (!isValidRoomNumber(cleanKey)) return
        val normalized = room.copy(
            roomNumber = cleanKey,
            roomType = room.roomType.trim().ifBlank { "Room $cleanKey" },
            totalUnits = 1
        )
        activeRef().child(cleanKey).setValue(normalized)

        val current = _rooms.value.toMutableList()
        val idx = current.indexOfFirst { it.roomNumber.equals(cleanKey, ignoreCase = true) }
        if (idx >= 0) current[idx] = normalized else current.add(normalized)
        _rooms.value = current.sortedWith(
            compareBy(
                { it.roomNumber.removePrefix("Room ").trim().toIntOrNull() ?: Int.MAX_VALUE },
                { it.roomNumber }
            )
        )
    }

    fun updateRoom(updatedRoom: Room) {
        val cleanKey = sanitizeRoomKey(updatedRoom.roomNumber)
        if (cleanKey.isBlank()) return
        val normalized = updatedRoom.copy(
            roomNumber = cleanKey,
            roomType = updatedRoom.roomType.trim().ifBlank { "Room $cleanKey" }
        )
        activeRef().child(cleanKey).setValue(normalized)

        val current = _rooms.value.toMutableList()
        val idx = current.indexOfFirst { it.roomNumber.equals(cleanKey, ignoreCase = true) }
        if (idx >= 0) current[idx] = normalized else current.add(normalized)
        _rooms.value = current.sortedWith(
            compareBy(
                { it.roomNumber.removePrefix("Room ").trim().toIntOrNull() ?: Int.MAX_VALUE },
                { it.roomNumber }
            )
        )
    }

    fun deleteRoom(roomNumber: String) {
        val cleanKey = sanitizeRoomKey(roomNumber)
        if (cleanKey.isBlank()) return
        activeRef().child(cleanKey).removeValue()
        val rawTrimmed = roomNumber.trim()
        if (rawTrimmed.isNotBlank() && rawTrimmed != cleanKey && !rawTrimmed.contains(Regex("[.#$\\[\\]/]"))) {
            activeRef().child(rawTrimmed).removeValue()
        }
        _rooms.value = _rooms.value.filterNot { it.roomNumber == cleanKey || it.roomNumber == roomNumber }
    }

    fun toggleRoomAvailability(roomNumber: String) {
        val room = _rooms.value.find { it.roomNumber == roomNumber }
        room?.let {
            val cleanKey = sanitizeRoomKey(roomNumber)
            activeRef().child(cleanKey).child("isAvailable").setValue(!it.isAvailable)
        }
    }

    fun clearData() {
        stopListening()
        _rooms.value = emptyList()
    }

    private fun sanitizeRoomKey(raw: String): String {
        return raw.removePrefix("Room ")
            .trim()
            .replace(Regex("[.#$\\[\\]/]"), "_")
    }
}

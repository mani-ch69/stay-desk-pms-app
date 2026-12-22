package com.example.staydesk.data

import com.example.staydesk.data.model.Room
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

object RoomRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private const val ICAL_EXPORT_ENDPOINT = "https://asia-southeast1-stay-desk-pms-app.cloudfunctions.net/exportIcal"
    private const val ICAL_SYNC_ENDPOINT = "https://asia-southeast1-stay-desk-pms-app.cloudfunctions.net/syncNow"

    val ICAL_CHANNELS = listOf(
        "airbnb" to "Airbnb",
        "bookingCom" to "Booking.com",
        "agoda" to "Agoda",
        "googleCalendar" to "Google Calendar",
        "makeMyTrip" to "MakeMyTrip",
        "other" to "Other (.ics)"
    )

    val WEB_ROOM_TYPES = listOf(
        "Single Room",
        "Double Room",
        "Twin Room",
        "Deluxe Room",
        "Family Room",
        "Suite"
    )

    val WEB_BED_TYPES = listOf(
        "Single bed",
        "Twin beds",
        "Double bed",
        "Queen bed",
        "King bed",
        "Bunk beds",
        "Sofa bed"
    )

    // Exact parity with apps/admin-html/js/utils/roomAmenities.js
    val WEB_ROOM_AMENITIES = listOf(
        Triple("wifi", "Free Wi-Fi", "📶"),
        Triple("airConditioning", "Air Conditioning", "❄️"),
        Triple("television", "Television", "📺"),
        Triple("hotWater", "Hot Water", "🚿"),
        Triple("privateBathroom", "Private Bathroom", "🛁"),
        Triple("roomService", "Room Service", "🛎️"),
        Triple("wardrobe", "Wardrobe", "👔"),
        Triple("workDesk", "Work Desk", "🖥️"),
        Triple("miniFridge", "Mini Fridge", "🧊"),
        Triple("electricKettle", "Electric Kettle", "☕"),
        Triple("dailyHousekeeping", "Daily Housekeeping", "🧹"),
        Triple("balcony", "Balcony", "🌅")
    )

    fun makeRoomCategoryId(roomType: String): String {
        val normalized = roomType.trim().lowercase()
        val slug = normalized
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(60)
            .ifEmpty { "room" }
        var hash = 0L
        for (ch in normalized) {
            hash = ((hash * 31L) + ch.code.toLong()) and 0xFFFFFFFFL
        }
        return "category-$slug-${hash.toString(36)}"
    }

    fun channelDisplayLabel(rawChannelOrSource: String): String {
        val clean = rawChannelOrSource.trim().lowercase().replace(Regex("[^a-z0-9]"), "")
        return when {
            clean.contains("airbnb") -> "Airbnb"
            clean.contains("booking") -> "Booking.com"
            clean.contains("agoda") -> "Agoda"
            clean.contains("google") -> "Google Calendar"
            clean.contains("makemytrip") || clean == "mmt" -> "MakeMyTrip"
            clean.contains("goibibo") -> "Goibibo"
            clean.isEmpty() || clean.contains("direct") || clean.contains("walk") || clean.contains("website") -> "Direct"
            else -> rawChannelOrSource.trim().take(20)
        }
    }

    fun channelColorHex(rawChannelOrSource: String): Long {
        val clean = rawChannelOrSource.trim().lowercase().replace(Regex("[^a-z0-9]"), "")
        return when {
            clean.contains("airbnb") -> 0xFFFF5A5FL
            clean.contains("booking") -> 0xFF003580L
            clean.contains("agoda") -> 0xFF5392F9L
            clean.contains("google") -> 0xFF0F9D58L
            clean.contains("makemytrip") || clean == "mmt" -> 0xFFE7352BL
            clean.contains("goibibo") -> 0xFFEA580CL
            clean.isEmpty() || clean.contains("direct") || clean.contains("walk") || clean.contains("website") -> 0xFF1976D2L
            else -> 0xFF64748BL
        }
    }

    private var db: DatabaseReference? = null
    private var activeHotelId: String? = null
    private val _rooms = MutableStateFlow<List<Room>>(emptyList())
    val rooms: StateFlow<List<Room>> = _rooms.asStateFlow()
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    private var listener: ValueEventListener? = null

    private fun activeRef(): DatabaseReference {
        val currentHotel = HotelSession.hotelId.value?.takeIf { it.isNotBlank() }
        val existing = db
        if (existing != null && (currentHotel == null || activeHotelId == currentHotel)) {
            return existing
        }
        val uid = currentHotel ?: activeHotelId ?: "Ganga_Homes_001"
        return FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("rooms").also {
            db = it
            activeHotelId = uid
        }
    }

    fun startListening(hotelId: String) {
        stopListening()
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
        activeHotelId = uid
        _isLoading.value = true

        val ref = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("rooms")
        db = ref
        ref.keepSynced(true)
        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { child ->
                    parseRoomManually(child, uid)
                }.sortedWith(
                    compareBy(
                        { it.roomNumber.removePrefix("Room ").trim().toIntOrNull() ?: Int.MAX_VALUE },
                        { it.roomType },
                        { it.roomNumber }
                    )
                )
                _rooms.value = list
                _isLoading.value = false
            }
            override fun onCancelled(error: DatabaseError) {
                _isLoading.value = false
            }
        }
        ref.addValueEventListener(listener!!)
    }

    private fun parseRoomManually(child: DataSnapshot, fallbackHotelId: String): Room? {
        return try {
            val key = child.key?.trim().orEmpty()
            if (key.isEmpty()) return null
            val roomCategoryId = child.child("roomCategoryId").getValue(String::class.java)?.trim().orEmpty()
            val roomNumber = child.child("roomNumber").getValue(String::class.java)?.trim()?.ifBlank { "" }
                ?: roomCategoryId.ifBlank { key }
            val roomType = child.child("roomType").getValue(String::class.java)?.trim()?.ifBlank { "" }
                ?: "Room $roomNumber"
            val totalUnits = (child.child("totalUnits").value as? Number)?.toInt()?.coerceAtLeast(1)
                ?: child.child("totalUnits").value?.toString()?.toIntOrNull()?.coerceAtLeast(1)
                ?: 1
            val hotelId = child.child("hotelId").getValue(String::class.java)?.trim()?.ifBlank { fallbackHotelId }
                ?: fallbackHotelId
            val basePrice = (child.child("basePrice").value as? Number)?.toDouble()
                ?: (child.child("price").value as? Number)?.toDouble()
                ?: child.child("basePrice").value?.toString()?.toDoubleOrNull()
                ?: child.child("price").value?.toString()?.toDoubleOrNull()
                ?: 1500.0
            val maxAdults = (child.child("maxAdults").value as? Number)?.toInt()
                ?: child.child("maxAdults").value?.toString()?.toIntOrNull()
                ?: 2
            val maxChildren = (child.child("maxChildren").value as? Number)?.toInt()
                ?: child.child("maxChildren").value?.toString()?.toIntOrNull()
                ?: 0
            val maxGuests = (child.child("maxGuests").value as? Number)?.toInt()
                ?: child.child("maxGuests").value?.toString()?.toIntOrNull()
                ?: (maxAdults + maxChildren).coerceAtLeast(2)
            val numberOfBeds = (child.child("numberOfBeds").value as? Number)?.toInt()
                ?: child.child("numberOfBeds").value?.toString()?.toIntOrNull()
                ?: 1
            val numBathrooms = (child.child("numberOfBathrooms").value as? Number)?.toInt()
                ?: (child.child("numBathrooms").value as? Number)?.toInt()
                ?: 1
            val isBathroomPrivate = child.child("bathroomPrivate").getValue(Boolean::class.java)
                ?: child.child("isBathroomPrivate").getValue(Boolean::class.java)
                ?: true
            val bedType = child.child("bedType").getValue(String::class.java)?.trim()?.ifBlank { "" }
                ?: "Large double bed (King size) / 151-180 cm wide"
            val rawRoomSize = child.child("roomSize").value?.toString()?.trim().orEmpty()
            val roomSize = rawRoomSize.ifBlank { "250 sqft" }
            val imageUrl = child.child("imageUrl").getValue(String::class.java)?.trim().orEmpty()
            val isAvailable = child.child("isAvailable").getValue(Boolean::class.java)
                ?: child.child("available").getValue(Boolean::class.java)
                ?: true

            // Support both Web `amenities` boolean map and APK `selectedAmenities` string list
            val amenitiesNode = child.child("amenities")
            val parsedAmenitiesMap = linkedMapOf<String, Boolean>()
            if (amenitiesNode.exists()) {
                for (aSnap in amenitiesNode.children) {
                    val aKey = aSnap.key?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    parsedAmenitiesMap[aKey] = aSnap.getValue(Boolean::class.java) == true
                }
            }
            val selectedAmenitiesList = if (child.child("selectedAmenities").exists()) {
                child.child("selectedAmenities").children.mapNotNull { it.getValue(String::class.java) }
            } else if (parsedAmenitiesMap.isNotEmpty()) {
                parsedAmenitiesMap.filterValues { it }.keys.toList()
            } else {
                listOf("Air Conditioning (AC)", "Free High-Speed Wi-Fi")
            }

            // Parse external iCal URLs map (Airbnb, Booking.com, Agoda, Google Calendar, etc.)
            val externalIcalNode = child.child("externalIcalUrls")
            val parsedExternalIcalUrls = linkedMapOf<String, String>()
            if (externalIcalNode.exists()) {
                for (iSnap in externalIcalNode.children) {
                    val iKey = iSnap.key?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val iUrl = iSnap.getValue(String::class.java)?.trim().orEmpty()
                    if (iUrl.isNotEmpty()) {
                        parsedExternalIcalUrls[iKey] = iUrl
                    }
                }
            }

            // Parse Web `bedArrangements` [{type, count}] or APK `additionalBeds`
            val parsedBeds = mutableListOf<com.example.staydesk.data.model.BedItem>()
            val webBedsNode = child.child("bedArrangements")
            if (webBedsNode.exists()) {
                for (bSnap in webBedsNode.children) {
                    val bType = bSnap.child("type").getValue(String::class.java)?.trim().orEmpty()
                    val bCount = (bSnap.child("count").value as? Number)?.toInt()
                        ?: bSnap.child("count").value?.toString()?.toIntOrNull()
                        ?: 1
                    if (bType.isNotEmpty()) {
                        parsedBeds.add(com.example.staydesk.data.model.BedItem(bedType = bType, count = bCount.coerceAtLeast(1)))
                    }
                }
            } else if (child.child("additionalBeds").exists()) {
                for (bSnap in child.child("additionalBeds").children) {
                    val bType = bSnap.child("bedType").getValue(String::class.java)?.trim().orEmpty()
                    val bCount = (bSnap.child("count").value as? Number)?.toInt()
                        ?: bSnap.child("count").value?.toString()?.toIntOrNull()
                        ?: 1
                    if (bType.isNotEmpty()) {
                        parsedBeds.add(com.example.staydesk.data.model.BedItem(bedType = bType, count = bCount.coerceAtLeast(1)))
                    }
                }
            }

            Room(
                roomCategoryId = roomCategoryId.ifBlank { key },
                roomNumber = roomNumber,
                totalUnits = totalUnits,
                hotelId = hotelId,
                roomType = roomType,
                bedType = bedType,
                numberOfBeds = numberOfBeds,
                additionalBeds = parsedBeds,
                maxGuests = maxGuests,
                maxAdults = maxAdults,
                maxChildren = maxChildren,
                numBathrooms = numBathrooms,
                isBathroomPrivate = isBathroomPrivate,
                roomSize = roomSize,
                hasAc = parsedAmenitiesMap["airConditioning"] == true
                    || selectedAmenitiesList.any { it.contains("ac", true) || it.contains("air", true) }
                    || (child.child("hasAc").getValue(Boolean::class.java) == true),
                hasGeyser = parsedAmenitiesMap["hotWater"] == true
                    || selectedAmenitiesList.any { it.contains("hot", true) || it.contains("geyser", true) }
                    || (child.child("hasGeyser").getValue(Boolean::class.java) == true),
                hasKettle = parsedAmenitiesMap["electricKettle"] == true
                    || selectedAmenitiesList.any { it.contains("kettle", true) }
                    || (child.child("hasKettle").getValue(Boolean::class.java) == true),
                selectedAmenities = selectedAmenitiesList,
                amenities = parsedAmenitiesMap,
                basePrice = basePrice,
                imageUrl = imageUrl,
                isAvailable = isAvailable,
                externalIcalUrls = parsedExternalIcalUrls
            )
        } catch (e: Exception) {
            android.util.Log.e("RoomRepository", "Failed to parse room ${child.key}", e)
            null
        }
    }

    private fun buildWebAmenitiesMap(room: Room): Map<String, Boolean> {
        val base = linkedMapOf<String, Boolean>()
        if (room.amenities.isNotEmpty()) {
            base.putAll(room.amenities)
        }
        val joined = room.selectedAmenities.joinToString(" ").lowercase()
        base.putIfAbsent("wifi", "wi-fi" in joined || "wifi" in joined)
        base["airConditioning"] = base["airConditioning"] == true || room.hasAc || "air conditioning" in joined
        base["hotWater"] = base["hotWater"] == true || room.hasGeyser || "hot water" in joined || "geyser" in joined
        base["privateBathroom"] = base["privateBathroom"] == true || room.isBathroomPrivate
        base["electricKettle"] = base["electricKettle"] == true || room.hasKettle || "kettle" in joined
        base.putIfAbsent("television", "tv" in joined || "television" in joined)
        base.putIfAbsent("roomService", "room service" in joined)
        base.putIfAbsent("wardrobe", "wardrobe" in joined)
        base.putIfAbsent("workDesk", "desk" in joined)
        base.putIfAbsent("miniFridge", "fridge" in joined)
        base.putIfAbsent("dailyHousekeeping", "housekeeping" in joined)
        base.putIfAbsent("balcony", "balcony" in joined)
        return base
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

    private fun buildWebBedArrangements(room: Room): List<Map<String, Any>> {
        if (room.additionalBeds.isNotEmpty()) {
            return room.additionalBeds.map {
                mapOf("type" to it.bedType.trim(), "count" to it.count.coerceAtLeast(1))
            }.filter { (it["type"] as String).isNotEmpty() }
        }
        return room.bedType.split("+").mapNotNull { part ->
            val trimmed = part.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val match = Regex("^(\\d+)\\s*x\\s*(.+)$", RegexOption.IGNORE_CASE).find(trimmed)
            if (match != null) {
                mapOf(
                    "type" to match.groupValues[2].trim(),
                    "count" to (match.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1)
                )
            } else {
                mapOf("type" to trimmed, "count" to room.numberOfBeds.coerceAtLeast(1))
            }
        }
    }

    fun addRoom(room: Room) {
        val cleanKey = room.roomCategoryId.trim()
            .ifBlank {
                if (room.roomType.isNotBlank()) makeRoomCategoryId(room.roomType)
                else sanitizeRoomKey(room.roomNumber)
            }
        val cleanNum = sanitizeRoomKey(room.roomNumber).ifBlank { cleanKey }
        if (cleanKey.isBlank()) return
        val webAmenities = buildWebAmenitiesMap(room)
        val bedArrangements = buildWebBedArrangements(room)
        val roomSizeValue: Any = room.roomSize.trim().toDoubleOrNull()?.let {
            if (it % 1.0 == 0.0) it.toInt() else it
        } ?: (room.roomSize.filter { it.isDigit() }.toIntOrNull() ?: 250)
        val normalized = room.copy(
            roomCategoryId = cleanKey,
            roomNumber = cleanNum,
            roomType = room.roomType.trim().ifBlank { "Room $cleanNum" },
            totalUnits = room.totalUnits.coerceAtLeast(1),
            amenities = webAmenities
        )
        val payload = mapOf<String, Any?>(
            "roomCategoryId" to cleanKey,
            "roomNumber" to cleanNum,
            "roomType" to normalized.roomType,
            "totalUnits" to normalized.totalUnits,
            "hotelId" to (HotelSession.hotelId.value?.takeIf { it.isNotBlank() } ?: normalized.hotelId),
            "qrToken" to normalized.qrToken,
            "basePrice" to normalized.basePrice,
            "smokingPolicy" to normalized.smokingPolicy,
            "floorLevel" to normalized.floorLevel,
            "selectedFloors" to normalized.selectedFloors,
            "bedType" to normalized.bedType,
            "bedArrangements" to bedArrangements,
            "numberOfBeds" to normalized.numberOfBeds,
            "additionalBeds" to normalized.additionalBeds,
            "maxGuests" to normalized.maxGuests,
            "maxAdults" to normalized.maxAdults,
            "maxChildren" to normalized.maxChildren,
            "numBathrooms" to normalized.numBathrooms,
            "numberOfBathrooms" to normalized.numBathrooms,
            "isBathroomPrivate" to normalized.isBathroomPrivate,
            "bathroomPrivate" to normalized.isBathroomPrivate,
            "roomSize" to roomSizeValue,
            "hasAc" to (webAmenities["airConditioning"] == true),
            "hasGeyser" to (webAmenities["hotWater"] == true),
            "hasKettle" to (webAmenities["electricKettle"] == true),
            "selectedAmenities" to normalized.selectedAmenities,
            "amenities" to webAmenities,
            "imageUrl" to normalized.imageUrl,
            "isAvailable" to normalized.isAvailable,
            "externalIcalUrls" to normalized.externalIcalUrls
        )
        activeRef().child(cleanKey).setValue(payload)

        val current = _rooms.value.toMutableList()
        val idx = current.indexOfFirst { it.roomCategoryId == cleanKey }
        if (idx >= 0) current[idx] = normalized else current.add(normalized)
        _rooms.value = current.sortedWith(
            compareBy(
                { it.roomNumber.removePrefix("Room ").trim().toIntOrNull() ?: Int.MAX_VALUE },
                { it.roomType },
                { it.roomNumber }
            )
        )
    }

    fun updateRoom(updatedRoom: Room) {
        val dbKey = updatedRoom.roomCategoryId.trim().ifBlank { sanitizeRoomKey(updatedRoom.roomNumber) }
        if (dbKey.isBlank()) return
        val cleanNum = sanitizeRoomKey(updatedRoom.roomNumber).ifBlank { dbKey }
        val webAmenities = buildWebAmenitiesMap(updatedRoom)
        val bedArrangements = buildWebBedArrangements(updatedRoom)
        val roomSizeValue: Any = updatedRoom.roomSize.trim().toDoubleOrNull()?.let {
            if (it % 1.0 == 0.0) it.toInt() else it
        } ?: (updatedRoom.roomSize.filter { it.isDigit() }.toIntOrNull() ?: 250)
        val normalized = updatedRoom.copy(
            roomCategoryId = dbKey,
            roomNumber = cleanNum,
            roomType = updatedRoom.roomType.trim().ifBlank { "Room $cleanNum" },
            totalUnits = updatedRoom.totalUnits.coerceAtLeast(1),
            amenities = webAmenities
        )
        val updates = mapOf<String, Any?>(
            "roomCategoryId" to dbKey,
            "roomNumber" to cleanNum,
            "roomType" to normalized.roomType,
            "totalUnits" to normalized.totalUnits,
            "hotelId" to (HotelSession.hotelId.value?.takeIf { it.isNotBlank() } ?: normalized.hotelId),
            "basePrice" to normalized.basePrice,
            "smokingPolicy" to normalized.smokingPolicy,
            "floorLevel" to normalized.floorLevel,
            "selectedFloors" to normalized.selectedFloors,
            "bedType" to normalized.bedType,
            "bedArrangements" to bedArrangements,
            "numberOfBeds" to normalized.numberOfBeds,
            "additionalBeds" to normalized.additionalBeds,
            "maxGuests" to normalized.maxGuests,
            "maxAdults" to normalized.maxAdults,
            "maxChildren" to normalized.maxChildren,
            "numBathrooms" to normalized.numBathrooms,
            "numberOfBathrooms" to normalized.numBathrooms,
            "isBathroomPrivate" to normalized.isBathroomPrivate,
            "bathroomPrivate" to normalized.isBathroomPrivate,
            "roomSize" to roomSizeValue,
            "hasAc" to (webAmenities["airConditioning"] == true),
            "hasGeyser" to (webAmenities["hotWater"] == true),
            "hasKettle" to (webAmenities["electricKettle"] == true),
            "selectedAmenities" to normalized.selectedAmenities,
            "amenities" to webAmenities,
            "imageUrl" to normalized.imageUrl,
            "isAvailable" to normalized.isAvailable,
            "externalIcalUrls" to normalized.externalIcalUrls
        )
        activeRef().child(dbKey).updateChildren(updates)

        val current = _rooms.value.toMutableList()
        val idx = current.indexOfFirst { it.roomCategoryId == dbKey }
        if (idx >= 0) current[idx] = normalized else current.add(normalized)
        _rooms.value = current.sortedWith(
            compareBy(
                { it.roomNumber.removePrefix("Room ").trim().toIntOrNull() ?: Int.MAX_VALUE },
                { it.roomType },
                { it.roomNumber }
            )
        )
    }

    fun deleteRoom(keyOrNumber: String) {
        val cleanKey = sanitizeRoomKey(keyOrNumber)
        if (cleanKey.isBlank()) return
        val matched = _rooms.value.find {
            it.roomCategoryId == keyOrNumber || it.roomCategoryId == cleanKey || it.roomNumber == cleanKey || it.roomNumber == keyOrNumber
        }
        val dbKey = matched?.roomCategoryId?.takeIf { it.isNotBlank() } ?: cleanKey
        activeRef().child(dbKey).removeValue()
        if (cleanKey != dbKey) {
            activeRef().child(cleanKey).removeValue()
        }
        val rawTrimmed = keyOrNumber.trim()
        if (rawTrimmed.isNotBlank() && rawTrimmed != dbKey && rawTrimmed != cleanKey && !rawTrimmed.contains(Regex("[.#$\\[\\]/]"))) {
            activeRef().child(rawTrimmed).removeValue()
        }
        _rooms.value = _rooms.value.filterNot {
            it.roomCategoryId == dbKey || it.roomNumber == cleanKey || it.roomNumber == keyOrNumber
        }
    }

    fun toggleRoomAvailability(keyOrNumber: String) {
        val room = _rooms.value.find { it.roomCategoryId == keyOrNumber || it.roomNumber == keyOrNumber }
        room?.let {
            val dbKey = it.roomCategoryId.ifBlank { sanitizeRoomKey(keyOrNumber) }
            activeRef().child(dbKey).child("isAvailable").setValue(!it.isAvailable)
        }
    }

    fun saveExternalIcalUrls(
        roomKey: String,
        urls: Map<String, String>,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val cleanKey = roomKey.trim().ifBlank { return onComplete(false) }
        val filtered = urls.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() }
        activeRef().child(cleanKey).child("externalIcalUrls").setValue(filtered)
            .addOnSuccessListener {
                _rooms.value = _rooms.value.map { room ->
                    if (room.roomCategoryId == cleanKey || room.roomNumber == cleanKey) {
                        room.copy(externalIcalUrls = filtered)
                    } else room
                }
                onComplete(true)
            }
            .addOnFailureListener { onComplete(false) }
    }

    private fun getOrCreateIcalToken(onReady: (String?) -> Unit) {
        val hotelId = HotelSession.hotelId.value?.takeIf { it.isNotBlank() } ?: return onReady(null)
        val tokenRef = FirebaseDatabase.getInstance(DB_URL)
            .getReference("hotels")
            .child(hotelId)
            .child("channel_manager")
            .child("icalExportToken")
        tokenRef.get()
            .addOnSuccessListener { snap ->
                val existing = snap.getValue(String::class.java)?.trim().orEmpty()
                if (existing.isNotEmpty()) {
                    onReady(existing)
                } else {
                    val created = UUID.randomUUID().toString().replace("-", "")
                    tokenRef.setValue(created)
                        .addOnSuccessListener { onReady(created) }
                        .addOnFailureListener { onReady(null) }
                }
            }
            .addOnFailureListener { onReady(null) }
    }

    fun getOrCreateIcalExportUrl(roomKey: String, onReady: (String) -> Unit) {
        val hotelId = HotelSession.hotelId.value?.takeIf { it.isNotBlank() } ?: return onReady("")
        getOrCreateIcalToken { token ->
            if (token.isNullOrBlank()) {
                onReady("")
            } else {
                val encHotel = URLEncoder.encode(hotelId, "UTF-8")
                val encToken = URLEncoder.encode(token, "UTF-8")
                val encRoom = URLEncoder.encode(roomKey.trim(), "UTF-8")
                val query = if (encRoom.isNotEmpty()) {
                    "hotel=$encHotel&token=$encToken&room=$encRoom"
                } else {
                    "hotel=$encHotel&token=$encToken"
                }
                onReady("$ICAL_EXPORT_ENDPOINT?$query")
            }
        }
    }

    fun triggerIcalSyncNow(roomKey: String, onResult: (Boolean, String) -> Unit) {
        val hotelId = HotelSession.hotelId.value?.takeIf { it.isNotBlank() }
            ?: return onResult(false, "Hotel session missing")
        getOrCreateIcalToken { token ->
            if (token.isNullOrBlank()) {
                onResult(false, "Could not load iCal sync token")
                return@getOrCreateIcalToken
            }
            CoroutineScope(Dispatchers.IO).launch {
                val result = runCatching {
                    val encHotel = URLEncoder.encode(hotelId, "UTF-8")
                    val encToken = URLEncoder.encode(token, "UTF-8")
                    val encRoom = URLEncoder.encode(roomKey.trim(), "UTF-8")
                    val urlStr = if (encRoom.isNotEmpty()) {
                        "$ICAL_SYNC_ENDPOINT?hotel=$encHotel&token=$encToken&room=$encRoom"
                    } else {
                        "$ICAL_SYNC_ENDPOINT?hotel=$encHotel&token=$encToken"
                    }
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        doOutput = false
                    }
                    val code = conn.responseCode
                    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader()?.use { it.readText() }.orEmpty()
                    conn.disconnect()
                    if (code in 200..299) {
                        true to "Sync complete"
                    } else {
                        false to "Sync failed (HTTP $code)${if (body.isNotBlank()) ": ${body.take(80)}" else ""}"
                    }
                }.getOrElse { err ->
                    false to "Sync error: ${err.message ?: "Check connection & deploy functions"}"
                }
                withContext(Dispatchers.Main) {
                    onResult(result.first, result.second)
                }
            }
        }
    }

    fun clearData() {
        stopListening()
        db = null
        activeHotelId = null
        _rooms.value = emptyList()
        _isLoading.value = false
    }

    private fun sanitizeRoomKey(raw: String): String {
        return raw.removePrefix("Room ")
            .trim()
            .replace(Regex("[.#$\\[\\]/]"), "_")
    }
}

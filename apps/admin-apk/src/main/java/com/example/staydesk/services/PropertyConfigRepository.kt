package com.example.staydesk.data

import android.net.Uri
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class AmenityConfig(
    var selection: String = "None", // "All", "Some", "None"
    var selectedRoomTypes: List<String> = emptyList()
)

data class ValueAddItem(
    var id: String = UUID.randomUUID().toString(),
    var title: String = "",
    var description: String = "",
    var price: Double = 0.0,
    var isActive: Boolean = true
)

data class PropertyPolicyConfig(
    var minChildAge: Int = 17,
    var childRatePercent: Double = 10.0,
    var cribsAvailable: Boolean = false,
    var extraBedAvailable: Boolean = false,
    var extraBedCharge: Double = 500.0,
    var petsAllowed: Boolean = false,
    var smokingAllowed: Boolean = false
)

data class CancellationPolicyItem(
    var id: String = UUID.randomUUID().toString(),
    var title: String = "",
    var freeCancelDays: Int = 7,
    var prepaymentRequired: Boolean = false,
    var isNonRefundable: Boolean = false,
    var description: String = ""
)

data class MessageTemplateItem(
    var id: String = UUID.randomUUID().toString(),
    var category: String = "Reservation",
    var title: String = "",
    var content: String = "",
    var triggerEvent: String = "When a guest makes a booking",
    var isScheduled: Boolean = true
)

data class MessagingConfig(
    var emailOnMessage: Boolean = true,
    var emailOnAutoReply: Boolean = true,
    var dailyReminderEmail: Boolean = true,
    var blockAllEmails: Boolean = false,
    var approvedEmail: String = "",
    var templates: List<MessageTemplateItem> = emptyList(),
    var autoReplies: Map<String, Boolean> = mapOf(
        "Check-in" to true,
        "Check-out" to true,
        "Parking" to false,
        "Bed preference" to true,
        "Smoking/Non-smoking" to false
    )
)

data class DateRestrictionConfig(
    var ratePlan: String = "Standard Rate",
    var restrictionType: String = "Minimum length of stay",
    var restrictionValue: String = "1 night"
)

data class DateCalendarConfig(
    var isOpen: Boolean = true,
    var basePrice: Double = 1500.0,
    var twoPeopleIncreasePct: Double = 20.0,
    var threePeopleIncreasePct: Double = 15.0,
    var fourPeopleIncreasePct: Double = 10.0,
    var roomsToSell: Int? = null,
    var selectedRoomNumbers: List<String> = emptyList(),
    var ratePlanPrices: Map<String, Double> = emptyMap(),
    var restrictions: List<DateRestrictionConfig> = emptyList()
)

data class StandardRateBreakdown(
    val onePersonPrice: Int,
    val twoPeoplePrice: Int,
    val threePeoplePrice: Int,
    val fourPeoplePrice: Int
)

data class AgentPartner(
    var id: String = UUID.randomUUID().toString(),
    var name: String = "",
    var category: String = "Travel Agent",
    var phone: String = "—",
    var email: String = "—",
    var commission: String = "0%",
    var isActive: Boolean = true,
    var isDefault: Boolean = false
)

data class PropertyConfig(
    var amenities: Map<String, AmenityConfig> = emptyMap(),
    var mainPhotos: List<String> = emptyList(),
    var roomPhotos: Map<String, List<String>> = emptyMap(),
    var valueAdds: List<ValueAddItem> = emptyList(),
    var propertyPolicies: PropertyPolicyConfig = PropertyPolicyConfig(),
    var cancellationPolicies: List<CancellationPolicyItem> = defaultCancellationPolicies(),
    var sustainabilityPractices: Map<String, Boolean> = defaultSustainabilityPractices(),
    var messaging: MessagingConfig = MessagingConfig(),
    var calendarDates: Map<String, DateCalendarConfig> = emptyMap(),
    var agents: List<AgentPartner> = defaultAgents()
) {
    companion object {
        fun defaultAgents(): List<AgentPartner> = listOf(
            AgentPartner("ag_direct", "Direct / Walk-in", "Direct / Walk-in", "—", "—", "0%", true, true),
            AgentPartner("ag_website", "Website", "Direct / Walk-in", "—", "—", "0%", true, true),
            AgentPartner("ag_booking", "Booking.com", "OTA", "1800-123-4567", "support@booking.com", "15%", true, false),
            AgentPartner("ag_agoda", "Agoda", "OTA", "1800-987-6543", "partner@agoda.com", "15%", true, false),
            AgentPartner("ag_mmt", "MakeMyTrip", "OTA", "+91 124 4628747", "hotels@makemytrip.com", "18%", true, false),
            AgentPartner("ag_goibibo", "Goibibo", "OTA", "+91 124 6280400", "partners@goibibo.com", "18%", true, false),
            AgentPartner("ag_expedia", "Expedia", "OTA", "1800-108-3600", "lodging@expedia.com", "15%", true, false)
        )

        fun defaultCancellationPolicies(): List<CancellationPolicyItem> = listOf(
            CancellationPolicyItem(
                id = "flexible_7d",
                title = "Flexible - 7 days (General)",
                freeCancelDays = 7,
                prepaymentRequired = false,
                isNonRefundable = false,
                description = "Free cancellation up to 7 days before arrival. First night charged within 7 days."
            ),
            CancellationPolicyItem(
                id = "non_refundable",
                title = "Non-refundable (Non Refundable)",
                freeCancelDays = 0,
                prepaymentRequired = true,
                isNonRefundable = true,
                description = "Total reservation price is charged on cancellation or no-show."
            )
        )

        fun defaultSustainabilityPractices(): Map<String, Boolean> = mapOf(
            "Energy-efficient LED lighting" to true,
            "Water-saving bathroom fixtures" to false,
            "Optional towel & linen reuse program" to true,
            "Single-use plastic elimination" to false,
            "Solar water heating / renewable power" to false,
            "Waste segregation & recycling" to true
        )
    }
}

object PropertyConfigRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private var dbRef: com.google.firebase.database.DatabaseReference? = null
    private val db: com.google.firebase.database.DatabaseReference
        get() = dbRef ?: run {
            val uid = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
            FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("property_config").also {
                dbRef = it
            }
        }
    private val _config = MutableStateFlow(PropertyConfig())
    val config: StateFlow<PropertyConfig> = _config.asStateFlow()
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    private var listener: ValueEventListener? = null

    fun startListening(hotelId: String) {
        stopListening()
        _isLoading.value = true
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
        val ref = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid).child("property_config")
        dbRef = ref
        ref.keepSynced(true)

        listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                try {
                    val parsed = snapshot.getValue(PropertyConfig::class.java)
                    if (parsed != null) {
                        val agentsSnap = snapshot.child("agents")
                        val parsedAgents = if (agentsSnap.exists()) {
                            agentsSnap.children.mapNotNull { c ->
                                runCatching {
                                    AgentPartner(
                                        id = c.child("id").getValue(String::class.java)?.ifBlank { c.key ?: "" } ?: (c.key ?: UUID.randomUUID().toString()),
                                        name = c.child("name").getValue(String::class.java).orEmpty(),
                                        category = c.child("category").getValue(String::class.java)?.ifBlank { "Travel Agent" } ?: "Travel Agent",
                                        phone = c.child("phone").getValue(String::class.java)?.ifBlank { "—" } ?: "—",
                                        email = c.child("email").getValue(String::class.java)?.ifBlank { "—" } ?: "—",
                                        commission = c.child("commission").getValue(String::class.java)?.ifBlank { "0%" } ?: "0%",
                                        isActive = c.child("isActive").getValue(Boolean::class.java) ?: true,
                                        isDefault = c.child("isDefault").getValue(Boolean::class.java) ?: false
                                    )
                                }.getOrNull()
                            }.filter { it.name.isNotBlank() }
                        } else emptyList()

                        _config.value = parsed.copy(
                            cancellationPolicies = parsed.cancellationPolicies.ifEmpty { PropertyConfig.defaultCancellationPolicies() },
                            sustainabilityPractices = parsed.sustainabilityPractices.ifEmpty { PropertyConfig.defaultSustainabilityPractices() },
                            agents = parsedAgents.ifEmpty { PropertyConfig.defaultAgents() }
                        )
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    _isLoading.value = false
                }
            }
            override fun onCancelled(error: DatabaseError) {
                _isLoading.value = false
            }
        }
        db.addValueEventListener(listener!!)
    }

    private fun stopListening() {
        listener?.let { dbRef?.removeEventListener(it) }
        listener = null
    }

    fun clearData() {
        stopListening()
        _config.value = PropertyConfig()
        _isLoading.value = false
    }

    fun saveAmenities(amenities: Map<String, AmenityConfig>, onComplete: (Boolean) -> Unit = {}) {
        val updated = _config.value.copy(amenities = amenities)
        _config.value = updated
        db.child("amenities").setValue(amenities).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun savePropertyPolicies(policies: PropertyPolicyConfig, onComplete: (Boolean) -> Unit = {}) {
        val updated = _config.value.copy(propertyPolicies = policies)
        _config.value = updated
        db.child("propertyPolicies").setValue(policies).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun saveCancellationPolicies(list: List<CancellationPolicyItem>, onComplete: (Boolean) -> Unit = {}) {
        val updated = _config.value.copy(cancellationPolicies = list)
        _config.value = updated
        db.child("cancellationPolicies").setValue(list).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun saveValueAdds(list: List<ValueAddItem>, onComplete: (Boolean) -> Unit = {}) {
        val updated = _config.value.copy(valueAdds = list)
        _config.value = updated
        db.child("valueAdds").setValue(list).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun saveAgents(list: List<AgentPartner>, onComplete: (Boolean) -> Unit = {}) {
        val updated = _config.value.copy(agents = list)
        _config.value = updated
        db.child("agents").setValue(list).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun saveSustainability(practices: Map<String, Boolean>, onComplete: (Boolean) -> Unit = {}) {
        val updated = _config.value.copy(sustainabilityPractices = practices)
        _config.value = updated
        db.child("sustainabilityPractices").setValue(practices).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun saveMessagingConfig(messaging: MessagingConfig, onComplete: (Boolean) -> Unit = {}) {
        val updated = _config.value.copy(messaging = messaging)
        _config.value = updated
        db.child("messaging").setValue(messaging).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun addMainPhotoUrl(url: String, onComplete: (Boolean) -> Unit = {}) {
        val newList = (_config.value.mainPhotos + url).distinct()
        _config.value = _config.value.copy(mainPhotos = newList)
        db.child("mainPhotos").setValue(newList).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun removeMainPhotoUrl(url: String, onComplete: (Boolean) -> Unit = {}) {
        val newList = _config.value.mainPhotos.filterNot { it == url }
        _config.value = _config.value.copy(mainPhotos = newList)
        db.child("mainPhotos").setValue(newList).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun addRoomPhotoUrl(roomType: String, url: String, onComplete: (Boolean) -> Unit = {}) {
        val currentMap = _config.value.roomPhotos.toMutableMap()
        val updatedList = ((currentMap[roomType] ?: emptyList()) + url).distinct()
        currentMap[roomType] = updatedList
        _config.value = _config.value.copy(roomPhotos = currentMap)
        db.child("roomPhotos").setValue(currentMap).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun removeRoomPhotoUrl(roomType: String, url: String, onComplete: (Boolean) -> Unit = {}) {
        val currentMap = _config.value.roomPhotos.toMutableMap()
        val updatedList = (currentMap[roomType] ?: emptyList()).filterNot { it == url }
        currentMap[roomType] = updatedList
        _config.value = _config.value.copy(roomPhotos = currentMap)
        db.child("roomPhotos").setValue(currentMap).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun uploadPhotoToStorage(
        uri: Uri,
        folder: String,
        onSuccess: (String) -> Unit,
        onFailure: (String) -> Unit
    ) {
        val hotelId = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        val fileName = "${UUID.randomUUID()}.jpg"
        val ref = FirebaseStorage.getInstance().reference
            .child("hotels")
            .child(hotelId)
            .child("photos")
            .child(folder)
            .child(fileName)

        ref.putFile(uri)
            .addOnSuccessListener {
                ref.downloadUrl
                    .addOnSuccessListener { downloadUri -> onSuccess(downloadUri.toString()) }
                    .addOnFailureListener { e -> onFailure(e.localizedMessage ?: "Failed to fetch URL") }
            }
            .addOnFailureListener { e ->
                onFailure(e.localizedMessage ?: "Upload failed")
            }
    }

    fun saveDateCalendarConfig(
        dateKey: String,
        dateConfig: DateCalendarConfig,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val updatedMap = _config.value.calendarDates.toMutableMap()
        updatedMap[dateKey] = dateConfig
        _config.value = _config.value.copy(calendarDates = updatedMap)
        db.child("calendarDates").child(dateKey).setValue(dateConfig)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun generateMatchingDateKeys(
        fromMillis: Long,
        toMillis: Long,
        enabledDaysOfWeek: Set<Int>
    ): List<String> {
        if (enabledDaysOfWeek.isEmpty()) return emptyList()
        val start = minOf(fromMillis, toMillis)
        val end = maxOf(fromMillis, toMillis)

        val cal = Calendar.getInstance().apply {
            timeInMillis = start
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = Calendar.getInstance().apply {
            timeInMillis = end
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val keys = mutableListOf<String>()
        var guard = 0
        while (cal.timeInMillis <= endCal.timeInMillis && guard < 730) {
            if (cal.get(Calendar.DAY_OF_WEEK) in enabledDaysOfWeek) {
                keys.add(sdf.format(cal.time))
            }
            cal.add(Calendar.DAY_OF_MONTH, 1)
            guard++
        }
        return keys
    }

    fun applyBulkDateUpdate(
        dateKeys: List<String>,
        defaultBasePrice: Double = 1500.0,
        transform: (DateCalendarConfig) -> DateCalendarConfig,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (dateKeys.isEmpty()) {
            onComplete(false)
            return
        }
        val updatedMap = _config.value.calendarDates.toMutableMap()
        val firebasePatch = mutableMapOf<String, Any>()
        dateKeys.forEach { key ->
            val current = updatedMap[key] ?: DateCalendarConfig(
                isOpen = true,
                basePrice = defaultBasePrice
            )
            val next = transform(current)
            updatedMap[key] = next
            firebasePatch[key] = next
        }
        _config.value = _config.value.copy(calendarDates = updatedMap)
        db.child("calendarDates").updateChildren(firebasePatch)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun calculateStandardPersonRates(
        basePrice: Double,
        twoPeopleIncreasePct: Double = 20.0,
        threePeopleIncreasePct: Double = 15.0,
        fourPeopleIncreasePct: Double = 10.0
    ): StandardRateBreakdown {
        val safeBase = basePrice.coerceAtLeast(0.0)
        val rate2 = safeBase * (1.0 + twoPeopleIncreasePct.coerceAtLeast(0.0) / 100.0)
        val rate3 = rate2 * (1.0 + threePeopleIncreasePct.coerceAtLeast(0.0) / 100.0)
        val rate4 = rate3 * (1.0 + fourPeopleIncreasePct.coerceAtLeast(0.0) / 100.0)
        return StandardRateBreakdown(
            onePersonPrice = kotlin.math.round(safeBase).toInt(),
            twoPeoplePrice = kotlin.math.round(rate2).toInt(),
            threePeoplePrice = kotlin.math.round(rate3).toInt(),
            fourPeoplePrice = kotlin.math.round(rate4).toInt()
        )
    }

    /**
     * Each room rate applies from Check-in 12:00 PM to Next Day 12:00 PM.
     * Before 12:00 PM on a day, the active rate cycle belongs to the previous day's 12:00 PM window.
     */
    fun resolveActiveRateCycleDateKey(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        if (cal.get(Calendar.HOUR_OF_DAY) < 12) {
            cal.add(Calendar.DAY_OF_MONTH, -1)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    fun calculateStayNightlyRate(
        checkInMillis: Long,
        checkOutMillis: Long,
        guestsCount: Int,
        defaultBasePrice: Double,
        calendarDates: Map<String, DateCalendarConfig> = _config.value.calendarDates
    ): Double {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val startCal = Calendar.getInstance().apply {
            timeInMillis = checkInMillis
            if (get(Calendar.HOUR_OF_DAY) < 12) {
                add(Calendar.DAY_OF_MONTH, -1)
            }
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = Calendar.getInstance().apply {
            timeInMillis = maxOf(checkInMillis + 86400000L, checkOutMillis)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val cycleDays = kotlin.math.max(1, ((endCal.timeInMillis - startCal.timeInMillis) / 86400000L).toInt())
        val guestIdx = guestsCount.coerceAtLeast(1)
        var totalPerRoom = 0.0
        val iterCal = startCal.clone() as Calendar
        for (i in 0 until cycleDays) {
            val key = sdf.format(iterCal.time)
            val cfg = calendarDates[key]
            val dayRate = if (cfg != null) {
                val rawBase = cfg.ratePlanPrices["Standard Rate"]
                    ?: cfg.ratePlanPrices["Base Rate"]
                    ?: cfg.basePrice
                if (rawBase > 0.0) {
                    val tiers = calculateStandardPersonRates(
                        basePrice = rawBase,
                        twoPeopleIncreasePct = cfg.twoPeopleIncreasePct,
                        threePeopleIncreasePct = cfg.threePeopleIncreasePct,
                        fourPeopleIncreasePct = cfg.fourPeopleIncreasePct
                    )
                    when (guestIdx) {
                        1 -> tiers.onePersonPrice.toDouble()
                        2 -> tiers.twoPeoplePrice.toDouble()
                        3 -> tiers.threePeoplePrice.toDouble()
                        else -> tiers.fourPeoplePrice.toDouble()
                    }
                } else {
                    defaultBasePrice
                }
            } else {
                defaultBasePrice
            }
            totalPerRoom += dayRate
            iterCal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return if (cycleDays > 0) kotlin.math.round(totalPerRoom / cycleDays) else defaultBasePrice
    }
}

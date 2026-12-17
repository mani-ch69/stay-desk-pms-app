package com.staydesk.user.data.repository

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import com.google.firebase.functions.FirebaseFunctions
import com.staydesk.user.StayDeskUserApplication
import com.staydesk.user.data.model.AvailabilitySearchResult
import com.staydesk.user.data.model.BookingConfirmation
import com.staydesk.user.data.model.BusinessDetails
import com.staydesk.user.data.model.ConnectionStatus
import com.staydesk.user.data.model.DateCalendarRate
import com.staydesk.user.data.model.GuestBookingRecord
import com.staydesk.user.data.model.HotelBundle
import com.staydesk.user.data.model.PropertyAmenityConfig
import com.staydesk.user.data.model.PropertyPhoto
import com.staydesk.user.data.model.RoomAmenitiesCatalog
import com.staydesk.user.data.model.RoomCategory
import com.staydesk.user.data.model.TaxSettings
import com.staydesk.user.data.model.UserProfile
import com.staydesk.user.data.utils.TaxAndAvailabilityUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale
import kotlin.math.max
import kotlin.random.Random

object FirebaseGuestRepository {
    private const val TAG = "FirebaseGuestRepo"
    private const val PREFS_NAME = "StayDeskUserPrefs"
    private const val KEY_HOTEL_ID = "selected_hotel_id"
    private const val KEY_LOCAL_BOOKINGS = "local_guest_bookings"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val database: FirebaseDatabase by lazy {
        FirebaseDatabase.getInstance(StayDeskUserApplication.FIREBASE_DATABASE_URL)
    }
    private val functions: FirebaseFunctions by lazy {
        FirebaseFunctions.getInstance(StayDeskUserApplication.FIREBASE_FUNCTIONS_REGION)
    }

    private var appContext: Context? = null

    private val _hotelId = MutableStateFlow(StayDeskUserApplication.DEFAULT_HOTEL_ID)
    val hotelId: StateFlow<String> = _hotelId.asStateFlow()

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.CONNECTING)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _userProfile = MutableStateFlow(UserProfile())
    val userProfile: StateFlow<UserProfile> = _userProfile.asStateFlow()

    private val _businessDetails = MutableStateFlow(BusinessDetails())
    val businessDetails: StateFlow<BusinessDetails> = _businessDetails.asStateFlow()

    private val _rooms = MutableStateFlow<List<RoomCategory>>(emptyList())
    val rooms: StateFlow<List<RoomCategory>> = _rooms.asStateFlow()

    private val _propertyPhotos = MutableStateFlow<List<PropertyPhoto>>(emptyList())
    val propertyPhotos: StateFlow<List<PropertyPhoto>> = _propertyPhotos.asStateFlow()

    private val _liveBookings = MutableStateFlow<List<GuestBookingRecord>>(emptyList())
    val liveBookings: StateFlow<List<GuestBookingRecord>> = _liveBookings.asStateFlow()

    private val _localBookings = MutableStateFlow<List<GuestBookingRecord>>(emptyList())
    val localBookings: StateFlow<List<GuestBookingRecord>> = _localBookings.asStateFlow()

    private val _calendarDates = MutableStateFlow<Map<String, DateCalendarRate>>(emptyMap())
    val calendarDates: StateFlow<Map<String, DateCalendarRate>> = _calendarDates.asStateFlow()

    private val _propertyAmenities = MutableStateFlow<Map<String, PropertyAmenityConfig>>(emptyMap())
    val propertyAmenities: StateFlow<Map<String, PropertyAmenityConfig>> = _propertyAmenities.asStateFlow()

    private val _hotelBundles = MutableStateFlow<Map<String, HotelBundle>>(emptyMap())
    val hotelBundles: StateFlow<Map<String, HotelBundle>> = _hotelBundles.asStateFlow()

    private val _dataReady = MutableStateFlow(false)
    val dataReady: StateFlow<Boolean> = _dataReady.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private var allHotelsRef: DatabaseReference? = null
    private var allHotelsListener: ValueEventListener? = null
    private var businessRef: DatabaseReference? = null
    private var businessListener: ValueEventListener? = null
    private var roomsRef: DatabaseReference? = null
    private var roomsListener: ValueEventListener? = null
    private var photosRef: DatabaseReference? = null
    private var photosListener: ValueEventListener? = null
    private var bookingsRef: DatabaseReference? = null
    private var bookingsListener: ValueEventListener? = null
    private var calendarDatesRef: DatabaseReference? = null
    private var calendarDatesListener: ValueEventListener? = null
    private var amenitiesRef: DatabaseReference? = null
    private var amenitiesListener: ValueEventListener? = null

    private var rtdbDirectReadable = false
    private var rtdbBookingsReadable = false
    private var cloudRefreshJob: Job? = null
    private var authListenerRegistered = false

    fun init(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedHotel = prefs.getString(KEY_HOTEL_ID, null)?.trim()
        if (!savedHotel.isNullOrEmpty()) {
            _hotelId.value = savedHotel
        }
        loadLocalBookings()
        registerAuthListener()
    }

    private fun registerAuthListener() {
        if (authListenerRegistered) return
        authListenerRegistered = true
        auth.addAuthStateListener { firebaseAuth ->
            updateProfileFromUser(firebaseAuth.currentUser)
        }
        updateProfileFromUser(auth.currentUser)
    }

    private fun updateProfileFromUser(user: FirebaseUser?) {
        if (user == null) {
            _userProfile.value = UserProfile(isAnonymous = true)
            return
        }
        _userProfile.value = UserProfile(
            uid = user.uid,
            displayName = user.displayName.orEmpty(),
            email = user.email.orEmpty(),
            photoUrl = user.photoUrl?.toString().orEmpty(),
            isAnonymous = user.isAnonymous
        )
    }

    fun isUserSignedIn(): Boolean {
        val current = auth.currentUser
        return current != null && !current.isAnonymous
    }

    suspend fun ensureAuthenticated(): FirebaseUser {
        val current = auth.currentUser
        if (current != null) {
            updateProfileFromUser(current)
            return current
        }
        val result = auth.signInAnonymously().await()
        val user = result.user ?: error("Anonymous authentication returned null user.")
        updateProfileFromUser(user)
        return user
    }

    fun switchHotelId(newHotelId: String) {
        val cleaned = newHotelId.trim().ifBlank { StayDeskUserApplication.DEFAULT_HOTEL_ID }
        if (cleaned == _hotelId.value && _dataReady.value) return
        _hotelId.value = cleaned
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_HOTEL_ID, cleaned)?.apply()
        startSync(cleaned)
    }

    fun startSync(targetHotelId: String = _hotelId.value) {
        val cleanHotelId = targetHotelId.trim().ifBlank { StayDeskUserApplication.DEFAULT_HOTEL_ID }
        _hotelId.value = cleanHotelId
        _connectionStatus.value = ConnectionStatus.CONNECTING
        _lastSyncError.value = null

        scope.launch {
            try {
                ensureAuthenticated()
            } catch (e: Exception) {
                Log.e(TAG, "Auth error before sync", e)
                _lastSyncError.value = "Authentication failed: ${e.message}"
                _connectionStatus.value = ConnectionStatus.ERROR
                return@launch
            }

            attachRealtimeDatabaseListeners(cleanHotelId)
            refreshFromCloudFunction(cleanHotelId)
            startCloudPollingFallback(cleanHotelId)
        }
    }

    private fun isMarketplaceMode(id: String = _hotelId.value): Boolean =
        id.trim().isBlank() || id.trim().equals(StayDeskUserApplication.MARKETPLACE_HOTEL_ID, ignoreCase = true)

    private fun attachRealtimeDatabaseListeners(hotelId: String) {
        detachRealtimeDatabaseListeners()
        rtdbDirectReadable = false
        rtdbBookingsReadable = false

        if (isMarketplaceMode(hotelId)) {
            attachAllHotelsListener()
            return
        }

        val hotelNode = database.getReference("hotels").child(hotelId)

        fun syncSingleHotelBundle() {
            val details = _businessDetails.value
            val photos = _propertyPhotos.value
            val addressText = listOf(details.address, details.city).filter { it.isNotBlank() }.joinToString(", ")
            val enrichedRooms = _rooms.value.map { room ->
                room.copy(
                    hotelId = hotelId,
                    hotelName = details.hotelName,
                    hotelAddress = addressText,
                    hotelIsOpen = details.isPropertyOpen,
                    hotelPhotos = photos
                )
            }
            _rooms.value = enrichedRooms
            _hotelBundles.value = mapOf(
                hotelId to HotelBundle(
                    hotelId = hotelId,
                    businessDetails = details,
                    rooms = enrichedRooms,
                    photos = photos,
                    bookings = _liveBookings.value,
                    calendarDates = _calendarDates.value,
                    propertyAmenities = _propertyAmenities.value
                )
            )
        }

        // 1. Business Details Listener
        businessRef = hotelNode.child("business_details").apply { keepSynced(true) }
        businessListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                rtdbDirectReadable = true
                _connectionStatus.value = ConnectionStatus.LIVE_REALTIME_DB
                val parsed = parseBusinessDetailsSnapshot(snapshot)
                _businessDetails.value = parsed
                syncSingleHotelBundle()
                _dataReady.value = true
                _lastSyncError.value = null
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "RTDB business_details listener cancelled: ${error.message}")
            }
        }
        businessRef?.addValueEventListener(businessListener!!)

        // 2. Rooms Listener
        roomsRef = hotelNode.child("rooms").apply { keepSynced(true) }
        roomsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                rtdbDirectReadable = true
                _connectionStatus.value = ConnectionStatus.LIVE_REALTIME_DB
                val details = _businessDetails.value
                val photos = _propertyPhotos.value
                val addressText = listOf(details.address, details.city).filter { it.isNotBlank() }.joinToString(", ")
                val list = snapshot.children.mapNotNull { child ->
                    parseRoomSnapshot(child)?.copy(
                        hotelId = hotelId,
                        hotelName = details.hotelName,
                        hotelAddress = addressText,
                        hotelIsOpen = details.isPropertyOpen,
                        hotelPhotos = photos
                    )
                }
                _rooms.value = list
                syncSingleHotelBundle()
                _dataReady.value = true
                _lastSyncError.value = null
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "RTDB rooms listener cancelled: ${error.message}")
            }
        }
        roomsRef?.addValueEventListener(roomsListener!!)

        // 3. Property Photos Listener
        photosRef = hotelNode.child("property_photos").child("main_gallery").apply { keepSynced(true) }
        photosListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                _propertyPhotos.value = parsePhotosSnapshot(snapshot)
                syncSingleHotelBundle()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "RTDB property_photos listener cancelled: ${error.message}")
            }
        }
        photosRef?.addValueEventListener(photosListener!!)

        // 4. Bookings Listener
        bookingsRef = hotelNode.child("bookings").apply { keepSynced(true) }
        bookingsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                rtdbBookingsReadable = true
                val hName = _businessDetails.value.hotelName
                val list = snapshot.children.mapNotNull { child ->
                    parseBookingSnapshot(child, hotelId, hName)
                }
                _liveBookings.value = list.sortedByDescending { it.timestamp }
                syncSingleHotelBundle()
            }

            override fun onCancelled(error: DatabaseError) {
                rtdbBookingsReadable = false
                Log.w(TAG, "RTDB bookings listener cancelled (using Cloud Functions): ${error.message}")
            }
        }
        bookingsRef?.addValueEventListener(bookingsListener!!)

        // 5. Calendar Date Rates & Open/Close Overrides
        calendarDatesRef = hotelNode.child("property_config").child("calendarDates").apply { keepSynced(true) }
        calendarDatesListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                _calendarDates.value = parseCalendarDatesSnapshot(snapshot)
                syncSingleHotelBundle()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "RTDB calendarDates listener cancelled: ${error.message}")
            }
        }
        calendarDatesRef?.addValueEventListener(calendarDatesListener!!)

        // 6. Room Amenities Config
        amenitiesRef = hotelNode.child("property_config").child("amenities").apply { keepSynced(true) }
        amenitiesListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                _propertyAmenities.value = parsePropertyAmenitiesSnapshot(snapshot)
                syncSingleHotelBundle()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "RTDB property_config/amenities listener cancelled: ${error.message}")
            }
        }
        amenitiesRef?.addValueEventListener(amenitiesListener!!)
    }

    private fun attachAllHotelsListener() {
        allHotelsRef = database.getReference("hotels").apply { keepSynced(true) }
        allHotelsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                rtdbDirectReadable = true
                rtdbBookingsReadable = true
                _connectionStatus.value = ConnectionStatus.LIVE_REALTIME_DB

                val bundles = linkedMapOf<String, HotelBundle>()
                for (hotelSnap in snapshot.children) {
                    val hId = hotelSnap.key?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val details = parseBusinessDetailsSnapshot(
                        hotelSnap.child("business_details"),
                        defaultDetails = BusinessDetails(hotelName = hId.replace('_', ' '))
                    )
                    val photos = parsePhotosSnapshot(hotelSnap.child("property_photos").child("main_gallery"))
                    val calendarDates = parseCalendarDatesSnapshot(hotelSnap.child("property_config").child("calendarDates"))
                    val amenities = parsePropertyAmenitiesSnapshot(hotelSnap.child("property_config").child("amenities"))
                    val addressText = listOf(details.address, details.city).filter { it.isNotBlank() }.joinToString(", ")
                    val rooms = hotelSnap.child("rooms").children.mapNotNull { rSnap ->
                        parseRoomSnapshot(rSnap)?.copy(
                            hotelId = hId,
                            hotelName = details.hotelName,
                            hotelAddress = addressText,
                            hotelIsOpen = details.isPropertyOpen,
                            hotelPhotos = photos
                        )
                    }
                    val bookings = hotelSnap.child("bookings").children.mapNotNull { bSnap ->
                        parseBookingSnapshot(bSnap, hId, details.hotelName)
                    }
                    bundles[hId] = HotelBundle(
                        hotelId = hId,
                        businessDetails = details,
                        rooms = rooms,
                        photos = photos,
                        bookings = bookings,
                        calendarDates = calendarDates,
                        propertyAmenities = amenities
                    )
                }

                _hotelBundles.value = bundles
                val activeBundles = bundles.values.filter { it.rooms.isNotEmpty() }
                    .sortedByDescending { it.businessDetails.isPropertyOpen }

                _rooms.value = activeBundles.flatMap { it.rooms }
                _liveBookings.value = bundles.values.flatMap { it.bookings }.sortedByDescending { it.timestamp }
                _propertyPhotos.value = activeBundles
                    .flatMap { it.photos }
                    .distinctBy { it.url }

                val openCount = activeBundles.count { it.businessDetails.isPropertyOpen }
                _businessDetails.value = if (activeBundles.size == 1) {
                    activeBundles.first().businessDetails
                } else {
                    BusinessDetails(
                        hotelName = "Stay Desk Hotels",
                        description = "Browse verified properties and direct room rates across ${activeBundles.size} partner stays.",
                        isPropertyOpen = openCount > 0 || activeBundles.isEmpty()
                    )
                }
                _calendarDates.value = if (activeBundles.size == 1) activeBundles.first().calendarDates else emptyMap()
                _propertyAmenities.value = if (activeBundles.size == 1) {
                    activeBundles.first().propertyAmenities
                } else {
                    activeBundles.flatMap { it.propertyAmenities.entries }.associate { it.key to it.value }
                }
                _dataReady.value = true
                _lastSyncError.value = null
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "RTDB all-hotels listener cancelled: ${error.message}")
            }
        }
        allHotelsRef?.addValueEventListener(allHotelsListener!!)
    }

    private fun parsePhotosSnapshot(snapshot: DataSnapshot): List<PropertyPhoto> =
        snapshot.children.mapNotNull { child ->
            val url = child.child("downloadURL").getValue(String::class.java)
                ?: child.child("url").getValue(String::class.java)
            val name = child.child("name").getValue(String::class.java) ?: "Property photo"
            if (!url.isNullOrBlank() && url.startsWith("https://")) {
                PropertyPhoto(url = url, name = name)
            } else null
        }

    private fun parseCalendarDatesSnapshot(snapshot: DataSnapshot): Map<String, DateCalendarRate> {
        val parsedMap = mutableMapOf<String, DateCalendarRate>()
        for (child in snapshot.children) {
            val key = child.key?.trim() ?: continue
            val isOpen = child.child("isOpen").getValue(Boolean::class.java)
                ?: child.child("open").getValue(Boolean::class.java)
                ?: true
            val basePrice = (child.child("basePrice").value as? Number)?.toDouble() ?: 0.0
            val pct2 = (child.child("twoPeopleIncreasePct").value as? Number)?.toDouble() ?: 20.0
            val pct3 = (child.child("threePeopleIncreasePct").value as? Number)?.toDouble() ?: 15.0
            val pct4 = (child.child("fourPeopleIncreasePct").value as? Number)?.toDouble() ?: 10.0
            val roomsToSell = (child.child("roomsToSell").value as? Number)?.toInt()
            val ratePlans = mutableMapOf<String, Double>()
            for (planSnap in child.child("ratePlanPrices").children) {
                val pKey = planSnap.key ?: continue
                val pVal = (planSnap.value as? Number)?.toDouble() ?: continue
                ratePlans[pKey] = pVal
            }
            parsedMap[key] = DateCalendarRate(
                isOpen = isOpen,
                basePrice = basePrice,
                twoPeopleIncreasePct = pct2,
                threePeopleIncreasePct = pct3,
                fourPeopleIncreasePct = pct4,
                roomsToSell = roomsToSell,
                ratePlanPrices = ratePlans
            )
        }
        return parsedMap
    }

    private fun parsePropertyAmenitiesSnapshot(snapshot: DataSnapshot): Map<String, PropertyAmenityConfig> {
        val parsed = linkedMapOf<String, PropertyAmenityConfig>()
        for (child in snapshot.children) {
            val label = child.key?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val selection = child.child("selection").getValue(String::class.java)?.trim() ?: "None"
            val selectedRooms = child.child("selectedRoomTypes").children.mapNotNull {
                it.getValue(String::class.java)?.trim()?.takeIf { s -> s.isNotEmpty() }
            }
            parsed[label] = PropertyAmenityConfig(
                label = label,
                selection = selection,
                selectedRoomTypes = selectedRooms
            )
        }
        return parsed
    }

    private fun startCloudPollingFallback(hotelId: String) {
        cloudRefreshJob?.cancel()
        cloudRefreshJob = scope.launch {
            while (isActive) {
                delay(15_000L)
                if (!rtdbDirectReadable && _hotelId.value == hotelId) {
                    refreshFromCloudFunction(hotelId)
                }
            }
        }
    }

    suspend fun refreshFromCloudFunction(hotelId: String = _hotelId.value) {
        try {
            ensureAuthenticated()
            val result = functions
                .getHttpsCallable("getGuestSiteData")
                .call(mapOf("hotelId" to hotelId))
                .await()

            @Suppress("UNCHECKED_CAST")
            val data = result.data as? Map<String, Any?> ?: return
            val isMarketplaceResponse = data["isMarketplace"] == true
            if (isMarketplaceMode(hotelId) && !isMarketplaceResponse && rtdbDirectReadable && _hotelBundles.value.isNotEmpty()) {
                return
            }

            @Suppress("UNCHECKED_CAST")
            val detailsMap = data["businessDetails"] as? Map<String, Any?> ?: emptyMap()
            val current = _businessDetails.value
            val hotelName = (detailsMap["hotelName"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                ?: current.hotelName
            @Suppress("UNCHECKED_CAST")
            val amenitiesMap = RoomAmenitiesCatalog.normalize(detailsMap["roomAmenities"] as? Map<String, Any?>)
            @Suppress("UNCHECKED_CAST")
            val taxMap = detailsMap["taxSettings"] as? Map<String, Any?> ?: emptyMap()
            val taxSettings = TaxSettings(
                priceIncludesTax = taxMap["priceIncludesTax"] == true,
                otherChargePercent = (taxMap["otherChargePercent"] as? Number)?.toDouble() ?: 0.0
            )
            val isPropertyOpen = (detailsMap["isPropertyOpen"] as? Boolean)
                ?: (detailsMap["propertyOpen"] as? Boolean)
                ?: current.isPropertyOpen

            if (!rtdbDirectReadable || !isMarketplaceMode(hotelId)) {
                _businessDetails.value = current.copy(
                    hotelName = hotelName,
                    isPropertyOpen = isPropertyOpen,
                    roomAmenities = amenitiesMap,
                    taxSettings = taxSettings
                )
            }

            @Suppress("UNCHECKED_CAST")
            val rawHotels = data["hotels"] as? List<Map<String, Any?>> ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val rawRooms = data["rooms"] as? List<Map<String, Any?>> ?: emptyList()
            val parsedRooms = rawRooms.map { map -> parseRoomFromMap(map) }
            if (!rtdbDirectReadable || _rooms.value.isEmpty()) {
                _rooms.value = parsedRooms
                if (rawHotels.isNotEmpty()) {
                    val bundles = linkedMapOf<String, HotelBundle>()
                    for (hMap in rawHotels) {
                        val hId = (hMap["hotelId"] as? String)?.trim().orEmpty()
                        if (hId.isBlank()) continue
                        val hName = (hMap["hotelName"] as? String)?.trim().orEmpty().ifBlank { hId }
                        val hAddress = (hMap["hotelAddress"] as? String)?.trim().orEmpty()
                        val hCity = (hMap["hotelCity"] as? String)?.trim().orEmpty()
                        val hOpen = hMap["isPropertyOpen"] != false
                        @Suppress("UNCHECKED_CAST")
                        val hTaxMap = hMap["taxSettings"] as? Map<String, Any?> ?: emptyMap()
                        val hTax = TaxSettings(
                            priceIncludesTax = hTaxMap["priceIncludesTax"] == true,
                            otherChargePercent = (hTaxMap["otherChargePercent"] as? Number)?.toDouble() ?: 0.0
                        )
                        @Suppress("UNCHECKED_CAST")
                        val hPhotosRaw = hMap["propertyPhotos"] as? List<Map<String, Any?>> ?: emptyList()
                        val hPhotos = hPhotosRaw.mapNotNull { p ->
                            val url = p["url"] as? String ?: return@mapNotNull null
                            val name = (p["name"] as? String) ?: hName
                            if (url.startsWith("https://")) PropertyPhoto(url, name) else null
                        }
                        bundles[hId] = HotelBundle(
                            hotelId = hId,
                            businessDetails = BusinessDetails(
                                hotelName = hName,
                                address = hAddress,
                                city = hCity,
                                isPropertyOpen = hOpen,
                                taxSettings = hTax
                            ),
                            rooms = parsedRooms.filter { it.hotelId == hId },
                            photos = hPhotos
                        )
                    }
                    if (bundles.isNotEmpty()) _hotelBundles.value = bundles
                }
            }

            @Suppress("UNCHECKED_CAST")
            val rawPhotos = data["propertyPhotos"] as? List<Map<String, Any?>> ?: emptyList()
            if (!rtdbDirectReadable || _propertyPhotos.value.isEmpty()) {
                _propertyPhotos.value = rawPhotos.mapNotNull { map ->
                    val url = map["url"] as? String ?: return@mapNotNull null
                    val name = (map["name"] as? String) ?: "Property photo"
                    if (url.startsWith("https://")) PropertyPhoto(url = url, name = name) else null
                }
            }

            @Suppress("UNCHECKED_CAST")
            val rawPropertyAmenities = data["propertyAmenities"] as? Map<String, Any?>
            if (rawPropertyAmenities != null && (!rtdbDirectReadable || _propertyAmenities.value.isEmpty())) {
                val parsed = linkedMapOf<String, PropertyAmenityConfig>()
                for ((label, rawCfg) in rawPropertyAmenities) {
                    @Suppress("UNCHECKED_CAST")
                    val cfgMap = rawCfg as? Map<String, Any?> ?: continue
                    val selection = (cfgMap["selection"] as? String)?.trim() ?: "None"
                    val selectedRooms = (cfgMap["selectedRoomTypes"] as? List<*>)
                        ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        ?: emptyList()
                    parsed[label] = PropertyAmenityConfig(
                        label = label,
                        selection = selection,
                        selectedRoomTypes = selectedRooms
                    )
                }
                _propertyAmenities.value = parsed
            }

            _dataReady.value = true
            _lastSyncError.value = null
            if (!rtdbDirectReadable) {
                _connectionStatus.value = ConnectionStatus.CLOUD_SYNC_ACTIVE
            }
        } catch (e: Exception) {
            Log.e(TAG, "getGuestSiteData failed", e)
            if (!_dataReady.value) {
                _lastSyncError.value = e.message ?: "Unable to connect to Stay Desk server"
                _connectionStatus.value = ConnectionStatus.ERROR
            }
        }
    }

    suspend fun checkAvailability(
        checkInDate: LocalDate,
        checkOutDate: LocalDate,
        adults: Int,
        children: Int,
        requestedRooms: Int
    ): AvailabilitySearchResult {
        val currentHotelId = _hotelId.value
        val marketplace = isMarketplaceMode(currentHotelId)
        if (!marketplace && !_businessDetails.value.isPropertyOpen) {
            return AvailabilitySearchResult(
                rooms = emptyList(),
                totalAvailable = 0,
                message = "This property is temporarily closed and not accepting bookings.",
                state = "error"
            )
        }
        val checkInStr = checkInDate.toString()
        val checkOutStr = checkOutDate.toString()

        // Try authoritative Firebase Cloud Function first (only accept empty result if not falling back to local multi-hotel bundles)
        try {
            ensureAuthenticated()
            val payload = mapOf(
                "hotelId" to currentHotelId,
                "checkInDate" to checkInStr,
                "checkOutDate" to checkOutStr,
                "adults" to adults,
                "children" to children,
                "rooms" to requestedRooms
            )
            val result = functions
                .getHttpsCallable("checkGuestAvailability")
                .call(payload)
                .await()

            @Suppress("UNCHECKED_CAST")
            val map = result.data as? Map<String, Any?> ?: emptyMap()
            @Suppress("UNCHECKED_CAST")
            val rawRooms = map["rooms"] as? List<Map<String, Any?>> ?: emptyList()
            val parsedRooms = rawRooms.map { parseRoomFromMap(it) }
            val totalAvailable = (map["totalAvailable"] as? Number)?.toInt() ?: 0
            val message = (map["message"] as? String) ?: ""
            val state = (map["state"] as? String) ?: ""

            val shouldPreferLocalBundles = marketplace && parsedRooms.isEmpty() &&
                _hotelBundles.value.values.any { it.rooms.isNotEmpty() && it.businessDetails.isPropertyOpen }
            if (!shouldPreferLocalBundles) {
                return AvailabilitySearchResult(
                    rooms = parsedRooms,
                    totalAvailable = totalAvailable,
                    message = message,
                    state = state
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cloud checkGuestAvailability failed, trying RTDB local calculation: ${e.message}")
            if (!rtdbBookingsReadable && _rooms.value.isEmpty()) {
                throw e
            }
        }

        // Local RTDB multi-hotel or single-hotel evaluation
        val checkInTime = TaxAndAvailabilityUtils.dateToCheckInNoonMillis(checkInDate)
        val checkOutTime = TaxAndAvailabilityUtils.dateToCheckInNoonMillis(checkOutDate)
        val guestCount = adults + children
        val bundles = _hotelBundles.value

        val availableRooms = if (bundles.isNotEmpty()) {
            bundles.values
                .filter { it.businessDetails.isPropertyOpen && it.rooms.isNotEmpty() }
                .flatMap { bundle ->
                    val stayIsOpen = TaxAndAvailabilityUtils.isStayOpenOnDates(checkInDate, checkOutDate, bundle.calendarDates)
                    if (!stayIsOpen) emptyList()
                    else bundle.rooms.mapNotNull { room ->
                        val availUnits = TaxAndAvailabilityUtils.getRoomAvailableUnits(room, bundle.bookings, checkInTime, checkOutTime)
                        if (availUnits <= 0) return@mapNotNull null
                        val reqUnits = minOf(requestedRooms, availUnits)
                        val resolvedNightlyRate = TaxAndAvailabilityUtils.calculateStayRoomSubtotal(
                            checkIn = checkInDate,
                            checkOut = checkOutDate,
                            roomQuantity = reqUnits.coerceAtLeast(1),
                            guestsCount = guestCount.coerceAtLeast(1),
                            defaultBasePrice = room.basePrice,
                            calendarDates = bundle.calendarDates
                        )?.second ?: room.basePrice
                        room.copy(
                            basePrice = resolvedNightlyRate,
                            availabilityChecked = true,
                            availableUnits = availUnits,
                            requestedUnits = reqUnits,
                            guestCount = guestCount,
                            canFitGuests = reqUnits > 0 && TaxAndAvailabilityUtils.roomCanFitGuests(room, adults, children, reqUnits)
                        )
                    }
                }
        } else {
            val bookings = _liveBookings.value
            val dateRates = _calendarDates.value
            val stayIsOpen = TaxAndAvailabilityUtils.isStayOpenOnDates(checkInDate, checkOutDate, dateRates)
            if (!stayIsOpen) emptyList()
            else _rooms.value.map { room ->
                val availUnits = TaxAndAvailabilityUtils.getRoomAvailableUnits(room, bookings, checkInTime, checkOutTime)
                val reqUnits = minOf(requestedRooms, availUnits)
                val resolvedNightlyRate = TaxAndAvailabilityUtils.calculateStayRoomSubtotal(
                    checkIn = checkInDate,
                    checkOut = checkOutDate,
                    roomQuantity = reqUnits.coerceAtLeast(1),
                    guestsCount = guestCount.coerceAtLeast(1),
                    defaultBasePrice = room.basePrice,
                    calendarDates = dateRates
                )?.second ?: room.basePrice
                room.copy(
                    basePrice = resolvedNightlyRate,
                    availabilityChecked = true,
                    availableUnits = availUnits,
                    requestedUnits = reqUnits,
                    guestCount = guestCount,
                    canFitGuests = reqUnits > 0 && TaxAndAvailabilityUtils.roomCanFitGuests(room, adults, children, reqUnits)
                )
            }.filter { it.availableUnits > 0 }
        }

        val totalAvailable = availableRooms.sumOf { it.availableUnits }
        val hasCapacity = availableRooms.any { it.canFitGuests }
        val (message, state) = when {
            totalAvailable == 0 ->
                "No rooms are available for your selected dates." to "error"
            !marketplace && totalAvailable < requestedRooms ->
                "We have only $totalAvailable ${if (totalAvailable == 1) "room" else "rooms"} available for your selected dates." to "error"
            !hasCapacity ->
                "Rooms are available, but they cannot accommodate all selected guests in this room selection." to "error"
            else ->
                "$totalAvailable ${if (totalAvailable == 1) "room" else "rooms"} available for your selected dates." to "success"
        }

        return AvailabilitySearchResult(
            rooms = availableRooms,
            totalAvailable = totalAvailable,
            message = message,
            state = state
        )
    }

    data class RazorpayOrderInfo(
        val orderId: String,
        val amountPaise: Long,
        val currency: String,
        val keyId: String
    )

    suspend fun createRazorpayOrder(
        room: RoomCategory,
        roomQuantity: Int,
        checkInDate: LocalDate,
        checkOutDate: LocalDate,
        adults: Int,
        children: Int,
        chargePercent: Int
    ): RazorpayOrderInfo? {
        val currentHotelId = room.hotelId.ifBlank {
            _hotelId.value.takeUnless { isMarketplaceMode(it) } ?: "Ganga_Homes_001"
        }
        val user = auth.currentUser?.takeIf { !it.isAnonymous }
            ?: error("Please log in to your account before making a booking.")
        updateProfileFromUser(user)
        return try {
            val payload = mapOf(
                "hotelId" to currentHotelId,
                "roomCategoryId" to room.roomCategoryId.ifBlank { room.roomNumber.ifBlank { room.roomType } },
                "roomQuantity" to roomQuantity,
                "checkInDate" to checkInDate.toString(),
                "checkOutDate" to checkOutDate.toString(),
                "adults" to adults,
                "children" to children,
                "chargePercent" to chargePercent
            )
            val result = functions
                .getHttpsCallable("createRazorpayOrder")
                .call(payload)
                .await()

            @Suppress("UNCHECKED_CAST")
            val data = result.data as? Map<String, Any?> ?: return null
            val orderId = (data["orderId"] as? String)?.trim().orEmpty()
            val amountPaise = (data["amountPaise"] as? Number)?.toLong() ?: 0L
            val currency = (data["currency"] as? String)?.ifBlank { "INR" } ?: "INR"
            val keyId = (data["keyId"] as? String)?.trim().orEmpty()
            if (orderId.isBlank() || amountPaise <= 0L) null
            else RazorpayOrderInfo(orderId = orderId, amountPaise = amountPaise, currency = currency, keyId = keyId)
        } catch (e: Exception) {
            Log.w(TAG, "createRazorpayOrder unavailable, using client checkout fallback: ${e.message}")
            null
        }
    }

    suspend fun createBooking(
        room: RoomCategory,
        roomQuantity: Int,
        checkInDate: LocalDate,
        checkOutDate: LocalDate,
        adults: Int,
        children: Int,
        guestName: String,
        guestPhone: String,
        travellingForWork: Boolean,
        travellingWithPets: Boolean,
        paymentMode: String = "Online / At Desk",
        advancePaid: Double = 0.0,
        paymentReference: String = "",
        razorpayOrderId: String = "",
        razorpaySignature: String = ""
    ): BookingConfirmation {
        val currentHotelId = room.hotelId.ifBlank {
            _hotelId.value.takeUnless { isMarketplaceMode(it) } ?: "Ganga_Homes_001"
        }
        val bundle = _hotelBundles.value[currentHotelId]
        val hotelDetails = bundle?.businessDetails ?: _businessDetails.value
        val hotelName = room.hotelName.ifBlank { hotelDetails.hotelName }
        if (!room.hotelIsOpen || !hotelDetails.isPropertyOpen) {
            error("$hotelName is temporarily closed and not accepting bookings.")
        }
        val dateRates = bundle?.calendarDates ?: _calendarDates.value
        if (!TaxAndAvailabilityUtils.isStayOpenOnDates(checkInDate, checkOutDate, dateRates)) {
            error("Selected dates are closed for booking.")
        }
        val user = auth.currentUser?.takeIf { !it.isAnonymous }
            ?: error("Please log in to your account before making a booking.")
        updateProfileFromUser(user)
        val computedRates = TaxAndAvailabilityUtils.calculateStayRoomSubtotal(
            checkIn = checkInDate,
            checkOut = checkOutDate,
            roomQuantity = roomQuantity,
            guestsCount = adults + children,
            defaultBasePrice = room.basePrice,
            calendarDates = dateRates
        )
        val expectedPrice = computedRates?.second ?: room.basePrice ?: error("Room pricing is not configured yet.")
        val roomForBooking = room.copy(basePrice = expectedPrice)
        val checkInStr = checkInDate.toString()
        val checkOutStr = checkOutDate.toString()

        val confirmation = try {
            val payload = mapOf(
                "hotelId" to currentHotelId,
                "roomCategoryId" to room.roomCategoryId.ifBlank { room.roomNumber.ifBlank { room.roomType } },
                "expectedRoomPrice" to expectedPrice,
                "roomQuantity" to roomQuantity,
                "checkInDate" to checkInStr,
                "checkOutDate" to checkOutStr,
                "adults" to adults,
                "children" to children,
                "guestName" to guestName.trim(),
                "guestPhone" to guestPhone.trim(),
                "travellingForWork" to travellingForWork,
                "travellingWithPets" to travellingWithPets,
                "paymentMode" to paymentMode,
                "advancePaid" to advancePaid,
                "paymentReference" to paymentReference.trim(),
                "razorpayOrderId" to razorpayOrderId.trim(),
                "razorpaySignature" to razorpaySignature.trim()
            )
            val result = functions
                .getHttpsCallable("createGuestBooking")
                .call(payload)
                .await()

            @Suppress("UNCHECKED_CAST")
            val data = result.data as? Map<String, Any?> ?: error("Empty booking response from server.")
            val bookingNumber = (data["bookingNumber"] as? String) ?: "---"
            val totalAmount = (data["totalAmount"] as? Number)?.toDouble() ?: 0.0
            val gstRate = (data["gstRate"] as? Number)?.toInt() ?: 5
            val gstAmount = (data["gstAmount"] as? Number)?.toDouble() ?: 0.0
            val priceIncludesTax = data["priceIncludesTax"] == true
            val otherChargeAmount = (data["otherChargeAmount"] as? Number)?.toDouble() ?: 0.0

            BookingConfirmation(
                bookingNumber = bookingNumber,
                hotelName = hotelName,
                roomType = room.roomType,
                totalAmount = totalAmount,
                gstRate = gstRate,
                gstAmount = gstAmount,
                priceIncludesTax = priceIncludesTax,
                otherChargeAmount = otherChargeAmount,
                checkInDate = checkInStr,
                checkOutDate = checkOutStr,
                paymentMode = paymentMode,
                advancePaid = advancePaid
            )
        } catch (cloudError: Exception) {
            Log.w(TAG, "Cloud createGuestBooking failed: ${cloudError.message}")
            if (!rtdbDirectReadable) throw cloudError
            createBookingViaDirectRtdbTransaction(
                hotelId = currentHotelId,
                hotelName = hotelName,
                details = hotelDetails,
                user = user,
                room = roomForBooking,
                roomQuantity = roomQuantity,
                checkInDate = checkInDate,
                checkOutDate = checkOutDate,
                adults = adults,
                children = children,
                guestName = guestName.trim(),
                guestPhone = guestPhone.trim(),
                travellingForWork = travellingForWork,
                travellingWithPets = travellingWithPets,
                paymentMode = paymentMode,
                advancePaid = advancePaid,
                paymentReference = paymentReference.trim(),
                razorpayOrderId = razorpayOrderId.trim()
            )
        }

        // Persist locally so guest always has booking record even when bookings RTDB read is locked
        val localRecord = GuestBookingRecord(
            id = confirmation.bookingNumber,
            bookingNumber = confirmation.bookingNumber,
            hotelId = currentHotelId,
            hotelName = hotelName,
            roomCategoryId = room.roomCategoryId,
            roomNumber = room.roomNumber,
            roomType = room.roomType,
            roomQuantity = roomQuantity,
            guestName = guestName.trim(),
            guestPhone = guestPhone.trim(),
            guestEmail = user.email.orEmpty(),
            guestUid = user.uid,
            checkInDate = TaxAndAvailabilityUtils.dateToCheckInNoonMillis(checkInDate),
            checkOutDate = TaxAndAvailabilityUtils.dateToCheckInNoonMillis(checkOutDate),
            roomRent = expectedPrice,
            otherChargeAmount = confirmation.otherChargeAmount,
            gstRate = confirmation.gstRate,
            gstAmount = confirmation.gstAmount,
            priceIncludesTax = confirmation.priceIncludesTax,
            totalAmount = confirmation.totalAmount,
            advancePaid = confirmation.advancePaid,
            paymentMode = confirmation.paymentMode,
            numberOfGuests = adults + children,
            numberOfAdults = adults,
            numberOfChildren = children,
            travellingForWork = travellingForWork,
            travellingWithPets = travellingWithPets,
            status = "BOOKED",
            bookingAgent = "User APK",
            timestamp = System.currentTimeMillis()
        )
        saveLocalBooking(localRecord)
        return confirmation
    }

    private suspend fun createBookingViaDirectRtdbTransaction(
        hotelId: String,
        hotelName: String,
        details: BusinessDetails,
        user: FirebaseUser,
        room: RoomCategory,
        roomQuantity: Int,
        checkInDate: LocalDate,
        checkOutDate: LocalDate,
        adults: Int,
        children: Int,
        guestName: String,
        guestPhone: String,
        travellingForWork: Boolean,
        travellingWithPets: Boolean,
        paymentMode: String,
        advancePaid: Double,
        paymentReference: String,
        razorpayOrderId: String
    ): BookingConfirmation {
        val nights = TaxAndAvailabilityUtils.nightsBetween(checkInDate, checkOutDate)
        val roomRent = room.basePrice ?: error("Room price not configured")
        val amounts = TaxAndAvailabilityUtils.calculateBookingAmounts(
            roomRent = roomRent,
            nights = nights,
            roomQuantity = roomQuantity,
            taxSettings = details.taxSettings
        )
        val checkInMillis = TaxAndAvailabilityUtils.dateToCheckInNoonMillis(checkInDate)
        val checkOutMillis = TaxAndAvailabilityUtils.dateToCheckInNoonMillis(checkOutDate)

        val targetRef = database.getReference("hotels").child(hotelId).child("bookings")
        val bookingId = targetRef.push().key ?: java.util.UUID.randomUUID().toString()
        val bookingNumber = Random.nextLong(1_000_000_000L, 10_000_000_000L).toString()

        val bookingMap = mapOf(
            "id" to bookingId,
            "bookingNumber" to bookingNumber,
            "hotelId" to hotelId,
            "roomCategoryId" to room.roomCategoryId,
            "roomNumber" to room.roomNumber.ifBlank { room.roomType },
            "roomType" to room.roomType,
            "roomQuantity" to roomQuantity,
            "guestName" to guestName,
            "guestPhone" to guestPhone,
            "guestEmail" to user.email.orEmpty(),
            "guestUid" to user.uid,
            "checkInDate" to checkInMillis,
            "checkOutDate" to checkOutMillis,
            "roomRent" to roomRent,
            "roomSubtotal" to amounts.roomSubtotal,
            "discountAmount" to 0.0,
            "otherChargePercent" to amounts.otherChargePercent,
            "otherChargeAmount" to amounts.otherChargeAmount,
            "taxableAmount" to amounts.taxableAmount,
            "gstRate" to amounts.gstRate,
            "gstAmount" to amounts.gstAmount,
            "priceIncludesTax" to amounts.priceIncludesTax,
            "itcEligible" to amounts.itcEligible,
            "gstNumber" to details.gstNumber,
            "totalAmount" to amounts.totalAmount,
            "advancePaid" to advancePaid.coerceIn(0.0, amounts.totalAmount),
            "paymentMode" to paymentMode,
            "paymentReference" to paymentReference,
            "razorpayOrderId" to razorpayOrderId,
            "numberOfGuests" to (adults + children),
            "numberOfAdults" to adults,
            "numberOfChildren" to children,
            "travellingForWork" to travellingForWork,
            "travellingWithPets" to travellingWithPets,
            "status" to "BOOKED",
            "bookingAgent" to "User APK",
            "timestamp" to System.currentTimeMillis()
        )

        val committed = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            targetRef.runTransaction(object : Transaction.Handler {
                override fun doTransaction(currentData: MutableData): Transaction.Result {
                    val existing = mutableListOf<GuestBookingRecord>()
                    for (child in currentData.children) {
                        val bNum = child.child("roomNumber").getValue(String::class.java) ?: ""
                        val bCat = child.child("roomCategoryId").getValue(String::class.java) ?: ""
                        val bType = child.child("roomType").getValue(String::class.java) ?: ""
                        val bStatus = child.child("status").getValue(String::class.java) ?: "BOOKED"
                        val bIn = child.child("checkInDate").getValue(Long::class.java) ?: 0L
                        val bOut = child.child("checkOutDate").getValue(Long::class.java) ?: 0L
                        val bQty = (child.child("roomQuantity").getValue(Long::class.java) ?: 1L).toInt()
                        existing.add(
                            GuestBookingRecord(
                                roomCategoryId = bCat,
                                roomNumber = bNum,
                                roomType = bType,
                                status = bStatus,
                                checkInDate = bIn,
                                checkOutDate = bOut,
                                roomQuantity = bQty
                            )
                        )
                    }
                    val avail = TaxAndAvailabilityUtils.getRoomAvailableUnits(room, existing, checkInMillis, checkOutMillis)
                    if (avail < roomQuantity) {
                        return Transaction.abort()
                    }
                    currentData.child(bookingId).value = bookingMap
                    return Transaction.success(currentData)
                }

                override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                    if (error != null) {
                        cont.resumeWith(Result.failure(error.toException()))
                    } else {
                        cont.resumeWith(Result.success(committed))
                    }
                }
            })
        }

        if (!committed) {
            error("The selected rooms are no longer available. Please search again.")
        }

        // Notify Admin APK in real time if allowed
        val notifId = java.util.UUID.randomUUID().toString()
        database.getReference("hotels").child(hotelId).child("notifications").child(notifId).setValue(
            mapOf(
                "id" to notifId,
                "title" to "New Guest Booking #$bookingNumber",
                "message" to "$guestName reserved $roomQuantity x ${room.roomType} ($checkInDate to $checkOutDate) · $paymentMode",
                "type" to "BOOKING",
                "roomNumber" to room.roomNumber,
                "timestamp" to System.currentTimeMillis(),
                "read" to false
            )
        )

        return BookingConfirmation(
            bookingNumber = bookingNumber,
            hotelName = hotelName,
            roomType = room.roomType,
            totalAmount = amounts.totalAmount,
            gstRate = amounts.gstRate,
            gstAmount = amounts.gstAmount,
            priceIncludesTax = amounts.priceIncludesTax,
            otherChargeAmount = amounts.otherChargeAmount,
            checkInDate = checkInDate.toString(),
            checkOutDate = checkOutDate.toString(),
            paymentMode = paymentMode,
            advancePaid = advancePaid.coerceIn(0.0, amounts.totalAmount)
        )
    }

    // --- Guest Authentication ---

    suspend fun signInWithEmail(email: String, password: String) {
        val result = auth.signInWithEmailAndPassword(email.trim(), password).await()
        updateProfileFromUser(result.user)
    }

    suspend fun createEmailAccount(fullName: String, email: String, password: String) {
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val user = result.user
        if (user != null && fullName.isNotBlank()) {
            val request = UserProfileChangeRequest.Builder()
                .setDisplayName(fullName.trim())
                .build()
            user.updateProfile(request).await()
        }
        updateProfileFromUser(auth.currentUser)
    }

    suspend fun signInWithGoogleIdToken(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val result = auth.signInWithCredential(credential).await()
        updateProfileFromUser(result.user)
    }

    suspend fun signInWithGoogleOAuthFallback(activity: Activity) {
        val provider = OAuthProvider.newBuilder("google.com")
            .addCustomParameter("prompt", "select_account")
            .build()
        val pending = auth.pendingAuthResult
        val result = if (pending != null) {
            pending.await()
        } else {
            auth.startActivityForSignInWithProvider(activity, provider).await()
        }
        updateProfileFromUser(result.user)
    }

    suspend fun signOut() {
        auth.signOut()
        ensureAuthenticated()
    }

    // --- Snapshot Parsers (Synced with Admin APK RTDB Schema) ---

    private fun parseBusinessDetailsSnapshot(
        snapshot: DataSnapshot,
        defaultDetails: BusinessDetails = _businessDetails.value
    ): BusinessDetails {
        val current = defaultDetails
        val hotelName = snapshot.child("hotelName").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: current.hotelName
        val hotelType = snapshot.child("hotelType").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: current.hotelType
        val starCategory = snapshot.child("starCategory").getValue(String::class.java) ?: ""
        val address = snapshot.child("address").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: current.address
        val nearbyPlace = snapshot.child("nearbyPlace").getValue(String::class.java) ?: ""
        val city = snapshot.child("city").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: current.city
        val state = snapshot.child("state").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: current.state
        val pinCode = snapshot.child("pinCode").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: current.pinCode
        val phone = snapshot.child("phone").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: current.phone
        val email = snapshot.child("email").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: current.email
        val whatsappNumber = snapshot.child("whatsappNumber").getValue(String::class.java) ?: ""
        val website = snapshot.child("website").getValue(String::class.java) ?: ""
        val gstNumber = snapshot.child("gstNumber").getValue(String::class.java) ?: ""
        val description = snapshot.child("description").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: current.description
        val checkInTime = snapshot.child("checkInTime").getValue(String::class.java) ?: current.checkInTime
        val checkOutTime = snapshot.child("checkOutTime").getValue(String::class.java) ?: current.checkOutTime
        val isPropertyOpen = (
            snapshot.child("isPropertyOpen").getValue(Boolean::class.java)
                ?: snapshot.child("propertyOpen").getValue(Boolean::class.java)
            ) != false

        val taxSnap = snapshot.child("taxSettings")
        val taxSettings = TaxSettings(
            priceIncludesTax = taxSnap.child("priceIncludesTax").getValue(Boolean::class.java) == true,
            otherChargePercent = (taxSnap.child("otherChargePercent").value as? Number)?.toDouble() ?: 0.0
        )

        val rawAmenities = mutableMapOf<String, Any?>()
        for (child in snapshot.child("roomAmenities").children) {
            rawAmenities[child.key ?: ""] = child.value
        }

        return BusinessDetails(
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
            whatsappNumber = whatsappNumber,
            website = website,
            gstNumber = gstNumber,
            description = description,
            checkInTime = checkInTime,
            checkOutTime = checkOutTime,
            isPropertyOpen = isPropertyOpen,
            roomAmenities = RoomAmenitiesCatalog.normalize(rawAmenities),
            taxSettings = taxSettings
        )
    }

    private fun parseRoomSnapshot(snapshot: DataSnapshot): RoomCategory? {
        if (!snapshot.exists()) return null
        val key = snapshot.key ?: return null
        val roomNumber = snapshot.child("roomNumber").getValue(String::class.java) ?: key
        val categoryId = snapshot.child("roomCategoryId").getValue(String::class.java) ?: roomNumber
        val roomType = snapshot.child("roomType").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: "Standard Room"
        val totalUnits = max(1, (snapshot.child("totalUnits").value as? Number)?.toInt() ?: 1)
        val isAvailable = snapshot.child("isAvailable").getValue(Boolean::class.java)
            ?: snapshot.child("available").getValue(Boolean::class.java) ?: true
        val maxGuests = max(1, (snapshot.child("maxGuests").value as? Number)?.toInt() ?: 2)
        val maxAdults = (snapshot.child("maxAdults").value as? Number)?.toInt()
        val maxChildren = (snapshot.child("maxChildren").value as? Number)?.toInt()
        val numberOfBeds = max(1, (snapshot.child("numberOfBeds").value as? Number)?.toInt() ?: 1)
        val numberOfBathrooms = (snapshot.child("numberOfBathrooms").value as? Number)?.toInt()
            ?: (snapshot.child("numBathrooms").value as? Number)?.toInt() ?: 1
        val bathroomPrivate = snapshot.child("bathroomPrivate").getValue(Boolean::class.java)
            ?: snapshot.child("isBathroomPrivate").getValue(Boolean::class.java) ?: true
        val bedType = snapshot.child("bedType").getValue(String::class.java)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: "King Bed"
        val rawSize = snapshot.child("roomSize").value?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?.replace(Regex("\\s*sq\\.?\\s*ft\\.?", RegexOption.IGNORE_CASE), "")
        val price = parsePriceValue(snapshot.child("basePrice").value)
            ?: parsePriceValue(snapshot.child("price").value)
        val imageUrl = snapshot.child("imageUrl").getValue(String::class.java).orEmpty()

        // Parse amenities from either `amenities` map OR Admin APK's legacy boolean/list fields
        val amenitiesSnap = snapshot.child("amenities")
        val amenitiesMap = if (amenitiesSnap.exists()) {
            val raw = mutableMapOf<String, Any?>()
            for (c in amenitiesSnap.children) raw[c.key ?: ""] = c.value
            RoomAmenitiesCatalog.normalize(raw)
        } else {
            val selected = snapshot.child("selectedAmenities").children.mapNotNull { it.getValue(String::class.java) }
            val hasAc = snapshot.child("hasAc").getValue(Boolean::class.java) ?: false
            val hasGeyser = snapshot.child("hasGeyser").getValue(Boolean::class.java) ?: false
            val hasKettle = snapshot.child("hasKettle").getValue(Boolean::class.java) ?: false
            val joined = selected.joinToString(" ").lowercase(Locale.ROOT)
            mapOf(
                "wifi" to ("wi-fi" in joined || "wifi" in joined),
                "airConditioning" to (hasAc || "air conditioning" in joined || "ac" in joined),
                "television" to ("tv" in joined || "television" in joined),
                "hotWater" to (hasGeyser || "hot water" in joined || "geyser" in joined),
                "privateBathroom" to (bathroomPrivate || "bathroom" in joined),
                "roomService" to ("room service" in joined),
                "wardrobe" to ("wardrobe" in joined),
                "workDesk" to ("desk" in joined),
                "miniFridge" to ("fridge" in joined),
                "electricKettle" to (hasKettle || "kettle" in joined),
                "dailyHousekeeping" to ("housekeeping" in joined),
                "balcony" to ("balcony" in joined)
            )
        }

        return RoomCategory(
            roomCategoryId = categoryId,
            roomNumber = roomNumber,
            roomType = roomType,
            totalUnits = totalUnits,
            isAvailable = isAvailable,
            maxGuests = maxGuests,
            maxAdults = maxAdults,
            maxChildren = maxChildren,
            numberOfBeds = numberOfBeds,
            numberOfBathrooms = numberOfBathrooms,
            bathroomPrivate = bathroomPrivate,
            bedType = bedType,
            roomSize = rawSize,
            basePrice = price,
            imageUrl = imageUrl,
            amenities = amenitiesMap,
            availableUnits = totalUnits
        )
    }

    private fun parseRoomFromMap(map: Map<String, Any?>): RoomCategory {
        val roomCategoryId = (map["roomCategoryId"] as? String).orEmpty()
        val roomNumber = (map["roomNumber"] as? String).orEmpty().ifBlank { roomCategoryId }
        val roomType = (map["roomType"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: "Standard Room"
        val totalUnits = max(1, (map["totalUnits"] as? Number)?.toInt() ?: 1)
        val isAvailable = map["isAvailable"] != false
        val maxGuests = max(1, (map["maxGuests"] as? Number)?.toInt() ?: 2)
        val maxAdults = (map["maxAdults"] as? Number)?.toInt()
        val maxChildren = (map["maxChildren"] as? Number)?.toInt()
        val numberOfBeds = max(1, (map["numberOfBeds"] as? Number)?.toInt() ?: 1)
        val numberOfBathrooms = (map["numberOfBathrooms"] as? Number)?.toInt() ?: 1
        val bathroomPrivate = map["bathroomPrivate"] == true
        val bedType = (map["bedType"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: "King Bed"
        val roomSize = (map["roomSize"] as? Number)?.toString() ?: (map["roomSize"] as? String)
        val basePrice = parsePriceValue(map["basePrice"]) ?: parsePriceValue(map["price"])
        val imageUrl = (map["imageUrl"] as? String).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val amenities = RoomAmenitiesCatalog.normalize(map["amenities"] as? Map<String, Any?>)
        val availabilityChecked = map["availabilityChecked"] == true
        val availableUnits = (map["availableUnits"] as? Number)?.toInt() ?: totalUnits
        val requestedUnits = max(1, (map["requestedUnits"] as? Number)?.toInt() ?: 1)
        val guestCount = max(0, (map["guestCount"] as? Number)?.toInt() ?: 0)
        val canFitGuests = map["canFitGuests"] != false
        val hId = (map["hotelId"] as? String).orEmpty()
        val hName = (map["hotelName"] as? String).orEmpty()
        val hAddress = (map["hotelAddress"] as? String).orEmpty()
        val hOpen = map["hotelIsOpen"] != false
        @Suppress("UNCHECKED_CAST")
        val hPhotosRaw = map["hotelPhotos"] as? List<Map<String, Any?>> ?: emptyList()
        val hPhotos = hPhotosRaw.mapNotNull { p ->
            val url = p["url"] as? String ?: return@mapNotNull null
            val name = (p["name"] as? String) ?: hName
            if (url.startsWith("https://")) PropertyPhoto(url = url, name = name) else null
        }

        return RoomCategory(
            roomCategoryId = roomCategoryId.ifBlank { roomType },
            roomNumber = roomNumber,
            roomType = roomType,
            totalUnits = totalUnits,
            isAvailable = isAvailable,
            maxGuests = maxGuests,
            maxAdults = maxAdults,
            maxChildren = maxChildren,
            numberOfBeds = numberOfBeds,
            numberOfBathrooms = numberOfBathrooms,
            bathroomPrivate = bathroomPrivate,
            bedType = bedType,
            roomSize = roomSize,
            basePrice = basePrice,
            imageUrl = imageUrl,
            amenities = amenities,
            availabilityChecked = availabilityChecked,
            availableUnits = availableUnits,
            requestedUnits = requestedUnits,
            guestCount = guestCount,
            canFitGuests = canFitGuests,
            hotelId = hId,
            hotelName = hName,
            hotelAddress = hAddress,
            hotelIsOpen = hOpen,
            hotelPhotos = hPhotos
        )
    }

    private fun parsePriceValue(raw: Any?): Double? {
        return when (raw) {
            is Number -> raw.toDouble().takeIf { it.isFinite() && it >= 0.0 }
            is String -> raw.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
            else -> null
        }
    }

    private fun parseBookingSnapshot(
        snapshot: DataSnapshot,
        fallbackHotelId: String,
        fallbackHotelName: String = ""
    ): GuestBookingRecord? {
        val key = snapshot.key ?: return null
        return GuestBookingRecord(
            id = snapshot.child("id").getValue(String::class.java) ?: key,
            bookingNumber = snapshot.child("bookingNumber").getValue(String::class.java) ?: "",
            hotelId = snapshot.child("hotelId").getValue(String::class.java) ?: fallbackHotelId,
            hotelName = snapshot.child("hotelName").getValue(String::class.java) ?: fallbackHotelName,
            roomCategoryId = snapshot.child("roomCategoryId").getValue(String::class.java) ?: "",
            roomNumber = snapshot.child("roomNumber").getValue(String::class.java) ?: "",
            roomType = snapshot.child("roomType").getValue(String::class.java) ?: "",
            roomQuantity = max(1, (snapshot.child("roomQuantity").value as? Number)?.toInt() ?: 1),
            guestName = snapshot.child("guestName").getValue(String::class.java) ?: "Guest",
            guestPhone = snapshot.child("guestPhone").getValue(String::class.java) ?: "",
            guestEmail = snapshot.child("guestEmail").getValue(String::class.java) ?: "",
            guestUid = snapshot.child("guestUid").getValue(String::class.java) ?: "",
            checkInDate = (snapshot.child("checkInDate").value as? Number)?.toLong() ?: 0L,
            checkOutDate = (snapshot.child("checkOutDate").value as? Number)?.toLong() ?: 0L,
            roomRent = (snapshot.child("roomRent").value as? Number)?.toDouble() ?: 0.0,
            otherChargePercent = (snapshot.child("otherChargePercent").value as? Number)?.toDouble() ?: 0.0,
            otherChargeAmount = (snapshot.child("otherChargeAmount").value as? Number)?.toDouble() ?: 0.0,
            taxableAmount = (snapshot.child("taxableAmount").value as? Number)?.toDouble() ?: 0.0,
            gstRate = (snapshot.child("gstRate").value as? Number)?.toInt() ?: 5,
            gstAmount = (snapshot.child("gstAmount").value as? Number)?.toDouble() ?: 0.0,
            priceIncludesTax = snapshot.child("priceIncludesTax").getValue(Boolean::class.java) == true,
            itcEligible = snapshot.child("itcEligible").getValue(Boolean::class.java) == true,
            totalAmount = (snapshot.child("totalAmount").value as? Number)?.toDouble() ?: 0.0,
            advancePaid = (snapshot.child("advancePaid").value as? Number)?.toDouble() ?: 0.0,
            paymentMode = snapshot.child("paymentMode").getValue(String::class.java) ?: "Online / At Desk",
            numberOfGuests = max(1, (snapshot.child("numberOfGuests").value as? Number)?.toInt() ?: 1),
            status = snapshot.child("status").getValue(String::class.java) ?: "BOOKED",
            bookingAgent = snapshot.child("bookingAgent").getValue(String::class.java) ?: "User APK",
            timestamp = (snapshot.child("timestamp").value as? Number)?.toLong() ?: 0L
        )
    }

    // --- Local Guest Bookings Cache ---

    private fun saveLocalBooking(record: GuestBookingRecord) {
        val updated = (listOf(record) + _localBookings.value.filterNot { it.bookingNumber == record.bookingNumber })
            .take(25)
        _localBookings.value = updated
        val jsonArray = JSONArray()
        updated.forEach { b ->
            jsonArray.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("bookingNumber", b.bookingNumber)
                    put("hotelId", b.hotelId)
                    put("hotelName", b.hotelName)
                    put("roomType", b.roomType)
                    put("roomQuantity", b.roomQuantity)
                    put("guestName", b.guestName)
                    put("guestPhone", b.guestPhone)
                    put("guestEmail", b.guestEmail)
                    put("guestUid", b.guestUid)
                    put("checkInDate", b.checkInDate)
                    put("checkOutDate", b.checkOutDate)
                    put("totalAmount", b.totalAmount)
                    put("advancePaid", b.advancePaid)
                    put("paymentMode", b.paymentMode)
                    put("gstRate", b.gstRate)
                    put("gstAmount", b.gstAmount)
                    put("otherChargeAmount", b.otherChargeAmount)
                    put("status", b.status)
                    put("timestamp", b.timestamp)
                }
            )
        }
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_LOCAL_BOOKINGS, jsonArray.toString())?.apply()
    }

    private fun loadLocalBookings() {
        val raw = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_LOCAL_BOOKINGS, null) ?: return
        try {
            val arr = JSONArray(raw)
            val list = mutableListOf<GuestBookingRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val guestUid = o.optString("guestUid")
                if (guestUid.isBlank()) continue
                list.add(
                    GuestBookingRecord(
                        id = o.optString("id"),
                        bookingNumber = o.optString("bookingNumber"),
                        hotelId = o.optString("hotelId"),
                        hotelName = o.optString("hotelName"),
                        roomType = o.optString("roomType"),
                        roomQuantity = o.optInt("roomQuantity", 1),
                        guestName = o.optString("guestName"),
                        guestPhone = o.optString("guestPhone"),
                        guestEmail = o.optString("guestEmail"),
                        guestUid = guestUid,
                        checkInDate = o.optLong("checkInDate"),
                        checkOutDate = o.optLong("checkOutDate"),
                        totalAmount = o.optDouble("totalAmount"),
                        advancePaid = o.optDouble("advancePaid", 0.0),
                        paymentMode = o.optString("paymentMode", "Online / At Desk").ifBlank { "Online / At Desk" },
                        gstRate = o.optInt("gstRate", 5),
                        gstAmount = o.optDouble("gstAmount"),
                        otherChargeAmount = o.optDouble("otherChargeAmount"),
                        status = o.optString("status", "BOOKED"),
                        timestamp = o.optLong("timestamp")
                    )
                )
            }
            _localBookings.value = list
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse local bookings cache", e)
        }
    }

    private fun detachRealtimeDatabaseListeners() {
        allHotelsListener?.let { allHotelsRef?.removeEventListener(it) }
        businessListener?.let { businessRef?.removeEventListener(it) }
        roomsListener?.let { roomsRef?.removeEventListener(it) }
        photosListener?.let { photosRef?.removeEventListener(it) }
        bookingsListener?.let { bookingsRef?.removeEventListener(it) }
        calendarDatesListener?.let { calendarDatesRef?.removeEventListener(it) }
        amenitiesListener?.let { amenitiesRef?.removeEventListener(it) }
        allHotelsListener = null
        businessListener = null
        roomsListener = null
        photosListener = null
        bookingsListener = null
        calendarDatesListener = null
        amenitiesListener = null
    }
}

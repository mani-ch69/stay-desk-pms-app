package com.staydesk.user.ui

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.staydesk.user.StayDeskUserApplication
import com.staydesk.user.data.model.AvailabilitySearchResult
import com.staydesk.user.data.model.BookingAmounts
import com.staydesk.user.data.model.BookingConfirmation
import com.staydesk.user.data.model.BusinessDetails
import com.staydesk.user.data.model.ConnectionStatus
import com.staydesk.user.data.model.DateCalendarRate
import com.staydesk.user.data.model.GuestBookingRecord
import com.staydesk.user.data.model.HotelBundle
import com.staydesk.user.data.model.PendingBookingCheckout
import com.staydesk.user.data.model.PropertyAmenityConfig
import com.staydesk.user.data.model.PropertyPhoto
import com.staydesk.user.data.model.RoomCategory
import com.staydesk.user.data.model.UserProfile
import com.staydesk.user.data.repository.FirebaseGuestRepository
import com.staydesk.user.data.utils.TaxAndAvailabilityUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.roundToLong

data class GuestUiState(
    val hotelId: String = StayDeskUserApplication.DEFAULT_HOTEL_ID,
    val connectionStatus: ConnectionStatus = ConnectionStatus.CONNECTING,
    val dataReady: Boolean = false,
    val lastSyncError: String? = null,
    val isRefreshing: Boolean = false,
    val userProfile: UserProfile = UserProfile(),
    val businessDetails: BusinessDetails = BusinessDetails(),
    val propertyPhotos: List<PropertyPhoto> = emptyList(),
    val displayedRooms: List<RoomCategory> = emptyList(),
    val hotelBundles: Map<String, HotelBundle> = emptyMap(),
    val myBookings: List<GuestBookingRecord> = emptyList(),
    val calendarDates: Map<String, DateCalendarRate> = emptyMap(),
    val propertyAmenities: Map<String, PropertyAmenityConfig> = emptyMap(),
    // Search & Availability Bar State
    val checkInDate: LocalDate? = null,
    val checkOutDate: LocalDate? = null,
    val adults: Int = 2,
    val children: Int = 0,
    val requestedRooms: Int = 1,
    val travellingForWork: Boolean = false,
    val travellingWithPets: Boolean = false,
    val availabilityLoading: Boolean = false,
    val availabilitySearchActive: Boolean = false,
    val availabilityMessage: String = "",
    val availabilityMessageType: String = "", // "success" | "error" | ""
    // Booking Modal State
    val bookingRoom: RoomCategory? = null,
    val bookingRoomQuantity: Int = 1,
    val bookingGuestCount: Int = 2,
    val bookingCheckIn: LocalDate? = null,
    val bookingCheckOut: LocalDate? = null,
    val bookingSubmitting: Boolean = false,
    val bookingError: String? = null,
    val pendingCheckout: PendingBookingCheckout? = null,
    val paymentSubmitting: Boolean = false,
    val paymentError: String? = null,
    val bookingConfirmation: BookingConfirmation? = null,
    // Auth Modal State
    val showAuthDialog: Boolean = false,
    val isSignUpMode: Boolean = false,
    val authBusy: Boolean = false,
    val authError: String? = null,
    val authPrompt: String? = null,
    val showMyBookings: Boolean = false
)

private data class LocalSearchState(
    val isRefreshing: Boolean = false,
    val checkInDate: LocalDate? = null,
    val checkOutDate: LocalDate? = null,
    val adults: Int = 2,
    val children: Int = 0,
    val requestedRooms: Int = 1,
    val travellingForWork: Boolean = false,
    val travellingWithPets: Boolean = false,
    val availabilityLoading: Boolean = false,
    val availabilitySearchActive: Boolean = false,
    val availabilityResult: AvailabilitySearchResult? = null,
    val availabilityMessage: String = "",
    val availabilityMessageType: String = ""
)

private data class LocalModalState(
    val bookingRoom: RoomCategory? = null,
    val bookingRoomQuantity: Int = 1,
    val bookingGuestCount: Int = 2,
    val bookingCheckIn: LocalDate? = null,
    val bookingCheckOut: LocalDate? = null,
    val bookingSubmitting: Boolean = false,
    val bookingError: String? = null,
    val pendingCheckout: PendingBookingCheckout? = null,
    val paymentSubmitting: Boolean = false,
    val paymentError: String? = null,
    val bookingConfirmation: BookingConfirmation? = null,
    val showAuthDialog: Boolean = false,
    val isSignUpMode: Boolean = false,
    val authBusy: Boolean = false,
    val authError: String? = null,
    val authPrompt: String? = null,
    val pendingBookingRoom: RoomCategory? = null,
    val pendingShowMyBookings: Boolean = false,
    val showMyBookings: Boolean = false
)

class GuestViewModel : ViewModel() {

    private val localSearch = MutableStateFlow(LocalSearchState())
    private val localModals = MutableStateFlow(LocalModalState())
    private var availabilityRequestId = 0
    private var activeRazorpayAmount: Double = 0.0
    private var activeRazorpayMode: String = "Razorpay"

    private val repoMeta = combine(
        FirebaseGuestRepository.hotelId,
        FirebaseGuestRepository.connectionStatus,
        FirebaseGuestRepository.dataReady,
        FirebaseGuestRepository.lastSyncError,
        FirebaseGuestRepository.userProfile
    ) { hotelId, conn, ready, error, profile ->
        RepoMeta(hotelId, conn, ready, error, profile)
    }

    private val repoExtra = combine(
        FirebaseGuestRepository.localBookings,
        FirebaseGuestRepository.calendarDates,
        FirebaseGuestRepository.propertyAmenities,
        FirebaseGuestRepository.hotelBundles
    ) { localBookings, calendarDates, propertyAmenities, hotelBundles ->
        RepoExtra(localBookings, calendarDates, propertyAmenities, hotelBundles)
    }

    private val repoData = combine(
        FirebaseGuestRepository.businessDetails,
        FirebaseGuestRepository.rooms,
        FirebaseGuestRepository.propertyPhotos,
        FirebaseGuestRepository.liveBookings,
        repoExtra
    ) { details, rooms, photos, liveBookings, extra ->
        RepoData(
            details = details,
            rooms = rooms,
            photos = photos,
            liveBookings = liveBookings,
            localBookings = extra.localBookings,
            calendarDates = extra.calendarDates,
            propertyAmenities = extra.propertyAmenities,
            hotelBundles = extra.hotelBundles
        )
    }

    val uiState: StateFlow<GuestUiState> = combine(
        repoMeta,
        repoData,
        localSearch,
        localModals
    ) { meta, data, search, modal ->
        val rawRoomsToShow = when {
            search.availabilityLoading -> emptyList()
            search.availabilitySearchActive && search.availabilityResult != null ->
                mergeLiveRoomData(search.availabilityResult.rooms, data.rooms)
            search.availabilitySearchActive -> emptyList()
            else -> data.rooms
        }

        val guestCount = (search.adults + search.children).coerceAtLeast(1)
        val activeCycleDate = TaxAndAvailabilityUtils.resolveActiveRateCycleDate()
        val roomsToShow = rawRoomsToShow.map { room ->
            val roomDates = data.hotelBundles[room.hotelId]?.calendarDates ?: data.calendarDates
            val resolvedPrice = if (search.checkInDate != null && search.checkOutDate != null && search.checkOutDate.isAfter(search.checkInDate)) {
                TaxAndAvailabilityUtils.calculateStayRoomSubtotal(
                    checkIn = search.checkInDate,
                    checkOut = search.checkOutDate,
                    roomQuantity = search.requestedRooms,
                    guestsCount = guestCount,
                    defaultBasePrice = room.basePrice,
                    calendarDates = roomDates
                )?.second ?: room.basePrice
            } else {
                TaxAndAvailabilityUtils.resolveRateForCycleDate(
                    cycleDate = activeCycleDate,
                    guestsCount = guestCount,
                    defaultBasePrice = room.basePrice,
                    calendarDates = roomDates
                ) ?: room.basePrice
            }
            room.copy(basePrice = resolvedPrice)
        }

        val activeBookingRoom = modal.bookingRoom?.let { selected ->
            val merged = mergeLiveRoomData(listOf(selected), data.rooms).firstOrNull() ?: selected
            val checkIn = modal.bookingCheckIn
            val checkOut = modal.bookingCheckOut
            val roomDates = data.hotelBundles[merged.hotelId]?.calendarDates ?: data.calendarDates
            val resolvedBookingRate = if (checkIn != null && checkOut != null && checkOut.isAfter(checkIn)) {
                TaxAndAvailabilityUtils.calculateStayRoomSubtotal(
                    checkIn = checkIn,
                    checkOut = checkOut,
                    roomQuantity = modal.bookingRoomQuantity,
                    guestsCount = modal.bookingGuestCount,
                    defaultBasePrice = merged.basePrice,
                    calendarDates = roomDates
                )?.second ?: merged.basePrice
            } else {
                TaxAndAvailabilityUtils.resolveRateForCycleDate(
                    cycleDate = activeCycleDate,
                    guestsCount = modal.bookingGuestCount,
                    defaultBasePrice = merged.basePrice,
                    calendarDates = roomDates
                ) ?: merged.basePrice
            }
            merged.copy(basePrice = resolvedBookingRate)
        }

        val mergedMyBookings = mergeUserBookings(
            userProfile = meta.profile,
            liveBookings = data.liveBookings,
            localBookings = data.localBookings
        )

        GuestUiState(
            hotelId = meta.hotelId,
            connectionStatus = meta.connectionStatus,
            dataReady = meta.dataReady,
            lastSyncError = meta.lastSyncError,
            isRefreshing = search.isRefreshing,
            userProfile = meta.profile,
            businessDetails = data.details,
            propertyPhotos = data.photos,
            displayedRooms = roomsToShow,
            hotelBundles = data.hotelBundles,
            myBookings = mergedMyBookings,
            calendarDates = data.calendarDates,
            propertyAmenities = data.propertyAmenities,
            checkInDate = search.checkInDate,
            checkOutDate = search.checkOutDate,
            adults = search.adults,
            children = search.children,
            requestedRooms = search.requestedRooms,
            travellingForWork = search.travellingForWork,
            travellingWithPets = search.travellingWithPets,
            availabilityLoading = search.availabilityLoading,
            availabilitySearchActive = search.availabilitySearchActive,
            availabilityMessage = search.availabilityMessage,
            availabilityMessageType = search.availabilityMessageType,
            bookingRoom = activeBookingRoom,
            bookingRoomQuantity = modal.bookingRoomQuantity,
            bookingGuestCount = modal.bookingGuestCount,
            bookingCheckIn = modal.bookingCheckIn,
            bookingCheckOut = modal.bookingCheckOut,
            bookingSubmitting = modal.bookingSubmitting,
            bookingError = modal.bookingError,
            pendingCheckout = modal.pendingCheckout,
            paymentSubmitting = modal.paymentSubmitting,
            paymentError = modal.paymentError,
            bookingConfirmation = modal.bookingConfirmation,
            showAuthDialog = modal.showAuthDialog,
            isSignUpMode = modal.isSignUpMode,
            authBusy = modal.authBusy,
            authError = modal.authError,
            authPrompt = modal.authPrompt,
            showMyBookings = modal.showMyBookings
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = GuestUiState()
    )

    init {
        FirebaseGuestRepository.startSync()
    }

    fun refreshNow() {
        viewModelScope.launch {
            localSearch.update { it.copy(isRefreshing = true) }
            try {
                FirebaseGuestRepository.refreshFromCloudFunction()
                val s = localSearch.value
                if (s.availabilitySearchActive && s.checkInDate != null && s.checkOutDate != null) {
                    runAvailabilitySearch(s.checkInDate, s.checkOutDate, s.adults, s.children, s.requestedRooms)
                }
            } finally {
                localSearch.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun switchHotel(hotelId: String) {
        invalidateSearch(clearDates = false, showMessage = false)
        FirebaseGuestRepository.switchHotelId(hotelId)
    }

    fun selectDates(checkIn: LocalDate?, checkOut: LocalDate?) {
        localSearch.update {
            it.copy(
                checkInDate = checkIn,
                checkOutDate = checkOut
            )
        }
        invalidateSearch(clearDates = false, showMessage = true)
    }

    fun adjustOccupancy(adultsDelta: Int = 0, childrenDelta: Int = 0, roomsDelta: Int = 0) {
        localSearch.update { s ->
            s.copy(
                adults = (s.adults + adultsDelta).coerceIn(1, 20),
                children = (s.children + childrenDelta).coerceIn(0, 20),
                requestedRooms = (s.requestedRooms + roomsDelta).coerceIn(1, 10)
            )
        }
        invalidateSearch(clearDates = false, showMessage = true)
    }

    fun setTravellingForWork(value: Boolean) {
        localSearch.update { it.copy(travellingForWork = value) }
    }

    fun setTravellingWithPets(value: Boolean) {
        localSearch.update { it.copy(travellingWithPets = value) }
    }

    private fun invalidateSearch(clearDates: Boolean, showMessage: Boolean) {
        availabilityRequestId += 1
        localSearch.update { s ->
            s.copy(
                checkInDate = if (clearDates) null else s.checkInDate,
                checkOutDate = if (clearDates) null else s.checkOutDate,
                availabilitySearchActive = false,
                availabilityLoading = false,
                availabilityResult = null,
                availabilityMessage = if (showMessage) "Check availability to update the rooms for your selection." else "",
                availabilityMessageType = ""
            )
        }
    }

    fun checkAvailability(onResultsReady: () -> Unit = {}) {
        val state = uiState.value
        val isMarketplace = state.hotelId.equals(StayDeskUserApplication.MARKETPLACE_HOTEL_ID, ignoreCase = true)
        if (!isMarketplace && !state.businessDetails.isPropertyOpen) {
            localSearch.update {
                it.copy(
                    availabilityMessage = "This property is temporarily closed and not accepting bookings.",
                    availabilityMessageType = "error"
                )
            }
            return
        }
        if (!state.dataReady && state.lastSyncError != null) {
            localSearch.update {
                it.copy(
                    availabilityMessage = "Unable to load room inventory: ${state.lastSyncError}",
                    availabilityMessageType = "error"
                )
            }
            return
        }
        if (!state.dataReady) {
            localSearch.update {
                it.copy(
                    availabilityMessage = "Room availability is still loading. Please try again shortly.",
                    availabilityMessageType = ""
                )
            }
            return
        }
        val checkIn = state.checkInDate
        val checkOut = state.checkOutDate
        val today = LocalDate.now()
        if (checkIn == null || checkOut == null) {
            localSearch.update {
                it.copy(
                    availabilityMessage = "Select both check-in and check-out dates.",
                    availabilityMessageType = "error"
                )
            }
            return
        }
        if (checkIn.isBefore(today)) {
            localSearch.update {
                it.copy(
                    availabilityMessage = "Check-in cannot be in the past.",
                    availabilityMessageType = "error"
                )
            }
            return
        }
        if (!checkOut.isAfter(checkIn)) {
            localSearch.update {
                it.copy(
                    availabilityMessage = "Check-out must be after check-in.",
                    availabilityMessageType = "error"
                )
            }
            return
        }

        onResultsReady()
        viewModelScope.launch {
            runAvailabilitySearch(checkIn, checkOut, state.adults, state.children, state.requestedRooms)
        }
    }

    private suspend fun runAvailabilitySearch(
        checkIn: LocalDate,
        checkOut: LocalDate,
        adults: Int,
        children: Int,
        requestedRooms: Int
    ) {
        val reqId = ++availabilityRequestId
        localSearch.update {
            it.copy(
                availabilitySearchActive = true,
                availabilityLoading = true,
                availabilityResult = null,
                availabilityMessage = "Checking room availability…",
                availabilityMessageType = ""
            )
        }
        try {
            val result = FirebaseGuestRepository.checkAvailability(
                checkInDate = checkIn,
                checkOutDate = checkOut,
                adults = adults,
                children = children,
                requestedRooms = requestedRooms
            )
            if (reqId != availabilityRequestId) return
            localSearch.update {
                it.copy(
                    availabilityLoading = false,
                    availabilityResult = result,
                    availabilityMessage = result.message,
                    availabilityMessageType = result.state
                )
            }
        } catch (e: Exception) {
            if (reqId != availabilityRequestId) return
            localSearch.update {
                it.copy(
                    availabilityLoading = false,
                    availabilityMessage = "Unable to check availability: ${e.message}",
                    availabilityMessageType = "error"
                )
            }
        }
    }

    // --- Booking Flow ---

    fun openBookingModal(room: RoomCategory) {
        if (!uiState.value.businessDetails.isPropertyOpen) {
            localSearch.update {
                it.copy(
                    availabilityMessage = "This property is temporarily closed and not accepting bookings.",
                    availabilityMessageType = "error"
                )
            }
            return
        }
        if (!isUserSignedIn()) {
            localModals.update {
                it.copy(
                    pendingBookingRoom = room,
                    pendingShowMyBookings = false,
                    showAuthDialog = true,
                    isSignUpMode = false,
                    authPrompt = "Please log in or create an account to book a room.",
                    authError = null
                )
            }
            return
        }
        openBookingForm(room)
    }

    private fun openBookingForm(room: RoomCategory) {
        val search = localSearch.value
        val roomsToReserve = minOf(search.requestedRooms, maxOf(1, room.availableUnits))
        localModals.update {
            it.copy(
                bookingRoom = room,
                bookingRoomQuantity = roomsToReserve,
                bookingGuestCount = maxOf(1, search.adults + search.children),
                bookingCheckIn = search.checkInDate,
                bookingCheckOut = search.checkOutDate,
                bookingError = null,
                bookingSubmitting = false
            )
        }
    }

    fun updateBookingDates(checkIn: LocalDate?, checkOut: LocalDate?) {
        localModals.update {
            it.copy(bookingCheckIn = checkIn, bookingCheckOut = checkOut, bookingError = null)
        }
    }

    fun closeBookingModal() {
        localModals.update { it.copy(bookingRoom = null, bookingError = null, bookingSubmitting = false) }
    }

    fun computeBookingEstimate(
        room: RoomCategory,
        quantity: Int,
        checkIn: LocalDate?,
        checkOut: LocalDate?
    ): Result<BookingAmounts>? {
        val state = uiState.value
        val modal = localModals.value
        if (checkIn == null || checkOut == null || !checkOut.isAfter(checkIn)) return null
        val nights = TaxAndAvailabilityUtils.nightsBetween(checkIn, checkOut)
        val bundle = state.hotelBundles[room.hotelId]
        val roomDates = bundle?.calendarDates ?: state.calendarDates
        val hotelTax = bundle?.businessDetails?.taxSettings ?: state.businessDetails.taxSettings
        val price = TaxAndAvailabilityUtils.calculateStayRoomSubtotal(
            checkIn = checkIn,
            checkOut = checkOut,
            roomQuantity = quantity,
            guestsCount = modal.bookingGuestCount.coerceAtLeast(1),
            defaultBasePrice = room.basePrice,
            calendarDates = roomDates
        )?.second ?: room.basePrice ?: return null
        return runCatching {
            TaxAndAvailabilityUtils.calculateBookingAmounts(
                roomRent = price,
                nights = nights,
                roomQuantity = quantity,
                taxSettings = hotelTax
            )
        }
    }

    fun submitBooking(guestName: String, guestPhone: String) {
        val modal = localModals.value
        val room = uiState.value.bookingRoom ?: modal.bookingRoom ?: return
        val state = uiState.value
        val bundle = state.hotelBundles[room.hotelId]
        val roomDates = bundle?.calendarDates ?: state.calendarDates
        val hotelIsOpen = room.hotelIsOpen && (bundle?.businessDetails?.isPropertyOpen ?: state.businessDetails.isPropertyOpen)

        if (!isUserSignedIn()) {
            localModals.update {
                it.copy(
                    bookingRoom = null,
                    bookingSubmitting = false,
                    bookingError = null,
                    pendingBookingRoom = room,
                    pendingShowMyBookings = false,
                    showAuthDialog = true,
                    isSignUpMode = false,
                    authPrompt = "Please log in to complete your booking.",
                    authError = null
                )
            }
            return
        }

        if (!hotelIsOpen) {
            localModals.update { it.copy(bookingError = "${room.hotelName.ifBlank { "This property" }} is temporarily closed and not accepting bookings.") }
            return
        }
        if (guestName.isBlank() || guestPhone.isBlank()) {
            localModals.update { it.copy(bookingError = "Please enter your name and phone number.") }
            return
        }
        val checkIn = modal.bookingCheckIn
        val checkOut = modal.bookingCheckOut
        val today = LocalDate.now()
        if (checkIn == null || checkOut == null || checkIn.isBefore(today) || !checkOut.isAfter(checkIn)) {
            localModals.update { it.copy(bookingError = "Select valid check-in and check-out dates before booking.") }
            return
        }
        if (!TaxAndAvailabilityUtils.isStayOpenOnDates(checkIn, checkOut, roomDates)) {
            localModals.update { it.copy(bookingError = "Selected dates are closed for booking.") }
            return
        }

        val estimate = computeBookingEstimate(
            room = room,
            quantity = modal.bookingRoomQuantity,
            checkIn = checkIn,
            checkOut = checkOut
        )?.getOrElse { err ->
            localModals.update { it.copy(bookingError = err.message ?: "Unable to calculate booking total.") }
            return
        } ?: run {
            localModals.update { it.copy(bookingError = "Room pricing is not configured yet.") }
            return
        }

        val ref = "SD${System.currentTimeMillis().toString().takeLast(8)}"
        localModals.update {
            it.copy(
                bookingRoom = null,
                bookingSubmitting = false,
                bookingError = null,
                pendingCheckout = PendingBookingCheckout(
                    room = room,
                    roomQuantity = modal.bookingRoomQuantity,
                    guestCount = modal.bookingGuestCount,
                    checkInDate = checkIn,
                    checkOutDate = checkOut,
                    guestName = guestName.trim(),
                    guestPhone = guestPhone.trim(),
                    amounts = estimate,
                    paymentRef = ref
                ),
                paymentSubmitting = false,
                paymentError = null
            )
        }
    }

    fun backToBookingDetailsFromPayment() {
        val checkout = localModals.value.pendingCheckout ?: return
        localModals.update {
            it.copy(
                pendingCheckout = null,
                paymentSubmitting = false,
                paymentError = null,
                bookingRoom = checkout.room,
                bookingRoomQuantity = checkout.roomQuantity,
                bookingGuestCount = checkout.guestCount,
                bookingCheckIn = checkout.checkInDate,
                bookingCheckOut = checkout.checkOutDate,
                bookingError = null
            )
        }
    }

    fun closePaymentPage() {
        if (localModals.value.paymentSubmitting) return
        localModals.update {
            it.copy(
                pendingCheckout = null,
                paymentSubmitting = false,
                paymentError = null
            )
        }
    }

    fun setPaymentError(message: String?) {
        localModals.update { it.copy(paymentError = message) }
    }

    fun startRazorpayPayment(
        chargePercent: Int,
        paymentModeLabel: String,
        defaultKeyId: String,
        onOpenCheckout: (keyId: String, options: JSONObject) -> Unit
    ) {
        val checkout = localModals.value.pendingCheckout ?: return
        val search = localSearch.value
        val state = uiState.value

        if (!isUserSignedIn()) {
            localModals.update {
                it.copy(
                    pendingCheckout = null,
                    paymentSubmitting = false,
                    paymentError = null,
                    pendingBookingRoom = checkout.room,
                    showAuthDialog = true,
                    isSignUpMode = false,
                    authPrompt = "Please log in to complete your booking.",
                    authError = null
                )
            }
            return
        }

        val totalPayable = checkout.amounts.totalAmount
        val payableInr = if (chargePercent == 20) {
            com.staydesk.user.data.utils.UpiPaymentUtils.calculatePercentageAmount(totalPayable, 20.0)
        } else {
            totalPayable
        }
        val fallbackAmountPaise = (payableInr * 100.0).roundToLong().coerceAtLeast(100L)

        activeRazorpayAmount = payableInr
        activeRazorpayMode = paymentModeLabel

        viewModelScope.launch {
            localModals.update { it.copy(paymentSubmitting = true, paymentError = null) }
            try {
                val orderInfo = FirebaseGuestRepository.createRazorpayOrder(
                    room = checkout.room,
                    roomQuantity = checkout.roomQuantity,
                    checkInDate = checkout.checkInDate,
                    checkOutDate = checkout.checkOutDate,
                    adults = search.adults,
                    children = search.children,
                    chargePercent = if (chargePercent == 20) 20 else 100
                )

                val effectiveKeyId = orderInfo?.keyId?.takeIf { it.isNotBlank() } ?: defaultKeyId.trim()
                if (effectiveKeyId.isBlank()) {
                    localModals.update {
                        it.copy(paymentSubmitting = false, paymentError = "Razorpay Key ID is not configured.")
                    }
                    return@launch
                }

                val prefill = JSONObject().apply {
                    val digitsPhone = checkout.guestPhone.filter { it.isDigit() }
                    if (digitsPhone.length >= 10) {
                        put("contact", digitsPhone.takeLast(10))
                    }
                    if (state.userProfile.email.isNotBlank()) {
                        put("email", state.userProfile.email)
                    }
                }

                val targetHotelId = checkout.room.hotelId.ifBlank { state.hotelId }
                val targetHotelName = checkout.room.hotelName.ifBlank { state.businessDetails.hotelName }.ifBlank { "Stay Desk" }
                val notes = JSONObject().apply {
                    put("hotelId", targetHotelId)
                    put("roomType", checkout.room.roomType)
                    put("guestName", checkout.guestName)
                    put("paymentMode", paymentModeLabel)
                }

                val options = JSONObject().apply {
                    put("name", targetHotelName)
                    val desc = if (chargePercent == 20) {
                        "20% Advance · ${checkout.room.roomType}"
                    } else {
                        "Booking · ${checkout.room.roomType}"
                    }
                    put("description", desc)
                    put("currency", orderInfo?.currency ?: "INR")
                    put("amount", orderInfo?.amountPaise ?: fallbackAmountPaise)
                    if (orderInfo != null && orderInfo.orderId.isNotBlank()) {
                        put("order_id", orderInfo.orderId)
                    }
                    put("prefill", prefill)
                    put("notes", notes)
                    put("theme", JSONObject().apply { put("color", "#1B2A4A") })
                }

                localModals.update { it.copy(paymentSubmitting = false, paymentError = null) }
                onOpenCheckout(effectiveKeyId, options)
            } catch (e: Exception) {
                localModals.update {
                    it.copy(
                        paymentSubmitting = false,
                        paymentError = "Unable to start Razorpay checkout: ${e.message ?: "Please try again."}"
                    )
                }
            }
        }
    }

    fun onRazorpayPaymentSuccess(paymentId: String, orderId: String, signature: String) {
        if (localModals.value.pendingCheckout == null) return
        completeBookingWithPayment(
            paymentMode = activeRazorpayMode,
            paidAmount = activeRazorpayAmount,
            transactionRef = paymentId,
            razorpayOrderId = orderId,
            razorpaySignature = signature
        )
    }

    fun onRazorpayPaymentError(code: Int, response: String?) {
        val message = when (code) {
            com.razorpay.Checkout.PAYMENT_CANCELED ->
                "Payment was cancelled. You can retry with Razorpay or choose Pay at Property."
            com.razorpay.Checkout.NETWORK_ERROR ->
                "Network error during Razorpay payment. Please check your connection and try again."
            else -> {
                val parsedDesc = runCatching {
                    val obj = JSONObject(response.orEmpty())
                    obj.optJSONObject("error")?.optString("description")
                        ?.takeIf { it.isNotBlank() }
                }.getOrNull()
                parsedDesc ?: "Razorpay payment failed (code $code). Please try again or choose Pay at Property."
            }
        }
        localModals.update { it.copy(paymentSubmitting = false, paymentError = message) }
    }

    fun completeBookingWithPayment(
        paymentMode: String,
        paidAmount: Double,
        transactionRef: String = "",
        razorpayOrderId: String = "",
        razorpaySignature: String = ""
    ) {
        val checkout = localModals.value.pendingCheckout ?: return
        val search = localSearch.value

        if (!isUserSignedIn()) {
            localModals.update {
                it.copy(
                    pendingCheckout = null,
                    paymentSubmitting = false,
                    paymentError = null,
                    pendingBookingRoom = checkout.room,
                    showAuthDialog = true,
                    isSignUpMode = false,
                    authPrompt = "Please log in to complete your booking.",
                    authError = null
                )
            }
            return
        }

        viewModelScope.launch {
            localModals.update { it.copy(paymentSubmitting = true, paymentError = null) }
            try {
                val confirmation = FirebaseGuestRepository.createBooking(
                    room = checkout.room,
                    roomQuantity = checkout.roomQuantity,
                    checkInDate = checkout.checkInDate,
                    checkOutDate = checkout.checkOutDate,
                    adults = search.adults,
                    children = search.children,
                    guestName = checkout.guestName,
                    guestPhone = checkout.guestPhone,
                    travellingForWork = search.travellingForWork,
                    travellingWithPets = search.travellingWithPets,
                    paymentMode = paymentMode,
                    advancePaid = paidAmount,
                    paymentReference = transactionRef,
                    razorpayOrderId = razorpayOrderId,
                    razorpaySignature = razorpaySignature
                )
                localModals.update {
                    it.copy(
                        pendingCheckout = null,
                        paymentSubmitting = false,
                        paymentError = null,
                        bookingConfirmation = confirmation
                    )
                }
                if (search.availabilitySearchActive && search.checkInDate != null && search.checkOutDate != null) {
                    runAvailabilitySearch(
                        search.checkInDate,
                        search.checkOutDate,
                        search.adults,
                        search.children,
                        search.requestedRooms
                    )
                }
            } catch (e: Exception) {
                localModals.update {
                    it.copy(
                        paymentSubmitting = false,
                        paymentError = "Booking failed: ${e.message ?: "Please try again."}"
                    )
                }
            }
        }
    }

    fun dismissBookingConfirmation() {
        localModals.update { it.copy(bookingConfirmation = null) }
    }

    // --- My Reservations Flow ---

    fun openMyBookings() {
        if (!isUserSignedIn()) {
            localModals.update {
                it.copy(
                    pendingBookingRoom = null,
                    pendingShowMyBookings = true,
                    showAuthDialog = true,
                    isSignUpMode = false,
                    authPrompt = "Please log in to view your reservations.",
                    authError = null
                )
            }
            return
        }
        localModals.update { it.copy(showMyBookings = true) }
    }

    fun closeMyBookings() {
        localModals.update { it.copy(showMyBookings = false) }
    }

    // --- Guest Auth Flow ---

    private fun isUserSignedIn(): Boolean {
        val profile = uiState.value.userProfile
        return FirebaseGuestRepository.isUserSignedIn() ||
            (!profile.isAnonymous && profile.uid.isNotBlank())
    }

    fun openAuthDialog(signUp: Boolean = false, prompt: String? = null) {
        localModals.update {
            it.copy(
                showAuthDialog = true,
                isSignUpMode = signUp,
                authPrompt = prompt,
                authError = null
            )
        }
    }

    fun toggleAuthMode(signUp: Boolean) {
        localModals.update { it.copy(isSignUpMode = signUp, authError = null) }
    }

    fun closeAuthDialog() {
        localModals.update {
            it.copy(
                showAuthDialog = false,
                authError = null,
                authPrompt = null,
                authBusy = false,
                pendingBookingRoom = null,
                pendingShowMyBookings = false
            )
        }
    }

    private fun handleAuthSuccess() {
        val pendingRoom = localModals.value.pendingBookingRoom
        val openReservations = localModals.value.pendingShowMyBookings
        localModals.update {
            it.copy(
                showAuthDialog = false,
                authBusy = false,
                authError = null,
                authPrompt = null,
                pendingBookingRoom = null,
                pendingShowMyBookings = false,
                showMyBookings = if (pendingRoom == null && openReservations) true else it.showMyBookings
            )
        }
        if (pendingRoom != null) {
            openBookingForm(pendingRoom)
        }
    }

    fun signInWithEmail(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            localModals.update { it.copy(authError = "Enter your email and password.") }
            return
        }
        viewModelScope.launch {
            localModals.update { it.copy(authBusy = true, authError = null) }
            try {
                FirebaseGuestRepository.signInWithEmail(email, password)
                handleAuthSuccess()
            } catch (e: Exception) {
                localModals.update {
                    it.copy(authBusy = false, authError = e.message ?: "Unable to sign in.")
                }
            }
        }
    }

    fun createEmailAccount(fullName: String, email: String, password: String) {
        if (fullName.isBlank() || email.isBlank() || password.length < 6) {
            localModals.update {
                it.copy(authError = "Enter your full name, valid email, and password (min 6 characters).")
            }
            return
        }
        viewModelScope.launch {
            localModals.update { it.copy(authBusy = true, authError = null) }
            try {
                FirebaseGuestRepository.createEmailAccount(fullName, email, password)
                handleAuthSuccess()
            } catch (e: Exception) {
                localModals.update {
                    it.copy(authBusy = false, authError = e.message ?: "Unable to create account.")
                }
            }
        }
    }

    fun signInWithGoogleToken(idToken: String) {
        viewModelScope.launch {
            localModals.update { it.copy(authBusy = true, authError = null) }
            try {
                FirebaseGuestRepository.signInWithGoogleIdToken(idToken)
                handleAuthSuccess()
            } catch (e: Exception) {
                localModals.update {
                    it.copy(authBusy = false, authError = e.message ?: "Google sign-in failed.")
                }
            }
        }
    }

    fun signInWithGoogleFallback(activity: Activity) {
        viewModelScope.launch {
            localModals.update { it.copy(authBusy = true, authError = null) }
            try {
                FirebaseGuestRepository.signInWithGoogleOAuthFallback(activity)
                handleAuthSuccess()
            } catch (e: Exception) {
                val raw = e.message.orEmpty()
                val friendly = if (raw.contains("INVALID_APP_ID", ignoreCase = true)) {
                    "Google sign-in requires registering com.staydesk.user (with SHA-1) in Firebase Console and adding google-services.json."
                } else {
                    raw.ifBlank { "Google sign-in failed. Please try email login." }
                }
                localModals.update {
                    it.copy(
                        authBusy = false,
                        authError = friendly
                    )
                }
            }
        }
    }

    fun setAuthError(message: String) {
        localModals.update { it.copy(authBusy = false, authError = message) }
    }

    fun signOut() {
        viewModelScope.launch {
            try {
                FirebaseGuestRepository.signOut()
                localModals.update {
                    it.copy(
                        bookingRoom = null,
                        pendingCheckout = null,
                        paymentSubmitting = false,
                        paymentError = null,
                        showMyBookings = false,
                        pendingBookingRoom = null,
                        pendingShowMyBookings = false
                    )
                }
            } catch (e: Exception) {
                localModals.update {
                    it.copy(showAuthDialog = true, authError = "Unable to sign out: ${e.message}")
                }
            }
        }
    }

    private data class RepoMeta(
        val hotelId: String,
        val connectionStatus: ConnectionStatus,
        val dataReady: Boolean,
        val lastSyncError: String?,
        val profile: UserProfile
    )

    private data class RepoExtra(
        val localBookings: List<GuestBookingRecord>,
        val calendarDates: Map<String, DateCalendarRate>,
        val propertyAmenities: Map<String, PropertyAmenityConfig>,
        val hotelBundles: Map<String, HotelBundle>
    )

    private data class RepoData(
        val details: BusinessDetails,
        val rooms: List<RoomCategory>,
        val photos: List<PropertyPhoto>,
        val liveBookings: List<GuestBookingRecord>,
        val localBookings: List<GuestBookingRecord>,
        val calendarDates: Map<String, DateCalendarRate>,
        val propertyAmenities: Map<String, PropertyAmenityConfig>,
        val hotelBundles: Map<String, HotelBundle>
    )
}

internal fun mergeUserBookings(
    userProfile: UserProfile,
    liveBookings: List<GuestBookingRecord>,
    localBookings: List<GuestBookingRecord>
): List<GuestBookingRecord> {
    if (userProfile.isAnonymous || userProfile.uid.isBlank()) {
        return emptyList()
    }
    val uid = userProfile.uid
    val liveByNumber = liveBookings.associateBy { it.bookingNumber }
    val userLocal = localBookings.filter { it.guestUid == uid }
    val userLive = liveBookings.filter { it.guestUid == uid }
    return (userLocal.map { local ->
        liveByNumber[local.bookingNumber] ?: local
    } + userLive.filter { live ->
        userLocal.none { it.bookingNumber == live.bookingNumber }
    }).sortedByDescending { it.timestamp }
}

internal fun mergeLiveRoomData(
    baseRooms: List<RoomCategory>,
    liveRooms: List<RoomCategory>
): List<RoomCategory> {
    if (liveRooms.isEmpty()) return baseRooms
    return baseRooms.map { room ->
        val sameHotelCandidates = if (room.hotelId.isNotBlank()) {
            liveRooms.filter { it.hotelId.equals(room.hotelId, ignoreCase = true) }
        } else {
            liveRooms
        }
        val live = sameHotelCandidates.firstOrNull { candidate ->
            (room.roomCategoryId.isNotBlank() && candidate.roomCategoryId.equals(room.roomCategoryId, ignoreCase = true)) ||
                (room.roomNumber.isNotBlank() && candidate.roomNumber.equals(room.roomNumber, ignoreCase = true)) ||
                (room.roomType.isNotBlank() && candidate.roomType.equals(room.roomType, ignoreCase = true))
        } ?: return@map room
        room.copy(
            roomType = live.roomType.ifBlank { room.roomType },
            basePrice = live.basePrice ?: room.basePrice,
            isAvailable = live.isAvailable,
            totalUnits = live.totalUnits,
            imageUrl = live.imageUrl.ifBlank { room.imageUrl },
            amenities = if (live.amenities.values.any { it }) live.amenities else room.amenities,
            hotelId = live.hotelId.ifBlank { room.hotelId },
            hotelName = live.hotelName.ifBlank { room.hotelName },
            hotelAddress = live.hotelAddress.ifBlank { room.hotelAddress },
            hotelIsOpen = live.hotelIsOpen,
            hotelPhotos = live.hotelPhotos.ifEmpty { room.hotelPhotos }
        )
    }
}

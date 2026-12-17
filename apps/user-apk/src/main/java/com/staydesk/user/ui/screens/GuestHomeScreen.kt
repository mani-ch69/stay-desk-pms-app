package com.staydesk.user.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.staydesk.user.data.model.ConnectionStatus
import com.staydesk.user.data.model.PropertyAmenityConfig
import com.staydesk.user.data.model.PropertyPhoto
import com.staydesk.user.data.model.RoomAmenitiesCatalog
import com.staydesk.user.data.model.RoomCategory
import com.staydesk.user.data.utils.TaxAndAvailabilityUtils
import com.staydesk.user.ui.GuestUiState
import com.staydesk.user.ui.GuestViewModel
import com.staydesk.user.ui.components.BookingFormDialog
import com.staydesk.user.ui.components.BookingSuccessDialog
import com.staydesk.user.ui.components.DateRangePickerDialog
import com.staydesk.user.ui.components.GuestAuthDialog
import com.staydesk.user.ui.components.GuestOccupancyDialog
import com.staydesk.user.ui.components.GuestPaymentDialog
import com.staydesk.user.ui.components.MyBookingsDialog
import com.staydesk.user.ui.components.SwitchHotelDialog
import com.staydesk.user.ui.theme.BgWarmLight
import com.staydesk.user.ui.theme.BorderLight
import com.staydesk.user.ui.theme.BorderSoft
import com.staydesk.user.ui.theme.BrandNavy
import com.staydesk.user.ui.theme.ErrorRed
import com.staydesk.user.ui.theme.FooterDark
import com.staydesk.user.ui.theme.FooterInputBg
import com.staydesk.user.ui.theme.FooterText
import com.staydesk.user.ui.theme.FullyBookedRed
import com.staydesk.user.ui.theme.GoldPrimary
import com.staydesk.user.ui.theme.SerifFamily
import com.staydesk.user.ui.theme.SlateMuted
import com.staydesk.user.ui.theme.SuccessGreen
import com.staydesk.user.ui.theme.SurfaceWhite
import com.staydesk.user.ui.theme.TextDark
import com.staydesk.user.ui.theme.TextLight
import com.staydesk.user.ui.theme.TextMedium
import com.staydesk.user.ui.theme.WarningAmber
import org.json.JSONObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

private val summaryDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)

private data class TestimonialItem(
    val quote: String,
    val name: String,
    val avatarUrl: String
)

private val defaultTestimonials = listOf(
    TestimonialItem(
        quote = "\"Excellent stay! The staff was very cooperative and the location is perfect.\"",
        name = "Rahul Sharma",
        avatarUrl = "https://i.pravatar.cc/100?img=11"
    ),
    TestimonialItem(
        quote = "\"Beautiful Ganga view and very comfortable rooms. Highly recommended!\"",
        name = "Priya Verma",
        avatarUrl = "https://i.pravatar.cc/100?img=22"
    ),
    TestimonialItem(
        quote = "\"Clean rooms, great service and delicious food. Will visit again.\"",
        name = "Amit Kumar",
        avatarUrl = "https://i.pravatar.cc/100?img=33"
    )
)

@Composable
fun GuestHomeScreen(
    state: GuestUiState,
    viewModel: GuestViewModel,
    onRequestGoogleSignIn: () -> Unit,
    onOpenRazorpay: (keyId: String, options: JSONObject) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var showDatePicker by remember { mutableStateOf(false) }
    var showOccupancyDialog by remember { mutableStateOf(false) }
    var showProfileMenu by remember { mutableStateOf(false) }
    var showSwitchHotel by remember { mutableStateOf(false) }
    var activeNavTab by remember { mutableIntStateOf(0) }

    val scrollToIndex: (Int, Int) -> Unit = { tabIdx, itemIdx ->
        activeNavTab = tabIdx
        coroutineScope.launch {
            listState.animateScrollToItem(itemIdx)
        }
    }

    // Dialogs
    if (showDatePicker) {
        DateRangePickerDialog(
            initialCheckIn = state.checkInDate,
            initialCheckOut = state.checkOutDate,
            onDatesSelected = { ci, co -> viewModel.selectDates(ci, co) },
            onDismiss = { showDatePicker = false }
        )
    }

    if (showOccupancyDialog) {
        GuestOccupancyDialog(
            adults = state.adults,
            children = state.children,
            rooms = state.requestedRooms,
            travellingForWork = state.travellingForWork,
            travellingWithPets = state.travellingWithPets,
            onAdjustAdults = { delta -> viewModel.adjustOccupancy(adultsDelta = delta) },
            onAdjustChildren = { delta -> viewModel.adjustOccupancy(childrenDelta = delta) },
            onAdjustRooms = { delta -> viewModel.adjustOccupancy(roomsDelta = delta) },
            onWorkToggle = viewModel::setTravellingForWork,
            onPetsToggle = viewModel::setTravellingWithPets,
            onDismiss = { showOccupancyDialog = false }
        )
    }

    state.bookingRoom?.let { room ->
        val estimate = viewModel.computeBookingEstimate(
            room = room,
            quantity = state.bookingRoomQuantity,
            checkIn = state.bookingCheckIn,
            checkOut = state.bookingCheckOut
        )
        val defaultGuestName = if (!state.userProfile.isAnonymous) state.userProfile.displayName else ""
        BookingFormDialog(
            room = room,
            roomQuantity = state.bookingRoomQuantity,
            checkInDate = state.bookingCheckIn,
            checkOutDate = state.bookingCheckOut,
            estimateResult = estimate,
            defaultName = defaultGuestName,
            isSubmitting = state.bookingSubmitting,
            errorMessage = state.bookingError,
            onDatesChange = viewModel::updateBookingDates,
            onConfirm = { name, phone -> viewModel.submitBooking(name, phone) },
            onDismiss = viewModel::closeBookingModal
        )
    }

    state.pendingCheckout?.let { checkout ->
        val razorpayKeyId = context.getString(com.staydesk.user.R.string.razorpay_key_id)
        GuestPaymentDialog(
            checkout = checkout,
            hotelName = checkout.room.hotelName.ifBlank { state.businessDetails.hotelName },
            isSubmitting = state.paymentSubmitting,
            errorMessage = state.paymentError,
            onPayWithRazorpay = { chargePercent, modeLabel ->
                viewModel.startRazorpayPayment(
                    chargePercent = chargePercent,
                    paymentModeLabel = modeLabel,
                    defaultKeyId = razorpayKeyId,
                    onOpenCheckout = onOpenRazorpay
                )
            },
            onClearError = { viewModel.setPaymentError(null) },
            onBack = viewModel::backToBookingDetailsFromPayment,
            onDismiss = viewModel::closePaymentPage
        )
    }

    state.bookingConfirmation?.let { confirmation ->
        BookingSuccessDialog(
            confirmation = confirmation,
            hotelName = confirmation.hotelName.ifBlank { state.businessDetails.hotelName },
            onDismiss = viewModel::dismissBookingConfirmation
        )
    }

    if (state.showAuthDialog) {
        GuestAuthDialog(
            isSignUpMode = state.isSignUpMode,
            isBusy = state.authBusy,
            errorMessage = state.authError,
            promptMessage = state.authPrompt,
            onToggleMode = viewModel::toggleAuthMode,
            onEmailLogin = viewModel::signInWithEmail,
            onEmailSignUp = viewModel::createEmailAccount,
            onGoogleSignIn = onRequestGoogleSignIn,
            onDismiss = viewModel::closeAuthDialog
        )
    }

    if (state.showMyBookings) {
        MyBookingsDialog(
            bookings = state.myBookings,
            onDismiss = viewModel::closeMyBookings
        )
    }

    if (showSwitchHotel) {
        SwitchHotelDialog(
            currentHotelId = state.hotelId,
            onSwitch = viewModel::switchHotel,
            onDismiss = { showSwitchHotel = false }
        )
    }

    val roomsSectionIndex = 2 // Hero+Avail=0, RoomsHeader=1
    val amenitiesSectionIndex = 2 + state.displayedRooms.size.coerceAtLeast(1)
    val offerSectionIndex = amenitiesSectionIndex + 1
    val reviewsSectionIndex = offerSectionIndex + 1
    val footerSectionIndex = reviewsSectionIndex + 1

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWarmLight)
            .statusBarsPadding()
    ) {
        // --- FIXED NAVBAR (Matching .navbar in user-html) ---
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = SurfaceWhite,
            shadowElevation = 4.dp
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Brand Logo & Name
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showSwitchHotel = true },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Apartment,
                            contentDescription = null,
                            tint = BrandNavy,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = state.businessDetails.hotelName.ifBlank { "Stay Desk" },
                                color = BrandNavy,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Powered by Stay Desk",
                                    color = Color(0xFF7B8494),
                                    fontSize = 10.sp
                                )
                                Spacer(Modifier.width(6.dp))
                                SyncBadge(
                                    status = state.connectionStatus,
                                    isPropertyOpen = state.businessDetails.isPropertyOpen
                                )
                            }
                        }
                    }

                    // Right Actions: Refresh + Account Avatar
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { viewModel.refreshNow() },
                            enabled = !state.isRefreshing
                        ) {
                            if (state.isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = GoldPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Sync now",
                                    tint = SlateMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Box {
                            val isSignedIn = !state.userProfile.isAnonymous
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, Color(0xFFE1E5EC), CircleShape)
                                    .clickable {
                                        if (!isSignedIn) {
                                            showProfileMenu = true
                                        } else {
                                            showProfileMenu = !showProfileMenu
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isSignedIn && state.userProfile.photoUrl.isNotBlank() -> {
                                        AsyncImage(
                                            model = state.userProfile.photoUrl,
                                            contentDescription = "Profile photo",
                                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                    isSignedIn && state.userProfile.initials.isNotBlank() -> {
                                        Text(
                                            text = state.userProfile.initials,
                                            color = BrandNavy,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                    else -> {
                                        Icon(
                                            imageVector = Icons.Default.PersonOutline,
                                            contentDescription = "Login or profile",
                                            tint = BrandNavy,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }

                            DropdownMenu(
                                expanded = showProfileMenu,
                                onDismissRequest = { showProfileMenu = false },
                                modifier = Modifier.background(SurfaceWhite)
                            ) {
                                if (!state.userProfile.isAnonymous) {
                                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                        Text(
                                            text = state.userProfile.displayName.ifBlank { "Guest" },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = TextDark
                                        )
                                        if (state.userProfile.email.isNotBlank()) {
                                            Text(
                                                text = state.userProfile.email,
                                                fontSize = 12.sp,
                                                color = TextLight
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = BorderLight)
                                } else {
                                    DropdownMenuItem(
                                        text = { Text("Sign in / Create account", fontWeight = FontWeight.SemiBold, color = BrandNavy) },
                                        onClick = {
                                            showProfileMenu = false
                                            viewModel.openAuthDialog(signUp = false)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (isSignedIn) "My Reservations (${state.myBookings.size})"
                                            else "My Reservations"
                                        )
                                    },
                                    onClick = {
                                        showProfileMenu = false
                                        viewModel.openMyBookings()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Property ID: ${state.hotelId}") },
                                    onClick = {
                                        showProfileMenu = false
                                        showSwitchHotel = true
                                    }
                                )
                                if (!state.userProfile.isAnonymous) {
                                    HorizontalDivider(color = BorderLight)
                                    DropdownMenuItem(
                                        text = { Text("Sign out", color = ErrorRed, fontWeight = FontWeight.SemiBold) },
                                        onClick = {
                                            showProfileMenu = false
                                            viewModel.signOut()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Navigation Strip (Home, Rooms, Amenities, Offers, Reviews, Contact)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    val navItems = listOf(
                        "Home" to 0,
                        "Rooms" to 1,
                        "Amenities" to amenitiesSectionIndex,
                        "Offers" to offerSectionIndex,
                        "Reviews" to reviewsSectionIndex,
                        "Contact" to footerSectionIndex
                    )
                    navItems.forEachIndexed { idx, (label, targetIdx) ->
                        val isActive = activeNavTab == idx
                        Column(
                            modifier = Modifier
                                .clickable { scrollToIndex(idx, targetIdx) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (isActive) GoldPrimary else TextDark
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(26.dp)
                                    .height(2.dp)
                                    .background(if (isActive) GoldPrimary else Color.Transparent)
                            )
                        }
                    }
                }
                if (!state.businessDetails.isPropertyOpen) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = ErrorRed
                    ) {
                        Text(
                            text = "Property Temporarily Closed • Online bookings are currently paused.",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // --- MAIN SCROLLABLE CONTENT ---
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
        ) {
            // 0: HERO + FLOATING AVAILABILITY BAR
            item {
                HeroAndAvailabilitySection(
                    state = state,
                    onOpenDates = { showDatePicker = true },
                    onOpenOccupancy = { showOccupancyDialog = true },
                    onCheckAvailability = {
                        viewModel.checkAvailability(
                            onResultsReady = {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(1)
                                }
                            }
                        )
                    }
                )
            }

            // 1: ROOMS SECTION HEADER
            item {
                SectionHeaderWithGoldLine(
                    title = "Our Rooms",
                    modifier = Modifier.padding(top = 36.dp, bottom = 24.dp)
                )
            }

            // 2..N: ROOMS LIST / EMPTY / LOADING STATE
            if (!state.dataReady && state.displayedRooms.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = GoldPrimary)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = state.lastSyncError ?: "Searching for best rooms...",
                                color = if (state.lastSyncError != null) ErrorRed else TextMedium,
                                textAlign = TextAlign.Center,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            } else if (state.displayedRooms.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (state.availabilityLoading) "Checking room availability..." else "No rooms available right now.",
                            fontFamily = SerifFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = TextMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Please check back shortly or contact our desk directly.",
                            color = TextLight,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(
                    items = state.displayedRooms,
                    key = { "${it.hotelId}::${it.roomCategoryId.ifBlank { it.roomNumber }}::${it.roomType}" }
                ) { room ->
                    val hotelBundle = state.hotelBundles[room.hotelId]
                    val cardPhotos = room.hotelPhotos
                        .ifEmpty { hotelBundle?.photos ?: emptyList() }
                        .ifEmpty { state.propertyPhotos }
                    val cardHotelAmenities = hotelBundle?.businessDetails?.roomAmenities
                        ?: state.businessDetails.roomAmenities
                    val cardPropertyAmenities = hotelBundle?.propertyAmenities
                        ?: state.propertyAmenities
                    val cardPropertyOpen = room.hotelIsOpen &&
                        (hotelBundle?.businessDetails?.isPropertyOpen ?: state.businessDetails.isPropertyOpen)
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        RoomCard(
                            room = room,
                            requestedUnits = state.requestedRooms,
                            isPropertyOpen = cardPropertyOpen,
                            propertyPhotos = cardPhotos,
                            hotelAmenities = cardHotelAmenities,
                            propertyAmenities = cardPropertyAmenities,
                            onActionClick = {
                                if (!cardPropertyOpen) return@RoomCard
                                if (!room.availabilityChecked) {
                                    if (state.checkInDate == null || state.checkOutDate == null) {
                                        showDatePicker = true
                                    } else {
                                        viewModel.checkAvailability()
                                    }
                                } else {
                                    viewModel.openBookingModal(room)
                                }
                            }
                        )
                    }
                }
            }

            // AMENITIES SECTION
            item {
                AmenitiesSection(
                    savedAmenities = state.businessDetails.roomAmenities,
                    propertyAmenities = state.propertyAmenities
                )
            }

            // OFFER BANNER
            item {
                OfferBannerSection(
                    onBookNowClick = { scrollToIndex(1, 1) }
                )
            }

            // TESTIMONIALS SECTION
            item {
                TestimonialsSection()
            }

            // FOOTER SECTION
            item {
                FooterSection(
                    state = state,
                    onQuickLinkClick = { tabIdx, target -> scrollToIndex(tabIdx, target) },
                    onNewsletterSubscribe = { email ->
                        Toast.makeText(
                            context,
                            if (email.isNotBlank()) "Subscribed $email to updates!" else "Enter your email address.",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    roomsIndex = 1,
                    amenitiesIndex = amenitiesSectionIndex,
                    offerIndex = offerSectionIndex
                )
            }
        }
    }
}

@Composable
private fun SyncBadge(status: ConnectionStatus, isPropertyOpen: Boolean) {
    val (color, label) = when {
        status == ConnectionStatus.CONNECTING -> WarningAmber to "Connecting"
        status == ConnectionStatus.ERROR -> ErrorRed to "Offline"
        !isPropertyOpen -> ErrorRed to "Closed"
        else -> SuccessGreen to "Live"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.width(4.dp))
        Text(text = label, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HeroAndAvailabilitySection(
    state: GuestUiState,
    onOpenDates: () -> Unit,
    onOpenOccupancy: () -> Unit,
    onCheckAvailability: () -> Unit
) {
    val hotelName = state.businessDetails.hotelName.ifBlank { "Stay Desk" }
    val heroPhotoUrl = state.propertyPhotos.firstOrNull()?.url
        ?: "https://stay-desk-admin.onrender.com/assets/Varanasi87.jpg"

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2C221E), Color(0xFF4A3728), Color(0xFF1F1A17))
                    )
                )
        ) {
            AsyncImage(
                model = heroPhotoUrl,
                contentDescription = hotelName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Dark overlay rgba(0,0,0,0.42)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(modifier = Modifier.width(26.dp).height(1.dp).background(Color.White.copy(alpha = 0.85f)))
                    Text(
                        text = "  WELCOME TO ${hotelName.uppercase(Locale.ROOT)}  ",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        letterSpacing = 2.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(modifier = Modifier.width(26.dp).height(1.dp).background(Color.White.copy(alpha = 0.85f)))
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = state.businessDetails.hotelType.ifBlank { "Home Stay" },
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 40.sp,
                    color = Color.White.copy(alpha = 0.88f),
                    textAlign = TextAlign.Center
                )
            }
        }

        // Overlapping Floating Availability Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .offset(y = (-36).dp),
            shape = RoundedCornerShape(8.dp),
            color = SurfaceWhite,
            shadowElevation = 10.dp
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                // Dates Trigger
                val dateSummary = when {
                    state.checkInDate != null && state.checkOutDate != null ->
                        "${state.checkInDate.format(summaryDateFormatter)} — ${state.checkOutDate.format(summaryDateFormatter)}"
                    state.checkInDate != null ->
                        "${state.checkInDate.format(summaryDateFormatter)} — Check-out date"
                    else -> "Check-in date — Check-out date"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDates() }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarToday,
                        contentDescription = null,
                        tint = SlateMuted,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Select dates", color = SlateMuted, fontSize = 11.sp)
                        Text(
                            text = dateSummary,
                            color = TextDark,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color(0xFFEEEEEE))

                // Occupancy Trigger
                val childLabel = if (state.children == 1) "child" else "children"
                val adultLabel = if (state.adults == 1) "adult" else "adults"
                val roomLabel = if (state.requestedRooms == 1) "room" else "rooms"
                val occupancySummary = "${state.adults} $adultLabel · ${state.children} $childLabel · ${state.requestedRooms} $roomLabel"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenOccupancy() }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.PersonOutline,
                        contentDescription = null,
                        tint = SlateMuted,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Select occupancy", color = SlateMuted, fontSize = 11.sp)
                        Text(
                            text = occupancySummary,
                            color = TextDark,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = Color(0xFF4B5563),
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(Modifier.height(14.dp))

                Button(
                    onClick = onCheckAvailability,
                    enabled = state.businessDetails.isPropertyOpen && !state.availabilityLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.businessDetails.isPropertyOpen) GoldPrimary else ErrorRed,
                        disabledContainerColor = if (state.businessDetails.isPropertyOpen) GoldPrimary.copy(alpha = 0.65f) else ErrorRed.copy(alpha = 0.7f)
                    )
                ) {
                    Text(
                        text = when {
                            !state.businessDetails.isPropertyOpen -> "Property Closed"
                            state.availabilityLoading -> "Checking..."
                            else -> "Check Availability"
                        },
                        color = SurfaceWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        if (state.availabilityMessage.isNotBlank()) {
            val msgColor = when (state.availabilityMessageType) {
                "error" -> ErrorRed
                "success" -> SuccessGreen
                else -> TextDark
            }
            Text(
                text = state.availabilityMessage,
                color = msgColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = (-20).dp)
                    .padding(horizontal = 24.dp)
            )
        }
    }
}

@Composable
private fun SectionHeaderWithGoldLine(
    title: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            fontFamily = SerifFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            color = TextDark,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(2.dp)
                .background(GoldPrimary)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun RoomCard(
    room: RoomCategory,
    requestedUnits: Int,
    isPropertyOpen: Boolean,
    propertyPhotos: List<PropertyPhoto>,
    hotelAmenities: Map<String, Boolean>,
    propertyAmenities: Map<String, PropertyAmenityConfig>,
    onActionClick: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val photos = remember(propertyPhotos, room.imageUrl, room.roomType) {
        if (room.imageUrl.isNotBlank() && room.imageUrl.startsWith("https://")) {
            val rest = propertyPhotos.filterNot { it.url == room.imageUrl }
            listOf(PropertyPhoto(url = room.imageUrl, name = room.roomType)) + rest
        } else if (propertyPhotos.isNotEmpty()) {
            propertyPhotos
        } else {
            listOf(
                PropertyPhoto(
                    url = "https://images.unsplash.com/photo-1611892440504-42a792e24d32?q=80&w=800",
                    name = room.roomType
                )
            )
        }
    }

    val pagerState = rememberPagerState(pageCount = { photos.size })
    LaunchedEffect(photos.size) {
        if (photos.size > 1) {
            while (true) {
                delay(4500L)
                val next = (pagerState.currentPage + 1) % photos.size
                pagerState.animateScrollToPage(next)
            }
        }
    }

    val price = room.basePrice
    val hasPrice = price != null && price >= 0.0
    val searchActive = room.availabilityChecked
    val availableUnits = room.availableUnits.coerceAtLeast(0)
    val isAvailable = isPropertyOpen && room.isAvailable && (!searchActive || availableUnits > 0)
    val canFitGuests = !searchActive || room.canFitGuests
    val canBook = isPropertyOpen && hasPrice && searchActive && isAvailable && canFitGuests
    val roomsToReserve = minOf(requestedUnits, availableUnits.coerceAtLeast(1))

    val reserveLabel = when {
        !isPropertyOpen -> "Closed"
        !hasPrice -> "Contact for pricing"
        !searchActive -> "Check Availability"
        !isAvailable -> "Unavailable"
        !canFitGuests -> "Not enough capacity"
        roomsToReserve > 1 -> "Reserve $roomsToReserve rooms"
        else -> "Reserve Now"
    }

    val enabledAmenities = RoomAmenitiesCatalog.resolveRoomAmenities(
        room = room,
        adminAmenities = propertyAmenities,
        fallbackBusinessAmenities = hotelAmenities
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = SurfaceWhite,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, BorderSoft)
    ) {
        Column {
            // Image Carousel
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    AsyncImage(
                        model = photos[page].url,
                        contentDescription = photos[page].name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFFE5E7EB))
                    )
                }

                if (photos.size > 1) {
                    // Prev / Next buttons
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 10.dp)
                            .size(32.dp)
                            .background(Color(0xFF0F172A).copy(alpha = 0.58f), CircleShape)
                            .clickable {
                                coroutineScope.launch {
                                    val prev = (pagerState.currentPage - 1 + photos.size) % photos.size
                                    pagerState.animateScrollToPage(prev)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.ChevronLeft, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp)
                            .size(32.dp)
                            .background(Color(0xFF0F172A).copy(alpha = 0.58f), CircleShape)
                            .clickable {
                                coroutineScope.launch {
                                    val next = (pagerState.currentPage + 1) % photos.size
                                    pagerState.animateScrollToPage(next)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.ChevronRight, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }

                    // Slide counter pill
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF0F172A).copy(alpha = 0.62f)
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${photos.size}",
                            color = Color.White,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (!isPropertyOpen || !isAvailable) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp),
                        shape = RoundedCornerShape(4.dp),
                        color = FullyBookedRed
                    ) {
                        Text(
                            text = if (!isPropertyOpen) "Property Closed" else "Fully Booked",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Room Info Body
            Column(modifier = Modifier.padding(20.dp)) {
                if (room.hotelName.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = BgWarmLight,
                            border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "🏨 ${room.hotelName}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = BrandNavy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        if (room.hotelAddress.isNotBlank()) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = room.hotelAddress,
                                fontSize = 11.sp,
                                color = TextLight,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = room.roomType,
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = TextDark
                )

                Spacer(Modifier.height(10.dp))

                // Room Stats
                val adultsCount = room.maxAdults ?: room.maxGuests
                val childrenText = if ((room.maxChildren ?: 0) > 0) ", ${room.maxChildren} children" else ""
                val sizeText = room.roomSize?.let { "$it sq. ft." } ?: "250 sq. ft."

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("👤 $adultsCount Adults$childrenText", fontSize = 12.sp, color = Color(0xFF666666))
                    Text("🛏️ ${room.bedType}", fontSize = 12.sp, color = Color(0xFF666666), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("📏 $sizeText", fontSize = 12.sp, color = Color(0xFF666666))
                }

                Spacer(Modifier.height(12.dp))

                // Room Amenity Icons
                if (enabledAmenities.isEmpty()) {
                    Text("Amenities not listed", fontSize = 12.sp, color = TextLight)
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        enabledAmenities.forEach { amenity ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BgWarmLight,
                                border = BorderStroke(1.dp, BorderSoft)
                            ) {
                                Text(
                                    text = "${amenity.icon} ${amenity.label}",
                                    fontSize = 11.sp,
                                    color = TextMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Availability Meta
                val availText = if (searchActive) {
                    "$availableUnits ${if (availableUnits == 1) "room" else "rooms"} available"
                } else {
                    "Check your dates to see availability."
                }
                val isLimited = searchActive && availableUnits < requestedUnits
                Text(
                    text = availText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isLimited) WarningAmber else TextMedium
                )

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = Color(0xFFEEEEEE))
                Spacer(Modifier.height(14.dp))

                // Price + Reserve Footer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasPrice && price != null) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = TaxAndAvailabilityUtils.formatInr(price),
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextDark
                            )
                            Text(
                                text = " / 12 PM–12 PM",
                                fontSize = 12.sp,
                                color = TextLight,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                    } else {
                        Text("Price on request", fontSize = 14.sp, color = TextMedium)
                    }

                    val buttonEnabled = isPropertyOpen && (if (!searchActive) hasPrice else canBook)
                    Button(
                        onClick = onActionClick,
                        enabled = buttonEnabled,
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            disabledContainerColor = GoldPrimary.copy(alpha = 0.55f)
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = reserveLabel,
                            color = SurfaceWhite,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AmenitiesSection(
    savedAmenities: Map<String, Boolean>,
    propertyAmenities: Map<String, PropertyAmenityConfig>
) {
    val enabled = RoomAmenitiesCatalog.resolvePropertyAmenities(
        adminAmenities = propertyAmenities,
        fallbackBusinessAmenities = savedAmenities
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 36.dp)
            .background(SurfaceWhite)
            .padding(horizontal = 20.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SectionHeaderWithGoldLine(title = "Our Amenities")
        Spacer(Modifier.height(32.dp))

        if (enabled.isEmpty()) {
            Text(
                text = "No property amenities have been added yet.",
                color = TextLight,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        } else {
            val rows = enabled.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        pair.forEach { amenity ->
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(text = amenity.icon, fontSize = 36.sp)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = amenity.label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextMedium,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfferBannerSection(onBookNowClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(280.dp)
            .background(Color(0xFF2B241E)),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = "https://images.unsplash.com/photo-1549412650-ef3bb783eead?auto=format&fit=crop&q=80&w=1200",
            contentDescription = "Special Summer Offer",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
        )
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Special Summer Offer",
                fontFamily = SerifFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Get up to 20% off on your stay",
                fontSize = 16.sp,
                color = Color.White.copy(alpha = 0.9f),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = onBookNowClick,
                shape = RoundedCornerShape(2.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary),
                contentPadding = PaddingValues(horizontal = 32.dp, vertical = 14.dp)
            ) {
                Text("Book Now", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun TestimonialsSection() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgWarmLight)
            .padding(horizontal = 16.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SectionHeaderWithGoldLine(title = "What Our Guests Say")
        Spacer(Modifier.height(32.dp))

        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            defaultTestimonials.forEach { item ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(4.dp),
                    color = SurfaceWhite,
                    shadowElevation = 4.dp
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(
                            text = "★★★★★",
                            color = GoldPrimary,
                            fontSize = 16.sp,
                            letterSpacing = 3.sp
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = item.quote,
                            fontStyle = FontStyle.Italic,
                            color = TextMedium,
                            fontSize = 14.sp,
                            lineHeight = 22.sp
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = item.avatarUrl,
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(BorderSoft)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = item.name,
                                fontWeight = FontWeight.Bold,
                                color = TextDark,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FooterSection(
    state: GuestUiState,
    onQuickLinkClick: (Int, Int) -> Unit,
    onNewsletterSubscribe: (String) -> Unit,
    roomsIndex: Int,
    amenitiesIndex: Int,
    offerIndex: Int
) {
    var newsletterEmail by remember { mutableStateOf("") }
    val details = state.businessDetails

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(FooterDark)
            .padding(horizontal = 24.dp, vertical = 48.dp)
    ) {
        // Brand Logo
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⚜️", fontSize = 26.sp, color = GoldPrimary)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = details.hotelName.ifBlank { "STAY DESK" }.uppercase(Locale.ROOT),
                    color = Color.White,
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "HOME STAY'S CHAIN",
                    color = GoldPrimary,
                    fontSize = 10.sp,
                    letterSpacing = 1.8.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = details.description.ifBlank {
                "A premium hotel in Varanasi offering comfort, luxury and spiritual experience."
            },
            color = FooterText,
            fontSize = 13.sp,
            lineHeight = 20.sp
        )

        Spacer(Modifier.height(28.dp))
        FooterHeading("Quick Links")
        Spacer(Modifier.height(10.dp))
        listOf(
            "Home" to (0 to 0),
            "Rooms" to (1 to roomsIndex),
            "Amenities" to (2 to amenitiesIndex),
            "Offers" to (3 to offerIndex)
        ).forEach { (label, target) ->
            Text(
                text = label,
                color = FooterText,
                fontSize = 14.sp,
                modifier = Modifier
                    .clickable { onQuickLinkClick(target.first, target.second) }
                    .padding(vertical = 5.dp)
            )
        }

        Spacer(Modifier.height(24.dp))
        FooterHeading("Contact Info")
        Spacer(Modifier.height(10.dp))
        Text("📞 ${details.phone.ifBlank { "+91 12345 67890" }}", color = FooterText, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Text("✉️ ${details.email.ifBlank { "info@staydesk.com" }}", color = FooterText, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        val fullAddress = listOf(details.address, details.city, details.state, details.pinCode)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")
            .ifBlank { "B-1/150, Assi Ghat Road, Varanasi, Uttar Pradesh 221005" }
        Text("📍 $fullAddress", color = FooterText, fontSize = 13.sp, lineHeight = 19.sp)

        Spacer(Modifier.height(28.dp))
        FooterHeading("Newsletter")
        Spacer(Modifier.height(8.dp))
        Text("Subscribe to get updates and exclusive offers.", color = FooterText, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newsletterEmail,
                onValueChange = { newsletterEmail = it },
                placeholder = { Text("Enter your email", color = Color(0xFF888888), fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = FooterInputBg,
                    unfocusedContainerColor = FooterInputBg,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = GoldPrimary,
                    unfocusedBorderColor = Color(0xFF333333)
                )
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    onNewsletterSubscribe(newsletterEmail.trim())
                    newsletterEmail = ""
                },
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary),
                modifier = Modifier.height(54.dp)
            ) {
                Text("Subscribe", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(36.dp))
        HorizontalDivider(color = Color(0xFF222222))
        Spacer(Modifier.height(20.dp))
        Text(
            text = "© 2026 Stay Desk Home Stay's Chain. All Rights Reserved.",
            color = Color(0xFF888888),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun FooterHeading(title: String) {
    Column {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Box(modifier = Modifier.width(40.dp).height(2.dp).background(GoldPrimary))
    }
}

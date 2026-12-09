package com.example.staydesk.ui.waiter

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.ui.settings.SettingsScreen
import com.example.staydesk.ui.settings.GeneralSettingsScreen
import com.example.staydesk.ui.settings.BusinessDetailsScreen
import com.example.staydesk.ui.settings.SecuritySettingsScreen
import com.example.staydesk.ui.settings.AppLockSettingsScreen
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import android.widget.Toast

@OptIn(androidx.camera.core.ExperimentalGetImage::class, ExperimentalMaterial3Api::class)
@Composable
fun AdminMenuScreen(
    staffName: String = "Admin Profile",
    staffIdLabel: String = "Admin ID",
    staffPhoto: String? = null,
    onProfileClick: () -> Unit = {},
    onLogoutClick: () -> Unit = {},
    viewModel: AdminMenuViewModel = viewModel()
) {
    val roomStatuses by viewModel.roomLiveStatuses.collectAsState(initial = emptyList())
    val bookings by viewModel.bookings.collectAsState()
    val liveRooms by com.example.staydesk.data.RoomRepository.rooms.collectAsState()
    val rooms = remember(roomStatuses, liveRooms) {
        if (liveRooms.isNotEmpty()) liveRooms else roomStatuses.map { it.room }
    }
    
    var selectedBottomTab by remember { mutableStateOf("home") }
    var moreTabSubScreen by remember { mutableStateOf("main") }
    var calendarViewType by remember { mutableStateOf(CalendarViewType.MONTH) }
    var backPressedTime by remember { mutableLongStateOf(0L) }
    val context = LocalContext.current
    val activity = context as? android.app.Activity

    BackHandler {
        if (selectedBottomTab == "settings" && moreTabSubScreen != "main") {
            moreTabSubScreen = when(moreTabSubScreen) {
                "general_settings", "security_settings", "inbox" -> "settings_details"
                "business_details" -> "general_settings"
                "app_lock" -> "security_settings"
                "pricing_guest", "hotel_rates_menu", "hotel_prop_messaging", "policies", "hotel_rooms_list", "hotel_property_detail" -> "main"
                else -> "main"
            }
        } else if (selectedBottomTab != "home") {
            selectedBottomTab = "home"
        } else {
            val currentTime = System.currentTimeMillis()
            if (currentTime - backPressedTime < 2000L) {
                activity?.finish()
            } else {
                backPressedTime = currentTime
                android.widget.Toast.makeText(context, "Press back again to exit", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    var showAddBookingDialog by remember { mutableStateOf(false) }
    var selectedBookingForEdit by remember { mutableStateOf<Booking?>(null) }
    var showAddRoomDialog by remember { mutableStateOf(false) }
    var showQRScanner by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color(0xFFF8FAFC),
        topBar = {
            TopAppBar(
                title = { 
                    if (selectedBottomTab == "home") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            com.example.staydesk.ui.auth.StayDeskLogo(modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "StayDesk", 
                                fontWeight = FontWeight.Bold, 
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 20.sp
                            )
                        }
                    } else {
                        val title = when (selectedBottomTab) {
                            "calendar" -> "Calendar"
                            "guest_ledger" -> "Guest Ledger"
                            "reservations" -> "Bookings"
                            "orders" -> "Restaurant Orders"
                            "calls" -> "Housekeeping Calls"
                            else -> when (moreTabSubScreen) {
                                "main" -> "More"
                                "finance_reports" -> "Reports"
                                "payments_screen" -> "Finance & Payments"
                                "food_services" -> "Restaurant Menu"
                                "hotel_bookings" -> "Bookings"
                                "hotel_rates_menu" -> "Rates & Availability"
                                "pricing_guest" -> "Pricing per guest"
                                "hotel_property_detail" -> "Property Detail"
                                "hotel_prop_score" -> "Property Page Score"
                                "hotel_prop_general_info" -> "General info & property status"
                                "hotel_prop_vat_tax" -> "VAT/Tax/Charges"
                                "hotel_prop_photos" -> "Photos"
                                "hotel_prop_policies" -> "Property policies"
                                "hotel_prop_res_policies" -> "Reservation policies"
                                "hotel_prop_facilities" -> "Facilities & services"
                                "hotel_prop_amenities" -> "Room Amenities"
                                "hotel_prop_profile" -> "Your Profile"
                                "hotel_prop_descriptions" -> "View Your Descriptions"
                                "hotel_prop_messaging" -> "Messaging Preferences"
                                "hotel_prop_sustainability" -> "Sustainability"
                                "settings_details" -> "Settings"
                                "general_settings" -> "General Settings"
                                "business_details" -> "Business Details"
                                "security_settings" -> "Security Settings"
                                "app_lock" -> "App Lock"
                                "policies" -> "Policies"
                                "inbox" -> "Inbox"
                                "hotel_rooms_list", "hotel_prop_room_details" -> "Room Details"
                                else -> "More"
                            }
                        }
                        Text(
                            text = title, 
                            fontWeight = FontWeight.Bold, 
                            color = Color.Black,
                            fontSize = 20.sp
                        )
                    }
                },
                navigationIcon = {
                    if (selectedBottomTab == "settings" && moreTabSubScreen != "main") {
                        IconButton(onClick = {
                            moreTabSubScreen = when(moreTabSubScreen) {
                                "general_settings", "security_settings", "inbox" -> "settings_details"
                                "business_details" -> "general_settings"
                                "app_lock" -> "security_settings"
                                "pricing_guest", "hotel_rates_menu", "hotel_prop_messaging", "policies", "hotel_rooms_list", "hotel_property_detail" -> "main"
                                else -> "main"
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.Black)
                        }
                    }
                },
                actions = {
                    if (selectedBottomTab == "settings" && moreTabSubScreen == "hotel_rooms_list") {
                        IconButton(onClick = { showAddRoomDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = "Add Room", tint = Color.Black)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(
                    selected = selectedBottomTab == "home", 
                    onClick = { selectedBottomTab = "home" }, 
                    icon = { Icon(Icons.Default.Home, null) }, 
                    label = { Text("Home", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    )
                )
                
                NavigationBarItem(
                    selected = selectedBottomTab == "reservations", 
                    onClick = { selectedBottomTab = "reservations" }, 
                    icon = { Icon(Icons.Default.BookOnline, null) }, 
                    label = { Text("Bookings", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    )
                )

                NavigationBarItem(
                    selected = selectedBottomTab == "orders", 
                    onClick = { selectedBottomTab = "orders" }, 
                    icon = { Icon(Icons.Default.RestaurantMenu, null) }, 
                    label = { Text("Orders", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    )
                )

                NavigationBarItem(
                    selected = selectedBottomTab == "calls", 
                    onClick = { selectedBottomTab = "calls" }, 
                    icon = { Icon(Icons.Default.PhoneCallback, null) }, 
                    label = { Text("Calls", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    )
                )

                NavigationBarItem(
                    selected = selectedBottomTab == "settings", 
                    onClick = { selectedBottomTab = "settings"; moreTabSubScreen = "main" }, 
                    icon = { Icon(Icons.Default.MoreHoriz, null) }, 
                    label = { Text("More", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    )
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (selectedBottomTab) {
                "home" -> AdminDashboardContent(
                    roomStatuses = roomStatuses, 
                    bookings = bookings, 
                    onDeleteBooking = { viewModel.deleteBooking(it) },
                    onViewAllBookings = { selectedBottomTab = "reservations" },
                    onBookingClick = { selectedBookingForEdit = it },
                    onNewBookingClick = { showAddBookingDialog = true }
                )
                "reservations" -> BookingManagementScreen(bookings, rooms) { viewModel.deleteBooking(it) }
                "orders" -> com.example.staydesk.screens.LiveOrdersScreen()
                "calls" -> com.example.staydesk.screens.HousekeepingCallsScreen()
                "guest_ledger" -> com.example.staydesk.screens.GuestLedgerScreen(bookings = bookings, rooms = rooms)
                "calendar" -> CalendarManagementScreen(
                    rooms = rooms, 
                    bookings = bookings,
                    onNewBookingClick = { showAddBookingDialog = true },
                    calendarViewType = calendarViewType,
                    onCalendarViewTypeChange = { calendarViewType = it }
                )
                "rooms" -> RoomManagementScreen { selectedBottomTab = "home" }
                "settings" -> {
                    when (moreTabSubScreen) {
                        "main" -> AdminMoreContent(
                            staffName = staffName, staffIdLabel = staffIdLabel, staffPhoto = staffPhoto,
                            onPropertyClick = { moreTabSubScreen = "hotel_property_detail" },
                            onRestaurantClick = { moreTabSubScreen = "food_services" },
                            onLaundryClick = { moreTabSubScreen = "laundry_service" },
                            onHousekeepingClick = { moreTabSubScreen = "housekeeping_service" },
                            onPaymentsClick = { moreTabSubScreen = "payments_screen" },
                            onFinanceClick = { moreTabSubScreen = "finance_reports" },
                            onFoodServicesClick = { moreTabSubScreen = "food_services" },
                            onGeneralSettingsClick = { moreTabSubScreen = "general_settings" },
                            onSecuritySettingsClick = { moreTabSubScreen = "security_settings" },
                            onDeviceLinkClick = { showQRScanner = true },
                            onLogoutClick = onLogoutClick
                        )
                        "payments_screen" -> PaymentsScreen(bookings = bookings, rooms = rooms)
                        "finance_reports" -> com.example.staydesk.screens.FinanceReportsScreen(bookings = bookings, rooms = rooms)
                        "food_services" -> com.example.staydesk.screens.FoodServicesScreen()
                        "hotel_stays" -> HotelStaysMenu(
                            onBookingsClick = { moreTabSubScreen = "hotel_bookings" },
                            onRatesClick = { moreTabSubScreen = "pricing_guest" },
                            onPropertyClick = { moreTabSubScreen = "hotel_property_detail" }
                        )
                        "hotel_bookings" -> {
                            BookingManagementScreen(bookings, rooms) { viewModel.deleteBooking(it) }
                        }
                        "hotel_rates_menu" -> RatesAvailabilityMenu(
                            onItemClick = { 
                                moreTabSubScreen = when(it) {
                                    "pricing_guest" -> "pricing_guest"
                                    else -> moreTabSubScreen
                                }
                            }
                        )
                        "pricing_guest" -> PricingPerGuestScreen(rooms) { moreTabSubScreen = "main" }
                        "hotel_availability" -> CalendarManagementScreen(
                            rooms = rooms, 
                            bookings = bookings,
                            calendarViewType = calendarViewType,
                            onCalendarViewTypeChange = { calendarViewType = it }
                        )
                        "hotel_property_detail" -> PropertyDetailMenu(onItemClick = { moreTabSubScreen = it })
                        "hotel_prop_score" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Property Page Score: 95% Complete", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF0066FF)) }
                        "hotel_prop_general_info" -> GeneralInfoStatusScreen()
                        "hotel_prop_vat_tax" -> VatTaxChargesScreen()
                        "hotel_prop_photos" -> PropertyPhotosScreen()
                        "hotel_prop_policies" -> PropertyPoliciesScreen()
                        "hotel_prop_res_policies" -> ReservationPoliciesScreen()
                        "hotel_prop_facilities" -> ValueAddsScreen()
                        "hotel_prop_amenities" -> RoomAmenitiesScreen()
                        "hotel_prop_profile" -> YourProfileScreen()
                        "hotel_prop_descriptions" -> BusinessDetailsScreen { moreTabSubScreen = "hotel_property_detail" }
                        "hotel_prop_messaging" -> MessagingPreferencesScreen(onBackClick = { moreTabSubScreen = "hotel_property_detail" })
                        "hotel_prop_sustainability" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Sustainability & Eco-friendly Practices", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF16A34A)) }
                        "policies" -> PoliciesScreen()
                        "hotel_rooms_list" -> {
                            RoomManagementScreen { moreTabSubScreen = "main" }
                            if (showAddRoomDialog) AddEditRoomDialog(rooms, null, { showAddRoomDialog = false }, { com.example.staydesk.data.RoomRepository.addRoom(it); showAddRoomDialog = false })
                        }
                        "settings_details" -> SettingsScreen({ moreTabSubScreen = "main" }, { moreTabSubScreen = "general_settings" }, { moreTabSubScreen = "security_settings" }, onInboxClick = { moreTabSubScreen = "inbox" })
                        "general_settings" -> GeneralSettingsScreen(
                            onBackClick = { moreTabSubScreen = "settings_details" },
                            onEditProfileClick = onProfileClick,
                            onBusinessDetailsClick = { moreTabSubScreen = "business_details" }
                        )
                        "business_details" -> BusinessDetailsScreen { moreTabSubScreen = "general_settings" }
                        "security_settings" -> SecuritySettingsScreen({ moreTabSubScreen = "settings_details" }, { moreTabSubScreen = "app_lock" })
                        "app_lock" -> AppLockSettingsScreen { moreTabSubScreen = "security_settings" }
                        "inbox" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Inbox Coming Soon", color = Color.Gray) }
                        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Coming Soon") }
                    }
                }
            }

            if (showAddBookingDialog) {
                AddBookingDialog(
                    rooms = rooms,
                    onDismiss = { showAddBookingDialog = false },
                    onConfirm = { 
                        viewModel.addBooking(it)
                    }
                )
            }

            if (selectedBookingForEdit != null) {
                AddBookingDialog(
                    rooms = rooms,
                    initialBooking = selectedBookingForEdit,
                    onDismiss = { selectedBookingForEdit = null },
                    onConfirm = { updated ->
                        viewModel.addBooking(updated)
                        selectedBookingForEdit = null
                    },
                    onDeleteClick = {
                        viewModel.deleteBooking(selectedBookingForEdit!!.id)
                        selectedBookingForEdit = null
                    }
                )
            }

            if (showQRScanner) {
                com.example.staydesk.components.WebQRScannerDialog(onDismiss = { showQRScanner = false })
            }
        }
    }
}

@Composable
fun AdminMoreContent(
    staffName: String, 
    staffIdLabel: String, 
    staffPhoto: String?, 
    onPropertyClick: () -> Unit = {},
    onRestaurantClick: () -> Unit = {},
    onLaundryClick: () -> Unit = {},
    onHousekeepingClick: () -> Unit = {},
    onPaymentsClick: () -> Unit = {},
    onFinanceClick: () -> Unit = {},
    onFoodServicesClick: () -> Unit = {},
    onGeneralSettingsClick: () -> Unit = {},
    onSecuritySettingsClick: () -> Unit = {},
    onDeviceLinkClick: () -> Unit = {},
    onLogoutClick: () -> Unit
) {
    val context = LocalContext.current
    val currentUser = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser }
    val effectivePhoto = staffPhoto?.ifBlank { null } ?: currentUser?.photoUrl?.toString()
    val effectiveName = staffName.ifBlank { currentUser?.displayName ?: "Admin Profile" }
    val effectiveId = staffIdLabel.ifBlank { currentUser?.email ?: currentUser?.phoneNumber ?: "" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // PROFILE CARD
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Row(
                modifier = Modifier.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(72.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                ) {
                    if (!effectivePhoto.isNullOrBlank()) {
                        coil.compose.AsyncImage(
                            model = effectivePhoto,
                            contentDescription = "Google Profile Picture",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                        )
                    } else {
                        Icon(
                            Icons.Default.Person, 
                            null, 
                            modifier = Modifier.padding(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        effectiveName, 
                        fontWeight = FontWeight.Black, 
                        fontSize = 18.sp,
                        color = Color.Black
                    )
                    Text(
                        effectiveId, 
                        fontSize = 13.sp, 
                        color = Color.Gray,
                        fontWeight = FontWeight.Medium
                    )
                }
                IconButton(
                    onClick = onLogoutClick,
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color(0xFFFFEBEE), CircleShape)
                ) {
                    Icon(
                        Icons.Default.Logout, 
                        contentDescription = "Logout",
                        tint = Color(0xFFD32F2F),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // 1. MANAGEMENT & SERVICES SECTION
        Text(
            text = "Management & Services",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF64748B),
            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column {
                MoreMenuItem("Property Detail", Icons.Default.Business, onPropertyClick, subtitle = "Property profile, rules & room setup")
                MoreMenuItem("Restaurant Menu", Icons.Default.RestaurantMenu, onRestaurantClick, subtitle = "Dining menu, food categories & item prices")
                MoreMenuItem("Housekeeping & Laundry", Icons.Default.CleaningServices, onHousekeepingClick, subtitle = "Room cleaning, towels, laundry & maintenance requests")
                MoreMenuItem("Finance & Payments", Icons.Default.AccountBalance, onPaymentsClick, subtitle = "Payments ledger, advance paid & billing settlements")
                MoreMenuItem("Reports & Analytics", Icons.Default.Assessment, onFinanceClick, subtitle = "Daily collection & revenue analytics")
            }
        }

        // 2. SETTINGS & APP
        Text(
            text = "Settings & App",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF64748B),
            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column {
                MoreMenuItem("General Setting", Icons.Default.Settings, onGeneralSettingsClick, subtitle = "App sync, profile and business details")
                MoreMenuItem("App Security", Icons.Default.Security, onSecuritySettingsClick, subtitle = "Backup data & reset options")
            }
        }

        // 3. ONLINE WEB PORTALS
        Text(
            text = "Online Web Portals",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF64748B),
            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column {
                MoreMenuItem(
                    label = "Device Link",
                    icon = Icons.Default.QrCodeScanner,
                    onClick = onDeviceLinkClick,
                    tint = Color(0xFF0066FF),
                    subtitle = "Scan QR Code on Admin Web to link & login"
                )
                WebPortalMenuItem(
                    label = "User Web Portal",
                    subtitle = "Live Guest Booking Website",
                    icon = Icons.Default.Language,
                    url = "https://stay-desk-pms-app.onrender.com/#section-rooms"
                )
                WebPortalMenuItem(
                    label = "Admin Web Portal",
                    subtitle = "Online Admin PMS Dashboard",
                    icon = Icons.Default.AdminPanelSettings,
                    url = "https://stay-desk-admin.onrender.com/pages/admin.html"
                )
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
fun MoreMenuItem(
    label: String, 
    icon: androidx.compose.ui.graphics.vector.ImageVector, 
    onClick: () -> Unit, 
    tint: Color = Color.Black,
    subtitle: String? = null
) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), color = Color.Transparent) {
        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(label, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = Color.Gray, fontSize = 11.sp)
                }
            }
            Icon(Icons.Default.ChevronRight, null, tint = Color(0xFFCBD5E1))
        }
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.3f))
}

@Composable
fun MoreSwitchMenuItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null
) {
    Surface(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier.fillMaxWidth(),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(label, color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = Color.Gray, fontSize = 11.sp)
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.3f))
}

@Composable
fun HotelStaysMenu(onBookingsClick: () -> Unit, onRatesClick: () -> Unit, onPropertyClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        MoreMenuItem("Reservations", Icons.Default.BookOnline, onBookingsClick)
        MoreMenuItem("Rates & Availability", Icons.Default.EventAvailable, onRatesClick)
        MoreMenuItem("Property Detail", Icons.Default.Business, onPropertyClick)
    }
}

@Composable
fun RatesAvailabilityMenu(onItemClick: (String) -> Unit = {}) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item { MoreMenuItem("Pricing per guest", Icons.Default.Groups, { onItemClick("pricing_guest") }) }
    }
}

@Composable
fun WebPortalMenuItem(
    label: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    url: String
) {
    val context = LocalContext.current

    Surface(
        onClick = {
            try {
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                context.startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(context, "Could not open browser", Toast.LENGTH_SHORT).show()
            }
        },
        modifier = Modifier.fillMaxWidth(),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(label, color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(subtitle, color = Color.Gray, fontSize = 11.sp)
            }
            // Share Button
            IconButton(
                onClick = {
                    try {
                        val sendIntent = android.content.Intent().apply {
                            action = android.content.Intent.ACTION_SEND
                            putExtra(android.content.Intent.EXTRA_TEXT, "$label: $url")
                            type = "text/plain"
                        }
                        val shareIntent = android.content.Intent.createChooser(sendIntent, "Share $label")
                        context.startActivity(shareIntent)
                    } catch (e: Exception) {
                        Toast.makeText(context, "Could not share link", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Default.Share,
                    contentDescription = "Share $label",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Default.OpenInNew, null, tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
        }
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.3f))
}


@Composable
fun PropertyDetailMenu(onItemClick: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC)),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // TOP SCORE CARD: Property Page Score
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onItemClick("hotel_prop_score") },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFEFF6FF)),
                border = BorderStroke(1.dp, Color(0xFFBFDBFE))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF0066FF),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                        Column {
                            Text("Property Page Score", fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color(0xFF0F172A))
                            Text("95% Complete • High conversion", fontSize = 12.sp, color = Color(0xFF0066FF), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFF0066FF))
                }
            }
        }

        // ALL 13 ITEMS LIST CARD
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column {
                    MoreMenuItem("General info & property status", Icons.Default.Info, { onItemClick("hotel_prop_general_info") }, subtitle = "Property name, address & status")
                    MoreMenuItem("VAT/Tax/Charges", Icons.Default.Receipt, { onItemClick("hotel_prop_vat_tax") }, subtitle = "GST slabs & service charges")
                    MoreMenuItem("Photos", Icons.Default.PhotoLibrary, { onItemClick("hotel_prop_photos") }, subtitle = "Property gallery & room images")
                    MoreMenuItem("Property policies", Icons.Default.Policy, { onItemClick("hotel_prop_policies") }, subtitle = "Check-in/out, pets & smoking rules")
                    MoreMenuItem("Reservation policies", Icons.Default.AssignmentReturn, { onItemClick("hotel_prop_res_policies") }, subtitle = "Cancellation & refund policies")
                    MoreMenuItem("Facilities & services", Icons.Default.RoomService, { onItemClick("hotel_prop_facilities") }, subtitle = "Wi-Fi, parking, pool & amenities")
                    MoreMenuItem("Room details", Icons.Default.Bed, { onItemClick("hotel_rooms_list") }, subtitle = "Manage room types, capacity & beds")
                    MoreMenuItem("Room Amenities", Icons.Default.Checklist, { onItemClick("hotel_prop_amenities") }, subtitle = "In-room amenities, AC, TV & bath")
                    MoreMenuItem("Your Profile", Icons.Default.AccountCircle, { onItemClick("hotel_prop_profile") }, subtitle = "Admin account, email & security")
                    MoreMenuItem("View Your Descriptions", Icons.Default.Description, { onItemClick("hotel_prop_descriptions") }, subtitle = "Property overview & guest text")
                    MoreMenuItem("Messaging Preferences", Icons.Default.Message, { onItemClick("hotel_prop_messaging") }, subtitle = "WhatsApp & SMS notifications")
                    MoreMenuItem("Sustainability", Icons.Default.Eco, { onItemClick("hotel_prop_sustainability") }, subtitle = "Eco-friendly practices & green status")
                }
            }
        }

        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable
fun PoliciesScreen() {
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("Property Policies", "Reservation Policies")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF1F5F9))
    ) {
        TabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = Color.White,
            contentColor = MaterialTheme.colorScheme.primary,
            divider = { HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0)) }
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = {
                        Text(
                            text = title,
                            fontSize = 14.sp,
                            fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) {
            when (selectedTabIndex) {
                0 -> PropertyPoliciesScreen()
                1 -> ReservationPoliciesScreen()
            }
        }
    }
}

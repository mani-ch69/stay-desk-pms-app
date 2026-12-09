package com.example.staydesk.ui.setup

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.BusinessDetailsRepository
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.data.model.Room
import com.example.staydesk.ui.theme.StayDeskTheme
import com.example.staydesk.ui.waiter.SimpleCounter

data class SetupRoomItem(
    val roomNumber: String,
    var maxGuests: Int = 4,
    var maxAdults: Int = 4,
    var maxChildren: Int = 0,
    var isSelected: Boolean = true
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotelSetupScreen(
    onBackClick: () -> Unit,
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    var currentStep by remember { mutableIntStateOf(1) }

    // Intercept back gesture / button
    BackHandler {
        if (currentStep > 1) {
            currentStep--
        } else {
            onBackClick()
        }
    }

    val securityManager = remember { com.example.staydesk.utils.SecurityManager(context) }
    val userData = remember { securityManager.getUserData() }
    val defaultEmail = userData["email"] ?: ""
    val defaultPhone = userData["phone"] ?: ""

    // --- STEP 1: Basic & Contact State ---
    val savedDetails by BusinessDetailsRepository.details.collectAsState()
    var hotelName by remember(savedDetails) { mutableStateOf(savedDetails.hotelName) }
    var hotelType by remember(savedDetails) { mutableStateOf(savedDetails.hotelType.ifBlank { "Hotel" }) }
    var starCategory by remember(savedDetails) { mutableStateOf(savedDetails.starCategory.ifBlank { "3 Star" }) }
    var address by remember(savedDetails) { mutableStateOf(savedDetails.address) }
    var nearbyPlace by remember(savedDetails) { mutableStateOf(savedDetails.nearbyPlace) }
    var city by remember(savedDetails) { mutableStateOf(savedDetails.city) }
    var state by remember(savedDetails) { mutableStateOf(savedDetails.state.ifBlank { "UP" }) }
    var pinCode by remember(savedDetails) { mutableStateOf(savedDetails.pinCode) }

    var phone by remember(savedDetails) { mutableStateOf(savedDetails.phone.ifBlank { defaultPhone }) }
    var email by remember(savedDetails) { mutableStateOf(savedDetails.email.ifBlank { defaultEmail }) }
    var isWhatsAppEnabled by remember(savedDetails) { mutableStateOf(savedDetails.isWhatsAppEnabled) }
    var website by remember(savedDetails) { mutableStateOf(savedDetails.website) }
    var gstNumber by remember(savedDetails) { mutableStateOf(savedDetails.gstNumber) }

    // --- STEP 2: Rooms State (Auto Selected Room Numbers Starting From 101) ---
    var roomItems by remember {
        mutableStateOf(
            listOf(
                SetupRoomItem("101", maxGuests = 4, maxAdults = 4, maxChildren = 0, isSelected = true),
                SetupRoomItem("102", maxGuests = 4, maxAdults = 4, maxChildren = 0, isSelected = true),
                SetupRoomItem("103", maxGuests = 4, maxAdults = 4, maxChildren = 0, isSelected = true),
                SetupRoomItem("104", maxGuests = 4, maxAdults = 4, maxChildren = 0, isSelected = true),
                SetupRoomItem("105", maxGuests = 4, maxAdults = 4, maxChildren = 0, isSelected = true)
            )
        )
    }

    // --- STEP 3: Policies State ---
    var checkInTime by remember(savedDetails) { mutableStateOf(savedDetails.checkInTime.ifBlank { "12:00 PM" }) }
    var checkOutTime by remember(savedDetails) { mutableStateOf(savedDetails.checkOutTime.ifBlank { "11:00 AM" }) }
    var cancellationPolicy by remember { mutableStateOf("Free cancellation up to 24 hours before check-in") }
    var idProofRequired by remember { mutableStateOf(true) }
    var smokingAllowed by remember { mutableStateOf(false) }

    // --- VALIDATION LOGIC ---
    val isStep1Valid = hotelName.trim().isNotBlank() &&
            address.trim().isNotBlank() &&
            city.trim().isNotBlank() &&
            pinCode.trim().isNotBlank() &&
            phone.trim().isNotBlank() &&
            email.trim().isNotBlank()

    val isStep2Valid = roomItems.any { it.isSelected }
    val isStep3Valid = checkInTime.isNotBlank() && checkOutTime.isNotBlank()

    val isCurrentStepValid = when (currentStep) {
        1 -> isStep1Valid
        2 -> isStep2Valid
        3 -> isStep3Valid
        else -> true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    navigationIcon = if (currentStep > 1) {
                        {
                            IconButton(
                                onClick = { currentStep-- },
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .size(38.dp)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    } else {
                        {
                            IconButton(onClick = onBackClick) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.Black)
                            }
                        }
                    },
                    title = {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = when (currentStep) {
                                    1 -> "Hotel Details"
                                    2 -> "Room Setup"
                                    3 -> "Property Policies"
                                    4 -> "Review & Finish"
                                    else -> "Hotel Setup"
                                },
                                fontWeight = FontWeight.Black,
                                fontSize = 18.sp,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = "Step $currentStep of 4 • Set up your hotel",
                                fontSize = 12.sp,
                                color = Color(0xFF334155),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    },
                    actions = {
                        com.example.staydesk.ui.auth.StayDeskLogo(
                            modifier = Modifier.padding(end = 16.dp).size(42.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White.copy(alpha = 0.35f))
                )
            },
        bottomBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color.White.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                shadowElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // LEFT BUTTON: Highlighted Back Button on step > 1, or Skip on step 1
                    if (currentStep > 1) {
                        OutlinedButton(
                            onClick = { currentStep-- },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                            ),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Back", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    } else {
                        TextButton(onClick = onComplete) {
                            Text("Skip", color = Color.Gray, fontWeight = FontWeight.Medium)
                        }
                    }

                    // RIGHT BUTTON: "Next" on steps 1-3 (disabled if not filled), "Save" on step 4
                    if (currentStep < 4) {
                        Button(
                            onClick = {
                                if (!isCurrentStepValid) {
                                    val missing = buildList {
                                        if (hotelName.isBlank()) add("Hotel Name")
                                        if (address.isBlank()) add("Address")
                                        if (city.isBlank()) add("City")
                                        if (pinCode.isBlank()) add("PIN Code")
                                        if (phone.isBlank()) add("Phone")
                                        if (email.isBlank()) add("Email")
                                    }
                                    Toast.makeText(context, "Please fill required fields: ${missing.take(3).joinToString(", ")}", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }

                                // Save step 1 to local repo state
                                if (currentStep == 1) {
                                    val cur = BusinessDetailsRepository.details.value
                                    BusinessDetailsRepository.updateDetails(
                                        cur.copy(
                                            hotelName = hotelName.trim(),
                                            hotelType = hotelType,
                                            starCategory = starCategory,
                                            address = address.trim(),
                                            nearbyPlace = nearbyPlace.trim(),
                                            city = city.trim(),
                                            state = state,
                                            pinCode = pinCode.trim(),
                                            phone = phone.trim(),
                                            email = email.trim(),
                                            isWhatsAppEnabled = isWhatsAppEnabled,
                                            whatsappNumber = if (isWhatsAppEnabled) phone.trim() else "",
                                            website = website.trim(),
                                            gstNumber = gstNumber.trim()
                                        )
                                    )
                                }
                                currentStep++
                            },
                            enabled = true,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.height(48.dp).width(140.dp)
                        ) {
                            Text("Next", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Default.ArrowForward, null, modifier = Modifier.size(16.dp))
                        }
                    } else {
                        // LAST STEP: SAVE BUTTON
                        Button(
                            onClick = {
                                // 1. Save Business Details & Policies
                                val cur = BusinessDetailsRepository.details.value
                                BusinessDetailsRepository.updateDetails(
                                    cur.copy(
                                        hotelName = hotelName.trim(),
                                        hotelType = hotelType,
                                        starCategory = starCategory,
                                        address = address.trim(),
                                        nearbyPlace = nearbyPlace.trim(),
                                        city = city.trim(),
                                        state = state,
                                        pinCode = pinCode.trim(),
                                        phone = phone.trim(),
                                        email = email.trim(),
                                        isWhatsAppEnabled = isWhatsAppEnabled,
                                        whatsappNumber = if (isWhatsAppEnabled) phone.trim() else "",
                                        website = website.trim(),
                                        gstNumber = gstNumber.trim(),
                                        checkInTime = checkInTime,
                                        checkOutTime = checkOutTime,
                                        isSetupComplete = true
                                    )
                                )

                                // 2. Add Selected Rooms to RoomRepository
                                val selectedRooms = roomItems.filter { it.isSelected }
                                selectedRooms.forEach { roomItem ->
                                    RoomRepository.addRoom(
                                        Room(
                                            roomNumber = roomItem.roomNumber,
                                            roomType = "Room ${roomItem.roomNumber}",
                                            totalUnits = 1,
                                            maxGuests = roomItem.maxGuests,
                                            maxAdults = roomItem.maxAdults,
                                            maxChildren = roomItem.maxChildren,
                                            isAvailable = true
                                        )
                                    )
                                }

                                Toast.makeText(context, "Hotel setup completed successfully!", Toast.LENGTH_SHORT).show()
                                onComplete()
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF16A34A) // Vibrant green for Save
                            ),
                            modifier = Modifier.height(48.dp).width(150.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            // STEPPER
            SetupStepper(currentStep = currentStep)

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // ========================================================
                // STEP 1: HOTEL DETAILS
                // ========================================================
                if (currentStep == 1) {
                    if (!isStep1Valid) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFFFFBEB),
                                border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Info, null, tint = Color(0xFFD97706), modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Please fill all required fields (*) to enable the Next button.",
                                        fontSize = 12.sp,
                                        color = Color(0xFF92400E),
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    // BASIC & LOCATION INFORMATION
                    item {
                        SetupFormSection(
                            title = "Basic & Location Information",
                            subtitle = "Hotel name, address and location details",
                            icon = Icons.Default.Business,
                            iconBg = Color(0xFFE3F2FD),
                            iconTint = Color(0xFF1976D2)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                // 1. Hotel Name
                                SetupTextField(
                                    value = hotelName,
                                    onValueChange = { hotelName = it },
                                    label = "Hotel Name",
                                    placeholder = "Enter hotel name",
                                    icon = Icons.Default.Domain
                                )

                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupDropdownField("Hotel Type", listOf("Hotel", "Resort", "Guest House", "Villa", "Homestay", "Lodge"), hotelType) { hotelType = it }
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupDropdownField("Star Category", listOf("1 Star", "2 Star", "3 Star", "4 Star", "5 Star"), starCategory) { starCategory = it }
                                    }
                                }

                                // 2. Address
                                SetupTextField(
                                    value = address,
                                    onValueChange = { address = it },
                                    label = "Address",
                                    placeholder = "Enter full address",
                                    icon = Icons.Default.LocationOn
                                )

                                // 3. Nearby Place / Landmark
                                SetupTextField(
                                    value = nearbyPlace,
                                    onValueChange = { nearbyPlace = it },
                                    label = "Nearby Place / Landmark",
                                    placeholder = "Enter nearby place or landmark",
                                    icon = Icons.Default.Place,
                                    isRequired = false
                                )

                                // 4. City, 5. State, 6. PIN Code
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupTextField(city, { city = it }, "City", "Enter city", Icons.Default.Domain)
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupDropdownField("State", listOf("Delhi", "UP", "Mumbai", "Maharashtra", "Karnataka", "Rajasthan", "Goa", "Gujarat", "Varanasi", "Other"), state) { state = it }
                                    }
                                    Box(modifier = Modifier.weight(0.9f)) {
                                        SetupTextField(pinCode, { pinCode = it }, "PIN Code", "PIN", Icons.Default.Numbers, KeyboardType.Number)
                                    }
                                }
                            }
                        }
                    }

                    // CONTACT INFORMATION (READ ONLY FOR LOGIN EMAIL & VERIFIED PHONE)
                    item {
                        SetupFormSection(
                            title = "Account Contact Details",
                            subtitle = "Login Email & Verified Phone (Locked)",
                            icon = Icons.Default.ContactPhone,
                            iconBg = Color(0xFFE8F5E9),
                            iconTint = Color(0xFF2E7D32)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                // Locked Email & Verified Mobile
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupTextField(
                                            value = email,
                                            onValueChange = { },
                                            label = "Login Email Address",
                                            placeholder = "Login email",
                                            icon = Icons.Default.Email,
                                            keyboardType = KeyboardType.Email,
                                            readOnly = true
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupTextField(
                                            value = phone,
                                            onValueChange = { },
                                            label = "Verified Mobile Number",
                                            placeholder = "Verified phone",
                                            icon = Icons.Default.Phone,
                                            keyboardType = KeyboardType.Phone,
                                            readOnly = true
                                        )
                                    }
                                }

                                // WhatsApp Toggle Container
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.White.copy(alpha = 0.65f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.85f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Message,
                                                contentDescription = "WhatsApp Icon",
                                                tint = Color(0xFF25D366),
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = "WhatsApp Integration",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = Color(0xFF0F172A)
                                                )
                                                Text(
                                                    text = if (isWhatsAppEnabled) "ON: Number is connected to WhatsApp" else "OFF: Not connected to WhatsApp",
                                                    fontSize = 11.sp,
                                                    color = if (isWhatsAppEnabled) Color(0xFF16A34A) else Color.Gray,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Switch(
                                            checked = isWhatsAppEnabled,
                                            onCheckedChange = { isWhatsAppEnabled = it },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = Color(0xFF25D366),
                                                uncheckedThumbColor = Color.White,
                                                uncheckedTrackColor = Color.LightGray
                                            )
                                        )
                                    }
                                }

                                // Website & GSTIN
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupTextField(website, { website = it }, "Website (Optional)", "Enter website URL", Icons.Default.Language, isRequired = false)
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupTextField(gstNumber, { gstNumber = it }, "GSTIN (Optional)", "Enter GST number", Icons.Default.Receipt, isRequired = false)
                                    }
                                }
                            }
                        }
                    }

                    // HOTEL IMAGES
                    item {
                        SetupFormSection(
                            title = "Hotel Images",
                            subtitle = "Add photos of your hotel",
                            icon = Icons.Default.PhotoLibrary,
                            iconBg = Color(0xFFF3E5F5),
                            iconTint = Color(0xFF7B1FA2),
                            actionText = "0/5 Images"
                        ) {
                            DashedUploadArea(onClick = { /* Upload */ })
                        }
                    }
                }

                // ========================================================
                // STEP 2: ROOM CONFIGURATION (AUTO SELECTED ROOM NUMBERS FROM 101)
                // ========================================================
                else if (currentStep == 2) {
                    item {
                        SetupFormSection(
                            title = "Room Configuration",
                            subtitle = "Auto-selected rooms starting from 101 with guest capacity settings",
                            icon = Icons.Default.MeetingRoom,
                            iconBg = Color(0xFFE0F2FE),
                            iconTint = Color(0xFF0284C7)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                roomItems.forEachIndexed { index, room ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color.White.copy(alpha = 0.75f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.9f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            // Room Number (Auto selected starting from 101)
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Icon(
                                                        Icons.Default.MeetingRoom,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Text(
                                                        text = "Room ${room.roomNumber}",
                                                        fontSize = 17.sp,
                                                        fontWeight = FontWeight.Black,
                                                        color = Color(0xFF0F172A)
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                                    ) {
                                                        Text(
                                                            text = "Auto Selected",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Checkbox(
                                                    checked = room.isSelected,
                                                    onCheckedChange = { isChecked ->
                                                        val updated = roomItems.toMutableList()
                                                        updated[index] = room.copy(isSelected = isChecked)
                                                        roomItems = updated
                                                    }
                                                )
                                            }

                                            if (room.isSelected) {
                                                HorizontalDivider(color = Color.LightGray.copy(alpha = 0.4f))

                                                // FIELD 1: MAX GUEST
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column {
                                                        Text("Max Guest", fontWeight = FontWeight.Black, fontSize = 14.sp, color = Color(0xFF0F172A))
                                                        Text("Max total guest capacity (Default 4)", fontSize = 11.sp, color = Color(0xFF475569))
                                                    }
                                                    SimpleCounter(
                                                        value = room.maxGuests,
                                                        maxValue = 10,
                                                        onValueChange = { valCount ->
                                                            val updated = roomItems.toMutableList()
                                                            updated[index] = room.copy(maxGuests = valCount, maxAdults = valCount, maxChildren = 0)
                                                            roomItems = updated
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Button to add next room number (e.g., Room 106, 107...)
                                OutlinedButton(
                                    onClick = {
                                        val lastNum = roomItems.lastOrNull()?.roomNumber?.filter { it.isDigit() }?.toIntOrNull() ?: 105
                                        val nextRoomNum = (lastNum + 1).toString()
                                        roomItems = roomItems + SetupRoomItem(nextRoomNum, maxGuests = 4, maxAdults = 4, maxChildren = 0, isSelected = true)
                                    },
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                ) {
                                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    val nextNum = (roomItems.lastOrNull()?.roomNumber?.filter { it.isDigit() }?.toIntOrNull() ?: 105) + 1
                                    Text("Add Next Room (Room $nextNum)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }

                // ========================================================
                // STEP 3: POLICIES
                // ========================================================
                else if (currentStep == 3) {
                    item {
                        SetupFormSection(
                            title = "Check-in & Check-out Policies",
                            subtitle = "Standard operational timings for your property",
                            icon = Icons.Default.Schedule,
                            iconBg = Color(0xFFFEF3C7),
                            iconTint = Color(0xFFD97706)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupDropdownField(
                                            "Check-in Time",
                                            listOf("10:00 AM", "11:00 AM", "12:00 PM", "01:00 PM", "02:00 PM"),
                                            checkInTime
                                        ) { checkInTime = it }
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        SetupDropdownField(
                                            "Check-out Time",
                                            listOf("09:00 AM", "10:00 AM", "11:00 AM", "12:00 PM"),
                                            checkOutTime
                                        ) { checkOutTime = it }
                                    }
                                }

                                SetupDropdownField(
                                    "Cancellation Policy",
                                    listOf(
                                        "Free cancellation up to 24 hours before check-in",
                                        "Free cancellation up to 48 hours before check-in",
                                        "Non-refundable after booking"
                                    ),
                                    cancellationPolicy
                                ) { cancellationPolicy = it }

                                HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Valid ID Required", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text("Guests must present valid government ID at check-in", fontSize = 11.sp, color = Color.Gray)
                                    }
                                    Switch(checked = idProofRequired, onCheckedChange = { idProofRequired = it })
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Smoking Allowed", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text("Permit smoking in designated rooms", fontSize = 11.sp, color = Color.Gray)
                                    }
                                    Switch(checked = smokingAllowed, onCheckedChange = { smokingAllowed = it })
                                }
                            }
                        }
                    }
                }

                // ========================================================
                // STEP 4: REVIEW & FINISH
                // ========================================================
                else {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                        ) {
                            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFFDCFCE7),
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF16A34A), modifier = Modifier.size(28.dp))
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column {
                                        Text("Review Setup Details", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                        Text("Check your details and click Save to finish", fontSize = 12.sp, color = Color.Gray)
                                    }
                                }

                                HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))

                                // Hotel Summary
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("PROPERTY", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
                                    Text(hotelName.ifBlank { "Hotel Name" }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text("$hotelType • $starCategory", fontSize = 13.sp, color = Color.DarkGray)
                                    Text("$address, $city, $state - $pinCode", fontSize = 12.sp, color = Color.Gray)
                                    Text("Phone: $phone • Email: $email", fontSize = 12.sp, color = Color.Gray)
                                }

                                HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))

                                // Rooms Summary
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("ROOMS CONFIGURED", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
                                    val selectedRooms = roomItems.filter { it.isSelected }
                                    Text("${selectedRooms.size} Rooms Configured (Starting from 101)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                                    selectedRooms.forEach { r ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Room ${r.roomNumber}", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                            Text("Max ${r.maxGuests} Guests", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }

                                HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))

                                // Timings
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("OPERATIONAL TIMINGS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
                                    Text("Check-in: $checkInTime • Check-out: $checkOutTime", fontSize = 13.sp, color = Color.DarkGray)
                                    Text("Cancellation: $cancellationPolicy", fontSize = 12.sp, color = Color.Gray)
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(40.dp)) }
            }
        }
    }
}
}

@Composable
fun DashedUploadArea(onClick: () -> Unit) {
    val stroke = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
            .clickable { onClick() }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(color = Color.LightGray, style = stroke)
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(16.dp)
        ) {
            Icon(Icons.Default.CloudUpload, null, tint = Color(0xFF7B1FA2), modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(6.dp))
            Text("Tap to upload photos", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("Add up to 5 photos (JPG, PNG)", fontSize = 11.sp, color = Color.Gray)
        }
    }
}

@Composable
fun SetupStepper(currentStep: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.40f))
            .padding(vertical = 12.dp, horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepItem(1, "Details", currentStep >= 1)
        HorizontalDivider(modifier = Modifier.weight(1f).padding(top = 8.dp, start = 4.dp, end = 4.dp), color = if (currentStep > 1) MaterialTheme.colorScheme.primary else Color.LightGray)
        StepItem(2, "Rooms", currentStep >= 2)
        HorizontalDivider(modifier = Modifier.weight(1f).padding(top = 8.dp, start = 4.dp, end = 4.dp), color = if (currentStep > 2) MaterialTheme.colorScheme.primary else Color.LightGray)
        StepItem(3, "Policies", currentStep >= 3)
        HorizontalDivider(modifier = Modifier.weight(1f).padding(top = 8.dp, start = 4.dp, end = 4.dp), color = if (currentStep > 3) MaterialTheme.colorScheme.primary else Color.LightGray)
        StepItem(4, "Finish", currentStep >= 4)
    }
}

@Composable
fun StepItem(step: Int, label: String, isActive: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            modifier = Modifier.size(24.dp),
            shape = CircleShape,
            color = if (isActive) MaterialTheme.colorScheme.primary else Color(0xFFE2E8F0)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(step.toString(), color = if (isActive) Color.White else Color.Gray, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            color = if (isActive) MaterialTheme.colorScheme.primary else Color.Gray
        )
    }
}

@Composable
fun SetupFormSection(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    actionText: String? = null,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Color.White.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.75f)),
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(modifier = Modifier.size(36.dp), shape = RoundedCornerShape(8.dp), color = iconBg.copy(alpha = 0.85f)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, null, tint = iconTint, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color(0xFF0F172A))
                    Text(subtitle, fontSize = 12.sp, color = Color(0xFF334155), fontWeight = FontWeight.SemiBold)
                }
                if (actionText != null) {
                    Text(actionText, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
fun SetupTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    icon: ImageVector,
    keyboardType: KeyboardType = KeyboardType.Text,
    isRequired: Boolean = true,
    readOnly: Boolean = false
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFF0F172A),
                modifier = Modifier.padding(bottom = 6.dp)
            )
            if (isRequired && !readOnly) {
                Text(
                    text = " *",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Red,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            if (readOnly) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Locked",
                    tint = Color(0xFF64748B),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            readOnly = readOnly,
            enabled = !readOnly,
            placeholder = { Text(placeholder, fontSize = 13.sp, color = Color(0xFF475569), fontWeight = FontWeight.Medium) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            textStyle = LocalTextStyle.current.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = if (readOnly) Color(0xFF334155) else Color.Black
            ),
            leadingIcon = { Icon(icon, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) },
            trailingIcon = if (readOnly) {
                { Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp), tint = Color(0xFF64748B)) }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = Color.White.copy(alpha = 0.85f),
                disabledBorderColor = Color.White.copy(alpha = 0.65f),
                disabledContainerColor = Color.White.copy(alpha = 0.45f),
                disabledTextColor = Color(0xFF334155),
                disabledLeadingIconColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                focusedContainerColor = Color.White.copy(alpha = 0.85f),
                unfocusedContainerColor = Color.White.copy(alpha = 0.65f)
            ),
            singleLine = true
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupDropdownField(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(
            text = "$label *",
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFF0F172A),
            modifier = Modifier.padding(bottom = 6.dp)
        )
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
            OutlinedTextField(
                value = selected,
                onValueChange = {},
                readOnly = true,
                placeholder = { Text("Select", fontSize = 13.sp, color = Color(0xFF475569)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                leadingIcon = {
                    val icon = if (label.contains("Type")) Icons.Default.Bed else if (label.contains("Star")) Icons.Default.Star else Icons.Default.Map
                    Icon(icon, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                textStyle = LocalTextStyle.current.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.Black
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.85f),
                    focusedContainerColor = Color.White.copy(alpha = 0.85f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.65f)
                ),
                singleLine = true
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(Color.White)
            ) {
                options.forEach { selectionOption ->
                    DropdownMenuItem(
                        text = { Text(selectionOption, fontWeight = FontWeight.Bold, color = Color.Black) },
                        onClick = {
                            onSelect(selectionOption)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun HotelSetupPreview() {
    StayDeskTheme {
        HotelSetupScreen({}, {})
    }
}

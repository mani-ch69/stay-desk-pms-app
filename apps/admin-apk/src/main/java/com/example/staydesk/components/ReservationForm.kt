package com.example.staydesk.ui.common

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.content.Intent
import android.widget.Toast
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.staydesk.ui.theme.StayDeskGlass
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.staydesk.data.model.*
import com.example.staydesk.ui.common.DateDisplayBox
import com.example.staydesk.ui.common.TimeDisplayBox
import com.example.staydesk.ui.waiter.BookingAccordionSection
import com.example.staydesk.ui.waiter.SimpleCounter
import com.example.staydesk.ui.waiter.SimpleDropdown
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

data class CountryCodeItem(
    val code: String,
    val countryName: String,
    val flagEmoji: String,
    val isoCode: String
)

val defaultCountryList = listOf(
    CountryCodeItem("+91", "India", "🇮🇳", "IN"),
    CountryCodeItem("+1", "United States", "🇺🇸", "US"),
    CountryCodeItem("+44", "United Kingdom", "🇬🇧", "GB"),
    CountryCodeItem("+971", "UAE", "🇦🇪", "AE"),
    CountryCodeItem("+966", "Saudi Arabia", "🇸🇦", "SA"),
    CountryCodeItem("+61", "Australia", "🇦🇺", "AU"),
    CountryCodeItem("+65", "Singapore", "🇸🇬", "SG"),
    CountryCodeItem("+977", "Nepal", "🇳🇵", "NP"),
    CountryCodeItem("+880", "Bangladesh", "🇧🇩", "BD")
)

/**
 * Reusable Reservation Form Content
 * This component contains only the form fields and logic, making it easy to embed anywhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReservationFormContent(
    rooms: List<Room>,
    allBookings: List<Booking>,
    initialBooking: Booking? = null,
    onDataChanged: (Booking) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    val df = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val hotelId by com.example.staydesk.data.HotelSession.hotelId.collectAsState()

    // --- AUTO DETECT COUNTRY CODE ---
    val detectedCountryCode = remember(context) {
        try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
            val simCountry = tm?.simCountryIso?.uppercase(Locale.ROOT)
            val localeCountry = context.resources.configuration.locales[0].country.uppercase(Locale.ROOT)
            val countryIso = if (!simCountry.isNullOrBlank()) simCountry else localeCountry
            defaultCountryList.find { it.isoCode == countryIso } ?: defaultCountryList[0]
        } catch (e: Exception) {
            defaultCountryList[0]
        }
    }

    // --- FORM STATE ---
    val initialRawPhone = initialBooking?.guestPhone ?: ""
    val initialSelectedCountry = remember(initialRawPhone) {
        defaultCountryList.find { initialRawPhone.startsWith(it.code) } ?: detectedCountryCode
    }
    val initialPhoneDigits = remember(initialRawPhone, initialSelectedCountry) {
        if (initialRawPhone.startsWith(initialSelectedCountry.code)) {
            initialRawPhone.removePrefix(initialSelectedCountry.code).trim().filter { it.isDigit() }
        } else {
            initialRawPhone.filter { it.isDigit() }
        }
    }

    var selectedCountry by remember(initialBooking) { mutableStateOf(initialSelectedCountry) }
    var phoneDigits by remember(initialBooking) { mutableStateOf(initialPhoneDigits.take(10)) }

    val guestPhone = remember(selectedCountry, phoneDigits) {
        if (phoneDigits.isNotBlank()) "${selectedCountry.code} $phoneDigits" else ""
    }
    val isPhoneValid = phoneDigits.length == 10
    val isPhoneEntered = phoneDigits.isNotEmpty()

    var guestName by remember(initialBooking) { mutableStateOf(initialBooking?.guestName ?: "") }
    var bookingDate by remember(initialBooking) { mutableLongStateOf(initialBooking?.timestamp ?: System.currentTimeMillis()) }
    var checkInDate by remember(initialBooking) { mutableLongStateOf(initialBooking?.checkInDate ?: DateRangeUtils.getNoonTimestamp(System.currentTimeMillis())) }
    var checkOutDate by remember(initialBooking) { mutableLongStateOf(initialBooking?.checkOutDate ?: (DateRangeUtils.getNoonTimestamp(System.currentTimeMillis()) + 86400000L)) }
    
    var checkInTimeStr by remember(initialBooking, checkInDate) {
        val cal = Calendar.getInstance().apply { timeInMillis = checkInDate }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val min = cal.get(Calendar.MINUTE)
        mutableStateOf(String.format(Locale.getDefault(), "%02d:%02d", hour, min))
    }
    
    var checkOutTimeStr by remember(initialBooking, checkOutDate) {
        val cal = Calendar.getInstance().apply { timeInMillis = checkOutDate }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val min = cal.get(Calendar.MINUTE)
        mutableStateOf(String.format(Locale.getDefault(), "%02d:%02d", hour, min))
    }
    
    // --- LIVE ROOMS & AVAILABILITY LOGIC ---
    val liveRooms by com.example.staydesk.data.RoomRepository.rooms.collectAsState()
    val effectiveRooms = remember(rooms, liveRooms) {
        if (liveRooms.isNotEmpty()) liveRooms else rooms
    }
    val distinctTypes = remember(effectiveRooms) {
        effectiveRooms.map { it.roomType.trim() }.filter { it.isNotBlank() }.distinct()
    }

    val availabilityMap = remember(checkInDate, checkOutDate, allBookings, effectiveRooms, initialBooking, distinctTypes) {
        val map = mutableMapOf<String, Int>()
        distinctTypes.forEach { type ->
            val totalRoomsOfType = effectiveRooms
                .filter { it.roomType.trim().equals(type, ignoreCase = true) }
                .sumOf { it.totalUnits.coerceAtLeast(1) }
            val overlappingBookings = allBookings.filter { b ->
                if (b.status == BookingStatus.CANCELLED || b.id == initialBooking?.id) return@filter false
                val isMatchingType = b.roomType.trim().equals(type, ignoreCase = true) ||
                    effectiveRooms.find { it.roomNumber.trim().equals(b.roomNumber.trim(), ignoreCase = true) }
                        ?.roomType?.trim()?.equals(type, ignoreCase = true) == true
                isMatchingType && b.checkInDate < checkOutDate && b.checkOutDate > checkInDate
            }
            val bookedUnits = overlappingBookings.sumOf { it.roomQuantity.coerceAtLeast(1) }
            map[type] = (totalRoomsOfType - bookedUnits).coerceAtLeast(0)
        }
        map
    }

    var selectedType by remember(initialBooking) { 
        mutableStateOf(
            initialBooking?.roomType?.trim()?.ifBlank { null }
            ?: initialBooking?.roomNumber?.let { rn -> effectiveRooms.find { it.roomNumber == rn }?.roomType } 
            ?: availabilityMap.entries.find { it.value > 0 }?.key ?: distinctTypes.firstOrNull() ?: ""
        ) 
    }

    LaunchedEffect(distinctTypes, availabilityMap) {
        if (distinctTypes.isNotEmpty() && (selectedType.isBlank() || selectedType !in distinctTypes)) {
            val preferred = availabilityMap.entries.find { it.value > 0 }?.key
                ?: distinctTypes.firstOrNull()
                ?: ""
            selectedType = preferred
        }
    }
    
    var roomQuantity by remember(initialBooking) { mutableIntStateOf(initialBooking?.roomQuantity ?: 1) }
    
    val selectedRoom = remember(selectedType, effectiveRooms) { effectiveRooms.find { it.roomType.trim().equals(selectedType.trim(), ignoreCase = true) } }
    val maxAdultsLimit = selectedRoom?.maxAdults ?: 5
    val maxChildrenLimit = selectedRoom?.maxChildren ?: 5
    val maxTotalLimit = selectedRoom?.maxGuests ?: 10

    var adults by remember(initialBooking) { mutableIntStateOf(initialBooking?.numberOfGuests?.coerceAtMost(maxAdultsLimit) ?: 2) }
    var children by remember(initialBooking) { mutableIntStateOf(0) }
    var isManualRentOverride by remember(initialBooking) { mutableStateOf((initialBooking?.roomRent ?: 0.0) > 0.0) }
    var roomRent by remember(initialBooking) { mutableStateOf(initialBooking?.roomRent?.takeIf { it > 0.0 }?.toInt()?.toString() ?: "") }
    var advancePaid by remember(initialBooking) { mutableStateOf(initialBooking?.advancePaid?.takeIf { it > 0.0 }?.toInt()?.toString() ?: "") }
    var paymentMode by remember(initialBooking) { mutableStateOf(initialBooking?.paymentMode ?: "UPI") }
    
    var idType by remember(initialBooking) { mutableStateOf(initialBooking?.guestIdentities?.firstOrNull()?.idType ?: "Aadhar Card") }
    var idNumber by remember(initialBooking) { mutableStateOf(initialBooking?.guestIdentities?.firstOrNull()?.idNumber ?: "") }
    var guestAddress by remember(initialBooking) { mutableStateOf(initialBooking?.guestAddress ?: "") }
    var specialRequests by remember(initialBooking) { mutableStateOf("") }
    var selectedAgent by remember(initialBooking) { mutableStateOf(initialBooking?.bookingAgent ?: "Manual Reservation") }

    val propertyConfig by com.example.staydesk.data.PropertyConfigRepository.config.collectAsState()

    // --- CALCULATIONS & AUTOMATIC GST SLABS ---
    // Each pricing cycle runs from 12:00 PM check-in to next day 12:00 PM check-out
    val nights by remember(checkInDate, checkOutDate) {
        derivedStateOf {
            val inStart = Calendar.getInstance().apply {
                timeInMillis = checkInDate
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val outStart = Calendar.getInstance().apply {
                timeInMillis = checkOutDate
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val dayDiff = kotlin.math.round((outStart - inStart) / 86400000.0).toInt()
            if (dayDiff <= 0) 1 else dayDiff
        }
    }
    val pricePerNight = roomRent.toDoubleOrNull() ?: 0.0
    val subtotal = pricePerNight * nights * roomQuantity

    // Auto GST Slab (Inclusive): ₹0-1000 -> 0%, ₹1001-7500 -> 5%, >7500 -> 18%
    val autoGstRatePercent = when {
        pricePerNight <= 1000.0 -> 0
        pricePerNight <= 7500.0 -> 5
        else -> 18
    }

    val totalAmount = subtotal
    val gstTaxVal = if (autoGstRatePercent > 0) totalAmount - (totalAmount / (1.0 + autoGstRatePercent / 100.0)) else 0.0
    val advanceVal = (advancePaid.toDoubleOrNull() ?: 0.0)
    val remaining = (totalAmount - advanceVal).coerceAtLeast(0.0)

    // --- UI STATE ---
    var expandedSection by remember { mutableStateOf("stay") }
    var showRangePicker by remember { mutableStateOf(false) }
    var showBookingDatePicker by remember { mutableStateOf(false) }

    // ALL HOTEL ROOMS COMPUTATION (101 to 150)
    val allHotelRooms = remember(effectiveRooms) {
        val result = mutableListOf<String>()
        effectiveRooms.forEach { r ->
            val cleanNo = r.roomNumber.removePrefix("Room ").trim()
            if (cleanNo.isNotBlank()) result.add(cleanNo)
        }
        val default101To150 = (101..150).map { it.toString() }
        (result + default101To150).distinct().sortedBy { it.toIntOrNull() ?: 999 }
    }

    val bookedRoomNumbers = remember(allBookings, checkInDate, checkOutDate, initialBooking) {
        allBookings.filter { b ->
            if (b.status == BookingStatus.CANCELLED || b.id == initialBooking?.id) return@filter false
            b.checkInDate < checkOutDate && b.checkOutDate > checkInDate
        }.flatMap { b ->
            b.roomNumber.split(",").map { it.trim().removePrefix("Room ").trim() }
        }.toSet()
    }

    val closedRoomNumbers = remember(effectiveRooms) {
        effectiveRooms.filter { !it.isAvailable }.map { it.roomNumber.trim().removePrefix("Room ").trim() }.toSet()
    }

    val availableCandidateRooms = remember(allHotelRooms, bookedRoomNumbers, closedRoomNumbers) {
        allHotelRooms.filter { it !in bookedRoomNumbers && it !in closedRoomNumbers }
    }

    var manualSelectedRoomNumber by remember(initialBooking) {
        mutableStateOf(
            initialBooking?.roomNumber?.split(",")?.firstOrNull()?.trim()?.removePrefix("Room ")?.trim()?.ifBlank { null }
            ?: availableCandidateRooms.firstOrNull()
            ?: allHotelRooms.firstOrNull()
            ?: "101"
        )
    }

    LaunchedEffect(availableCandidateRooms) {
        if (manualSelectedRoomNumber !in availableCandidateRooms && availableCandidateRooms.isNotEmpty()) {
            manualSelectedRoomNumber = availableCandidateRooms.first()
        }
    }

    val assignedRoomNumbers = remember(manualSelectedRoomNumber, availableCandidateRooms, allHotelRooms, roomQuantity) {
        val base = if (manualSelectedRoomNumber.isNotBlank()) manualSelectedRoomNumber else (availableCandidateRooms.firstOrNull() ?: "101")
        val extra = availableCandidateRooms.filter { it != base }
        val combined = (listOf(base) + extra).take(roomQuantity)
        if (combined.isEmpty()) listOf("101") else combined
    }

    val assignedRoomString = remember(assignedRoomNumbers) {
        if (assignedRoomNumbers.isNotEmpty()) assignedRoomNumbers.joinToString(", ") else "101"
    }

    LaunchedEffect(
        checkInDate,
        checkOutDate,
        adults,
        children,
        manualSelectedRoomNumber,
        effectiveRooms,
        propertyConfig.calendarDates
    ) {
        if (!isManualRentOverride) {
            val matchedRoom = effectiveRooms.find {
                it.roomNumber.removePrefix("Room ").trim().equals(manualSelectedRoomNumber, ignoreCase = true)
            } ?: selectedRoom
            val fallbackBase = matchedRoom?.basePrice?.takeIf { it > 0.0 } ?: 1500.0
            val resolved = com.example.staydesk.data.PropertyConfigRepository.calculateStayNightlyRate(
                checkInMillis = checkInDate,
                checkOutMillis = checkOutDate,
                guestsCount = (adults + children).coerceAtLeast(1),
                defaultBasePrice = fallbackBase,
                calendarDates = propertyConfig.calendarDates
            )
            if (resolved > 0.0) {
                roomRent = resolved.toInt().toString()
            }
        }
    }

    // Notify parent on any change
    LaunchedEffect(guestName, guestPhone, guestAddress, bookingDate, checkInDate, checkOutDate, selectedType, roomQuantity, assignedRoomString, adults, children, roomRent, advancePaid, paymentMode, idType, idNumber, specialRequests, selectedAgent, effectiveRooms) {
        onDataChanged(Booking(
            id = initialBooking?.id ?: "",
            bookingNumber = initialBooking?.bookingNumber ?: "",
            hotelId = hotelId ?: "",
            roomNumber = assignedRoomString,
            roomType = selectedType,
            roomQuantity = roomQuantity,
            guestName = guestName,
            guestPhone = guestPhone,
            guestAddress = guestAddress,
            checkInDate = checkInDate,
            checkOutDate = checkOutDate,
            roomRent = pricePerNight,
            totalAmount = totalAmount,
            advancePaid = advanceVal,
            paymentMode = paymentMode,
            discount = 0.0,
            isFullPay = false,
            numberOfGuests = adults + children,
            guestIdentities = listOf(GuestIdentity(idType = idType, idNumber = idNumber)),
            status = initialBooking?.status ?: BookingStatus.BOOKED,
            bookingAgent = selectedAgent,
            timestamp = bookingDate
        ))
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // BOOKING DATE (Editable Card with Shadow)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showBookingDatePicker = true },
            colors = StayDeskGlass.cardColors(),
            shape = RoundedCornerShape(12.dp),
            elevation = StayDeskGlass.cardElevation(),
            border = StayDeskGlass.cardBorder()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFF1F5F9)
                ) {
                    Icon(
                        Icons.Default.Event, 
                        contentDescription = null, 
                        tint = Color(0xFF1976D2), 
                        modifier = Modifier.padding(8.dp)
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Booking Date (Click to Change)", 
                        fontSize = 12.sp, 
                        color = Color.Gray,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = df.format(Date(bookingDate)),
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp,
                        color = Color(0xFF1E293B)
                    )
                }
                Icon(Icons.Default.Edit, null, tint = Color.LightGray, modifier = Modifier.size(18.dp))
            }
        }

        // STAY DETAILS
        BookingAccordionSection("Stay Details *", Icons.Default.CalendarMonth, expandedSection == "stay", { expandedSection = if(expandedSection == "stay") "" else "stay" }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateDisplayBox("Check-in *", df.format(Date(checkInDate)), { showRangePicker = true }, Modifier.weight(1f))
                    DateDisplayBox("Check-out *", df.format(Date(checkOutDate)), { showRangePicker = true }, Modifier.weight(1f))
                }
                
                // AVAILABLE ROOMS DROPDOWN (User can pick available room directly)
                var roomDropExpanded by remember { mutableStateOf(false) }
                val isSelectedAvail = manualSelectedRoomNumber in availableCandidateRooms
                val isSelectedClosed = manualSelectedRoomNumber in closedRoomNumbers

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ExposedDropdownMenuBox(
                        expanded = roomDropExpanded,
                        onExpandedChange = { roomDropExpanded = !roomDropExpanded }
                    ) {
                        OutlinedTextField(
                            value = if (manualSelectedRoomNumber.isBlank()) "Select Room" else "Room $manualSelectedRoomNumber",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Available Room Selection *", fontWeight = FontWeight.Bold) },
                            textStyle = LocalTextStyle.current.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp,
                                color = Color(0xFF0F172A)
                            ),
                            leadingIcon = {
                                Icon(Icons.Default.MeetingRoom, contentDescription = "Room Number", tint = MaterialTheme.colorScheme.primary)
                            },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(roomDropExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = roomDropExpanded,
                            onDismissRequest = { roomDropExpanded = false },
                            modifier = Modifier.background(Color.White)
                        ) {
                            allHotelRooms.forEach { roomNum ->
                                val isClosed = roomNum in closedRoomNumbers
                                val isBooked = roomNum in bookedRoomNumbers
                                val isAvail = !isClosed && !isBooked

                                val badgeText = when {
                                    isClosed -> "Closed"
                                    isBooked -> "Booked"
                                    else -> "Available"
                                }

                                val badgeBg = when {
                                    isClosed -> Color(0xFFFFF7ED)
                                    isBooked -> Color(0xFFFFEBEE)
                                    else -> Color(0xFFE8F5E9)
                                }

                                val badgeTextColor = when {
                                    isClosed -> Color(0xFFEA580C)
                                    isBooked -> Color(0xFFDC2626)
                                    else -> Color(0xFF16A34A)
                                }

                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Room $roomNum",
                                                fontWeight = if (manualSelectedRoomNumber == roomNum) FontWeight.Black else FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = Color.Black
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = badgeBg
                                            ) {
                                                Text(
                                                    text = badgeText,
                                                    color = badgeTextColor,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        manualSelectedRoomNumber = roomNum
                                        roomDropExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    if (manualSelectedRoomNumber.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                        ) {
                            if (isSelectedAvail) {
                                Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF16A34A), modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Room $manualSelectedRoomNumber is Available (${availableCandidateRooms.size} total free)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF16A34A)
                                )
                            } else if (isSelectedClosed) {
                                Icon(Icons.Default.Block, null, tint = Color(0xFFEA580C), modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Room $manualSelectedRoomNumber is Closed (Switched OFF in Room Detail)!",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFEA580C)
                                )
                            } else {
                                Icon(Icons.Default.Error, null, tint = Color.Red, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Room $manualSelectedRoomNumber is Booked for selected dates!",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Red
                                )
                            }
                        }
                    }
                }

                // Room Quantity (Unit) Selection
                val maxUnitsAvailable = availableCandidateRooms.size.coerceAtLeast(1)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Room Quantity (Units) *", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    SimpleCounter(
                        value = roomQuantity,
                        maxValue = maxUnitsAvailable,
                        onValueChange = { roomQuantity = it }
                    )
                    if (availableCandidateRooms.isNotEmpty()) {
                        Text("Available for selected dates: ${availableCandidateRooms.size} Rooms", fontSize = 11.sp, color = Color(0xFF2E7D32), fontWeight = FontWeight.Medium)
                    } else {
                        Text("No rooms available for selected dates", fontSize = 11.sp, color = Color.Red, fontWeight = FontWeight.Medium)
                    }
                }

                // NUMBER OF GUESTS
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Total Guests *", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    SimpleCounter(
                        value = adults,
                        maxValue = maxTotalLimit,
                        onValueChange = { adults = it }
                    )
                }
            }
        }

        // GUEST DETAILS
        BookingAccordionSection("Guest Details *", Icons.Default.Person, expandedSection == "guest", { expandedSection = if(expandedSection == "guest") "" else "guest" }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = guestName, onValueChange = { guestName = it }, label = { Text("Guest Name *") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp))
                
                // Country Code Picker + 10-Digit Mobile Input
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Mobile Number *", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        var countryDropExpanded by remember { mutableStateOf(false) }
                        ExposedDropdownMenuBox(
                            expanded = countryDropExpanded,
                            onExpandedChange = { countryDropExpanded = !countryDropExpanded },
                            modifier = Modifier.width(115.dp)
                        ) {
                            OutlinedTextField(
                                value = "${selectedCountry.flagEmoji} ${selectedCountry.code}",
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(countryDropExpanded) },
                                modifier = Modifier.menuAnchor(),
                                shape = RoundedCornerShape(8.dp),
                                singleLine = true
                            )
                            ExposedDropdownMenu(
                                expanded = countryDropExpanded,
                                onDismissRequest = { countryDropExpanded = false }
                            ) {
                                defaultCountryList.forEach { country ->
                                    DropdownMenuItem(
                                        text = { Text("${country.flagEmoji} ${country.countryName} (${country.code})", fontSize = 13.sp) },
                                        onClick = {
                                            selectedCountry = country
                                            countryDropExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = phoneDigits,
                            onValueChange = { newDigits ->
                                val digitsOnly = newDigits.filter { it.isDigit() }.take(10)
                                phoneDigits = digitsOnly
                            },
                            placeholder = { Text("9876543210") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            singleLine = true,
                            isError = isPhoneEntered && !isPhoneValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }

                    if (isPhoneEntered && !isPhoneValid) {
                        Text(
                            text = "Incorrect Mobile Number! (Must be exactly 10 digits)",
                            fontSize = 11.sp,
                            color = Color(0xFFD32F2F),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                        )
                    }
                }

                // Guest Address Box
                OutlinedTextField(
                    value = guestAddress,
                    onValueChange = { guestAddress = it },
                    label = { Text("Guest Address") },
                    placeholder = { Text("Enter Guest Address", fontSize = 13.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.LocationOn, contentDescription = "Guest Address", tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                HorizontalDivider(color = Color.LightGray.copy(alpha = 0.4f), modifier = Modifier.padding(vertical = 4.dp))

                // AADHAAR CARD / ID NUMBER INSIDE GUEST DETAILS
                Text(
                    text = "Aadhaar Card & ID Verification",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF0F172A)
                )

                // 2. AADHAAR NUMBER BOX & COPY BUTTON UNDERNEATH (SECOND)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Aadhaar Card Number",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF0F172A)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = idNumber,
                            onValueChange = { idNumber = it },
                            placeholder = { Text("Enter 12-Digit Aadhaar Number", fontSize = 13.sp, color = Color(0xFF64748B)) },
                            leadingIcon = {
                                Icon(Icons.Default.Badge, contentDescription = "Aadhaar Card", tint = MaterialTheme.colorScheme.primary)
                            },
                            singleLine = true,
                            maxLines = 1,
                            textStyle = LocalTextStyle.current.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp,
                                letterSpacing = 0.5.sp,
                                color = Color(0xFF0F172A)
                            ),
                            modifier = Modifier.weight(1f).height(54.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = Color.LightGray,
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White
                            )
                        )

                        // Copy Aadhaar Number Button
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                            modifier = Modifier.height(54.dp).width(48.dp).clickable {
                                if (idNumber.isNotBlank()) {
                                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(idNumber))
                                    Toast.makeText(context, "Aadhaar Number copied to clipboard!", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "No Aadhaar Number to copy", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "Copy Aadhaar Number",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // 3. SINGLE FULL-WIDTH LONG VERIFY BUTTON UNDERNEATH (THIRD)
                Button(
                    onClick = {
                        val url = "https://myaadhaarbeta.uidai.gov.in/check-aadhaar-validity/en"
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        try {
                            context.startActivity(intent)
                            Toast.makeText(context, "Opening UIDAI Aadhaar Validity Check Portal...", Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(context, "Unable to open verification portal", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                ) {
                    Icon(Icons.Default.Verified, contentDescription = "Verify Aadhaar", modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("VERIFY AADHAAR ON UIDAI PORTAL", fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.5.sp)
                }
            }
        }

        // PAYMENT DETAILS
        BookingAccordionSection("Payment Details *", Icons.Default.Wallet, expandedSection == "payment", { expandedSection = if(expandedSection == "payment") "" else "payment" }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = roomRent,
                    onValueChange = {
                        isManualRentOverride = true
                        roomRent = it
                    },
                    label = { Text("Room Rent (12:00 PM to Next Day 12:00 PM) *") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    prefix = { Text("₹ ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(value = advancePaid, onValueChange = { advancePaid = it }, label = { Text("Advance Pay (Optional)") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), prefix = { Text("₹ ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                
                // Financial Calculation Summary Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFFFF9C4),
                    border = BorderStroke(1.dp, Color(0xFFFFE082))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("Total Room Rent ($nights Night${if(nights > 1) "s" else ""})", fontSize = 12.sp, color = Color.DarkGray)
                            Text("₹ ${subtotal.toInt()}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("Incl. GST Tax ($autoGstRatePercent%)", fontSize = 12.sp, color = Color.DarkGray)
                            Text("₹ ${gstTaxVal.toInt()} (Included)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1976D2))
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = Color.Gray.copy(alpha = 0.3f))
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("Total Amount (GST Incl.)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("₹ ${totalAmount.toInt()}", fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color(0xFF1976D2))
                        }
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("Advance Pay", fontSize = 12.sp, color = Color.DarkGray)
                            Text("₹ ${advanceVal.toInt()}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color(0xFF2E7D32))
                        }
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("Remaining Amount", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFFD32F2F))
                            Text("₹ ${remaining.toInt()}", fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color(0xFFD32F2F))
                        }
                    }
                }
            }
        }

    // RANGE PICKER DIALOG
    if (showRangePicker) {
        val dateRangePickerState = rememberDateRangePickerState(initialSelectedStartDateMillis = checkInDate, initialSelectedEndDateMillis = checkOutDate)
        com.example.staydesk.ui.common.CommonDateRangePicker(state = dateRangePickerState, onDismiss = { showRangePicker = false }, onConfirm = { start, end -> 
            start?.let { checkInDate = DateRangeUtils.getNoonTimestamp(it) }
            end?.let { checkOutDate = DateRangeUtils.getNoonTimestamp(it) }
        })
    }

    if (showBookingDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = bookingDate)
        DatePickerDialog(
            onDismissRequest = { showBookingDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { bookingDate = it }
                    showBookingDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showBookingDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
}

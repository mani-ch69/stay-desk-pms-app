package com.example.staydesk.ui.common

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.BusinessDetailsRepository
import com.example.staydesk.data.HotelSession
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.data.model.GuestIdentity
import com.example.staydesk.data.model.Room
import com.example.staydesk.ui.theme.StayDeskGlass
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.round

data class CountryCodeItem(
    val code: String,
    val countryName: String,
    val flagEmoji: String,
    val isoCode: String
)

val defaultCountryList = listOf(
    CountryCodeItem("+91", "India", "IN", "IN"),
    CountryCodeItem("+1", "United States", "US", "US"),
    CountryCodeItem("+44", "United Kingdom", "UK", "GB"),
    CountryCodeItem("+971", "UAE", "AE", "AE"),
    CountryCodeItem("+65", "Singapore", "SG", "SG"),
    CountryCodeItem("+61", "Australia", "AU", "AU"),
    CountryCodeItem("+49", "Germany", "DE", "DE"),
    CountryCodeItem("+33", "France", "FR", "FR"),
    CountryCodeItem("+81", "Japan", "JP", "JP"),
    CountryCodeItem("+977", "Nepal", "NP", "NP"),
    CountryCodeItem("+880", "Bangladesh", "BD", "BD"),
    CountryCodeItem("+94", "Sri Lanka", "LK", "LK"),
    CountryCodeItem("+66", "Thailand", "TH", "TH"),
    CountryCodeItem("+60", "Malaysia", "MY", "MY"),
    CountryCodeItem("+966", "Saudi Arabia", "SA", "SA"),
    CountryCodeItem("+974", "Qatar", "QA", "QA")
)

private val WEB_ID_TYPES = listOf(
    "Aadhaar Card",
    "Passport",
    "Driving License",
    "Voter ID",
    "PAN Card",
    "Other"
)

private val WEB_BOOKING_SOURCES = listOf(
    "Direct / Walk-in",
    "Website",
    "Agoda",
    "Booking.com",
    "MakeMyTrip",
    "Goibibo",
    "Expedia",
    "Travel Agent",
    "Phone Booking",
    "Other"
)

private fun formatTime12h(hhmm: String): String {
    val parts = hhmm.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: 12
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val period = if (h >= 12) "PM" else "AM"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return String.format(Locale.US, "%d:%02d %s", h12, m, period)
}

private fun combineDateAndTime(dateMillis: Long, hhmm: String): Long {
    val parts = hhmm.split(":")
    val h = (parts.getOrNull(0)?.toIntOrNull() ?: 12).coerceIn(0, 23)
    val m = (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
    return Calendar.getInstance().apply {
        timeInMillis = if (dateMillis > 0L) dateMillis else System.currentTimeMillis()
        set(Calendar.HOUR_OF_DAY, h)
        set(Calendar.MINUTE, m)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun roundCurrency(amount: Double): Double = round(amount * 100.0) / 100.0

private fun formatInrPlain(amount: Double): String {
    val nf = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 0
    }
    return "₹${nf.format(amount)}"
}

/**
 * Admin Web-parity Reservation Form:
 * 01 Stay Details (Date range, Nights, Check-in/out times, Room Type, No. of Rooms, Adults, Children)
 * 02 Guest Details (Guest Name, Country code + Mobile, ID Type & ID Number)
 * 03 Agent Details (Booking Source, Commission % or ₹)
 * 04 Payment Details (Room Price, Discount %, GST Incl. Total, Advance Pay, Full Pay, Remaining Balance, Tax breakdown)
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
    val clipboardManager = LocalClipboardManager.current
    val df = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val hotelId by HotelSession.hotelId.collectAsState()
    val liveRooms by RoomRepository.rooms.collectAsState()
    val businessDetails by BusinessDetailsRepository.details.collectAsState()

    val effectiveRooms = remember(rooms, liveRooms) {
        if (liveRooms.isNotEmpty()) liveRooms else rooms
    }

    // --- 01 STAY DETAILS STATE ---
    val todayNoon = remember { DateRangeUtils.getNoonTimestamp(System.currentTimeMillis()) }
    var checkInDate by remember(initialBooking) {
        mutableLongStateOf(
            initialBooking?.checkInDate?.takeIf { it > 0L } ?: todayNoon
        )
    }
    var checkOutDate by remember(initialBooking) {
        mutableLongStateOf(
            initialBooking?.checkOutDate?.takeIf { it > 0L } ?: (todayNoon + 86400000L)
        )
    }
    var checkInTime by remember(initialBooking) {
        mutableStateOf(initialBooking?.checkInTime?.ifBlank { "13:00" } ?: "13:00")
    }
    var checkOutTime by remember(initialBooking) {
        mutableStateOf(initialBooking?.checkOutTime?.ifBlank { "11:00" } ?: "11:00")
    }

    val combinedCheckInMs = remember(checkInDate, checkInTime) { combineDateAndTime(checkInDate, checkInTime) }
    val combinedCheckOutMs = remember(checkOutDate, checkOutTime) { combineDateAndTime(checkOutDate, checkOutTime) }

    val nights = remember(checkInDate, checkOutDate) {
        val c1 = Calendar.getInstance().apply {
            timeInMillis = checkInDate
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val c2 = Calendar.getInstance().apply {
            timeInMillis = checkOutDate
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        round((c2 - c1) / 86400000.0).toInt().coerceAtLeast(1)
    }

    val roomCategories = remember(effectiveRooms) {
        effectiveRooms
            .groupBy { it.roomType.trim().ifBlank { "Room ${it.roomNumber}" } }
            .map { (typeName, group) ->
                val sample = group.first()
                val totalUnits = group.sumOf { it.totalUnits.coerceAtLeast(1) }
                sample.copy(
                    roomType = typeName,
                    totalUnits = totalUnits
                )
            }
    }

    val availabilityByType = remember(roomCategories, allBookings, combinedCheckInMs, combinedCheckOutMs, initialBooking) {
        roomCategories.associate { cat ->
            val bookedUnits = allBookings.filter { b ->
                if (b.status == BookingStatus.CANCELLED || b.id == initialBooking?.id) return@filter false
                val sameCategory = b.roomType.trim().equals(cat.roomType.trim(), ignoreCase = true) ||
                    (cat.roomNumber.isNotBlank() && b.roomNumber.trim().equals(cat.roomNumber.trim(), ignoreCase = true))
                sameCategory && b.checkInDate < combinedCheckOutMs && b.checkOutDate > combinedCheckInMs
            }.sumOf { it.roomQuantity.coerceAtLeast(1) }
            cat.roomType to (cat.totalUnits - bookedUnits).coerceAtLeast(0)
        }
    }

    var selectedRoomType by remember(initialBooking) {
        val seed = initialBooking?.roomType?.trim()?.takeIf { it.isNotEmpty() }
            ?: initialBooking?.roomNumber?.let { rn ->
                effectiveRooms.find { it.roomNumber.trim().equals(rn.trim(), ignoreCase = true) }?.roomType
            }
            ?: ""
        mutableStateOf(seed)
    }

    LaunchedEffect(roomCategories) {
        if (selectedRoomType.isBlank() && roomCategories.isNotEmpty()) {
            selectedRoomType = roomCategories.firstOrNull { (availabilityByType[it.roomType] ?: 0) > 0 }?.roomType
                ?: roomCategories.first().roomType
        }
    }

    val selectedCategoryRoom = remember(selectedRoomType, roomCategories) {
        roomCategories.find { it.roomType.equals(selectedRoomType, ignoreCase = true) }
    }
    val availableForSelected = (availabilityByType[selectedRoomType] ?: selectedCategoryRoom?.totalUnits ?: 1).coerceAtLeast(1)

    var roomQuantity by remember(initialBooking) {
        mutableIntStateOf((initialBooking?.roomQuantity ?: 1).coerceAtLeast(1))
    }
    var adults by remember(initialBooking) {
        mutableIntStateOf((initialBooking?.numberOfAdults ?: initialBooking?.numberOfGuests ?: 2).coerceIn(1, 10))
    }
    var children by remember(initialBooking) {
        mutableIntStateOf((initialBooking?.numberOfChildren ?: 0).coerceIn(0, 5))
    }

    // --- 02 GUEST DETAILS STATE ---
    val detectedCountry = remember(context) {
        runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
            val iso = tm?.simCountryIso?.uppercase(Locale.ROOT)?.ifBlank { null }
                ?: context.resources.configuration.locales[0].country.uppercase(Locale.ROOT)
            defaultCountryList.find { it.isoCode == iso } ?: defaultCountryList.first()
        }.getOrDefault(defaultCountryList.first())
    }
    val rawPhone = initialBooking?.guestPhone.orEmpty()
    val initCountry = remember(rawPhone) {
        defaultCountryList.find { rawPhone.trim().startsWith(it.code) } ?: detectedCountry
    }
    val initPhoneDigits = remember(rawPhone, initCountry) {
        if (rawPhone.trim().startsWith(initCountry.code)) {
            rawPhone.trim().removePrefix(initCountry.code).filter { it.isDigit() }
        } else {
            rawPhone.filter { it.isDigit() }
        }.take(10)
    }

    var guestName by remember(initialBooking) { mutableStateOf(initialBooking?.guestName.orEmpty()) }
    var selectedCountry by remember(initialBooking) { mutableStateOf(initCountry) }
    var phoneDigits by remember(initialBooking) { mutableStateOf(initPhoneDigits) }
    val guestPhone = remember(selectedCountry, phoneDigits) {
        if (phoneDigits.isNotBlank()) "${selectedCountry.code} $phoneDigits" else ""
    }

    var idType by remember(initialBooking) {
        val raw = initialBooking?.idType?.ifBlank { null }
            ?: initialBooking?.guestIdentities?.firstOrNull()?.idType?.ifBlank { null }
            ?: "Aadhaar Card"
        mutableStateOf(if (raw.equals("Aadhar Card", true)) "Aadhaar Card" else raw)
    }
    var idNumber by remember(initialBooking) {
        mutableStateOf(
            initialBooking?.idNumber?.ifBlank { null }
                ?: initialBooking?.guestIdentities?.firstOrNull()?.idNumber.orEmpty()
        )
    }

    // --- 03 AGENT DETAILS STATE ---
    var bookingSource by remember(initialBooking) {
        val seed = initialBooking?.bookingSource?.ifBlank { null }
            ?: initialBooking?.bookingAgent?.takeIf { it.isNotBlank() && it != "Manual Booking" }
            ?: "Direct / Walk-in"
        mutableStateOf(seed)
    }
    var commission by remember(initialBooking) {
        mutableStateOf(initialBooking?.commission?.ifBlank { "0%" } ?: "0%")
    }

    // --- 04 PAYMENT DETAILS STATE ---
    var rentManuallyEdited by remember(initialBooking) {
        mutableStateOf((initialBooking?.roomRent ?: 0.0) > 0.0)
    }
    var roomRentText by remember(initialBooking) {
        val seed = initialBooking?.roomRent?.takeIf { it > 0.0 }
        mutableStateOf(seed?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: "1500")
    }
    LaunchedEffect(selectedCategoryRoom, rentManuallyEdited) {
        if (!rentManuallyEdited && selectedCategoryRoom != null && selectedCategoryRoom.basePrice > 0.0) {
            val bp = selectedCategoryRoom.basePrice
            roomRentText = if (bp % 1.0 == 0.0) bp.toInt().toString() else bp.toString()
        }
    }

    var discountText by remember(initialBooking) {
        val d = initialBooking?.discount ?: 0.0
        mutableStateOf(if (d % 1.0 == 0.0) d.toInt().toString() else d.toString())
    }
    var isFullPay by remember(initialBooking) { mutableStateOf(initialBooking?.isFullPay ?: false) }
    var advanceText by remember(initialBooking) {
        val adv = initialBooking?.advancePaid ?: 0.0
        mutableStateOf(if (adv <= 0.0) "0" else if (adv % 1.0 == 0.0) adv.toInt().toString() else adv.toString())
    }

    // --- EXACT ADMIN WEB TAX CALCULATION (taxUtils.js) ---
    val nightlyRent = (roomRentText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val discountPct = (discountText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val otherChargePct = 0.0 // Inclusive room tax matching web default

    val roomSubtotal = roundCurrency(nightlyRent * nights * roomQuantity)
    val discountAmount = roundCurrency(roomSubtotal * discountPct / 100.0)
    val discountedRoomSubtotal = roundCurrency((roomSubtotal - discountAmount).coerceAtLeast(0.0))
    val otherChargeAmount = roundCurrency(discountedRoomSubtotal * otherChargePct / 100.0)
    val amountBeforeTax = roundCurrency(discountedRoomSubtotal + otherChargeAmount)
    val gstRate = if (nightlyRent <= 7500.0) 5 else 18
    val gstAmount = roundCurrency(amountBeforeTax * gstRate / (100.0 + gstRate))
    val taxableAmount = roundCurrency(amountBeforeTax - gstAmount)
    val totalAmount = amountBeforeTax
    val itcEligible = gstRate == 18

    LaunchedEffect(isFullPay, totalAmount) {
        if (isFullPay) {
            advanceText = if (totalAmount % 1.0 == 0.0) totalAmount.toInt().toString() else totalAmount.toString()
        }
    }

    val advanceVal = (advanceText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val remainingAmount = roundCurrency((totalAmount - advanceVal).coerceAtLeast(0.0))

    var showRangePicker by remember { mutableStateOf(false) }

    fun openTimePicker(current: String, onPicked: (String) -> Unit) {
        val parts = current.split(":")
        val initH = (parts.getOrNull(0)?.toIntOrNull() ?: 12).coerceIn(0, 23)
        val initM = (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
        TimePickerDialog(context, { _, h, m ->
            onPicked(String.format(Locale.US, "%02d:%02d", h, m))
        }, initH, initM, false).show()
    }

    // Push live form state up to parent dialog
    LaunchedEffect(
        checkInDate, checkOutDate, checkInTime, checkOutTime,
        selectedRoomType, roomQuantity, adults, children,
        guestName, guestPhone, idType, idNumber,
        bookingSource, commission, nightlyRent, discountPct,
        totalAmount, advanceVal, isFullPay, gstRate, gstAmount, taxableAmount
    ) {
        val matchedRoomNumber = selectedCategoryRoom?.roomNumber?.ifBlank { "" }
            ?: initialBooking?.roomNumber?.ifBlank { "" }
            ?: "101"
        val resolvedCategoryId = selectedCategoryRoom?.roomNumber?.ifBlank { "" }
            ?: initialBooking?.roomCategoryId?.ifBlank { "" }
            ?: selectedRoomType
        val bNum = initialBooking?.bookingNumber.orEmpty()
        val invNum = initialBooking?.invoiceNumber?.ifBlank { null }
            ?: if (bNum.isNotBlank()) "INV-${bNum.takeLast(6).uppercase(Locale.ROOT)}" else ""

        onDataChanged(
            (initialBooking ?: Booking()).copy(
                hotelId = initialBooking?.hotelId?.ifBlank { hotelId ?: "Ganga_Homes_001" } ?: (hotelId ?: "Ganga_Homes_001"),
                bookingNumber = bNum,
                invoiceNumber = invNum,
                roomCategoryId = resolvedCategoryId,
                roomNumber = matchedRoomNumber,
                roomType = selectedRoomType.ifBlank { selectedCategoryRoom?.roomType ?: "Standard Room" },
                roomQuantity = roomQuantity,
                guestName = guestName,
                guestPhone = guestPhone,
                idType = idType,
                idNumber = idNumber,
                guestIdentities = listOf(GuestIdentity(idType = idType, idNumber = idNumber)),
                bookingSource = bookingSource,
                bookingAgent = bookingSource,
                commission = commission,
                checkInDate = combinedCheckInMs,
                checkOutDate = combinedCheckOutMs,
                checkInTime = checkInTime,
                checkOutTime = checkOutTime,
                checkInTimeLabel = formatTime12h(checkInTime),
                checkOutTimeLabel = formatTime12h(checkOutTime),
                numberOfAdults = adults,
                numberOfChildren = children,
                numberOfGuests = adults + children,
                roomRent = nightlyRent,
                roomSubtotal = roomSubtotal,
                discount = discountPct,
                discountAmount = discountAmount,
                otherChargePercent = otherChargePct,
                otherChargeAmount = otherChargeAmount,
                taxableAmount = taxableAmount,
                gstRate = gstRate,
                gstAmount = gstAmount,
                priceIncludesTax = true,
                itcEligible = itcEligible,
                totalAmount = totalAmount,
                advancePaid = advanceVal,
                isFullPay = isFullPay || (totalAmount > 0.0 && advanceVal >= totalAmount),
                status = initialBooking?.status ?: BookingStatus.BOOKED,
                timestamp = initialBooking?.timestamp ?: System.currentTimeMillis()
            )
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 01 STAY DETAILS
        WebSectionCard(
            number = "01",
            title = "Stay Details",
            subtitle = "Choose check-in / check-out date range and times"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = "${df.format(Date(checkInDate))} – ${df.format(Date(checkOutDate))}",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Check-in – Check-out Dates", fontSize = 11.sp) },
                    leadingIcon = { Icon(Icons.Default.DateRange, null, tint = MaterialTheme.colorScheme.primary) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showRangePicker = true },
                    enabled = false,
                    colors = OutlinedTextFieldDefaults.colors(
                        disabledTextColor = Color(0xFF0F172A),
                        disabledBorderColor = Color(0xFFCBD5E1),
                        disabledLabelColor = Color(0xFF475569),
                        disabledContainerColor = Color.White,
                        disabledLeadingIconColor = MaterialTheme.colorScheme.primary
                    ),
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = nights.toString(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Nights", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.width(74.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFFF8FAFC),
                        unfocusedContainerColor = Color(0xFFF8FAFC)
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TimePickerField(
                    label = "Check-in Time",
                    value = "${formatTime12h(checkInTime)} ($checkInTime)",
                    onClick = { openTimePicker(checkInTime) { checkInTime = it } },
                    modifier = Modifier.weight(1f)
                )
                TimePickerField(
                    label = "Check-out Time",
                    value = "${formatTime12h(checkOutTime)} ($checkOutTime)",
                    onClick = { openTimePicker(checkOutTime) { checkOutTime = it } },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Room Type Dropdown
                var roomMenuExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = roomMenuExpanded,
                    onExpandedChange = { roomMenuExpanded = !roomMenuExpanded },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = selectedRoomType.ifBlank { "Select type" },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Room Type", fontSize = 11.sp) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(roomMenuExpanded) },
                        singleLine = true,
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = Color.White,
                            focusedContainerColor = Color.White
                        )
                    )
                    ExposedDropdownMenu(
                        expanded = roomMenuExpanded,
                        onDismissRequest = { roomMenuExpanded = false }
                    ) {
                        roomCategories.forEach { cat ->
                            val free = availabilityByType[cat.roomType] ?: 0
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(cat.roomType, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = if (free > 0) " ($free free)" else " (Full)",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (free > 0) Color(0xFF16A34A) else Color(0xFFDC2626)
                                        )
                                    }
                                },
                                onClick = {
                                    selectedRoomType = cat.roomType
                                    if (!rentManuallyEdited && cat.basePrice > 0.0) {
                                        roomRentText = if (cat.basePrice % 1.0 == 0.0) cat.basePrice.toInt().toString() else cat.basePrice.toString()
                                    }
                                    roomMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                // No. of Rooms Dropdown
                var qtyExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = qtyExpanded,
                    onExpandedChange = { qtyExpanded = !qtyExpanded },
                    modifier = Modifier.width(120.dp)
                ) {
                    OutlinedTextField(
                        value = "$roomQuantity Room${if (roomQuantity > 1) "s" else ""}",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("No. of Rooms", fontSize = 11.sp) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(qtyExpanded) },
                        singleLine = true,
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = Color.White,
                            focusedContainerColor = Color.White
                        )
                    )
                    ExposedDropdownMenu(
                        expanded = qtyExpanded,
                        onDismissRequest = { qtyExpanded = false }
                    ) {
                        (1..availableForSelected.coerceAtLeast(roomQuantity).coerceAtMost(20)).forEach { q ->
                            DropdownMenuItem(
                                text = { Text("$q Room${if (q > 1) "s" else ""}") },
                                onClick = {
                                    roomQuantity = q
                                    qtyExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IntDropdownField(
                    label = "Adults",
                    value = adults,
                    range = 1..10,
                    unitSingular = "Adult",
                    unitPlural = "Adults",
                    onSelect = { adults = it },
                    modifier = Modifier.weight(1f)
                )
                IntDropdownField(
                    label = "Children",
                    value = children,
                    range = 0..5,
                    unitSingular = "Child",
                    unitPlural = "Children",
                    onSelect = { children = it },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 02 GUEST DETAILS
        WebSectionCard(
            number = "02",
            title = "Guest Details",
            subtitle = "Primary guest contact & ID info"
        ) {
            OutlinedTextField(
                value = guestName,
                onValueChange = { guestName = it },
                label = { Text("Guest Name *") },
                placeholder = { Text("Full name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = Color.White,
                    focusedContainerColor = Color.White
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                var codeExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = codeExpanded,
                    onExpandedChange = { codeExpanded = !codeExpanded },
                    modifier = Modifier.width(110.dp)
                ) {
                    OutlinedTextField(
                        value = "${selectedCountry.flagEmoji} ${selectedCountry.code}",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Code", fontSize = 11.sp) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(codeExpanded) },
                        singleLine = true,
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = Color.White,
                            focusedContainerColor = Color.White
                        )
                    )
                    ExposedDropdownMenu(
                        expanded = codeExpanded,
                        onDismissRequest = { codeExpanded = false }
                    ) {
                        defaultCountryList.forEach { c ->
                            DropdownMenuItem(
                                text = { Text("${c.flagEmoji} ${c.countryName} (${c.code})") },
                                onClick = {
                                    selectedCountry = c
                                    codeExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = phoneDigits,
                    onValueChange = { phoneDigits = it.filter { ch -> ch.isDigit() }.take(10) },
                    label = { Text("Mobile Number") },
                    placeholder = { Text("Mobile number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StringDropdownField(
                    label = "ID Type",
                    selected = idType,
                    options = WEB_ID_TYPES,
                    onSelect = { idType = it },
                    modifier = Modifier.width(136.dp)
                )
                OutlinedTextField(
                    value = idNumber,
                    onValueChange = { idNumber = it },
                    label = { Text("ID Number") },
                    placeholder = { Text("Enter ID number") },
                    singleLine = true,
                    trailingIcon = {
                        if (idNumber.isNotBlank()) {
                            IconButton(onClick = {
                                clipboardManager.setText(AnnotatedString(idNumber))
                                Toast.makeText(context, "ID Number copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy ID", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White
                    )
                )
            }

            if (idType.equals("Aadhaar Card", ignoreCase = true) && idNumber.isNotBlank()) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaadhaarbeta.uidai.gov.in/check-aadhaar-validity/en")))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFF16A34A), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Verify Aadhaar on UIDAI Portal", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16A34A))
                }
            }
        }

        // 03 AGENT DETAILS
        WebSectionCard(
            number = "03",
            title = "Agent Details",
            subtitle = "Source & commission parameters"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StringDropdownField(
                    label = "Booking Source",
                    selected = bookingSource,
                    options = WEB_BOOKING_SOURCES,
                    onSelect = { bookingSource = it },
                    modifier = Modifier.weight(1.2f)
                )
                OutlinedTextField(
                    value = commission,
                    onValueChange = { commission = it },
                    label = { Text("Commission (% or ₹)", fontSize = 11.sp) },
                    placeholder = { Text("e.g. 10% or ₹200") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White
                    )
                )
            }
        }

        // 04 PAYMENT DETAILS
        WebSectionCard(
            number = "04",
            title = "Payment Details",
            subtitle = "Room price, GST included total & advance"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = roomRentText,
                    onValueChange = {
                        rentManuallyEdited = true
                        roomRentText = it.filter { ch -> ch.isDigit() || ch == '.' }
                    },
                    label = { Text("Room Price (₹ / night)", fontSize = 11.sp) },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1.2f),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White
                    )
                )
                OutlinedTextField(
                    value = discountText,
                    onValueChange = { discountText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Discount (%)", fontSize = 11.sp) },
                    suffix = { Text("%") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(0.8f),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White
                    )
                )
            }

            // Total (GST Tax Included) — Blue Highlight Box
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFFFFFFF),
                border = BorderStroke(1.2.dp, Color(0xFF93C5FD))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Total (GST Tax Included)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1E40AF)
                    )
                    Text(
                        text = formatInrPlain(totalAmount),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF1D4ED8)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = advanceText,
                    onValueChange = {
                        isFullPay = false
                        advanceText = it.filter { ch -> ch.isDigit() || ch == '.' }
                    },
                    label = { Text("Advance Pay (₹)", fontSize = 11.sp) },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White
                    )
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { isFullPay = !isFullPay }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Checkbox(
                        checked = isFullPay,
                        onCheckedChange = { isFullPay = it }
                    )
                    Text("Full Pay\n(Pay now)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A), lineHeight = 14.sp)
                }
            }

            // Remaining Balance — Red Highlight Box
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFFFFFFF),
                border = BorderStroke(1.2.dp, Color(0xFFFCA5A5))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Remaining Balance (₹)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF991B1B)
                    )
                    Text(
                        text = formatInrPlain(remainingAmount),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFFDC2626)
                    )
                }
            }

            val halfRate = gstRate / 2.0
            val halfAmt = roundCurrency(gstAmount / 2.0)
            val halfLabel = if (halfRate % 1.0 == 0.0) halfRate.toInt().toString() else halfRate.toString()
            Text(
                text = "Total includes $gstRate% GST (${formatInrPlain(gstAmount)} — CGST $halfLabel%: ${formatInrPlain(halfAmt)} + SGST $halfLabel%: ${formatInrPlain(halfAmt)}). Taxable value: ${formatInrPlain(taxableAmount)}. ${if (itcEligible) "ITC available." else "ITC not available."}",
                fontSize = 11.5.sp,
                color = Color(0xFF475569),
                lineHeight = 16.sp
            )
        }
    }

    if (showRangePicker) {
        val dateRangePickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = checkInDate,
            initialSelectedEndDateMillis = checkOutDate
        )
        CommonDateRangePicker(
            state = dateRangePickerState,
            onDismiss = { showRangePicker = false },
            onConfirm = { start, end ->
                start?.let { checkInDate = DateRangeUtils.getNoonTimestamp(it) }
                end?.let { checkOutDate = DateRangeUtils.getNoonTimestamp(it) }
                showRangePicker = false
            }
        )
    }
}

@Composable
private fun WebSectionCard(
    number: String,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = StayDeskGlass.CardColor,
        border = StayDeskGlass.cardBorder(),
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = number,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                    Text(subtitle, fontSize = 11.sp, color = Color(0xFF64748B))
                }
            }
            content()
        }
    }
}

@Composable
private fun TimePickerField(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(label, fontSize = 11.sp, color = Color(0xFF475569), fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(10.dp),
            color = Color.White,
            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                Icon(Icons.Default.Schedule, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StringDropdownField(
    label: String,
    selected: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label, fontSize = 11.sp) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
            modifier = Modifier.menuAnchor().fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = Color.White,
                focusedContainerColor = Color.White
            )
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { opt ->
                DropdownMenuItem(
                    text = { Text(opt, fontSize = 13.sp) },
                    onClick = {
                        onSelect(opt)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntDropdownField(
    label: String,
    value: Int,
    range: IntRange,
    unitSingular: String,
    unitPlural: String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = "$value ${if (value == 1) unitSingular else unitPlural}",
            onValueChange = {},
            readOnly = true,
            label = { Text(label, fontSize = 11.sp) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
            modifier = Modifier.menuAnchor().fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = Color.White,
                focusedContainerColor = Color.White
            )
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            range.forEach { n ->
                DropdownMenuItem(
                    text = { Text("$n ${if (n == 1) unitSingular else unitPlural}") },
                    onClick = {
                        onSelect(n)
                        expanded = false
                    }
                )
            }
        }
    }
}

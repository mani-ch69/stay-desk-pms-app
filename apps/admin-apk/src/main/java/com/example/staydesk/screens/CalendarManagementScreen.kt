package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.staydesk.data.DateCalendarConfig
import com.example.staydesk.data.PropertyConfigRepository
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.data.model.Room
import com.example.staydesk.ui.theme.StayDeskTheme
import java.text.SimpleDateFormat
import java.util.*

enum class CalendarViewType {
    MONTH,
    ROOM_MATRIX
}

data class RoomMatrixItem(
    val category: String,
    val roomId: String,
    val displayName: String,
    val isAvailable: Boolean = true
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarManagementScreen(
    rooms: List<Room>,
    bookings: List<Booking>,
    onNewBookingClick: () -> Unit = {},
    calendarViewType: CalendarViewType = CalendarViewType.MONTH,
    onCalendarViewTypeChange: (CalendarViewType) -> Unit = {}
) {
    val liveRooms by com.example.staydesk.data.RoomRepository.rooms.collectAsState()
    val effectiveRooms = remember(rooms, liveRooms) {
        if (liveRooms.isNotEmpty()) liveRooms else rooms
    }

    var calendarMonth by remember { mutableStateOf(Calendar.getInstance()) }
    val sdfMonth = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()) }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        // MONTH NAVIGATOR TOOLBAR (Spacious Layout)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Previous Month Arrow (Left)
            IconButton(
                onClick = {
                    calendarMonth = (calendarMonth.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
                },
                modifier = Modifier
                    .size(38.dp)
                    .background(Color.White, CircleShape)
                    .border(1.dp, Color(0xFFCBD5E1), CircleShape)
            ) {
                Icon(Icons.Default.ChevronLeft, "Previous Month", tint = Color(0xFF0F172A))
            }

            // Centered Month Badge
            Surface(
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                color = Color.White,
                shadowElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CalendarToday,
                        null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = sdfMonth.format(calendarMonth.time),
                        fontWeight = FontWeight.Black,
                        fontSize = 15.sp,
                        color = Color(0xFF0F172A)
                    )
                }
            }

            // Next Month Arrow (Right)
            IconButton(
                onClick = {
                    calendarMonth = (calendarMonth.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                },
                modifier = Modifier
                    .size(38.dp)
                    .background(Color.White, CircleShape)
                    .border(1.dp, Color(0xFFCBD5E1), CircleShape)
            ) {
                Icon(Icons.Default.ChevronRight, "Next Month", tint = Color(0xFF0F172A))
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            CalendarMonthView(
                rooms = effectiveRooms,
                bookings = bookings,
                calendarMonth = calendarMonth
            )
        }
    }
}

// -----------------------------------------------------------------------------
// VIEW 1: MONTH CALENDAR VIEW (Original Calendar + Daily Booked Rooms Breakdown)
// -----------------------------------------------------------------------------
@Composable
fun CalendarMonthView(
    rooms: List<Room>,
    bookings: List<Booking>,
    calendarMonth: Calendar
) {
    var selectedDate by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedBookingForDetail by remember { mutableStateOf<Booking?>(null) }

    // Sync selectedDate with month navigation
    LaunchedEffect(calendarMonth) {
        val selCal = Calendar.getInstance().apply { timeInMillis = selectedDate }
        val isSameMonth = selCal.get(Calendar.YEAR) == calendarMonth.get(Calendar.YEAR) &&
                selCal.get(Calendar.MONTH) == calendarMonth.get(Calendar.MONTH)
        if (!isSameMonth) {
            val today = Calendar.getInstance()
            if (today.get(Calendar.YEAR) == calendarMonth.get(Calendar.YEAR) &&
                today.get(Calendar.MONTH) == calendarMonth.get(Calendar.MONTH)
            ) {
                selectedDate = today.timeInMillis
            } else {
                selectedDate = (calendarMonth.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                }.timeInMillis
            }
        }
    }

    val context = LocalContext.current
    val propertyConfig by PropertyConfigRepository.config.collectAsState()

    val sdfSelected = remember { SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()) }
    val sdfDateKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val sdfTime = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val sdfDateShort = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }

    val selectedDateKey = remember(selectedDate) { sdfDateKey.format(Date(selectedDate)) }
    val defaultBaseRate = remember(rooms) {
        rooms.firstOrNull { it.basePrice > 0.0 }?.basePrice ?: 1500.0
    }
    val savedDateConfig = remember(propertyConfig.calendarDates, selectedDateKey, defaultBaseRate) {
        propertyConfig.calendarDates[selectedDateKey] ?: DateCalendarConfig(
            isOpen = true,
            basePrice = defaultBaseRate,
            twoPeopleIncreasePct = 20.0,
            threePeopleIncreasePct = 15.0,
            fourPeopleIncreasePct = 10.0
        )
    }

    var isDateOpen by remember(selectedDateKey, savedDateConfig.isOpen) { mutableStateOf(savedDateConfig.isOpen) }
    var basePriceInput by remember(selectedDateKey, savedDateConfig.basePrice) {
        mutableStateOf(savedDateConfig.basePrice.toInt().toString())
    }
    var pct2Input by remember(selectedDateKey, savedDateConfig.twoPeopleIncreasePct) {
        mutableStateOf(savedDateConfig.twoPeopleIncreasePct.toInt().toString())
    }
    var pct3Input by remember(selectedDateKey, savedDateConfig.threePeopleIncreasePct) {
        mutableStateOf(savedDateConfig.threePeopleIncreasePct.toInt().toString())
    }
    var pct4Input by remember(selectedDateKey, savedDateConfig.fourPeopleIncreasePct) {
        mutableStateOf(savedDateConfig.fourPeopleIncreasePct.toInt().toString())
    }

    // All bookings active on the selected date
    val bookingsForSelectedDate by remember(bookings, selectedDate) {
        derivedStateOf {
            val selStart = startOfDay(selectedDate)
            val selEnd = endOfDay(selectedDate)
            bookings.filter { b ->
                if (b.status == BookingStatus.CANCELLED) return@filter false
                val checkInTime = if (b.checkInDate > 0L) b.checkInDate else b.timestamp
                val checkOutTime = if (b.checkOutDate >= checkInTime) b.checkOutDate else (checkInTime + 86400000L)
                val checkIn = startOfDay(checkInTime)
                val checkOut = endOfDay(checkOutTime)
                checkIn <= selEnd && checkOut >= selStart
            }
        }
    }

    // Single unified scrollable view so all booked rooms can be viewed without getting cut off
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 80.dp)
    ) {
        // 1. Monthly Calendar Grid Card
        item {
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color.White,
                shadowElevation = 1.dp
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    // Week Days Headers
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach {
                            Text(
                                text = it,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                fontSize = 11.sp,
                                color = Color(0xFF64748B),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    val dates = getDatesForMonth(calendarMonth)
                    dates.chunked(7).forEach { week ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            week.forEach { date ->
                                if (date == null) {
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    val cal = Calendar.getInstance().apply { time = date }
                                    val isSelected = isSameDay(cal, Calendar.getInstance().apply { timeInMillis = selectedDate })
                                    val isToday = isSameDay(cal, Calendar.getInstance())
                                    val isWeekend = cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY

                                    val calDayStart = startOfDay(cal.timeInMillis)
                                    val calDayEnd = endOfDay(cal.timeInMillis)
                                    val startOfToday = startOfDay(System.currentTimeMillis())
                                    val isPastDate = calDayStart < startOfToday

                                    val activeBookingsOnDate = bookings.filter { b ->
                                        if (b.status == BookingStatus.CANCELLED) return@filter false
                                        val bCi = startOfDay(if (b.checkInDate > 0L) b.checkInDate else b.timestamp)
                                        val bCo = maxOf(startOfDay(b.checkOutDate), bCi + 86400000L)
                                        val nCi = calDayStart
                                        val nCo = nCi + 86400000L
                                        
                                        // Overlap logic: (nCi < bCo) && (nCo > bCi)
                                        (nCi < bCo) && (nCo > bCi)
                                    }

                                    val hasCheckIn = activeBookingsOnDate.any { b ->
                                        val cIn = startOfDay(if (b.checkInDate > 0L) b.checkInDate else b.timestamp)
                                        calDayStart == cIn
                                    }
                                    val hasCheckOut = activeBookingsOnDate.any { b ->
                                        val cIn = startOfDay(if (b.checkInDate > 0L) b.checkInDate else b.timestamp)
                                        val cOut = startOfDay(if (b.checkOutDate >= cIn) b.checkOutDate else (cIn + 86400000L))
                                        calDayStart == cOut
                                    }
                                    val hasOccupied = activeBookingsOnDate.any { b ->
                                        val cIn = startOfDay(if (b.checkInDate > 0L) b.checkInDate else b.timestamp)
                                        val cOut = startOfDay(if (b.checkOutDate >= cIn) b.checkOutDate else (cIn + 86400000L))
                                        calDayStart > cIn && calDayStart < cOut
                                    }

                                    val statusDots = mutableListOf<Color>()
                                    if (hasCheckIn) statusDots.add(Color(0xFF4CAF50))
                                    if (hasOccupied) statusDots.add(Color(0xFF0052FF))
                                    if (hasCheckOut) statusDots.add(Color(0xFFF57C00))
                                    val dayKey = sdfDateKey.format(date)
                                    if (propertyConfig.calendarDates[dayKey]?.isOpen == false) {
                                        statusDots.add(Color(0xFFDC2626))
                                    }

                                    CalendarDayCell(
                                        day = cal.get(Calendar.DAY_OF_MONTH),
                                        isToday = isToday,
                                        isSelected = isSelected,
                                        isWeekend = isWeekend,
                                        isPastDate = isPastDate,
                                        statusDots = statusDots,
                                        onClick = { selectedDate = cal.timeInMillis },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            if (week.size < 7) repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }

                    CalendarLegend()
                }
            }
        }

        // 2. Bookings on Selected Date (shown right below Calendar only when present)
        if (bookingsForSelectedDate.isNotEmpty()) {
            item {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Bookings on ${sdfSelected.format(Date(selectedDate))}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color(0xFF1E293B)
                        )
                        Text(
                            text = "${bookingsForSelectedDate.size} Booking(s) on this date",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = "${bookingsForSelectedDate.size} Booked",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            items(bookingsForSelectedDate, key = { it.id }) { booking ->
                val roomType = rooms.find { it.roomNumber == booking.roomNumber }?.roomType
                    ?: booking.roomType.ifBlank { "Room ${booking.roomNumber}".trim() }

                val isCheckIn = isSameDay(Calendar.getInstance().apply { timeInMillis = booking.checkInDate }, Calendar.getInstance().apply { timeInMillis = selectedDate })
                val isCheckOut = isSameDay(Calendar.getInstance().apply { timeInMillis = booking.checkOutDate }, Calendar.getInstance().apply { timeInMillis = selectedDate })

                val label: String
                val color: Color
                val icon: androidx.compose.ui.graphics.vector.ImageVector

                if (isCheckIn) {
                    label = "Check-in Today"
                    color = Color(0xFF16A34A)
                    icon = Icons.AutoMirrored.Filled.Login
                } else if (isCheckOut) {
                    label = "Check-out Today"
                    color = Color(0xFFEA580C)
                    icon = Icons.AutoMirrored.Filled.Logout
                } else {
                    label = "Stay / Occupied"
                    color = Color(0xFF0052FF)
                    icon = Icons.Default.Bed
                }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 5.dp)
                        .clickable { selectedBookingForDetail = booking },
                    shape = RoundedCornerShape(16.dp),
                    colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                    elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation(),
                    border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder()
                ) {
                    Row(modifier = Modifier.height(IntrinsicSize.Min).fillMaxWidth()) {
                        // Left Accent Color Stripe
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .fillMaxHeight()
                                .background(color)
                        )

                        Column(modifier = Modifier.padding(12.dp).fillMaxWidth()) {
                            // Top Row: Room Number Badge + Status Pill
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFEFF6FF),
                                    border = BorderStroke(1.dp, Color(0xFFBFDBFE))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.MeetingRoom, null, modifier = Modifier.size(14.dp), tint = Color(0xFF1D4ED8))
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = if (booking.roomNumber.isNotBlank()) {
                                                val prefix = if (booking.roomNumber.startsWith("Room", ignoreCase = true)) "" else "Room "
                                                val qtySuffix = if (booking.roomQuantity > 1) " (${booking.roomQuantity} Rooms)" else ""
                                                "$prefix${booking.roomNumber}$qtySuffix"
                                            } else {
                                                "Room (${booking.roomType.ifBlank { "Unassigned" }})"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = Color(0xFF1D4ED8)
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = color.copy(alpha = 0.12f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(icon, null, modifier = Modifier.size(12.dp), tint = color)
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = color
                                        )
                                    }
                                }
                            }

                            // Channel / Source badge for Multi-Channel iCal Sync
                            val channelRaw = booking.externalChannel.ifBlank {
                                booking.source.ifBlank { booking.bookingSource }
                            }
                            val channelLabel = com.example.staydesk.data.RoomRepository.channelDisplayLabel(channelRaw)
                            val channelColor = Color(com.example.staydesk.data.RoomRepository.channelColorHex(channelRaw))
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = channelColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, channelColor.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = if (booking.isExternalSync) "$channelLabel · Synced" else channelLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = channelColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }

                            Spacer(Modifier.height(8.dp))

                            // Guest Info & Rent
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = booking.guestName.ifBlank { "Guest" },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = Color(0xFF1E293B)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "$roomType • ${booking.numberOfGuests} Guests",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B)
                                        )
                                        if (booking.guestPhone.isNotBlank()) {
                                            Text(" • ", color = Color(0xFF94A3B8))
                                            Text(booking.guestPhone, fontSize = 12.sp, color = Color(0xFF64748B))
                                        }
                                    }
                                }

                                if (booking.totalAmount > 0.0) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "₹${booking.totalAmount.toInt()}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = Color(0xFF0F172A)
                                        )
                                        Text(
                                            text = if (booking.advancePaid > 0.0) "Paid ₹${booking.advancePaid.toInt()}" else "Unpaid",
                                            fontSize = 11.sp,
                                            color = if (booking.advancePaid > 0.0) Color(0xFF16A34A) else Color(0xFFDC2626)
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = Color(0xFFF1F5F9))
                            Spacer(Modifier.height(6.dp))

                            // Stay Timing
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val inStr = if (booking.checkInDate > 0L) "${sdfDateShort.format(Date(booking.checkInDate))} (${sdfTime.format(Date(booking.checkInDate))})" else "N/A"
                                val outStr = if (booking.checkOutDate > 0L) "${sdfDateShort.format(Date(booking.checkOutDate))} (${sdfTime.format(Date(booking.checkOutDate))})" else "N/A"

                                Text(
                                    text = "Stay: $inStr → $outStr",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )

                                Text(
                                    text = "View Details ›",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Date Availability (Open / Close)
        item {
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(16.dp),
                colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
                elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Availability (${sdfSelected.format(Date(selectedDate))})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = if (isDateOpen) "Date is open for bookings" else "Date is closed for bookings",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isDateOpen) Color(0xFFDCFCE7) else Color(0xFFFEE2E2)
                        ) {
                            Text(
                                text = if (isDateOpen) "OPEN" else "CLOSED",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = if (isDateOpen) Color(0xFF16A34A) else Color(0xFFDC2626)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val saveOpenState: (Boolean) -> Unit = { open ->
                            isDateOpen = open
                            val updatedConfig = savedDateConfig.copy(
                                isOpen = open,
                                basePrice = basePriceInput.toDoubleOrNull() ?: defaultBaseRate,
                                twoPeopleIncreasePct = pct2Input.toDoubleOrNull() ?: 20.0,
                                threePeopleIncreasePct = pct3Input.toDoubleOrNull() ?: 15.0,
                                fourPeopleIncreasePct = pct4Input.toDoubleOrNull() ?: 10.0
                            )
                            PropertyConfigRepository.saveDateCalendarConfig(selectedDateKey, updatedConfig) {
                                Toast.makeText(
                                    context,
                                    "${sdfSelected.format(Date(selectedDate))} marked ${if (open) "OPEN" else "CLOSED"}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }

                        Button(
                            onClick = { saveOpenState(true) },
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDateOpen) Color(0xFF16A34A) else Color(0xFFE2E8F0),
                                contentColor = if (isDateOpen) Color.White else Color(0xFF475569)
                            )
                        ) {
                            Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Date", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }

                        Button(
                            onClick = { saveOpenState(false) },
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (!isDateOpen) Color(0xFFDC2626) else Color(0xFFE2E8F0),
                                contentColor = if (!isDateOpen) Color.White else Color(0xFF475569)
                            )
                        ) {
                            Icon(Icons.Default.Block, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Close Date", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // 4. Booked / Total
        item {
            Spacer(Modifier.height(12.dp))
            val defaultTotalRooms = remember(rooms) { rooms.sumOf { it.totalUnits.coerceAtLeast(1) } }
            val totalRooms = savedDateConfig.roomsToSell ?: defaultTotalRooms
            val bookedCount = remember(bookingsForSelectedDate) {
                bookingsForSelectedDate.sumOf { b ->
                    val roomUnits = b.roomNumber.split(",").count { it.trim().isNotBlank() }
                    maxOf(b.roomQuantity.coerceAtLeast(1), roomUnits)
                }
            }
            val remainingRooms = if (!isDateOpen) 0 else (totalRooms - bookedCount).coerceAtLeast(0)

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(16.dp),
                colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
                elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Booked / Total",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = if (isDateOpen) "$remainingRooms room(s) available" else "Closed for this date",
                            fontSize = 12.sp,
                            color = if (isDateOpen && remainingRooms > 0) Color(0xFF16A34A) else Color(0xFFDC2626),
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFEFF6FF),
                        border = BorderStroke(1.dp, Color(0xFFBFDBFE))
                    ) {
                        Text(
                            text = "$bookedCount / $totalRooms",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            fontWeight = FontWeight.Black,
                            fontSize = 18.sp,
                            color = Color(0xFF1D4ED8)
                        )
                    }
                }
            }
        }

        // 5. Standard Rate (1, 2, 3, 4 People pricing)
        item {
            Spacer(Modifier.height(12.dp))
            val rateBreakdown = remember(basePriceInput, pct2Input, pct3Input, pct4Input) {
                PropertyConfigRepository.calculateStandardPersonRates(
                    basePrice = basePriceInput.toDoubleOrNull() ?: 0.0,
                    twoPeopleIncreasePct = pct2Input.toDoubleOrNull() ?: 20.0,
                    threePeopleIncreasePct = pct3Input.toDoubleOrNull() ?: 15.0,
                    fourPeopleIncreasePct = pct4Input.toDoubleOrNull() ?: 10.0
                )
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(16.dp),
                colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
                elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Standard Rate",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = "12:00 PM check-in to next day 12:00 PM (${sdfSelected.format(Date(selectedDate))})",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                    }

                    HorizontalDivider(color = Color.LightGray.copy(alpha = 0.4f))

                    // 1 People — Base Price
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("1 People", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF0F172A))
                            Text("Standard rate", fontSize = 12.sp, color = Color(0xFF64748B))
                        }
                        OutlinedTextField(
                            value = basePriceInput,
                            onValueChange = { input -> basePriceInput = input.filter { it.isDigit() }.take(6) },
                            prefix = { Text("₹ ", fontWeight = FontWeight.Bold) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.width(130.dp),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }

                    // 2 People — Increase 20%
                    CalendarRateTierRow(
                        title = "2 People",
                        pctValue = pct2Input,
                        onPctChange = { pct2Input = it },
                        calculatedPrice = rateBreakdown.twoPeoplePrice
                    )

                    // 3 People — Increase 15%
                    CalendarRateTierRow(
                        title = "3 People",
                        pctValue = pct3Input,
                        onPctChange = { pct3Input = it },
                        calculatedPrice = rateBreakdown.threePeoplePrice
                    )

                    // 4 People — Increase 10%
                    CalendarRateTierRow(
                        title = "4 People",
                        pctValue = pct4Input,
                        onPctChange = { pct4Input = it },
                        calculatedPrice = rateBreakdown.fourPeoplePrice
                    )

                    if (savedDateConfig.restrictions.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFFF7ED),
                            border = BorderStroke(1.dp, Color(0xFFFED7AA))
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Active Restrictions", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFFC2410C))
                                savedDateConfig.restrictions.forEach { r ->
                                    Text(
                                        text = "• ${r.ratePlan}: ${r.restrictionType} (${r.restrictionValue})",
                                        fontSize = 11.sp,
                                        color = Color(0xFF9A3412)
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            val updatedConfig = savedDateConfig.copy(
                                isOpen = isDateOpen,
                                basePrice = basePriceInput.toDoubleOrNull() ?: defaultBaseRate,
                                twoPeopleIncreasePct = pct2Input.toDoubleOrNull() ?: 20.0,
                                threePeopleIncreasePct = pct3Input.toDoubleOrNull() ?: 15.0,
                                fourPeopleIncreasePct = pct4Input.toDoubleOrNull() ?: 10.0
                            )
                            PropertyConfigRepository.saveDateCalendarConfig(selectedDateKey, updatedConfig) { ok ->
                                Toast.makeText(
                                    context,
                                    if (ok) "Standard rate saved for ${sdfSelected.format(Date(selectedDate))}" else "Failed to save rate",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                    ) {
                        Text("Save Standard Rate", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                    }
                }
            }
        }
    }

    // Booking Details Dialog
    if (selectedBookingForDetail != null) {
        BookingDetailDialog(
            booking = selectedBookingForDetail!!,
            onDismiss = { selectedBookingForDetail = null }
        )
    }
}

@Composable
private fun CalendarRateTierRow(
    title: String,
    pctValue: String,
    onPctChange: (String) -> Unit,
    calculatedPrice: Int
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF0F172A))
            Text("Increase +${pctValue.ifBlank { "0" }}%", fontSize = 12.sp, color = Color(0xFF64748B))
        }
        OutlinedTextField(
            value = pctValue,
            onValueChange = { input -> onPctChange(input.filter { it.isDigit() }.take(3)) },
            prefix = { Text("+", fontWeight = FontWeight.Bold) },
            suffix = { Text("%", fontWeight = FontWeight.Bold) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.width(88.dp),
            shape = RoundedCornerShape(8.dp)
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color(0xFFF0FDF4),
            border = BorderStroke(1.dp, Color(0xFFBBF7D0))
        ) {
            Text(
                text = "₹$calculatedPrice",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                fontWeight = FontWeight.Black,
                fontSize = 13.sp,
                color = Color(0xFF15803D)
            )
        }
    }
}

// -----------------------------------------------------------------------------
// VIEW 2: ROOM MATRIX TIMELINE VIEW (Designed as per user's handwritten design)
// -----------------------------------------------------------------------------
// -----------------------------------------------------------------------------
@Composable
fun CalendarRoomMatrixView(
    rooms: List<Room>,
    bookings: List<Booking>,
    calendarMonth: Calendar,
    onNewBookingClick: () -> Unit = {}
) {
    val horizontalScrollState = rememberScrollState()
    val verticalScrollState = rememberScrollState()
    val density = LocalDensity.current

    var selectedBooking by remember { mutableStateOf<Booking?>(null) }
    var selectedAvailableCell by remember { mutableStateOf<Pair<RoomMatrixItem, Long>?>(null) }

    val today = remember { Calendar.getInstance() }

    val daysInMonth = remember(calendarMonth) {
        calendarMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    val datesOfMonth = remember(calendarMonth, daysInMonth) {
        (1..daysInMonth).map { day ->
            (calendarMonth.clone() as Calendar).apply {
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }
    }

    // Build the room rows list:
    // Ensures only genuine numbered rooms (e.g. Room 100, Room 101) are shown.
    // Redundant category-named rows like "Room Double Room" are completely excluded.
    val matrixRooms = remember(rooms, bookings) {
        val items = mutableListOf<RoomMatrixItem>()
        if (rooms.isNotEmpty()) {
            val grouped = rooms.groupBy { it.roomType.ifBlank { "Delux Room" } }
            grouped.forEach { (category, categoryRooms) ->
                categoryRooms.forEach { room ->
                    if (room.totalUnits > 1) {
                        val parsed = room.roomNumber.filter { it.isDigit() }.toIntOrNull()
                        val baseNum = if (parsed == null || parsed < 101) 101 else parsed
                        for (u in 1..room.totalUnits) {
                            val num = (baseNum + u - 1).toString()
                            items.add(
                                RoomMatrixItem(
                                    category = category,
                                    roomId = num,
                                    displayName = if (num.startsWith("Room", ignoreCase = true)) num else "Room $num",
                                    isAvailable = room.isAvailable
                                )
                            )
                        }
                    } else {
                        val hasDigits = room.roomNumber.any { it.isDigit() }
                        val parsed = room.roomNumber.filter { it.isDigit() }.toIntOrNull()
                        val rawName = if (hasDigits && parsed != null && parsed >= 101) room.roomNumber else "101"
                        val disp = if (rawName.startsWith("Room", ignoreCase = true)) rawName else "Room $rawName"
                        items.add(
                            RoomMatrixItem(
                                category = category,
                                roomId = rawName,
                                displayName = disp,
                                isAvailable = room.isAvailable
                            )
                        )
                    }
                }
            }
        }

        // Only add distinct rooms from bookings if rooms is empty or if it's a genuine room number with digits
        // NEVER add a row where the roomId is a category name like "Double Room" or "Dubble Room"
        val knownCategories = (rooms.map { it.roomType } + rooms.map { it.roomNumber }).filter { it.isNotBlank() }
        bookings.forEach { b ->
            val isCategoryName = knownCategories.any { it.equals(b.roomNumber, ignoreCase = true) } ||
                    !b.roomNumber.any { it.isDigit() } ||
                    b.roomNumber.contains("Double Room", ignoreCase = true) ||
                    b.roomNumber.contains("Dubble Room", ignoreCase = true) ||
                    b.roomNumber.contains("Deluxe Room", ignoreCase = true) ||
                    b.roomNumber.contains("Delux Room", ignoreCase = true)

            if (!isCategoryName) {
                val units = b.roomNumber.split(",").map { it.trim().removePrefix("Room ").trim() }
                units.forEach { u ->
                    if (u.isNotBlank() && u.any { it.isDigit() } && items.none {
                        it.roomId.equals(u, ignoreCase = true) ||
                        it.displayName.equals("Room $u", ignoreCase = true)
                    }) {
                        items.add(
                            RoomMatrixItem(
                                category = b.roomType.ifBlank { "Delux Room" },
                                roomId = u,
                                displayName = if (u.startsWith("Room", ignoreCase = true)) u else "Room $u"
                            )
                        )
                    }
                }
            }
        }

        // Remove any item that is just a category name row (e.g. "Room Double Room" or "Room Dubble Room")
        // because Room 100, Room 101, etc. already represent the actual rooms in this category!
        val filtered = items.filterNot { item ->
            item.displayName.equals("Room ${item.category}", ignoreCase = true) ||
            item.roomId.equals(item.category, ignoreCase = true) ||
            item.displayName.contains("Room Double Room", ignoreCase = true) ||
            item.displayName.contains("Room Dubble Room", ignoreCase = true) ||
            (!item.roomId.any { it.isDigit() } && items.any { it.category.equals(item.category, ignoreCase = true) && it.roomId.any { ch -> ch.isDigit() } })
        }

        // Fallback: If no rooms configured yet, generate Room 101 to Room 110 under "Delux Room"
        if (filtered.isEmpty()) {
            val fallback = mutableListOf<RoomMatrixItem>()
            for (i in 1..10) {
                val num = (100 + i).toString()
                fallback.add(
                    RoomMatrixItem(
                        category = "Delux Room",
                        roomId = num,
                        displayName = "Room $num"
                    )
                )
            }
            fallback
        } else {
            filtered
        }
    }

    val primaryCategoryName = remember(matrixRooms) {
        matrixRooms.firstOrNull()?.category ?: "Delux Room"
    }

    val soldOutDays = remember(matrixRooms, bookings, calendarMonth) {
        datesOfMonth.mapNotNull { dayCal ->
            val dayNum = dayCal.get(Calendar.DAY_OF_MONTH)
            val dayStart = startOfDay(dayCal.timeInMillis)
            val dayEnd = endOfDay(dayCal.timeInMillis)
            val totalAvailableRooms = matrixRooms.count { it.isAvailable }
            if (totalAvailableRooms > 0) {
                val bookedCount = matrixRooms.count { roomItem ->
                    bookings.any { b ->
                        if (b.status == BookingStatus.CANCELLED) return@any false
                        val bookedUnits = b.roomNumber.split(",").map { it.trim().removePrefix("Room ").trim() }
                        val roomMatches = roomItem.roomId in bookedUnits ||
                                roomItem.displayName.removePrefix("Room ").trim() in bookedUnits ||
                                b.roomNumber.equals(roomItem.roomId, ignoreCase = true) ||
                                b.roomNumber.equals(roomItem.displayName, ignoreCase = true) ||
                                roomItem.displayName.equals("Room ${b.roomNumber}", ignoreCase = true) ||
                                b.roomNumber.equals(roomItem.displayName.removePrefix("Room ").trim(), ignoreCase = true)
                        if (!roomMatches) return@any false

                        val checkInTime = if (b.checkInDate > 0L) b.checkInDate else b.timestamp
                        val checkOutTime = if (b.checkOutDate >= checkInTime) b.checkOutDate else (checkInTime + 86400000L)
                        
                        val bCi = startOfDay(checkInTime)
                        val bCo = maxOf(startOfDay(checkOutTime), bCi + 86400000L)
                        val nCi = dayStart
                        val nCo = nCi + 86400000L

                        (nCi < bCo) && (nCo > bCi)
                    }
                }
                if (bookedCount >= totalAvailableRooms) dayNum else null
            } else null
        }.toSet()
    }

    val dateRowHeight = 44.dp
    val roomColWidth = 76.dp
    val dateHeaderWidth = 85.dp
    val headerHeight = 48.dp

    // Auto-scroll vertically to today date row if looking at current month
    LaunchedEffect(calendarMonth) {
        if (calendarMonth.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            calendarMonth.get(Calendar.MONTH) == today.get(Calendar.MONTH)
        ) {
            val todayDay = today.get(Calendar.DAY_OF_MONTH)
            val rowHeightPx = with(density) { dateRowHeight.toPx() }.toInt()
            val targetScroll = ((todayDay - 2).coerceAtLeast(0) * rowHeightPx)
            verticalScrollState.animateScrollTo(targetScroll)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
    ) {
        Spacer(Modifier.height(4.dp))

        Spacer(Modifier.height(4.dp))

        // THE VERTICAL MATRIX TABLE (Date Rows x Room Columns)
        Surface(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            shape = RoundedCornerShape(10.dp),
            color = Color.White,
            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
            shadowElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1. TOP STICKY ROW: Date Header Corner + Horizontally Scrollable Room Headers
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(headerHeight)
                        .background(Color(0xFFF1F5F9))
                ) {
                    // Top-Left Sticky Corner Box ("Date / Day")
                    Box(
                        modifier = Modifier
                            .width(dateHeaderWidth)
                            .height(headerHeight)
                            .background(Color(0xFFE2E8F0))
                            .border(0.5.dp, Color(0xFFCBD5E1)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Date / Day",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Horizontally Scrollable Room Headers Row
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(headerHeight)
                            .horizontalScroll(horizontalScrollState)
                    ) {
                        matrixRooms.forEach { roomItem ->
                            Box(
                                modifier = Modifier
                                    .width(roomColWidth)
                                    .height(headerHeight)
                                    .background(Color(0xFFF1F5F9))
                                    .border(0.5.dp, Color(0xFFCBD5E1)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Default.Bed,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = Color(0xFF475569)
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = roomItem.displayName,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0F172A),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. MAIN BODY: Vertically Scrollable Date Rows x Room Columns
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    // Left Sticky Dates Column (Scrolls Vertically)
                    Column(
                        modifier = Modifier
                            .width(dateHeaderWidth)
                            .fillMaxHeight()
                            .verticalScroll(verticalScrollState)
                    ) {
                        val startOfToday = startOfDay(System.currentTimeMillis())
                        datesOfMonth.forEach { dayCal ->
                            val isToday = isSameDay(dayCal, today)
                            val isPastDate = startOfDay(dayCal.timeInMillis) < startOfToday
                            val dayNum = dayCal.get(Calendar.DAY_OF_MONTH)
                            val dayName = SimpleDateFormat("EEE", Locale.getDefault()).format(dayCal.time)
                            val isWeekend = dayCal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY || dayCal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY

                            Box(
                                modifier = Modifier
                                    .width(dateHeaderWidth)
                                    .height(dateRowHeight)
                                    .background(
                                        if (isToday) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                        else if (isPastDate) Color(0xFFE2E8F0).copy(alpha = 0.7f)
                                        else if (isWeekend) Color(0xFFFEF2F2)
                                        else Color(0xFFF8FAFC)
                                    )
                                    .border(0.5.dp, Color(0xFFCBD5E1)),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "$dayNum",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Black,
                                        color = if (isToday) MaterialTheme.colorScheme.primary else if (isPastDate) Color(0xFF94A3B8) else Color(0xFF0F172A)
                                    )
                                    Text(
                                        text = dayName,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isToday) MaterialTheme.colorScheme.primary else if (isPastDate) Color(0xFF94A3B8) else Color(0xFF64748B)
                                    )
                                }
                            }
                        }
                    }

                    // Right Body Matrix Cells Grid (Scrolls BOTH Vertically & Horizontally!)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(verticalScrollState)
                            .horizontalScroll(horizontalScrollState)
                    ) {
                        datesOfMonth.forEach { dayCal ->
                            val isWeekend = dayCal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || dayCal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                            val dayStart = startOfDay(dayCal.timeInMillis)
                            val dayEnd = endOfDay(dayCal.timeInMillis)

                            val activeBookingsToday = bookings.filter { b ->
                                if (b.status == BookingStatus.CANCELLED) return@filter false
                                val checkInTime = if (b.checkInDate > 0L) b.checkInDate else b.timestamp
                                val checkOutTime = if (b.checkOutDate >= checkInTime) b.checkOutDate else (checkInTime + 86400000L)
                                val bCi = startOfDay(checkInTime)
                                val bCo = maxOf(startOfDay(checkOutTime), bCi + 86400000L)
                                val nCi = dayStart
                                val nCo = nCi + 86400000L
                                (nCi < bCo) && (nCo > bCi)
                            }

                            Row(modifier = Modifier.height(dateRowHeight)) {
                                matrixRooms.forEach { roomItem ->
                                    val cellBookings = activeBookingsToday.filter { b ->
                                        val bookedUnits = b.roomNumber.split(",").map { it.trim().removePrefix("Room ").trim() }
                                        val currentRoomNum = roomItem.displayName.removePrefix("Room ").trim()
                                        val currentRoomId = roomItem.roomId.removePrefix("Room ").trim()
                                        
                                        currentRoomNum in bookedUnits ||
                                        currentRoomId in bookedUnits ||
                                        b.roomNumber.equals(currentRoomNum, ignoreCase = true) ||
                                        b.roomNumber.equals(currentRoomId, ignoreCase = true) ||
                                        b.roomNumber.equals("Room $currentRoomNum", ignoreCase = true)
                                    }

                                    val isSoldOut = dayCal.get(Calendar.DAY_OF_MONTH) in soldOutDays
                                    MatrixCell(
                                        width = roomColWidth,
                                        height = dateRowHeight,
                                        isWeekend = isWeekend,
                                        dayCal = dayCal,
                                        roomItem = roomItem,
                                        cellBookings = cellBookings,
                                        isDateSoldOut = isSoldOut,
                                        onBookingClick = { selectedBooking = it },
                                        onEmptyCellClick = { selectedAvailableCell = Pair(roomItem, dayCal.timeInMillis) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Legend
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MatrixLegendDot(color = Color(0xFF22C55E), label = "Bookable")
            MatrixLegendDot(color = Color(0xFFF97316), label = "Sold out")
            MatrixLegendDot(color = Color(0xFF94A3B8), label = "Close")
            MatrixLegendDot(color = Color(0xFFEF4444), label = "Block")
        }
    }

    // Booking Details Modal
    selectedBooking?.let { b ->
        BookingDetailDialog(
            booking = b,
            onDismiss = { selectedBooking = null }
        )
    }

    // Available Room Quick Dialog
    selectedAvailableCell?.let { (roomItem, dateMs) ->
        AvailableCellDialog(
            roomItem = roomItem,
            dateMs = dateMs,
            onDismiss = { selectedAvailableCell = null },
            onBookClick = {
                selectedAvailableCell = null
                onNewBookingClick()
            }
        )
    }
}

@Composable
private fun MatrixCell(
    width: androidx.compose.ui.unit.Dp,
    height: androidx.compose.ui.unit.Dp,
    isWeekend: Boolean,
    dayCal: Calendar,
    roomItem: RoomMatrixItem,
    cellBookings: List<Booking>,
    isDateSoldOut: Boolean,
    onBookingClick: (Booking) -> Unit,
    onEmptyCellClick: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val startOfToday = java.util.Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY,0); set(Calendar.MINUTE,0); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0) }.timeInMillis
    val dayStart = java.util.Calendar.getInstance().apply { timeInMillis = dayCal.timeInMillis; set(Calendar.HOUR_OF_DAY,0); set(Calendar.MINUTE,0); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0) }.timeInMillis
    val isPastDate = dayStart < startOfToday

    val blockedBooking = cellBookings.firstOrNull { 
        it.status == BookingStatus.BLOCKED || it.bookingAgent.contains("Block", ignoreCase = true) || it.guestName.contains("Block", ignoreCase = true)
    }
    
    // Find checking in / out / stayover bookings
    var checkOutBooking: Booking? = null
    var checkInBooking: Booking? = null
    var stayoverBooking: Booking? = null
    
    cellBookings.forEach { b ->
        if (b != blockedBooking) {
            val checkInTime = if (b.checkInDate > 0L) b.checkInDate else b.timestamp
            val checkOutTime = if (b.checkOutDate >= checkInTime) b.checkOutDate else (checkInTime + 86400000L)
            
            val bCi = java.util.Calendar.getInstance().apply { timeInMillis = checkInTime; set(Calendar.HOUR_OF_DAY,0); set(Calendar.MINUTE,0); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0) }.timeInMillis
            val bCoRaw = java.util.Calendar.getInstance().apply { timeInMillis = checkOutTime; set(Calendar.HOUR_OF_DAY,0); set(Calendar.MINUTE,0); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0) }.timeInMillis
            val bCo = maxOf(bCoRaw, bCi + 86400000L)
            
            if (dayStart == bCo) { checkOutBooking = b }
            else if (dayStart == bCi) { checkInBooking = b }
            else if (dayStart > bCi && dayStart < bCo) { stayoverBooking = b }
        }
    }

    val cellBackground: Color
    val cellBorderColor: Color

    when {
        isPastDate && cellBookings.isEmpty() -> {
            cellBackground = Color(0xFFF1F5F9).copy(alpha = 0.6f)
            cellBorderColor = Color(0xFFCBD5E1).copy(alpha = 0.5f)
        }
        blockedBooking != null -> {
            cellBackground = Color(0xFFFEF2F2)
            cellBorderColor = Color(0xFFFECACA)
        }
        !roomItem.isAvailable -> {
            cellBackground = Color(0xFFF1F5F9)
            cellBorderColor = Color(0xFFCBD5E1)
        }
        else -> {
            cellBackground = Color(0xFFF0FDF4)
            cellBorderColor = Color(0xFFDCFCE7)
        }
    }

    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .background(cellBackground)
            .border(0.5.dp, cellBorderColor)
            .clickable {
                if (cellBookings.isNotEmpty()) {
                    onBookingClick(checkInBooking ?: stayoverBooking ?: checkOutBooking ?: cellBookings.first())
                } else if (isPastDate) {
                    android.widget.Toast.makeText(context, "Past date cannot be booked", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    onEmptyCellClick()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (blockedBooking != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(Color(0xFFEF4444)),
                contentAlignment = Alignment.Center
            ) {
                Text("Block", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        } else if (checkInBooking != null || stayoverBooking != null || checkOutBooking != null) {
            // Draw pills for Check-Out (Left Half), Check-In (Right Half), Stayover (Full)
            Row(modifier = Modifier.fillMaxSize()) {
                // Left half (Check-out or Stayover)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (checkOutBooking != null || stayoverBooking != null) Color(0xFFFFF7ED) else Color.Transparent)
                        .border(if (checkOutBooking != null || stayoverBooking != null) BorderStroke(0.5.dp, Color(0xFFFED7AA)) else BorderStroke(0.dp, Color.Transparent))
                )
                // Right half (Check-in or Stayover)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (checkInBooking != null || stayoverBooking != null) Color(0xFFFFF7ED) else Color.Transparent)
                        .border(if (checkInBooking != null || stayoverBooking != null) BorderStroke(0.5.dp, Color(0xFFFED7AA)) else BorderStroke(0.dp, Color.Transparent))
                )
            }
        } else if (isDateSoldOut) {
            Text(
                text = "Sold out",
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFEA580C)
            )
        }
    }
}

@Composable
private fun MatrixLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.width(4.dp))
        Text(text = label, fontSize = 10.sp, color = Color(0xFF64748B), fontWeight = FontWeight.Medium)
    }
}

// -----------------------------------------------------------------------------
// DIALOGS: Booking Details & Available Cell Info
// -----------------------------------------------------------------------------
@Composable
fun BookingDetailDialog(
    booking: Booking,
    onDismiss: () -> Unit
) {
    val sdf = remember { SimpleDateFormat("EEE, dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .padding(16.dp),
            shadowElevation = 8.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(booking.guestName.ifBlank { "Guest" }, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color(0xFF1E293B))
                        Text("Booking #${booking.bookingNumber.ifBlank { booking.id.take(8) }}", fontSize = 12.sp, color = Color.Gray)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, null)
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = Color(0xFFE2E8F0))
                Spacer(Modifier.height(14.dp))

                val roomQtySuffix = if (booking.roomQuantity > 1) " (${booking.roomQuantity} Rooms)" else ""
                BookingDetailRow("Room", "Room ${booking.roomNumber}$roomQtySuffix • ${booking.roomType.ifBlank { "Deluxe Room" }}")
                BookingDetailRow("Check-in", sdf.format(Date(booking.checkInDate)))
                BookingDetailRow("Check-out", sdf.format(Date(booking.checkOutDate)))
                BookingDetailRow("Phone", booking.guestPhone.ifBlank { "N/A" })
                BookingDetailRow("Guests", "${booking.numberOfGuests} Guests")
                BookingDetailRow("Total Amount", "₹${booking.totalAmount}")
                BookingDetailRow("Advance Paid", "₹${booking.advancePaid}")
                BookingDetailRow("Status", booking.status.name)

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Close", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun AvailableCellDialog(
    roomItem: RoomMatrixItem,
    dateMs: Long,
    onDismiss: () -> Unit,
    onBookClick: () -> Unit
) {
    val sdf = remember { SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            modifier = Modifier.padding(16.dp),
            shadowElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFFDCFCE7), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.MeetingRoom, null, tint = Color(0xFF16A34A), modifier = Modifier.size(24.dp))
                }

                Spacer(Modifier.height(12.dp))
                Text(roomItem.displayName, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color(0xFF1E293B))
                Text(roomItem.category, fontSize = 12.sp, color = Color.Gray)
                Spacer(Modifier.height(6.dp))
                Text("Available on ${sdf.format(Date(dateMs))}", fontSize = 13.sp, color = Color(0xFF16A34A), fontWeight = FontWeight.SemiBold)

                Spacer(Modifier.height(20.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Cancel")
                    }

                    Button(
                        onClick = onBookClick,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Book Now", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun BookingDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, color = Color.Gray)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1E293B))
    }
}

// -----------------------------------------------------------------------------
// COMPACT VIEW SWITCHER (Positioned right next to "Today" button)
// -----------------------------------------------------------------------------
@Composable
fun CompactViewSwitcher(
    calendarViewType: CalendarViewType,
    onCalendarViewTypeChange: (CalendarViewType) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFFF1F5F9),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        modifier = modifier
    ) {
        Row(modifier = Modifier.padding(2.dp)) {
            // Month button
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (calendarViewType == CalendarViewType.MONTH) Color.White else Color.Transparent,
                shadowElevation = if (calendarViewType == CalendarViewType.MONTH) 1.dp else 0.dp,
                modifier = Modifier.clickable { onCalendarViewTypeChange(CalendarViewType.MONTH) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = if (calendarViewType == CalendarViewType.MONTH) MaterialTheme.colorScheme.primary else Color(0xFF64748B)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "Month",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (calendarViewType == CalendarViewType.MONTH) MaterialTheme.colorScheme.primary else Color(0xFF64748B)
                    )
                }
            }

            // Room Grid button
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (calendarViewType == CalendarViewType.ROOM_MATRIX) Color.White else Color.Transparent,
                shadowElevation = if (calendarViewType == CalendarViewType.ROOM_MATRIX) 1.dp else 0.dp,
                modifier = Modifier.clickable { onCalendarViewTypeChange(CalendarViewType.ROOM_MATRIX) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.TableChart,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = if (calendarViewType == CalendarViewType.ROOM_MATRIX) MaterialTheme.colorScheme.primary else Color(0xFF64748B)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "Grid",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (calendarViewType == CalendarViewType.ROOM_MATRIX) MaterialTheme.colorScheme.primary else Color(0xFF64748B)
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun CalendarPreview() {
    StayDeskTheme {
        CalendarManagementScreen(
            rooms = emptyList(),
            bookings = listOf(
                Booking(guestName = "Rohit Sharma", roomNumber = "101", checkInDate = System.currentTimeMillis()),
                Booking(guestName = "Amit Verma", roomNumber = "202", checkInDate = System.currentTimeMillis() - 86400000, checkOutDate = System.currentTimeMillis() + 86400000)
            )
        )
    }
}

private fun getDatesForMonth(month: Calendar): List<Date?> {
    val dates = mutableListOf<Date?>()
    val cal = (month.clone() as Calendar).apply {
        set(Calendar.DAY_OF_MONTH, 1)
        val firstDay = get(Calendar.DAY_OF_WEEK)
        val offset = if (firstDay == Calendar.SUNDAY) 6 else firstDay - 2
        repeat(offset) { dates.add(null) }
    }
    val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    repeat(maxDay) {
        dates.add(cal.time)
        cal.add(Calendar.DAY_OF_MONTH, 1)
    }
    return dates
}

private fun startOfDay(ts: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ts
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun endOfDay(ts: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ts
    set(Calendar.HOUR_OF_DAY, 23)
    set(Calendar.MINUTE, 59)
    set(Calendar.SECOND, 59)
    set(Calendar.MILLISECOND, 999)
}.timeInMillis

private fun isSameDay(cal1: Calendar, cal2: Calendar): Boolean {
    return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
           cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
}

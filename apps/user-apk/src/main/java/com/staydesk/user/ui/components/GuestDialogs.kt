package com.staydesk.user.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.staydesk.user.data.model.BookingAmounts
import com.staydesk.user.data.model.BookingConfirmation
import com.staydesk.user.data.model.GuestBookingRecord
import com.staydesk.user.data.model.PendingBookingCheckout
import com.staydesk.user.data.model.RoomCategory
import com.staydesk.user.data.utils.TaxAndAvailabilityUtils
import com.staydesk.user.data.utils.UpiPaymentUtils
import com.staydesk.user.ui.theme.AccentBlue
import com.staydesk.user.ui.theme.AccentBlueDark
import com.staydesk.user.ui.theme.BgWarmLight
import com.staydesk.user.ui.theme.BorderLight
import com.staydesk.user.ui.theme.BorderSoft
import com.staydesk.user.ui.theme.BrandNavy
import com.staydesk.user.ui.theme.ErrorRed
import com.staydesk.user.ui.theme.GoldDark
import com.staydesk.user.ui.theme.GoldPrimary
import com.staydesk.user.ui.theme.SerifFamily
import com.staydesk.user.ui.theme.SlateMuted
import com.staydesk.user.ui.theme.SuccessGreen
import com.staydesk.user.ui.theme.SurfaceWhite
import com.staydesk.user.ui.theme.TextDark
import com.staydesk.user.ui.theme.TextLight
import com.staydesk.user.ui.theme.TextMedium
import com.staydesk.user.ui.theme.WarningAmber
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val monthTitleFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

@Composable
fun DateRangePickerDialog(
    initialCheckIn: LocalDate?,
    initialCheckOut: LocalDate?,
    onDatesSelected: (LocalDate?, LocalDate?) -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { LocalDate.now() }
    val currentMonth = remember { YearMonth.from(today) }
    var visibleMonth by remember {
        mutableStateOf(if (initialCheckIn != null) YearMonth.from(initialCheckIn) else currentMonth)
    }
    var tempCheckIn by remember { mutableStateOf(initialCheckIn) }
    var tempCheckOut by remember { mutableStateOf(initialCheckOut) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(12.dp),
            color = SurfaceWhite,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, BorderLight)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                // Header with prev/next month controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val canGoPrev = visibleMonth.isAfter(currentMonth)
                    IconButton(
                        onClick = { if (canGoPrev) visibleMonth = visibleMonth.minusMonths(1) },
                        enabled = canGoPrev,
                        modifier = Modifier
                            .size(34.dp)
                            .border(1.dp, BorderLight, CircleShape)
                    ) {
                        Icon(
                            Icons.Default.ChevronLeft,
                            contentDescription = "Previous month",
                            tint = if (canGoPrev) TextDark else Color(0xFFC4C8CE)
                        )
                    }

                    Text(
                        text = visibleMonth.format(monthTitleFormatter),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = TextDark
                    )

                    IconButton(
                        onClick = { visibleMonth = visibleMonth.plusMonths(1) },
                        modifier = Modifier
                            .size(34.dp)
                            .border(1.dp, BorderLight, CircleShape)
                    ) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Next month",
                            tint = TextDark
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Weekday headers
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa").forEach { day ->
                        Text(
                            text = day,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            fontSize = 11.sp,
                            color = SlateMuted,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Calendar Days Grid
                val firstOfMonth = visibleMonth.atDay(1)
                val firstDayOffset = firstOfMonth.dayOfWeek.value % 7 // Sun=0..Sat=6
                val daysInMonth = visibleMonth.lengthOfMonth()
                val totalCells = firstDayOffset + daysInMonth
                val rows = (totalCells + 6) / 7

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            for (c in 0 until 7) {
                                val cellIndex = r * 7 + c
                                val dayNum = cellIndex - firstDayOffset + 1
                                if (dayNum in 1..daysInMonth) {
                                    val date = visibleMonth.atDay(dayNum)
                                    val isPast = date.isBefore(today)
                                    val isStart = date == tempCheckIn
                                    val isEnd = date == tempCheckOut
                                    val isInRange = tempCheckIn != null && tempCheckOut != null &&
                                        date.isAfter(tempCheckIn) && date.isBefore(tempCheckOut)
                                    val isToday = date == today

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .background(
                                                if (isInRange) Color(0xFFF3F4F6) else Color.Transparent
                                            )
                                            .clip(CircleShape)
                                            .then(
                                                when {
                                                    isStart || isEnd -> Modifier.background(GoldPrimary, CircleShape)
                                                    isToday -> Modifier.border(1.dp, GoldPrimary, CircleShape)
                                                    else -> Modifier
                                                }
                                            )
                                            .clickable(enabled = !isPast) {
                                                val currentIn = tempCheckIn
                                                val currentOut = tempCheckOut
                                                if (currentIn == null || currentOut != null || !date.isAfter(currentIn)) {
                                                    tempCheckIn = date
                                                    tempCheckOut = null
                                                } else {
                                                    tempCheckOut = date
                                                    onDatesSelected(currentIn, date)
                                                    onDismiss()
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = dayNum.toString(),
                                            fontSize = 13.sp,
                                            fontWeight = if (isStart || isEnd) FontWeight.Bold else FontWeight.Normal,
                                            color = when {
                                                isStart || isEnd -> SurfaceWhite
                                                isPast -> Color(0xFFC4C8CE)
                                                else -> TextDark
                                            }
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = BorderLight)
                Spacer(Modifier.height(10.dp))

                val summaryText = when {
                    tempCheckIn != null && tempCheckOut != null ->
                        "${tempCheckIn!!.format(shortDateFormatter)} — ${tempCheckOut!!.format(shortDateFormatter)}"
                    tempCheckIn != null ->
                        "Select check-out date after ${tempCheckIn!!.format(shortDateFormatter)}"
                    else -> "Check-in date — Check-out date"
                }

                Text(
                    text = summaryText,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    fontSize = 13.sp,
                    color = TextMedium
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = {
                        tempCheckIn = null
                        tempCheckOut = null
                        onDatesSelected(null, null)
                        onDismiss()
                    }) {
                        Text("Clear", color = TextLight)
                    }
                    TextButton(onClick = {
                        onDatesSelected(tempCheckIn, tempCheckOut)
                        onDismiss()
                    }) {
                        Text("Close", color = GoldDark, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun GuestOccupancyDialog(
    adults: Int,
    children: Int,
    rooms: Int,
    travellingForWork: Boolean,
    travellingWithPets: Boolean,
    onAdjustAdults: (Int) -> Unit,
    onAdjustChildren: (Int) -> Unit,
    onAdjustRooms: (Int) -> Unit,
    onWorkToggle: (Boolean) -> Unit,
    onPetsToggle: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(12.dp),
            color = SurfaceWhite,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, BorderLight)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                OccupancyStepperRow("Adults", adults, 1, 20, onAdjustAdults)
                OccupancyStepperRow("Children", children, 0, 20, onAdjustChildren)
                OccupancyStepperRow("Rooms", rooms, 1, 10, onAdjustRooms)

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = BorderLight)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Travelling for work?", fontSize = 14.sp, color = TextDark)
                    Switch(
                        checked = travellingForWork,
                        onCheckedChange = onWorkToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SurfaceWhite,
                            checkedTrackColor = AccentBlue,
                            uncheckedThumbColor = SurfaceWhite,
                            uncheckedTrackColor = Color(0xFF8A8D91)
                        )
                    )
                }

                HorizontalDivider(color = BorderLight)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Travelling with pets?", fontSize = 14.sp, color = TextDark)
                    Switch(
                        checked = travellingWithPets,
                        onCheckedChange = onPetsToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SurfaceWhite,
                            checkedTrackColor = AccentBlue,
                            uncheckedThumbColor = SurfaceWhite,
                            uncheckedTrackColor = Color(0xFF8A8D91)
                        )
                    )
                }

                Text(
                    text = "Assistance animals aren’t considered pets.",
                    fontSize = 11.sp,
                    color = TextMedium,
                    modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
                )

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(5.dp),
                    border = BorderStroke(1.dp, AccentBlue),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentBlueDark)
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun OccupancyStepperRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onAdjust: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 15.sp, color = TextDark)
        Row(
            modifier = Modifier
                .width(126.dp)
                .height(42.dp)
                .border(1.dp, Color(0xFF9CA3AF), RoundedCornerShape(5.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clickable(enabled = value > min) { onAdjust(-1) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "−",
                    fontSize = 20.sp,
                    color = if (value > min) AccentBlue else Color(0xFFC4C8CE)
                )
            }
            Text(
                text = value.toString(),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                fontSize = 15.sp,
                color = TextDark
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clickable(enabled = value < max) { onAdjust(1) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "+",
                    fontSize = 20.sp,
                    color = if (value < max) AccentBlue else Color(0xFFC4C8CE)
                )
            }
        }
    }
}

@Composable
fun BookingFormDialog(
    room: RoomCategory,
    roomQuantity: Int,
    checkInDate: LocalDate?,
    checkOutDate: LocalDate?,
    estimateResult: Result<BookingAmounts>?,
    defaultName: String,
    isSubmitting: Boolean,
    errorMessage: String?,
    onDatesChange: (LocalDate?, LocalDate?) -> Unit,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var guestName by remember(room.roomCategoryId) { mutableStateOf(defaultName) }
    var guestPhone by remember(room.roomCategoryId) { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }

    val pricePerNight = room.basePrice ?: 0.0
    val roomLabel = if (roomQuantity == 1) "room" else "rooms"

    if (showDatePicker) {
        DateRangePickerDialog(
            initialCheckIn = checkInDate,
            initialCheckOut = checkOutDate,
            onDatesSelected = { ci, co -> onDatesChange(ci, co) },
            onDismiss = { showDatePicker = false }
        )
    }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(6.dp),
            color = SurfaceWhite,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    val hotelLabel = room.hotelName.takeIf { it.isNotBlank() }?.let { " at $it" }.orEmpty()
                    Text(
                        text = "Reserve ${room.roomType}$hotelLabel × $roomQuantity $roomLabel (${TaxAndAvailabilityUtils.formatInr(pricePerNight)} / 12 PM–12 PM each)",
                        fontFamily = SerifFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = TextDark,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    IconButton(onClick = { if (!isSubmitting) onDismiss() }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextLight)
                    }
                }

                Spacer(Modifier.height(16.dp))

                Text("Guest Full Name", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMedium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = guestName,
                    onValueChange = { guestName = it },
                    placeholder = { Text("E.g. Rahul Sharma") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GoldPrimary,
                        unfocusedBorderColor = BorderLight
                    )
                )

                Spacer(Modifier.height(14.dp))

                Text("Phone Number", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMedium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = guestPhone,
                    onValueChange = { guestPhone = it },
                    placeholder = { Text("+91 XXXXX XXXXX") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GoldPrimary,
                        unfocusedBorderColor = BorderLight
                    )
                )

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Check-in (12:00 PM)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMedium)
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showDatePicker = true },
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, BorderLight),
                            color = SurfaceWhite
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.CalendarToday, null, tint = SlateMuted, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = checkInDate?.toString() ?: "Select",
                                    fontSize = 13.sp,
                                    color = if (checkInDate != null) TextDark else TextLight
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Check-out (12:00 PM)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMedium)
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showDatePicker = true },
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, BorderLight),
                            color = SurfaceWhite
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.CalendarToday, null, tint = SlateMuted, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = checkOutDate?.toString() ?: "Select",
                                    fontSize = 13.sp,
                                    color = if (checkOutDate != null) TextDark else TextLight
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Tax & GST Estimate Box
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(4.dp),
                    color = BgWarmLight,
                    border = BorderStroke(1.dp, BorderSoft)
                ) {
                    val nights = if (checkInDate != null && checkOutDate != null && checkOutDate.isAfter(checkInDate)) {
                        TaxAndAvailabilityUtils.nightsBetween(checkInDate, checkOutDate)
                    } else 0

                    val estimateText = when {
                        estimateResult == null -> "Select valid check-in and check-out dates."
                        estimateResult.isFailure -> "Unable to calculate booking total: ${estimateResult.exceptionOrNull()?.message}"
                        else -> {
                            val a = estimateResult.getOrThrow()
                            val taxMode = if (a.priceIncludesTax) "included" else "added"
                            val svc = if (a.otherChargePercent > 0) {
                                "Service charge: ${TaxAndAvailabilityUtils.formatInr(a.otherChargeAmount)}. "
                            } else ""
                            val itc = if (a.itcEligible) "ITC available." else "ITC not available."
                            "$roomQuantity $roomLabel · $nights night(s) · ${a.gstRate}% GST $taxMode (${TaxAndAvailabilityUtils.formatInr(a.gstAmount)}). ${svc}Total: ${TaxAndAvailabilityUtils.formatInr(a.totalAmount)}. $itc"
                        }
                    }
                    Text(
                        text = estimateText,
                        modifier = Modifier.padding(12.dp),
                        fontSize = 13.sp,
                        color = TextMedium,
                        lineHeight = 19.sp
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = ErrorRed,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }

                Spacer(Modifier.height(16.dp))

                val canSubmit = !isSubmitting && estimateResult?.isSuccess == true
                Button(
                    onClick = { onConfirm(guestName, guestPhone) },
                    enabled = canSubmit,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoldPrimary,
                        disabledContainerColor = GoldPrimary.copy(alpha = 0.55f)
                    )
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(color = SurfaceWhite, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("CONFIRMING…", fontWeight = FontWeight.Bold, color = SurfaceWhite)
                    } else {
                        Text("CONFIRM BOOKING", fontWeight = FontWeight.Bold, color = SurfaceWhite, letterSpacing = 0.8.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun BookingSuccessDialog(
    confirmation: BookingConfirmation,
    hotelName: String,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            color = SurfaceWhite,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("⚜️", fontSize = 54.sp, color = GoldPrimary)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Reservation Confirmed!",
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = TextDark,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Thank you for choosing $hotelName. Your booking ID is: #${confirmation.bookingNumber}",
                    fontSize = 14.sp,
                    color = TextMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Total: ${TaxAndAvailabilityUtils.formatInr(confirmation.totalAmount)}",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextDark
                )
                Spacer(Modifier.height(6.dp))
                val taxMode = if (confirmation.priceIncludesTax) "included" else "added"
                Text(
                    text = "${confirmation.gstRate}% GST $taxMode: ${TaxAndAvailabilityUtils.formatInr(confirmation.gstAmount)}. Service charge: ${TaxAndAvailabilityUtils.formatInr(confirmation.otherChargeAmount)}.",
                    fontSize = 13.sp,
                    color = TextMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = BgWarmLight,
                    border = BorderStroke(1.dp, BorderSoft)
                ) {
                    val paymentSummary = if (confirmation.advancePaid > 0.0) {
                        "${confirmation.paymentMode} · Paid ${TaxAndAvailabilityUtils.formatInr(confirmation.advancePaid)}"
                    } else {
                        "${confirmation.paymentMode} · Payable at Check-in"
                    }
                    Text(
                        text = paymentSummary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BrandNavy,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary)
                ) {
                    Text("OKAY", fontWeight = FontWeight.Bold, color = SurfaceWhite)
                }
            }
        }
    }
}

private enum class CheckoutPaymentTab {
    RAZORPAY_FULL,
    PAY_AT_PROPERTY
}

@Composable
fun GuestPaymentDialog(
    checkout: PendingBookingCheckout,
    hotelName: String,
    isSubmitting: Boolean,
    errorMessage: String?,
    onPayWithRazorpay: (chargePercent: Int, paymentModeLabel: String) -> Unit,
    onClearError: () -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val totalPayable = checkout.amounts.totalAmount
    val twentyPercentAdvance = remember(totalPayable) {
        UpiPaymentUtils.calculatePercentageAmount(totalPayable, 20.0)
    }
    val remainingAtProperty = remember(totalPayable, twentyPercentAdvance) {
        (totalPayable - twentyPercentAdvance).coerceAtLeast(0.0)
    }

    var selectedTab by remember(checkout.paymentRef) { mutableStateOf(CheckoutPaymentTab.RAZORPAY_FULL) }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 18.dp),
            shape = RoundedCornerShape(16.dp),
            color = BgWarmLight,
            shadowElevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, BorderSoft),
                            modifier = Modifier
                                .size(36.dp)
                                .clickable(enabled = !isSubmitting) { onBack() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = BrandNavy,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Payment",
                                fontFamily = SerifFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 21.sp,
                                color = TextDark
                            )
                            Text(
                                text = hotelName.ifBlank { UpiPaymentUtils.MERCHANT_PAYEE_NAME },
                                fontSize = 12.sp,
                                color = TextLight
                            )
                        }
                    }
                    IconButton(onClick = { if (!isSubmitting) onDismiss() }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextLight)
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Summary Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = BrandNavy,
                    shadowElevation = 4.dp
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        val roomLabel = if (checkout.roomQuantity == 1) "room" else "rooms"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${checkout.room.roomType} × ${checkout.roomQuantity} $roomLabel",
                                    color = SurfaceWhite,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "${checkout.checkInDate.format(shortDateFormatter)} — ${checkout.checkOutDate.format(shortDateFormatter)} · ${checkout.guestName}",
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.12f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = GoldPrimary,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Secure",
                                        color = SurfaceWhite,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Total Booking Amount",
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "Incl. taxes & charges",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 10.sp
                                )
                            }
                            Text(
                                text = TaxAndAvailabilityUtils.formatInr(totalPayable),
                                color = GoldPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 24.sp
                            )
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = ErrorRed.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = errorMessage,
                            color = ErrorRed,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // 1. TOP OPTION: PAY ONLINE VIA RAZORPAY (UPI, Cards, Netbanking, Wallets)
                val isRazorpaySelected = selectedTab == CheckoutPaymentTab.RAZORPAY_FULL
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isSubmitting) {
                            selectedTab = CheckoutPaymentTab.RAZORPAY_FULL
                            onClearError()
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(
                        width = if (isRazorpaySelected) 1.8.dp else 1.dp,
                        color = if (isRazorpaySelected) BrandNavy else BorderSoft
                    ),
                    shadowElevation = if (isRazorpaySelected) 4.dp else 1.dp
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                RadioButton(
                                    selected = isRazorpaySelected,
                                    onClick = {
                                        if (!isSubmitting) {
                                            selectedTab = CheckoutPaymentTab.RAZORPAY_FULL
                                            onClearError()
                                        }
                                    },
                                    colors = RadioButtonDefaults.colors(selectedColor = BrandNavy)
                                )
                                Spacer(Modifier.width(4.dp))
                                Column {
                                    Text(
                                        text = "Pay Online (Razorpay)",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = TextDark
                                    )
                                    Text(
                                        text = "UPI (GPay, PhonePe, Paytm), Cards & Netbanking",
                                        fontSize = 12.sp,
                                        color = TextLight
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SuccessGreen.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = "Instant",
                                    color = SuccessGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = isRazorpaySelected,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(modifier = Modifier.padding(top = 14.dp)) {
                                Button(
                                    onClick = {
                                        onPayWithRazorpay(100, "Razorpay")
                                    },
                                    enabled = !isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = BrandNavy)
                                ) {
                                    if (isSubmitting) {
                                        CircularProgressIndicator(
                                            color = SurfaceWhite,
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("OPENING RAZORPAY…", fontWeight = FontWeight.Bold, color = SurfaceWhite)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.AccountBalanceWallet,
                                            contentDescription = null,
                                            tint = SurfaceWhite,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "PAY ${TaxAndAvailabilityUtils.formatInr(totalPayable)} VIA RAZORPAY",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = SurfaceWhite
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 2. BELOW OPTION: PAY AT PROPERTY (with 20% Advance option via Razorpay)
                val isPropertySelected = selectedTab == CheckoutPaymentTab.PAY_AT_PROPERTY
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isSubmitting) {
                            selectedTab = CheckoutPaymentTab.PAY_AT_PROPERTY
                            onClearError()
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(
                        width = if (isPropertySelected) 1.8.dp else 1.dp,
                        color = if (isPropertySelected) GoldDark else BorderSoft
                    ),
                    shadowElevation = if (isPropertySelected) 4.dp else 1.dp
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                RadioButton(
                                    selected = isPropertySelected,
                                    onClick = {
                                        if (!isSubmitting) {
                                            selectedTab = CheckoutPaymentTab.PAY_AT_PROPERTY
                                            onClearError()
                                        }
                                    },
                                    colors = RadioButtonDefaults.colors(selectedColor = GoldDark)
                                )
                                Spacer(Modifier.width(4.dp))
                                Column {
                                    Text(
                                        text = "Pay at Property",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = TextDark
                                    )
                                    Text(
                                        text = "Pay 20% advance now & 80% at check-in",
                                        fontSize = 12.sp,
                                        color = TextLight
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.Hotel,
                                contentDescription = null,
                                tint = GoldDark,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        AnimatedVisibility(
                            visible = isPropertySelected,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(modifier = Modifier.padding(top = 14.dp)) {
                                // 20% Pay Split Card
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = BgWarmLight,
                                    border = BorderStroke(1.dp, BorderSoft)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Pay 20% Now (Book & Hold)",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = BrandNavy
                                            )
                                            Text(
                                                text = TaxAndAvailabilityUtils.formatInr(twentyPercentAdvance),
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 16.sp,
                                                color = GoldDark
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Remaining 80% at Property (Check-in)",
                                                fontSize = 12.sp,
                                                color = TextMedium
                                            )
                                            Text(
                                                text = TaxAndAvailabilityUtils.formatInr(remainingAtProperty),
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                color = TextDark
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        onPayWithRazorpay(20, "Pay at Property (20% Razorpay)")
                                    },
                                    enabled = !isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary)
                                ) {
                                    if (isSubmitting) {
                                        CircularProgressIndicator(
                                            color = SurfaceWhite,
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("OPENING RAZORPAY…", fontWeight = FontWeight.Bold, color = SurfaceWhite)
                                    } else {
                                        Text(
                                            text = "PAY 20% (${TaxAndAvailabilityUtils.formatInr(twentyPercentAdvance)}) VIA RAZORPAY",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = SurfaceWhite
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GuestAuthDialog(
    isSignUpMode: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    promptMessage: String? = null,
    onToggleMode: (Boolean) -> Unit,
    onEmailLogin: (String, String) -> Unit,
    onEmailSignUp: (String, String, String) -> Unit,
    onGoogleSignIn: () -> Unit,
    onDismiss: () -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(6.dp),
            color = SurfaceWhite
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isSignUpMode) "Create your account" else "Welcome back",
                        fontFamily = SerifFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = TextDark
                    )
                    IconButton(onClick = { if (!isBusy) onDismiss() }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextLight)
                    }
                }

                if (!promptMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(4.dp),
                        color = BgWarmLight,
                        border = BorderStroke(1.dp, BorderSoft)
                    ) {
                        Text(
                            text = promptMessage,
                            fontSize = 13.sp,
                            color = BrandNavy,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (isSignUpMode) {
                    Text("Full name", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMedium)
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                }

                Text("Email", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMedium)
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))

                Text("Password", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMedium)
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = {
                        if (isSignUpMode) onEmailSignUp(fullName, email, password)
                        else onEmailLogin(email, password)
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary)
                ) {
                    Text(
                        if (isSignUpMode) "Create account" else "Log in",
                        fontWeight = FontWeight.Bold,
                        color = SurfaceWhite
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isSignUpMode) "Already have an account? " else "New here? ",
                        fontSize = 13.sp,
                        color = TextMedium
                    )
                    Text(
                        text = if (isSignUpMode) "Log in" else "Create an account",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = GoldDark,
                        modifier = Modifier.clickable(enabled = !isBusy) { onToggleMode(!isSignUpMode) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = BorderLight)
                    Text("  or  ", fontSize = 13.sp, color = TextLight)
                    HorizontalDivider(modifier = Modifier.weight(1f), color = BorderLight)
                }

                OutlinedButton(
                    onClick = onGoogleSignIn,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, BorderLight)
                ) {
                    Text("Continue with Google", color = TextDark, fontWeight = FontWeight.SemiBold)
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = ErrorRed,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun MyBookingsDialog(
    bookings: List<GuestBookingRecord>,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(8.dp),
            color = SurfaceWhite
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "My Reservations",
                        fontFamily = SerifFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = TextDark
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextLight)
                    }
                }
                Spacer(Modifier.height(8.dp))

                if (bookings.isEmpty()) {
                    Text(
                        text = "You haven't made any bookings on this device yet.",
                        color = TextLight,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(bookings) { booking ->
                            val checkIn = Instant.ofEpochMilli(booking.checkInDate)
                                .atZone(ZoneOffset.UTC).toLocalDate()
                            val checkOut = Instant.ofEpochMilli(booking.checkOutDate)
                                .atZone(ZoneOffset.UTC).toLocalDate()
                            val statusColor = when (booking.status.uppercase(Locale.ROOT)) {
                                "CHECKED_IN", "BOOKED" -> SuccessGreen
                                "CANCELLED", "CANCELED" -> ErrorRed
                                "COMPLETED" -> BrandNavy
                                else -> WarningAmber
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BgWarmLight,
                                border = BorderStroke(1.dp, BorderSoft)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "#${booking.bookingNumber.ifBlank { booking.id.take(8) }}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = BrandNavy
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = statusColor.copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                text = booking.status,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                color = statusColor,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    if (booking.hotelName.isNotBlank() || booking.hotelId.isNotBlank()) {
                                        Text(
                                            text = "🏨 ${booking.hotelName.ifBlank { booking.hotelId }}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = BrandNavy
                                        )
                                        Spacer(Modifier.height(2.dp))
                                    }
                                    Text(
                                        text = "${booking.roomType} × ${booking.roomQuantity}",
                                        fontFamily = SerifFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = TextDark
                                    )
                                    Text(
                                        text = "${checkIn.format(shortDateFormatter)} — ${checkOut.format(shortDateFormatter)} · ${booking.guestName}",
                                        fontSize = 12.sp,
                                        color = TextMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Total: ${TaxAndAvailabilityUtils.formatInr(booking.totalAmount)}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = TextDark
                                        )
                                        Text(
                                            text = booking.paymentMode,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = BrandNavy
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SwitchHotelDialog(
    currentHotelId: String,
    onSwitch: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var hotelIdInput by remember { mutableStateOf(currentHotelId) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = SurfaceWhite
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    "Connect Property",
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = TextDark
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Enter a specific Stay Desk Hotel ID, or use ALL to browse rooms from all active hotels.",
                    fontSize = 13.sp,
                    color = TextMedium
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { hotelIdInput = "ALL" },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Show All Properties (ALL)")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = hotelIdInput,
                    onValueChange = { hotelIdInput = it },
                    singleLine = true,
                    label = { Text("Hotel ID") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextLight)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSwitch(hotelIdInput)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary)
                    ) {
                        Text("Connect", color = SurfaceWhite, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

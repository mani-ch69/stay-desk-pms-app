package com.example.staydesk.ui.waiter

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.model.*
import com.example.staydesk.ui.common.BookingCard
import com.example.staydesk.ui.common.CommonDateRangePicker
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookingManagementScreen(
    bookings: List<Booking>,
    rooms: List<Room>,
    onDeleteBooking: (String) -> Unit
) {
    val startOfToday = remember { Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis }
    val maxFutureDate = remember(startOfToday) { startOfToday + (365L * 86400000L) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedStatusFilter by remember { mutableStateOf("All") } // "All", "Booked", "Completed", "Cancelled"
    var selectedDateType by remember { mutableStateOf("Check-in") }
    var dateFromMs by remember { mutableLongStateOf(0L) }
    var dateToMs by remember { mutableLongStateOf(maxFutureDate) }

    var showRangePicker by remember { mutableStateOf(false) }
    val sdf = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    // Instant Reactive Filtering
    val filteredBookings = remember(bookings, searchQuery, selectedStatusFilter, selectedDateType, dateFromMs, dateToMs) {
        bookings.filter { b ->
            val dateToCompare = when (selectedDateType) {
                "Check-in" -> b.checkInDate
                "Check-out" -> b.checkOutDate
                "Reservation" -> b.timestamp
                else -> b.checkInDate
            }

            val inDateRange = if (dateFromMs == 0L) true else dateToCompare in (dateFromMs..dateToMs)
            
            val matchesStatus = when (selectedStatusFilter) {
                "Booked" -> b.status == BookingStatus.BOOKED
                "CheckedIn" -> b.status == BookingStatus.CHECKED_IN
                "Completed" -> b.status == BookingStatus.COMPLETED
                "Cancelled" -> b.status == BookingStatus.CANCELLED
                else -> true
            }

            val matchesSearch = searchQuery.isBlank() ||
                    b.guestName.contains(searchQuery, ignoreCase = true) ||
                    b.guestPhone.contains(searchQuery, ignoreCase = true) ||
                    b.bookingNumber.contains(searchQuery, ignoreCase = true) ||
                    b.roomNumber.contains(searchQuery, ignoreCase = true) ||
                    b.roomType.contains(searchQuery, ignoreCase = true) ||
                    b.bookingAgent.contains(searchQuery, ignoreCase = true) ||
                    b.bookingSource.contains(searchQuery, ignoreCase = true)

            inDateRange && matchesStatus && matchesSearch
        }.sortedWith(
            compareByDescending<Booking> { maxOf(it.timestamp, it.paymentDate) }
                .thenByDescending { it.checkInDate }
                .thenByDescending { it.bookingNumber }
        )
    }

    val context = LocalContext.current
    val businessDetails by com.example.staydesk.data.BusinessDetailsRepository.details.collectAsState()

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var isFilterVisible by remember { mutableStateOf(false) }
    val hasActiveChipOrDateFilters = selectedStatusFilter != "All" || dateFromMs != 0L
    val hasActiveFilters = searchQuery.isNotBlank() || hasActiveChipOrDateFilters

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        // Search Box + Right-aligned Filter toggle below TopAppBar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search Guest, Phone or BK#", fontSize = 13.sp, color = Color(0xFF64748B), maxLines = 1) },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.primary)
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear", tint = Color.Gray)
                        }
                    }
                } else null,
                singleLine = true,
                maxLines = 1,
                textStyle = LocalTextStyle.current.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color(0xFF0F172A)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = com.example.staydesk.ui.theme.StayDeskGlass.BorderColor,
                    focusedContainerColor = Color.White.copy(alpha = 0.85f),
                    unfocusedContainerColor = com.example.staydesk.ui.theme.StayDeskGlass.CardColor
                )
            )

            Surface(
                onClick = { isFilterVisible = !isFilterVisible },
                modifier = Modifier.size(50.dp),
                shape = RoundedCornerShape(14.dp),
                color = if (isFilterVisible || hasActiveChipOrDateFilters) {
                    MaterialTheme.colorScheme.primary
                } else {
                    com.example.staydesk.ui.theme.StayDeskGlass.CardColor
                },
                border = if (isFilterVisible || hasActiveChipOrDateFilters) {
                    null
                } else {
                    com.example.staydesk.ui.theme.StayDeskGlass.cardBorder()
                },
                shadowElevation = 0.dp
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = "Filter Bookings",
                        tint = if (isFilterVisible || hasActiveChipOrDateFilters) Color.White else Color(0xFF0F172A),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        // Collapsible Filter Card (Status Chips & Date Range)
        AnimatedVisibility(
            visible = isFilterVisible,
            enter = androidx.compose.animation.expandVertically(
                animationSpec = androidx.compose.animation.core.tween(durationMillis = 350, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            ) + androidx.compose.animation.fadeIn(
                animationSpec = androidx.compose.animation.core.tween(durationMillis = 350)
            ),
            exit = androidx.compose.animation.shrinkVertically(
                animationSpec = androidx.compose.animation.core.tween(durationMillis = 350, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            ) + androidx.compose.animation.fadeOut(
                animationSpec = androidx.compose.animation.core.tween(durationMillis = 250)
            )
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(16.dp),
                color = com.example.staydesk.ui.theme.StayDeskGlass.CardColor,
                shadowElevation = 0.dp,
                border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Quick Status Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val statusOptions = listOf(
                            Pair("All", "All"),
                            Pair("Booked", "Confirmed"),
                            Pair("CheckedIn", "Checked In"),
                            Pair("Completed", "Checked Out"),
                            Pair("Cancelled", "Cancelled")
                        )

                        statusOptions.forEach { (statusKey, labelText) ->
                            val isSel = selectedStatusFilter == statusKey
                            FilterChip(
                                selected = isSel,
                                onClick = { selectedStatusFilter = statusKey },
                                label = {
                                    Text(
                                        text = labelText,
                                        fontWeight = if (isSel) FontWeight.Black else FontWeight.Medium,
                                        fontSize = 12.sp
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = Color.White,
                                    containerColor = Color(0xFFF1F5F9),
                                    labelColor = Color(0xFF475569)
                                )
                            )
                        }
                    }

                    // 3. Date Range Trigger & Action Row (Date Range, Stats & Delete All)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier
                                .clickable { showRangePicker = true }
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(8.dp)),
                            color = Color(0xFFEFF6FF),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.DateRange,
                                    contentDescription = "Date Range",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (dateFromMs == 0L) "All Time Date Range" else "${sdf.format(Date(dateFromMs))} - ${sdf.format(Date(dateToMs))}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        // Right Actions: Clear + Count
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (hasActiveFilters) {
                                Text(
                                    text = "Clear",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        searchQuery = ""
                                        selectedStatusFilter = "All"
                                        dateFromMs = 0L
                                        dateToMs = maxFutureDate
                                    }
                                )
                            }
                            Text(
                                text = "${filteredBookings.size} Found",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                }
            }
        }

        if (filteredBookings.isEmpty()) {
            val bookingsLoading by com.example.staydesk.data.BookingRepository.isLoading.collectAsState()
            if (bookingsLoading) {
                com.example.staydesk.ui.common.StayDeskLoadingView(message = "Loading bookings...")
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.SearchOff, null, modifier = Modifier.size(64.dp), tint = Color.LightGray)
                        Spacer(Modifier.height(8.dp))
                        Text("No bookings found", color = Color.Gray, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredBookings, key = { it.id }) { booking ->
                    var showEditDialog by remember { mutableStateOf(false) }
                    var showDeleteConfirm by remember { mutableStateOf(false) }
                    val roomType = rooms.find { it.roomNumber == booking.roomNumber }?.roomType ?: booking.roomType.ifBlank { "Deluxe Room" }

                    BookingCard(
                        booking = booking,
                        rooms = rooms,
                        onEdit = { showEditDialog = true },
                        onPrint = { com.example.staydesk.utils.ReceiptHelper.printBookingReceipt(context, booking, businessDetails, roomType) },
                        onWhatsApp = { com.example.staydesk.utils.ReceiptHelper.shareReceiptOnWhatsApp(context, booking, businessDetails, roomType) }
                    )

                    if (showDeleteConfirm) {
                        DeleteConfirmDialog(
                            title = "Delete Booking?",
                            message = "Are you sure you want to permanently delete ${booking.guestName}\u0027s booking?",
                            onDismiss = { showDeleteConfirm = false },
                            onConfirm = { onDeleteBooking(booking.id); showDeleteConfirm = false }
                        )
                    }

                    if (showEditDialog) {
                        AddBookingDialog(
                            rooms = rooms,
                            initialBooking = booking,
                            onDismiss = { showEditDialog = false },
                            onConfirm = { updated ->
                                val targetHotelId = updated.hotelId.ifBlank {
                                    booking.hotelId.ifBlank {
                                        com.example.staydesk.data.HotelSession.hotelId.value ?: "Ganga_Homes_001"
                                    }
                                }
                                val bookingKey = updated.id.ifBlank { booking.id }
                                if (bookingKey.isNotBlank()) {
                                    com.example.staydesk.data.BookingRepository.addBooking(
                                        updated.copy(id = bookingKey, hotelId = targetHotelId)
                                    )
                                }
                                showEditDialog = false
                            },
                            onCancelBooking = {
                                val bookingKey = booking.id
                                if (bookingKey.isNotBlank()) {
                                    com.example.staydesk.data.BookingRepository.updateBookingStatus(bookingKey, BookingStatus.CANCELLED)
                                }
                                showEditDialog = false
                            }
                        )
                    }
                }
                item { Spacer(Modifier.height(100.dp)) }
            }
        }

        if (showRangePicker) {
            val dateRangePickerState = rememberDateRangePickerState(
                initialSelectedStartDateMillis = if (dateFromMs == 0L) System.currentTimeMillis() else dateFromMs,
                initialSelectedEndDateMillis = if (dateToMs == maxFutureDate) System.currentTimeMillis() + 86400000L else dateToMs
            )
            CommonDateRangePicker(
                state = dateRangePickerState,
                onDismiss = { showRangePicker = false },
                onConfirm = { start, end ->
                    start?.let { dateFromMs = it }
                    end?.let { dateToMs = it }
                    showRangePicker = false
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterDropdownFieldCompact(label: String, selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded, 
        onExpandedChange = { expanded = !expanded }, 
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
                .height(48.dp)
                .clickable { expanded = !expanded }
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
            color = Color.White,
            shape = RoundedCornerShape(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.Center) {
                    Text(label, fontSize = 9.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                    Text(selected, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            }
        }

        ExposedDropdownMenu(
            expanded = expanded, 
            onDismissRequest = { expanded = false }
        ) {
            listOf("Check-in", "Check-out", "Reservation", "Stay").forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, fontSize = 13.sp, fontWeight = FontWeight.Medium) }, 
                    onClick = { onSelect(option); expanded = false }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterGroup(title: String, options: List<String>, selectedList: MutableList<String>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.Black)
        Spacer(Modifier.height(4.dp))
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { option ->
                val isSelected = selectedList.contains(option)
                FilterChip(selected = isSelected, onClick = { if (isSelected) selectedList.remove(option) else selectedList.add(option) }, label = { Text(option, fontSize = 11.sp) }, shape = RoundedCornerShape(6.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = Color.White))
            }
        }
    }
}


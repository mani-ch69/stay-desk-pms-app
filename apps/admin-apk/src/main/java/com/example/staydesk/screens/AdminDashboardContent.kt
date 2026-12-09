package com.example.staydesk.ui.waiter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.staydesk.data.model.Booking
import com.example.staydesk.ui.theme.StayDeskTheme
import java.text.SimpleDateFormat
import java.util.*

enum class MetricFilter { ALL, CHECK_IN, CHECK_OUT, STAYOVER }

@Composable
fun AdminDashboardContent(
    roomStatuses: List<RoomLiveStatus>,
    bookings: List<Booking> = emptyList(),
    onDeleteBooking: (String) -> Unit = {},
    onViewAllBookings: () -> Unit = {},
    onBookingClick: (Booking) -> Unit = {},
    onNewBookingClick: () -> Unit = {},
    viewModel: AdminMenuViewModel? = null // Made optional for preview
) {
    val rooms = remember(roomStatuses) { roomStatuses.map { it.room } }
    var activeFilter by remember { mutableStateOf(MetricFilter.ALL) }

    val todayStartMs = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val todayEndMs = todayStartMs + 86400000L

    val checkInBookings = remember(bookings, todayStartMs, todayEndMs) {
        bookings.filter { b ->
            b.status != com.example.staydesk.data.model.BookingStatus.CANCELLED &&
            b.checkInDate in todayStartMs until todayEndMs
        }
    }

    val checkOutBookings = remember(bookings, todayStartMs, todayEndMs) {
        bookings.filter { b ->
            b.status != com.example.staydesk.data.model.BookingStatus.CANCELLED &&
            b.checkOutDate in todayStartMs until todayEndMs
        }
    }

    val stayoverBookings = remember(bookings, todayStartMs, todayEndMs) {
        bookings.filter { b ->
            b.status == com.example.staydesk.data.model.BookingStatus.CHECKED_IN &&
            b.checkOutDate >= todayEndMs
        }
    }

    val bookingComparator = remember {
        compareByDescending<Booking> { maxOf(it.timestamp, it.paymentDate) }
            .thenByDescending { it.checkInDate }
            .thenByDescending { it.bookingNumber }
    }

    val filteredBookings = remember(bookings, activeFilter, checkInBookings, checkOutBookings, stayoverBookings, bookingComparator) {
        when (activeFilter) {
            MetricFilter.ALL -> bookings.sortedWith(bookingComparator)
            MetricFilter.CHECK_IN -> checkInBookings.sortedWith(bookingComparator)
            MetricFilter.CHECK_OUT -> checkOutBookings.sortedWith(bookingComparator)
            MetricFilter.STAYOVER -> stayoverBookings.sortedWith(bookingComparator)
        }
    }

    val headerTitle = "Recent Bookings"

    var selectedDashboardTab by remember { mutableIntStateOf(0) }
    val dashboardTabs = listOf("Dashboard", "Guest Ledger", "Calendar")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
    ) {
        // TOP TAB ROW
        TabRow(
            selectedTabIndex = selectedDashboardTab,
            containerColor = Color.White,
            contentColor = MaterialTheme.colorScheme.primary,
            divider = { HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0)) }
        ) {
            dashboardTabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedDashboardTab == index,
                    onClick = { selectedDashboardTab = index },
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = when (index) {
                                    0 -> Icons.Default.Dashboard
                                    1 -> Icons.Default.MenuBook
                                    else -> Icons.Default.CalendarMonth
                                },
                                contentDescription = title,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = title,
                                fontSize = 13.sp,
                                fontWeight = if (selectedDashboardTab == index) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) {
            when (selectedDashboardTab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFFF8FAFC)),
                        contentPadding = PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // 2. Top Metrics (3 Cards: Check-in, Check-out, Stayover)
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                // Top 3 Cards Row: Check-in, Stayover, Check-out
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DashboardMetricCard(
                                        title = "Check-in",
                                        value = checkInBookings.size.toString(),
                                        icon = Icons.Default.ArrowCircleRight,
                                        iconColor = Color(0xFF4CAF50),
                                        isSelected = activeFilter == MetricFilter.CHECK_IN,
                                        onClick = {
                                            activeFilter = if (activeFilter == MetricFilter.CHECK_IN) MetricFilter.ALL else MetricFilter.CHECK_IN
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DashboardMetricCard(
                                        title = "Stayover",
                                        value = stayoverBookings.size.toString(),
                                        icon = Icons.Default.Bed,
                                        iconColor = Color(0xFF1976D2),
                                        isSelected = activeFilter == MetricFilter.STAYOVER,
                                        onClick = {
                                            activeFilter = if (activeFilter == MetricFilter.STAYOVER) MetricFilter.ALL else MetricFilter.STAYOVER
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DashboardMetricCard(
                                        title = "Check-out",
                                        value = checkOutBookings.size.toString(),
                                        icon = Icons.Default.ArrowCircleLeft,
                                        iconColor = Color(0xFFF57C00),
                                        isSelected = activeFilter == MetricFilter.CHECK_OUT,
                                        onClick = {
                                            activeFilter = if (activeFilter == MetricFilter.CHECK_OUT) MetricFilter.ALL else MetricFilter.CHECK_OUT
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                // Today's Restaurant Orders (Pending, Complete, Cancel)
                                Text(
                                    text = "Today's Restaurant Orders",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF64748B),
                                    modifier = Modifier.padding(top = 6.dp, start = 2.dp)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DashboardMetricCard(
                                        title = "Pending Order",
                                        value = "0",
                                        icon = Icons.Default.PendingActions,
                                        iconColor = Color(0xFFF59E0B),
                                        isSelected = false,
                                        onClick = { },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DashboardMetricCard(
                                        title = "Complete Order",
                                        value = "0",
                                        icon = Icons.Default.CheckCircle,
                                        iconColor = Color(0xFF16A34A),
                                        isSelected = false,
                                        onClick = { },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DashboardMetricCard(
                                        title = "Cancel Order",
                                        value = "0",
                                        icon = Icons.Default.Cancel,
                                        iconColor = Color(0xFFDC2626),
                                        isSelected = false,
                                        onClick = { },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                // Today's Housekeeping Calls (Received, Attended, Missed)
                                Text(
                                    text = "Today's Housekeeping Calls",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF64748B),
                                    modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DashboardMetricCard(
                                        title = "Received Call",
                                        value = "0",
                                        icon = Icons.Default.PhoneCallback,
                                        iconColor = Color(0xFF0066FF),
                                        isSelected = false,
                                        onClick = { },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DashboardMetricCard(
                                        title = "Attended Call",
                                        value = "0",
                                        icon = Icons.Default.Call,
                                        iconColor = Color(0xFF16A34A),
                                        isSelected = false,
                                        onClick = { },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DashboardMetricCard(
                                        title = "Missed Call",
                                        value = "0",
                                        icon = Icons.Default.PhoneMissed,
                                        iconColor = Color(0xFFDC2626),
                                        isSelected = false,
                                        onClick = { },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // 3. Recent / Filtered Bookings
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                DashboardSectionHeader(
                                    title = headerTitle, 
                                    actionText = if (activeFilter != MetricFilter.ALL) "Show All" else "View All", 
                                    onActionClick = {
                                        if (activeFilter != MetricFilter.ALL) {
                                            activeFilter = MetricFilter.ALL
                                        } else {
                                            onViewAllBookings()
                                        }
                                    },
                                    onAddClick = onNewBookingClick
                                )
                                if (filteredBookings.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = when (activeFilter) {
                                                MetricFilter.CHECK_IN -> "No check-ins today"
                                                MetricFilter.CHECK_OUT -> "No check-outs today"
                                                MetricFilter.STAYOVER -> "No stayovers today"
                                                else -> "No bookings yet"
                                            }, 
                                            color = Color.Gray, 
                                            fontSize = 14.sp
                                        )
                                    }
                                } else {
                                    filteredBookings.forEach { booking ->
                                        val roomType = rooms.find { it.roomNumber == booking.roomNumber }?.roomType 
                                            ?: booking.roomType.ifBlank { "Room" }
                                        RecentBookingItem(
                                            booking = booking, 
                                            roomType = roomType, 
                                            onClick = { onBookingClick(booking) }
                                        )
                                    }
                                }
                            }
                        }

                        item { Spacer(Modifier.height(40.dp)) }
                    }
                }
                1 -> {
                    com.example.staydesk.screens.GuestLedgerScreen(bookings = bookings, rooms = rooms)
                }
                2 -> {
                    CalendarManagementScreen(
                        rooms = rooms,
                        bookings = bookings,
                        onNewBookingClick = onNewBookingClick
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DashboardPreview() {
    StayDeskTheme {
        AdminDashboardContent(
            roomStatuses = emptyList(),
            bookings = listOf(
                Booking(id = "1", bookingNumber = "BK250520001", guestName = "Rohit Sharma", guestPhone = "98765 43210", roomNumber = "101", checkInDate = System.currentTimeMillis()),
                Booking(id = "2", bookingNumber = "BK250520002", guestName = "Amit Verma", guestPhone = "91234 56789", roomNumber = "202", checkInDate = System.currentTimeMillis())
            )
        )
    }
}

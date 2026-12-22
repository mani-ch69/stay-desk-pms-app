package com.example.staydesk.ui.waiter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.ui.theme.StayDeskTheme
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
    onOrdersClick: () -> Unit = {},
    onCallsClick: () -> Unit = {},
    viewModel: AdminMenuViewModel? = null // Made optional for preview
) {
    val rooms = remember(roomStatuses) { roomStatuses.map { it.room } }
    val bookingsLoading by com.example.staydesk.data.BookingRepository.isLoading.collectAsState()
    var activeFilter by remember { mutableStateOf(MetricFilter.ALL) }

    val todayStartMs = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val todayEndMs = todayStartMs + 86400000L

    val checkInBookings = remember(bookings, todayStartMs, todayEndMs) {
        bookings.filter { b ->
            b.status != BookingStatus.CANCELLED &&
                b.checkInDate in todayStartMs until todayEndMs
        }
    }

    val checkOutBookings = remember(bookings, todayStartMs, todayEndMs) {
        bookings.filter { b ->
            b.status != BookingStatus.CANCELLED &&
                b.checkOutDate in todayStartMs until todayEndMs
        }
    }

    val stayoverBookings = remember(bookings, todayStartMs, todayEndMs) {
        bookings.filter { b ->
            b.status == BookingStatus.CHECKED_IN &&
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

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Single Unified Transparent Overview Card (Check-in/Stayover/Check-out, Orders, Housekeeping Calls)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.62f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.85f)),
                    shadowElevation = 0.dp
                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        // 1. Stays Section
                                        Text(
                                            text = "Today's Stays",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF1E293B),
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            DashboardGlassMetricItem(
                                                title = "Check-in",
                                                value = checkInBookings.size.toString(),
                                                icon = Icons.Default.ArrowCircleRight,
                                                iconColor = Color(0xFF16A34A),
                                                isSelected = activeFilter == MetricFilter.CHECK_IN,
                                                onClick = {
                                                    activeFilter = if (activeFilter == MetricFilter.CHECK_IN) MetricFilter.ALL else MetricFilter.CHECK_IN
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            DashboardGlassMetricItem(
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
                                            DashboardGlassMetricItem(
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
                                    }
                                }
                            }

                            // Recent / Filtered Bookings
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color.White.copy(alpha = 0.78f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.9f))
                                    ) {
                                        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                                            DashboardSectionHeader(
                                                title = headerTitle,
                                                actionText = if (activeFilter != MetricFilter.ALL) "Show All" else "View All",
                                                onActionClick = {
                                                    if (activeFilter != MetricFilter.ALL) {
                                                        activeFilter = MetricFilter.ALL
                                                    } else {
                                                        onViewAllBookings()
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    if (filteredBookings.isEmpty()) {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(16.dp),
                                            color = Color.White.copy(alpha = 0.65f),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f))
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(24.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (bookingsLoading) {
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        com.example.staydesk.ui.common.StayDeskThrobber(size = 30.dp, strokeWidth = 3.dp)
                                                        Text(
                                                            text = "Loading bookings...",
                                                            color = Color(0xFF334155),
                                                            fontWeight = FontWeight.Medium,
                                                            fontSize = 13.sp
                                                        )
                                                    }
                                                } else {
                                                    Text(
                                                        text = when (activeFilter) {
                                                            MetricFilter.CHECK_IN -> "No check-ins today"
                                                            MetricFilter.CHECK_OUT -> "No check-outs today"
                                                            MetricFilter.STAYOVER -> "No stayovers today"
                                                            else -> "No bookings yet"
                                                        },
                                                        color = Color(0xFF334155),
                                                        fontWeight = FontWeight.Medium,
                                                        fontSize = 14.sp
                                                    )
                                                }
                                            }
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
}

@Composable
private fun DashboardGlassMetricItem(
    title: String,
    value: String,
    icon: ImageVector,
    iconColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                if (isSelected) iconColor.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.35f)
            )
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) iconColor else Color.White.copy(alpha = 0.7f),
                shape = shape
            )
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 11.sp,
                color = if (isSelected) iconColor else Color(0xFF334155),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) iconColor else iconColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else iconColor,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        Text(
            text = value,
            fontSize = 17.sp,
            fontWeight = FontWeight.Black,
            color = if (isSelected) iconColor else Color(0xFF0F172A)
        )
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

package com.example.staydesk.screens

import android.content.Intent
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.data.model.Room
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun FinanceReportsScreen(
    bookings: List<Booking>,
    rooms: List<Room>
) {
    val context = LocalContext.current
    val sdfDate = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    var selectedFilterRange by remember { mutableStateOf("This Month") }
    var searchQuery by remember { mutableStateOf("") }

    // Timestamps for filtering
    val startOfToday = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val startOfThisMonth = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val startOf30DaysAgo = remember(startOfToday) { startOfToday - (30L * 86400000L) }

    val filteredBookings = remember(bookings, selectedFilterRange, searchQuery) {
        bookings.filter { b ->
            if (b.status == BookingStatus.CANCELLED) return@filter false

            val inTimeRange = when (selectedFilterRange) {
                "Today" -> b.checkInDate >= startOfToday
                "This Month" -> b.checkInDate >= startOfThisMonth
                "Last 30 Days" -> b.checkInDate >= startOf30DaysAgo
                else -> true
            }

            val matchesSearch = searchQuery.isBlank() ||
                    b.guestName.contains(searchQuery, ignoreCase = true) ||
                    b.bookingNumber.contains(searchQuery, ignoreCase = true) ||
                    b.guestPhone.contains(searchQuery, ignoreCase = true) ||
                    b.roomNumber.contains(searchQuery, ignoreCase = true)

            inTimeRange && matchesSearch
        }.sortedByDescending { it.timestamp }
    }

    // FINANCIAL CALCULATIONS
    val totalRevenue = filteredBookings.sumOf { b ->
        val nights = ((b.checkOutDate - b.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
        val subtotal = b.roomRent * nights * b.roomQuantity
        val autoGstRate = if (b.roomRent <= 1000) 0.0 else if (b.roomRent <= 7500) 0.05 else 0.18
        val gstVal = subtotal * autoGstRate
        if (b.totalAmount > 0) b.totalAmount else (subtotal + gstVal - b.discount)
    }

    val totalAdvanceReceived = filteredBookings.sumOf { it.advancePaid }

    val totalPendingBalance = filteredBookings.sumOf { b ->
        val nights = ((b.checkOutDate - b.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
        val subtotal = b.roomRent * nights * b.roomQuantity
        val autoGstRate = if (b.roomRent <= 1000) 0.0 else if (b.roomRent <= 7500) 0.05 else 0.18
        val gstVal = subtotal * autoGstRate
        val tot = if (b.totalAmount > 0) b.totalAmount else (subtotal + gstVal - b.discount)
        (tot - b.advancePaid).coerceAtLeast(0.0)
    }

    val totalGstCollected = filteredBookings.sumOf { b ->
        val nights = ((b.checkOutDate - b.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
        val subtotal = b.roomRent * nights * b.roomQuantity
        val autoGstRate = if (b.roomRent <= 1000) 0.0 else if (b.roomRent <= 7500) 0.05 else 0.18
        subtotal * autoGstRate
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // FILTER RANGE CHIPS
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("This Month", "Today", "Last 30 Days", "All Time").forEach { range ->
                    val isSelected = selectedFilterRange == range
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilterRange = range },
                        label = { Text(range, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                        shape = RoundedCornerShape(8.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        // 4 FINANCIAL METRIC CARDS
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceMetricCard(title = "Total Revenue", value = "₹ ${totalRevenue.toInt()}", icon = Icons.Default.MonetizationOn, cardColor = Color(0xFFE3F2FD), contentColor = Color(0xFF1565C0), modifier = Modifier.weight(1f))
                    FinanceMetricCard(title = "Advance Paid", value = "₹ ${totalAdvanceReceived.toInt()}", icon = Icons.Default.AccountBalanceWallet, cardColor = Color(0xFFE8F5E9), contentColor = Color(0xFF2E7D32), modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceMetricCard(title = "Pending Balance", value = "₹ ${totalPendingBalance.toInt()}", icon = Icons.Default.PendingActions, cardColor = Color(0xFFFFEBEE), contentColor = Color(0xFFC62828), modifier = Modifier.weight(1f))
                    FinanceMetricCard(title = "GST Tax Collected", value = "₹ ${totalGstCollected.toInt()}", icon = Icons.Default.Receipt, cardColor = Color(0xFFFFF8E1), contentColor = Color(0xFFF57F17), modifier = Modifier.weight(1f))
                }
            }
        }

        // SHARE REPORT BUTTON
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
                elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Financial Summary Report", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${filteredBookings.size} Bookings in $selectedFilterRange", fontSize = 12.sp, color = Color.Gray)
                    }
                    Button(
                        onClick = {
                            val reportText = """
                                --- STAYDESK FINANCIAL REPORT ($selectedFilterRange) ---
                                Total Bookings: ${filteredBookings.size}
                                Total Revenue: ₹${totalRevenue.toInt()}
                                Advance Received: ₹${totalAdvanceReceived.toInt()}
                                Pending Balance: ₹${totalPendingBalance.toInt()}
                                GST Tax Collected: ₹${totalGstCollected.toInt()}
                                ----------------------------------------------------
                                Generated via StayDesk PMS App
                            """.trimIndent()

                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "StayDesk Financial Report ($selectedFilterRange)")
                                putExtra(Intent.EXTRA_TEXT, reportText)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share Financial Report"))
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share Report")
                    }
                }
            }
        }

        // SEARCH BAR
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search guest name, booking #, or phone") },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = Color.Gray) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.White, focusedContainerColor = Color.White)
            )
        }

        // TRANSACTIONS LIST
        if (filteredBookings.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                    border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
                    elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Box(modifier = Modifier.padding(32.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No financial transactions found for selected filter", color = Color(0xFF334155), fontSize = 13.sp)
                    }
                }
            }
        } else {
            items(filteredBookings, key = { it.id }) { booking ->
                val nights = ((booking.checkOutDate - booking.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
                val perNight = booking.roomRent
                val subtotal = perNight * nights * booking.roomQuantity
                val autoGstRate = if (perNight <= 1000) 0.0 else if (perNight <= 7500) 0.05 else 0.18
                val gstVal = subtotal * autoGstRate
                val tot = if (booking.totalAmount > 0) booking.totalAmount else (subtotal + gstVal - booking.discount)
                val remaining = (tot - booking.advancePaid).coerceAtLeast(0.0)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                    border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
                    elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("BK#${booking.bookingNumber.ifBlank { booking.id.take(8) }}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Surface(color = if (remaining <= 0) Color(0xFFE8F5E9) else Color(0xFFFFEBEE), shape = RoundedCornerShape(4.dp)) {
                                Text(
                                    text = if (remaining <= 0) "PAID IN FULL" else "PENDING ₹${remaining.toInt()}",
                                    color = if (remaining <= 0) Color(0xFF2E7D32) else Color(0xFFC62828),
                                    fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text("Guest: ${booking.guestName} (${booking.guestPhone})", fontSize = 12.sp, color = Color.DarkGray)
                        val roomQtySuffix = if (booking.roomQuantity > 1) " (${booking.roomQuantity} Rooms)" else ""
                        Text("Room #: ${booking.roomNumber}$roomQtySuffix • Date: ${sdfDate.format(Date(booking.timestamp))}", fontSize = 11.sp, color = Color.Gray)

                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), thickness = 0.5.dp, color = Color.LightGray)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total: ₹${tot.toInt()}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Advance: ₹${booking.advancePaid.toInt()}", fontSize = 12.sp, color = Color(0xFF2E7D32), fontWeight = FontWeight.Medium)
                            Text("Balance: ₹${remaining.toInt()}", fontSize = 12.sp, color = if (remaining > 0) Color(0xFFC62828) else Color.Gray, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FinanceMetricCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    cardColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor.copy(alpha = 0.72f)),
        border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = contentColor.copy(alpha = 0.8f))
                Icon(icon, null, modifier = Modifier.size(18.dp), tint = contentColor)
            }
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Black, color = contentColor)
        }
    }
}

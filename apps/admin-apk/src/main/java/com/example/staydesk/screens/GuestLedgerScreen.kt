package com.example.staydesk.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.BusinessDetailsRepository
import com.example.staydesk.data.HotelSession
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.data.model.FolioServiceCharge
import com.example.staydesk.data.model.Room
import com.example.staydesk.utils.ReceiptHelper
import com.google.firebase.database.FirebaseDatabase
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuestLedgerScreen(
    bookings: List<Booking>,
    rooms: List<Room>
) {
    val context = LocalContext.current
    val businessDetails by BusinessDetailsRepository.details.collectAsState()
    val sdfDate = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val sdfDateTime24 = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedStatusFilter by remember { mutableStateOf("ALL") }

    // Dialog States
    var selectedBookingForFolio by remember { mutableStateOf<Booking?>(null) }
    var selectedBookingForService by remember { mutableStateOf<Booking?>(null) }
    var selectedBookingForPayment by remember { mutableStateOf<Booking?>(null) }
    var selectedBookingForEdit by remember { mutableStateOf<Booking?>(null) }

    // Service Categories
    val serviceCategories = listOf("Breakfast", "Lunch", "Dinner", "Beverage", "Room Service", "Laundry", "Cleaning", "Extra Bed", "Custom")

    // Web-parity KPI calculations
    val activeCount = remember(bookings) {
        bookings.count { b -> 
            val eff = b.effectiveStatus
            eff == "CONFIRMED" || eff == "CHECK_IN_DUE" || eff == "CHECKED_IN" || eff == "STAYOVER" || eff == "CHECK_OUT_DUE" 
        }
    }
    val checkedInCount = remember(bookings) {
        bookings.count { b -> 
            val eff = b.effectiveStatus
            eff == "CHECKED_IN" || eff == "STAYOVER" || eff == "CHECK_OUT_DUE" 
        }
    }
    val outstandingBalance = remember(bookings) {
        bookings.filter { b -> b.effectiveStatus != "CANCELLED" }.sumOf { b ->
            val nights = ((b.checkOutDate - b.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
            val fallbackTotal = b.roomRent * nights * b.roomQuantity + b.extraServices.sumOf { it.amount }
            val total = (if (b.totalAmount > 0.0) b.totalAmount + b.extraServices.sumOf { it.amount } else fallbackTotal)
            (total - b.advancePaid).coerceAtLeast(0.0)
        }
    }

    val filteredBookings = remember(bookings, searchQuery, selectedStatusFilter) {
        bookings.filter { b ->
            val eff = b.effectiveStatus
            val statusMatches = when (selectedStatusFilter) {
                "ALL" -> true
                "BOOKED" -> eff == "CONFIRMED" || eff == "CHECK_IN_DUE"
                "CHECKED_IN" -> eff == "CHECKED_IN" || eff == "STAYOVER" || eff == "CHECK_OUT_DUE"
                "CHECKED_OUT" -> eff == "CHECKED_OUT" || eff == "AUTO_CHECKED_OUT"
                "CANCELLED" -> eff == "CANCELLED"
                else -> true
            }
            val query = searchQuery.trim()
            val matchesSearch = query.isBlank() ||
                b.guestName.contains(query, ignoreCase = true) ||
                b.guestPhone.contains(query, ignoreCase = true) ||
                b.guestEmail.contains(query, ignoreCase = true) ||
                b.bookingNumber.contains(query, ignoreCase = true) ||
                b.roomType.contains(query, ignoreCase = true) ||
                b.roomNumber.contains(query, ignoreCase = true)
            statusMatches && matchesSearch
        }.sortedByDescending { it.timestamp }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // WEB-PARITY SUMMARY GRID (Active, Checked In, Outstanding Balance)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LedgerSummaryCard(
                    badgeText = "G",
                    badgeBg = Color(0xFFDBEAFE),
                    badgeFg = Color(0xFF1D4ED8),
                    label = "Active",
                    value = activeCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                LedgerSummaryCard(
                    badgeText = "I",
                    badgeBg = Color(0xFFD1FAE5),
                    badgeFg = Color(0xFF059669),
                    label = "Checked in",
                    value = checkedInCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                LedgerSummaryCard(
                    badgeText = "₹",
                    badgeBg = Color(0xFFFEF3C7),
                    badgeFg = Color(0xFFD97706),
                    label = "Balance due",
                    value = "₹${outstandingBalance.toInt()}",
                    modifier = Modifier.weight(1.25f)
                )
            }
        }

        // SEARCH BAR
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search guest, room or booking", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = Color.Gray) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = com.example.staydesk.ui.theme.StayDeskGlass.HeaderColor,
                    focusedContainerColor = Color.White.copy(alpha = 0.92f)
                )
            )
        }

        // STATUS FILTER CHIPS (Matching Admin Web Guest Ledger)
        item {
            androidx.compose.foundation.lazy.LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val options = listOf(
                    "ALL" to "All statuses",
                    "BOOKED" to "Confirmed",
                    "CHECKED_IN" to "Checked in",
                    "CHECKED_OUT" to "Checked out",
                    "CANCELLED" to "Cancelled"
                )
                items(options) { (key, label) ->
                    val isSelected = selectedStatusFilter == key
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedStatusFilter = key },
                        label = {
                            Text(label, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        // GUEST RECORDS LIST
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
                        val bookingsLoading by com.example.staydesk.data.BookingRepository.isLoading.collectAsState()
                        if (bookingsLoading) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                com.example.staydesk.ui.common.StayDeskThrobber(size = 32.dp, strokeWidth = 3.dp)
                                Text("Loading guest records...", color = Color(0xFF334155), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        } else {
                            Text(
                                text = if (searchQuery.isNotBlank() || selectedStatusFilter != "ALL") {
                                    "No guest records match your filters."
                                } else {
                                    "No guest records yet."
                                },
                                color = Color(0xFF334155),
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        } else {
            items(filteredBookings, key = { it.id }) { booking ->
                val roomType = rooms.find { it.roomNumber == booking.roomNumber }?.roomType
                    ?: booking.roomType.ifBlank { "Room ${booking.roomNumber}" }
                val nights = ((booking.checkOutDate - booking.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
                val extraServicesTotal = booking.extraServices.sumOf { it.amount }
                val baseTotal = if (booking.totalAmount > 0.0) booking.totalAmount else (booking.roomRent * nights * booking.roomQuantity)
                val totalGuestCharges = baseTotal + extraServicesTotal
                val remBalance = (totalGuestCharges - booking.advancePaid).coerceAtLeast(0.0)

                val (statusLabel, statusBg, statusFg) = when (booking.effectiveStatus) {
                    "CONFIRMED" -> Triple("Confirmed", Color(0xFFDBEAFE), Color(0xFF1D4ED8))
                    "CHECK_IN_DUE" -> Triple("Check-In Due", Color(0xFFFEF3C7), Color(0xFFB45309))
                    "CHECKED_IN" -> Triple("Checked in", Color(0xFFD1FAE5), Color(0xFF047857))
                    "STAYOVER" -> Triple("Stayover", Color(0xFFE0E7FF), Color(0xFF4338CA))
                    "CHECK_OUT_DUE" -> Triple("Check-Out Due", Color(0xFFF3E8FF), Color(0xFF7E22CE))
                    "CHECKED_OUT", "AUTO_CHECKED_OUT" -> Triple(if(booking.effectiveStatus == "AUTO_CHECKED_OUT") "Auto Checked-Out" else "Checked out", Color(0xFFE2E8F0), Color(0xFF334155))
                    "CANCELLED" -> Triple("Cancelled", Color(0xFFFEE2E2), Color(0xFFB91C1C))
                    "NO_SHOW" -> Triple("No-show", Color(0xFFFEE2E2), Color(0xFFB91C1C))
                    else -> Triple(booking.effectiveStatus, Color(0xFFFEF3C7), Color(0xFFB45309))
                }
                val bkRef = booking.bookingNumber.ifBlank { booking.id.take(8) }
                val invRef = booking.invoiceNumber.ifBlank { "INV-${bkRef.takeLast(6).uppercase(Locale.ROOT)}" }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedBookingForFolio = booking },
                    shape = RoundedCornerShape(16.dp),
                    colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                    border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
                    elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Row 1: Guest + Contact + BK#/INV# | Status badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(booking.guestName.ifBlank { "Guest" }, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF0F172A))
                                Text(
                                    text = booking.guestPhone.ifBlank { booking.guestEmail.ifBlank { "No contact added" } },
                                    fontSize = 12.sp,
                                    color = Color(0xFF475569)
                                )
                                Text(
                                    text = "BK# $bkRef · INV# $invRef",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                            Surface(color = statusBg, shape = RoundedCornerShape(999.dp)) {
                                Text(
                                    text = statusLabel,
                                    color = statusFg,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Row 2: Room pill + Stay dates
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(color = Color(0xFFF1F5F9), shape = RoundedCornerShape(6.dp)) {
                                val qtySuffix = if (booking.roomQuantity > 1) " × ${booking.roomQuantity}" else ""
                                Text(
                                    text = "$roomType$qtySuffix",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${sdfDate.format(Date(booking.checkInDate))} – ${sdfDate.format(Date(booking.checkOutDate))}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF1E293B)
                                )
                                Text(
                                    text = "$nights night${if (nights == 1) "" else "s"} · ${booking.checkInTimeLabel} → ${booking.checkOutTimeLabel}",
                                    fontSize = 10.5.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.5f))

                        // Row 3: Booking total | Paid | Balance due
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Booking total", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text("₹${totalGuestCharges.toInt()}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                            }
                            Column {
                                Text("Paid", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text("₹${booking.advancePaid.toInt()}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF059669))
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Balance due", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text(
                                    text = "₹${remBalance.toInt()}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (remBalance > 0) Color(0xFFDC2626) else Color(0xFF059669)
                                )
                            }
                        }

                        // Row 4: Web-parity Action Buttons (Edit, Check in / Check out, Print Bill, + Service / Pay)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedIconButton(
                                onClick = { selectedBookingForEdit = booking },
                                modifier = Modifier.size(36.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit booking", modifier = Modifier.size(16.dp))
                            }

                            val eff = booking.effectiveStatus
                            if (eff == "CONFIRMED" || eff == "CHECK_IN_DUE") {
                                Button(
                                    onClick = {
                                        com.example.staydesk.data.BookingRepository.updateBookingStatus(booking.id, BookingStatus.CHECKED_IN)
                                        Toast.makeText(context, "${booking.guestName} checked in", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                                    modifier = Modifier.weight(1f).height(36.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Text("Check in", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else if (eff == "CHECKED_IN" || eff == "STAYOVER" || eff == "CHECK_OUT_DUE") {
                                Button(
                                    onClick = {
                                        com.example.staydesk.data.BookingRepository.updateBookingStatus(booking.id, BookingStatus.COMPLETED)
                                        Toast.makeText(context, "${booking.guestName} checked out", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1D4ED8)),
                                    modifier = Modifier.weight(1f).height(36.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Text("Check out", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Button(
                                onClick = { selectedBookingForService = booking },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3A8A), contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(36.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Text("+ Service", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }

                            Button(
                                onClick = { selectedBookingForPayment = booking },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3A8A), contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(36.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Text("Pay", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }

                            Button(
                                onClick = { ReceiptHelper.printBookingReceipt(context, booking, businessDetails, roomType) },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3A8A), contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(36.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Text("Print Bill", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }

    if (selectedBookingForEdit != null) {
        val editBooking = selectedBookingForEdit!!
        com.example.staydesk.ui.waiter.AddBookingDialog(
            rooms = rooms,
            initialBooking = editBooking,
            onDismiss = { selectedBookingForEdit = null },
            onConfirm = { updated ->
                val targetHotelId = updated.hotelId.ifBlank { editBooking.hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" } }
                com.example.staydesk.data.BookingRepository.addBooking(updated.copy(id = editBooking.id, hotelId = targetHotelId))
                selectedBookingForEdit = null
            },
            onCancelBooking = {
                com.example.staydesk.data.BookingRepository.updateBookingStatus(editBooking.id, BookingStatus.CANCELLED)
                selectedBookingForEdit = null
            }
        )
    }

    // 1. ADD FOOD / SERVICE CHARGE DIALOG (+)
    if (selectedBookingForService != null) {
        val b = selectedBookingForService!!
        val catalogItems by com.example.staydesk.data.FoodServicesRepository.foodItems.collectAsState()

        var serviceCategory by remember { mutableStateOf("Breakfast") }
        var serviceTitle by remember { mutableStateOf("") }
        var serviceAmountStr by remember { mutableStateOf("") }
        var categoryDropExpanded by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { selectedBookingForService = null },
            title = { Text("Add Food / Service Charge (+)", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Guest: ${b.guestName} (Room ${b.roomNumber})", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

                    // 1-TAP CATALOG QUICK PICKER FOR SELECTED CATEGORY ONLY
                    val categoryFilteredItems = remember(catalogItems, serviceCategory) {
                        catalogItems.filter { item ->
                            item.isAvailable && item.category.equals(serviceCategory, ignoreCase = true)
                        }
                    }

                    if (categoryFilteredItems.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("$serviceCategory Quick Picker (Tap to Auto-Fill)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                            androidx.compose.foundation.lazy.LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(categoryFilteredItems) { item ->
                                    Surface(
                                        onClick = {
                                            serviceTitle = item.name
                                            serviceAmountStr = item.price.toInt().toString()
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFFE3F2FD),
                                        border = BorderStroke(1.dp, Color(0xFF90CAF9))
                                    ) {
                                        Text(
                                            text = "${item.name} (₹${item.price.toInt()})",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF1565C0),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Category Dropdown
                    ExposedDropdownMenuBox(
                        expanded = categoryDropExpanded,
                        onExpandedChange = { categoryDropExpanded = !categoryDropExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = serviceCategory,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Service Category *") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryDropExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = categoryDropExpanded,
                            onDismissRequest = { categoryDropExpanded = false }
                        ) {
                            serviceCategories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat) },
                                    onClick = {
                                        serviceCategory = cat
                                        categoryDropExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // Item Description / Title Input
                    OutlinedTextField(
                        value = serviceTitle,
                        onValueChange = { serviceTitle = it },
                        label = { Text("Item Description / Note *") },
                        placeholder = { Text("e.g. Veg Paratha & Tea x2") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )

                    // Amount Input
                    OutlinedTextField(
                        value = serviceAmountStr,
                        onValueChange = { serviceAmountStr = it.filter { c -> c.isDigit() } },
                        label = { Text("Charge Amount *") },
                        prefix = { Text("₹ ") },
                        placeholder = { Text("250") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = serviceAmountStr.toDoubleOrNull() ?: 0.0
                        if (amt > 0) {
                            val newService = FolioServiceCharge(
                                category = serviceCategory,
                                title = serviceTitle.ifBlank { serviceCategory },
                                amount = amt
                            )
                            val updatedServices = b.extraServices + newService
                            val updatedBooking = b.copy(extraServices = updatedServices)

                            val hId = b.hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
                            com.example.staydesk.data.BookingRepository.addBooking(updatedBooking.copy(hotelId = hId))

                            Toast.makeText(context, "Added $serviceCategory Charge (₹${amt.toInt()}) to Guest Folio!", Toast.LENGTH_SHORT).show()
                            selectedBookingForService = null
                        }
                    }
                ) {
                    Text("Add Charge")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedBookingForService = null }) { Text("Cancel") }
            }
        )
    }

    // 2. DETAILED GUEST LEDGER FOLIO STATEMENT DIALOG
    if (selectedBookingForFolio != null) {
        val b = selectedBookingForFolio!!
        val roomType = rooms.find { it.roomNumber == b.roomNumber }?.roomType ?: b.roomType
        val nights = ((b.checkOutDate - b.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
        val perNight = b.roomRent
        val subtotal = perNight * nights * b.roomQuantity
        val extraServicesTotal = b.extraServices.sumOf { it.amount }
        val totalGuestCharges = subtotal + extraServicesTotal
        val autoGstRate = if (perNight <= 1000) 0.0 else if (perNight <= 7500) 0.05 else 0.18
        val gstVal = if (autoGstRate > 0) totalGuestCharges - (totalGuestCharges / (1.0 + autoGstRate)) else 0.0
        val remainingDue = (totalGuestCharges - b.advancePaid).coerceAtLeast(0.0)

        AlertDialog(
            onDismissRequest = { selectedBookingForFolio = null },
            title = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Booking Bill / Invoice", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    IconButton(onClick = { selectedBookingForFolio = null }) { Icon(Icons.Default.Close, null) }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("BK# ${b.bookingNumber.ifBlank { b.id.take(8) }} • ${b.guestName}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                    Text("Phone: ${b.guestPhone} | Room: ${b.roomNumber} ($roomType)", fontSize = 12.sp, color = Color.DarkGray)
                    Text("Stay: ${sdfDate.format(Date(b.checkInDate))} to ${sdfDate.format(Date(b.checkOutDate))} ($nights Nights)", fontSize = 11.sp, color = Color.Gray)

                    HorizontalDivider(thickness = 1.dp, color = Color.LightGray)

                    Text("FOLIO TRANSACTIONS (DEBITS & CREDITS)", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.Black)

                    // Debit Entry: Accommodation
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("[+] Room Accommodation ($nights N)", fontSize = 12.sp)
                        Text("₹ ${subtotal.toInt()}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    // Debit Entry: GST Tax
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("[+] GST Tax (${(autoGstRate * 100).toInt()}%)", fontSize = 12.sp)
                        Text("+ ₹ ${gstVal.toInt()}", fontSize = 12.sp, color = Color(0xFF1976D2))
                    }

                    // Debit Entries: Food & Extra Services
                    b.extraServices.forEach { service ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("[+] ${service.category}: ${service.title}", fontSize = 11.5.sp, color = Color(0xFFF57F17))
                            Text("+ ₹ ${service.amount.toInt()}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF57F17))
                        }
                    }

                    // Credit Entry: Payments Received
                    if (b.advancePaid > 0) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("[-] Payments Received (${b.paymentMode})", fontSize = 12.sp, color = Color(0xFF2E7D32))
                            Text("- ₹ ${b.advancePaid.toInt()}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = Color.Gray.copy(alpha = 0.3f))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Charges (Debits)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("₹ ${totalGuestCharges.toInt()}", fontWeight = FontWeight.Black, fontSize = 14.sp)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Payments (Credits)", fontSize = 12.sp, color = Color(0xFF2E7D32))
                        Text("₹ ${b.advancePaid.toInt()}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Ledger Balance Due", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFFD32F2F))
                        Text("₹ ${remainingDue.toInt()}", fontWeight = FontWeight.Black, fontSize = 16.sp, color = if (remainingDue > 0) Color(0xFFD32F2F) else Color(0xFF2E7D32))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pdfUri = ReceiptHelper.generateGuestLedgerPdf(context, b, businessDetails, roomType)
                        if (pdfUri != null) {
                            ReceiptHelper.sharePdfReceipt(context, pdfUri)
                        }
                    }
                ) {
                    Icon(Icons.Default.Share, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share PDF Folio")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedBookingForFolio = null }) { Text("Close") }
            }
        )
    }

    // 3. RECORD PAYMENT DIALOG
    if (selectedBookingForPayment != null) {
        val b = selectedBookingForPayment!!
        val roomType = rooms.find { it.roomNumber == b.roomNumber }?.roomType ?: b.roomType
        val nights = ((b.checkOutDate - b.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
        val perNight = b.roomRent
        val subtotal = perNight * nights * b.roomQuantity
        val extraServicesTotal = b.extraServices.sumOf { it.amount }
        val tot = subtotal + extraServicesTotal
        val remainingDue = (tot - b.advancePaid).coerceAtLeast(0.0)

        var paymentAmountStr by remember { mutableStateOf(remainingDue.toInt().toString()) }
        var paymentModeStr by remember { mutableStateOf("UPI") }

        AlertDialog(
            onDismissRequest = { selectedBookingForPayment = null },
            title = { Text("Collect Folio Payment", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Guest: ${b.guestName} (${b.guestPhone})", fontSize = 13.sp)
                    Text("Current Outstanding Due: ₹ ${remainingDue.toInt()}", fontWeight = FontWeight.Bold, color = Color(0xFFD32F2F))

                    OutlinedTextField(
                        value = paymentAmountStr,
                        onValueChange = { paymentAmountStr = it.filter { c -> c.isDigit() } },
                        label = { Text("Payment Amount Received *") },
                        prefix = { Text("₹ ") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )

                    Text("Payment Mode", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("UPI", "Cash", "Card").forEach { mode ->
                            FilterChip(
                                selected = paymentModeStr == mode,
                                onClick = { paymentModeStr = mode },
                                label = { Text(mode) },
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = paymentAmountStr.toDoubleOrNull() ?: 0.0
                        if (amt > 0) {
                            val updatedAdvance = b.advancePaid + amt
                            val updatedBooking = b.copy(
                                advancePaid = updatedAdvance,
                                paymentMode = paymentModeStr
                            )
                            val hId = b.hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
                            com.example.staydesk.data.BookingRepository.addBooking(updatedBooking.copy(hotelId = hId))

                            Toast.makeText(context, "Payment of ₹${amt.toInt()} recorded successfully!", Toast.LENGTH_SHORT).show()
                            selectedBookingForPayment = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) {
                    Text("Record Payment")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedBookingForPayment = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LedgerSummaryCard(
    badgeText: String,
    badgeBg: Color,
    badgeFg: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = com.example.staydesk.ui.theme.StayDeskGlass.CardColor,
        border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(badgeBg, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    color = badgeFg
                )
            }
            Column {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    color = Color(0xFF475569),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = value,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF0F172A),
                    maxLines = 1
                )
            }
        }
    }
}

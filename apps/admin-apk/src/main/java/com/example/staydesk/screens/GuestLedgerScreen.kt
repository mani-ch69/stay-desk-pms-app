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
    var selectedFilter by remember { mutableStateOf("All Guests") }

    // Dialog States
    var selectedBookingForFolio by remember { mutableStateOf<Booking?>(null) }
    var selectedBookingForService by remember { mutableStateOf<Booking?>(null) }
    var selectedBookingForPayment by remember { mutableStateOf<Booking?>(null) }

    // Service Categories
    val serviceCategories = listOf("Breakfast", "Lunch", "Dinner", "Beverages", "Room Service", "Laundry", "Cleaning", "Extra Bed", "Custom")

    val filteredBookings = remember(bookings, searchQuery, selectedFilter) {
        bookings.filter { b ->
            if (b.status == BookingStatus.CANCELLED) return@filter false

            val matchesSearch = searchQuery.isBlank() ||
                    b.guestName.contains(searchQuery, ignoreCase = true) ||
                    b.bookingNumber.contains(searchQuery, ignoreCase = true) ||
                    b.guestPhone.contains(searchQuery, ignoreCase = true) ||
                    b.roomNumber.contains(searchQuery, ignoreCase = true)

            val nights = ((b.checkOutDate - b.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
            val subtotal = b.roomRent * nights * b.roomQuantity
            val extraServicesTotal = b.extraServices.sumOf { it.amount }
            val totalGuestCharges = subtotal + extraServicesTotal
            val autoGstRate = if (b.roomRent <= 1000) 0.0 else if (b.roomRent <= 7500) 0.05 else 0.18
            val gstVal = if (autoGstRate > 0) totalGuestCharges - (totalGuestCharges / (1.0 + autoGstRate)) else 0.0
            val remBalance = (totalGuestCharges - b.advancePaid).coerceAtLeast(0.0)

            val matchesFilter = when (selectedFilter) {
                "Pending Balance" -> remBalance > 0.0
                "Settled" -> remBalance <= 0.0
                else -> true
            }

            matchesSearch && matchesFilter
        }.sortedByDescending { it.timestamp }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // SEARCH BAR
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search Guest Ledger by Name, Phone, Room #") },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = Color.Gray) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = com.example.staydesk.ui.theme.StayDeskGlass.HeaderColor,
                    focusedContainerColor = Color.White.copy(alpha = 0.9f)
                )
            )
        }

        // FILTER CHIPS (All Guests, Pending Balance, Settled)
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All Guests", "Pending Balance", "Settled").forEach { filter ->
                    val isSelected = selectedFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                        shape = RoundedCornerShape(8.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        // GUEST LEDGER CARDS LIST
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
                        Text("No guest account folios found", color = Color(0xFF334155), fontSize = 13.sp)
                    }
                }
            }
        } else {
            items(filteredBookings, key = { it.id }) { booking ->
                val roomType = rooms.find { it.roomNumber == booking.roomNumber }?.roomType ?: booking.roomType
                val nights = ((booking.checkOutDate - booking.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
                val perNight = booking.roomRent
                val subtotal = perNight * nights * booking.roomQuantity
                val extraServicesTotal = booking.extraServices.sumOf { it.amount }
                val totalGuestCharges = subtotal + extraServicesTotal
                val autoGstRate = if (perNight <= 1000) 0.0 else if (perNight <= 7500) 0.05 else 0.18
                val gstVal = if (autoGstRate > 0) totalGuestCharges - (totalGuestCharges / (1.0 + autoGstRate)) else 0.0
                val remBalance = (totalGuestCharges - booking.advancePaid).coerceAtLeast(0.0)

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedBookingForFolio = booking },
                    shape = RoundedCornerShape(16.dp),
                    colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                    border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
                    elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Header Row: Guest Name & Status Badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    modifier = Modifier.size(38.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                ) {
                                    Icon(Icons.Default.Person, null, modifier = Modifier.padding(8.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(booking.guestName.ifBlank { "Guest" }, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.Black)
                                    Text(booking.guestPhone.ifBlank { "N/A" }, fontSize = 12.sp, color = Color.Gray)
                                }
                            }

                            Surface(
                                color = if (remBalance <= 0) Color(0xFFE8F5E9) else Color(0xFFFFEBEE),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = if (remBalance <= 0) "SETTLED" else "PENDING ₹${remBalance.toInt()}",
                                    color = if (remBalance <= 0) Color(0xFF2E7D32) else Color(0xFFC62828),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.5f))

                        // Room & Booking Info
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("BK#: BK#${booking.bookingNumber.ifBlank { booking.id.take(8) }}", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            val roomQtySuffix = if (booking.roomQuantity > 1) " (${booking.roomQuantity} Rooms)" else ""
                            Text("Room ${booking.roomNumber}$roomQtySuffix ($roomType)", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }

                        Text("Check-In: ${sdfDateTime24.format(Date(booking.checkInDate))}", fontSize = 11.sp, color = Color(0xFF2E7D32))

                        // Added Food & Service Charges Badge (If any)
                        if (booking.extraServices.isNotEmpty()) {
                            Surface(
                                color = Color(0xFFFFF8E1),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color(0xFFFFE082))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Food & Services (${booking.extraServices.size} items)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF57F17))
                                    Text("+ ₹ ${extraServicesTotal.toInt()}", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color(0xFFF57F17))
                                }
                            }
                        }

                        // Financial Breakdown Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Total Charges (+)", fontSize = 10.sp, color = Color.Gray)
                                Text("₹ ${totalGuestCharges.toInt()}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                            }
                            Column {
                                Text("Payments Received (-)", fontSize = 10.sp, color = Color.Gray)
                                Text("₹ ${booking.advancePaid.toInt()}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Ledger Balance", fontSize = 10.sp, color = Color.Gray)
                                Text("₹ ${remBalance.toInt()}", fontSize = 14.sp, fontWeight = FontWeight.Black, color = if (remBalance > 0) Color(0xFFC62828) else Color(0xFF2E7D32))
                            }
                        }

                        // ACTION BUTTONS ROW
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // 1. ADD FOOD / SERVICE CHARGE (+)
                            OutlinedButton(
                                onClick = { selectedBookingForService = booking },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).height(38.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Default.Fastfood, null, modifier = Modifier.size(14.dp), tint = Color(0xFF1976D2))
                                Spacer(Modifier.width(3.dp))
                                Text("+ Service/Food", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }

                            // 2. VIEW FOLIO / PRINT STATEMENT
                            OutlinedButton(
                                onClick = { selectedBookingForFolio = booking },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(0.9f).height(38.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Default.ReceiptLong, null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Folio", fontSize = 10.5.sp)
                            }

                            // 3. COLLECT PAYMENT / SHARE PDF
                            if (remBalance > 0) {
                                Button(
                                    onClick = { selectedBookingForPayment = booking },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                                    modifier = Modifier.weight(1.1f).height(38.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Default.Payments, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("Pay ₹${remBalance.toInt()}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        val pdfUri = ReceiptHelper.generateGuestLedgerPdf(context, booking, businessDetails, roomType)
                                        if (pdfUri != null) {
                                            ReceiptHelper.sharePdfReceipt(context, pdfUri)
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(0.9f).height(38.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Default.Share, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("Share PDF", fontSize = 10.5.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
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

                            val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
                            FirebaseDatabase.getInstance().getReference("hotels")
                                .child(hId).child("bookings").child(b.id).setValue(updatedBooking)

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
                            val hId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
                            FirebaseDatabase.getInstance().getReference("hotels")
                                .child(hId).child("bookings").child(b.id).setValue(updatedBooking)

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

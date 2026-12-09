package com.example.staydesk.ui.waiter

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.staydesk.data.model.*
import com.example.staydesk.ui.common.ReservationFormContent
import kotlinx.coroutines.delay
import android.widget.Toast
import kotlinx.coroutines.launch
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddBookingDialog(
    rooms: List<Room>,
    initialBooking: Booking? = null,
    onDismiss: () -> Unit,
    onConfirm: (Booking) -> Unit,
    onDeleteClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val liveRooms by com.example.staydesk.data.RoomRepository.rooms.collectAsState()
    val effectiveRooms = remember(rooms, liveRooms) {
        if (liveRooms.isNotEmpty()) liveRooms else rooms
    }
    val viewModel: AdminMenuViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val allBookings by viewModel.bookings.collectAsState()

    var currentBookingData by remember(initialBooking) { mutableStateOf(initialBooking ?: Booking()) }
    var isSaving by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (initialBooking == null) "New Booking" else "Edit Booking", fontWeight = FontWeight.Bold) },
                    actions = {
                        if (initialBooking != null) {
                            val businessDetails by com.example.staydesk.data.BusinessDetailsRepository.details.collectAsState()
                            val roomType = effectiveRooms.find { it.roomNumber == currentBookingData.roomNumber }?.roomType ?: currentBookingData.roomType

                            IconButton(
                                onClick = {
                                    val pdfUri = com.example.staydesk.utils.ReceiptHelper.generateBookingPdfReceipt(context, currentBookingData, businessDetails, roomType)
                                    if (pdfUri != null) {
                                        com.example.staydesk.utils.ReceiptHelper.sharePdfReceipt(context, pdfUri)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Share Receipt", tint = MaterialTheme.colorScheme.primary)
                            }

                            IconButton(
                                onClick = {
                                    val pdfUri = com.example.staydesk.utils.ReceiptHelper.generateBookingPdfReceipt(context, currentBookingData, businessDetails, roomType)
                                    if (pdfUri != null) {
                                        com.example.staydesk.utils.ReceiptHelper.printPdfDocument(context, pdfUri)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Print, contentDescription = "Print PDF Bill", tint = MaterialTheme.colorScheme.primary)
                            }

                            if (onDeleteClick != null) {
                                IconButton(onClick = onDeleteClick) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color.Red)
                                }
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.Black)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                )
            },
            bottomBar = {
                val rawPhoneDigits = currentBookingData.guestPhone.filter { it.isDigit() }
                val isPhoneValid = when {
                    currentBookingData.guestPhone.isBlank() || rawPhoneDigits.isBlank() -> true
                    currentBookingData.guestPhone.contains(" ") -> {
                        val parts = currentBookingData.guestPhone.split(" ", limit = 2)
                        val digits = parts.getOrNull(1)?.filter { it.isDigit() } ?: ""
                        digits.isBlank() || digits.length == 10
                    }
                    rawPhoneDigits.length == 10 -> true
                    rawPhoneDigits.length >= 11 && rawPhoneDigits.takeLast(10).length == 10 -> true
                    else -> false
                }

                val isStayValid = currentBookingData.roomQuantity > 0 &&
                        currentBookingData.checkInDate > 0L &&
                        currentBookingData.checkOutDate > currentBookingData.checkInDate

                val isGuestValid = currentBookingData.guestName.trim().isNotBlank() && isPhoneValid
                val isPaymentValid = currentBookingData.roomRent > 0.0

                // Mandatory fields only: Stay Details, Guest Name, Room Rent.
                // Mobile Number (Optional), ID Proof and Special Requests are NOT mandatory.
                val isFormValid = isStayValid && isGuestValid && isPaymentValid

                Column(
                    modifier = Modifier
                        .background(Color.White)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                isSaving = true
                                val bId = if (initialBooking == null || initialBooking.id.isBlank()) UUID.randomUUID().toString() else initialBooking.id
                                val bNum = if (initialBooking == null || initialBooking.bookingNumber.isBlank()) (1000000000L..9999999999L).random().toString() else initialBooking.bookingNumber
                                val activeHotelId = com.example.staydesk.data.HotelSession.hotelId.value ?: "Ganga_Homes_001"
                                
                                val rawRoom = currentBookingData.roomNumber.trim()
                                val rNum = when {
                                    rawRoom.isNotBlank() && !rawRoom.equals(currentBookingData.roomType, ignoreCase = true) -> rawRoom
                                    else -> {
                                        effectiveRooms.find { it.roomType.equals(currentBookingData.roomType, ignoreCase = true) }?.roomNumber?.ifBlank { "101" } ?: "101"
                                    }
                                }

                                val finalBooking = currentBookingData.copy(
                                    id = bId,
                                    bookingNumber = bNum,
                                    hotelId = if (currentBookingData.hotelId.isNotBlank()) currentBookingData.hotelId else activeHotelId,
                                    roomNumber = rNum
                                )
                                currentBookingData = finalBooking
                                onConfirm(finalBooking)
                                isSaving = false

                                val secManager = com.example.staydesk.utils.SecurityManager(context)
                                if (secManager.isAutoPrintPreviewEnabled()) {
                                    showSaveDialog = true
                                } else {
                                    Toast.makeText(context, "Booking BK#$bNum saved successfully", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1976D2), // Highlighted Blue when enabled
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFFE2E8F0), // Dimmed Gray when not highlighted
                            disabledContentColor = Color(0xFF94A3B8)
                        ),
                        elevation = if (isFormValid) ButtonDefaults.buttonElevation(defaultElevation = 4.dp) else ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        enabled = !isSaving && isFormValid
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isFormValid) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = Color.White
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    text = if (isFormValid) "Save Booking" else "Save Booking (Fill Mandatory Details)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }
                        }
                    }

                    if (!isFormValid) {
                        val missingFields = mutableListOf<String>()
                        if (currentBookingData.guestName.trim().isBlank()) missingFields.add("Guest Name")
                        if (!isPhoneValid) missingFields.add("10-Digit Mobile")
                        if (!isPaymentValid) missingFields.add("Room Rent")
                        if (!isStayValid) missingFields.add("Stay Dates/Room")

                        Text(
                            text = "Mandatory: ${missingFields.joinToString(" • ")}",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B),
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        )
                    }
                }
            }
        ) { padding ->
            LazyColumn(modifier = Modifier.padding(padding).fillMaxSize().background(Color(0xFFF8F9FA)), contentPadding = PaddingValues(16.dp)) {
                item {
                    ReservationFormContent(
                        rooms = effectiveRooms,
                        allBookings = allBookings,
                        initialBooking = initialBooking,
                        onDataChanged = { updatedData ->
                            currentBookingData = updatedData
                        }
                    )
                }
                item { Spacer(Modifier.height(40.dp)) }
            }
        }

        // BOOKING BILL PRINT PREVIEW DIALOG
        if (showSaveDialog) {
            val context = LocalContext.current
            val businessDetails by com.example.staydesk.data.BusinessDetailsRepository.details.collectAsState()
            val cleanRoomNo = currentBookingData.roomNumber.removePrefix("Room ").trim()
            val matchedRoom = effectiveRooms.find { 
                it.roomNumber.equals(cleanRoomNo, ignoreCase = true) || 
                it.roomNumber.equals(currentBookingData.roomNumber, ignoreCase = true) ||
                cleanRoomNo.contains(it.roomNumber)
            }
            val roomType = matchedRoom?.roomType?.ifBlank { currentBookingData.roomType } ?: currentBookingData.roomType.ifBlank { "Deluxe Room" }
            val dfDate = remember { java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()) }
            val dfTime = remember { java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", java.util.Locale.getDefault()) }

            val nights = ((currentBookingData.checkOutDate - currentBookingData.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
            val perNightRate = currentBookingData.roomRent
            val subtotal = perNightRate * nights * currentBookingData.roomQuantity
            val autoGstRate = if (perNightRate <= 1000) 0.0 else if (perNightRate <= 7500) 0.05 else 0.18
            val gstTaxVal = if (subtotal > 0) subtotal * autoGstRate else 0.0
            val totalAmount = if (currentBookingData.totalAmount > 0) currentBookingData.totalAmount else (subtotal + gstTaxVal - currentBookingData.discount)
            val advanceVal = currentBookingData.advancePaid
            val remaining = (totalAmount - advanceVal).coerceAtLeast(0.0)

            Dialog(
                onDismissRequest = { showSaveDialog = false; onDismiss() },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(0.92f).padding(16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    shadowElevation = 8.dp
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // TOP BAR WITH TITLE, SHARE AND CLOSE BUTTONS
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Booking Bill Print Preview",
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // SHARE BUTTON
                                IconButton(
                                    onClick = {
                                        val pdfUri = com.example.staydesk.utils.ReceiptHelper.generateBookingPdfReceipt(context, currentBookingData, businessDetails, roomType)
                                        if (pdfUri != null) {
                                            com.example.staydesk.utils.ReceiptHelper.sharePdfReceipt(context, pdfUri)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Share", tint = MaterialTheme.colorScheme.primary)
                                }
                                // PREVIEW CLOSE BUTTON (X)
                                IconButton(
                                    onClick = {
                                        showSaveDialog = false
                                        onDismiss()
                                    }
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Close Preview", tint = Color.Gray)
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), thickness = 1.dp, color = Color.LightGray.copy(alpha = 0.5f))

                        // VISUAL 3-INCH THERMAL POS BILL PRINT PREVIEW (CARD)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color.LightGray)
                        ) {
                            Column(
                                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 22.dp, bottom = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // 80mm Header (Dynamic from Business Details / General Info & Property Status)
                                val hotelDisplayName = businessDetails.hotelName.ifBlank { businessDetails.propertyName.ifEmpty { "STAY DESK HOTEL" } }
                                val fullAddress = listOf(businessDetails.address, businessDetails.city, businessDetails.state, businessDetails.pinCode)
                                    .filter { it.isNotBlank() }
                                    .joinToString(", ")

                                Text(hotelDisplayName, fontWeight = FontWeight.Black, fontSize = 15.sp, color = Color.Black, textAlign = TextAlign.Center)
                                if (fullAddress.isNotEmpty()) Text(fullAddress, fontSize = 10.sp, color = Color.Gray, textAlign = TextAlign.Center)
                                if (businessDetails.phone.isNotEmpty()) Text("Ph: ${businessDetails.phone}", fontSize = 10.sp, color = Color.Gray, textAlign = TextAlign.Center)
                                if (businessDetails.email.isNotEmpty()) Text("Email: ${businessDetails.email}", fontSize = 10.sp, color = Color.Gray, textAlign = TextAlign.Center)
                                if (businessDetails.gstNumber.isNotEmpty()) Text("GSTIN: ${businessDetails.gstNumber}", fontSize = 10.sp, color = Color.Gray, textAlign = TextAlign.Center)

                                Text("--------------------------------------------------", fontSize = 10.sp, color = Color.LightGray)

                                // Guest & Booking Details (Centered)
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text("BK #: BK#${currentBookingData.bookingNumber.ifBlank { currentBookingData.id.take(8) }}  |  ${dfDate.format(java.util.Date(currentBookingData.timestamp))}", fontWeight = FontWeight.Bold, fontSize = 11.sp, textAlign = TextAlign.Center)
                                    Text("Guest: ${currentBookingData.guestName} (${currentBookingData.guestPhone})", fontSize = 11.sp, textAlign = TextAlign.Center)
                                    val billRoomQty = if (currentBookingData.roomQuantity > 1) " (${currentBookingData.roomQuantity} Rooms)" else ""
                                    Text("Room: ${currentBookingData.roomNumber}$billRoomQty ($roomType)", fontSize = 11.sp, color = Color.DarkGray, textAlign = TextAlign.Center)
                                    Text("Check-In: ${dfTime.format(java.util.Date(currentBookingData.checkInDate))}", fontSize = 10.sp, color = Color(0xFF2E7D32), textAlign = TextAlign.Center)
                                    Text("Check-Out: ${dfTime.format(java.util.Date(currentBookingData.checkOutDate))} ($nights N)", fontSize = 10.sp, color = Color(0xFFF57C00), textAlign = TextAlign.Center)
                                }

                                Text("--------------------------------------------------", fontSize = 10.sp, color = Color.LightGray)

                                // Bill Breakdown Table
                                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                        Text("Room Rent ($nights N x ${currentBookingData.roomQuantity} R)", fontSize = 11.sp)
                                        Text("₹ ${subtotal.toInt()}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                        Text("GST Tax (${(autoGstRate * 100).toInt()}%)", fontSize = 11.sp)
                                        Text("+ ₹ ${gstTaxVal.toInt()}", fontSize = 11.sp, color = Color(0xFF1976D2))
                                    }
                                    if (currentBookingData.discount > 0) {
                                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                            Text("Discount", fontSize = 11.sp)
                                            Text("- ₹ ${currentBookingData.discount.toInt()}", fontSize = 11.sp, color = Color(0xFF2E7D32))
                                        }
                                    }
                                }

                                Text("--------------------------------------------------", fontSize = 10.sp, color = Color.LightGray)

                                // Totals
                                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                        Text("TOTAL AMOUNT:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text("₹ ${totalAmount.toInt()}", fontWeight = FontWeight.Black, fontSize = 14.sp, color = Color(0xFF1976D2))
                                    }
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                        Text("Advance Paid:", fontSize = 11.sp)
                                        Text("₹ ${advanceVal.toInt()}", fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Color(0xFF2E7D32))
                                    }
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                        Text("REMAINING BAL:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFFD32F2F))
                                        Text("₹ ${remaining.toInt()}", fontWeight = FontWeight.Black, fontSize = 14.sp, color = Color(0xFFD32F2F))
                                    }
                                }

                                Text("--------------------------------------------------", fontSize = 10.sp, color = Color.LightGray)

                                // Bottom Kotak 811 UPI Payment QR Code (MANISH CHAURASIYA - 9450872557@kotakbank)
                                val qrBitmap = remember(remaining) {
                                    com.example.staydesk.utils.ReceiptHelper.generatePaymentUpiQrCode(
                                        upiId = "9450872557@kotakbank",
                                        payeeName = "MANISH CHAURASIYA",
                                        amount = if (remaining > 0) remaining else null,
                                        size = 200
                                    )
                                }
                                if (qrBitmap != null) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(top = 2.dp)
                                    ) {
                                        coil.compose.AsyncImage(
                                            model = qrBitmap,
                                            contentDescription = "UPI Payment QR Code",
                                            modifier = Modifier.size(90.dp)
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text("Scan to pay with any UPI app", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.Black, textAlign = TextAlign.Center)
                                        Text("MANISH CHAURASIYA • 9450872557@kotakbank", fontSize = 8.sp, color = Color.Gray, textAlign = TextAlign.Center)
                                    }
                                }

                                Text("--------------------------------------------------", fontSize = 10.sp, color = Color.LightGray)
                                Text("*** THANK YOU FOR STAYING ***", fontSize = 9.sp, color = Color.Gray, textAlign = TextAlign.Center)
                                
                                Text(
                                    text = "Powered by StayDesk",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Gray,
                                    modifier = Modifier.align(Alignment.End).padding(top = 2.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        // BOTTOM ACTION BUTTONS
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    val pdfUri = com.example.staydesk.utils.ReceiptHelper.generateBookingPdfReceipt(context, currentBookingData, businessDetails, roomType)
                                    if (pdfUri != null) {
                                        com.example.staydesk.utils.ReceiptHelper.printPdfDocument(context, pdfUri)
                                    }
                                    showSaveDialog = false
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f).height(46.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Print, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Print PDF")
                            }

                            OutlinedButton(
                                onClick = {
                                    showSaveDialog = false
                                    onDismiss()
                                },
                                modifier = Modifier.weight(0.7f).height(46.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Close")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BookingAccordionSection(title: String, icon: ImageVector, isExpanded: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(2.dp), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth().clickable { onToggle() }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = if(isExpanded) Color(0xFF1976D2) else Color.Gray, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp)); Text(text = title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if(isExpanded) Color(0xFF1976D2) else Color.Black)
                }
                Icon(if(isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = Color.Gray)
            }
            AnimatedVisibility(visible = isExpanded) { Column(modifier = Modifier.padding(top = 16.dp)) { content() } }
        }
    }
}

@Composable
fun SimpleCounter(value: Int, maxValue: Int = Int.MAX_VALUE, onValueChange: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().height(48.dp).background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp)), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { if(value > 0) onValueChange(value - 1) }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Remove, null) }
        Text(text = "$value", modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        IconButton(onClick = { if(value < maxValue) onValueChange(value + 1) }, modifier = Modifier.weight(1f), enabled = value < maxValue) { Icon(Icons.Default.Add, null) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimpleDropdown(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(value = selected, onValueChange = {}, readOnly = true, label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor().fillMaxWidth(), shape = RoundedCornerShape(8.dp))
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { options.forEach { opt -> DropdownMenuItem(text = { Text(opt) }, onClick = { onSelect(opt); expanded = false }) } }
    }
}

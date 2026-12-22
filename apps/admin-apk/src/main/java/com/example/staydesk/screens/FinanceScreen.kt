package com.example.staydesk.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.BusinessDetailsRepository
import com.example.staydesk.data.HotelSession
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.data.model.Room
import com.example.staydesk.ui.theme.StayDeskGlass
import com.example.staydesk.ui.waiter.AddPaymentDialog
import com.example.staydesk.utils.QRCodeGenerator
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.max
import kotlin.math.roundToLong

data class FinanceSummary(
    val totalRevenue: Double,
    val totalCollected: Double,
    val totalPending: Double,
    val totalGst: Double,
    val count: Int
)

data class FinanceBookingBreakdown(
    val total: Double,
    val paid: Double,
    val due: Double,
    val gstAmount: Double,
    val gstRatePct: Double,
    val nights: Int
)

data class FinanceSettingsData(
    val accountHolder: String = "",
    val bankName: String = "",
    val accountNumber: String = "",
    val ifscCode: String = "",
    val branchName: String = "",
    val accountType: String = "Current",
    val upiId: String = "",
    val upiName: String = "",
    val customQrDataUrl: String = "",
    val showOnInvoice: Boolean = true
)

object FinanceCalculations {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"

    fun firebaseRef(hotelId: String) = FirebaseDatabase.getInstance(DB_URL)
        .getReference("hotels")
        .child(hotelId)
        .child("property_config")
        .child("financeSettings")

    /**
     * Exact parity with Admin Web renderFinanceTab() (effective 22 Sep 2025):
     * Per room, per night slab (<= 7500 -> 5%, > 7500 -> 18%).
     * GST is STRICTLY INCLUDED in Total Amount — never added separately.
     */
    fun calculateBookingBreakdown(booking: Booking): FinanceBookingBreakdown {
        val nights = if (booking.checkInDate > 0L && booking.checkOutDate > 0L) {
            max(1, Math.round((booking.checkOutDate - booking.checkInDate).toDouble() / 86400000.0).toInt())
        } else 1
        val qty = max(1, booking.roomQuantity)
        val rent = booking.roomRent.coerceAtLeast(0.0)
        val subtotal = rent * nights * qty
        val discount = booking.discount.coerceAtLeast(0.0)
        val total = if (booking.totalAmount > 0.0) booking.totalAmount else (subtotal - discount).coerceAtLeast(0.0)
        val perNightRent = if (rent > 0.0) rent else total / max(1, nights * qty).toDouble()
        val gstRatePct = if (perNightRent <= 7500.0) 5.0 else 18.0
        val gstVal = if (booking.gstAmount > 0.0) {
            booking.gstAmount
        } else {
            (total * gstRatePct) / (100.0 + gstRatePct)
        }
        val paid = booking.advancePaid.coerceAtLeast(0.0)
        val due = (total - paid).coerceAtLeast(0.0)
        return FinanceBookingBreakdown(
            total = total,
            paid = paid,
            due = due,
            gstAmount = gstVal,
            gstRatePct = gstRatePct,
            nights = nights
        )
    }

    fun calculateSummary(bookings: List<Booking>): FinanceSummary {
        var totalRevenue = 0.0
        var totalCollected = 0.0
        var totalPending = 0.0
        var totalGst = 0.0
        bookings.forEach { b ->
            val bd = calculateBookingBreakdown(b)
            totalRevenue += bd.total
            totalCollected += bd.paid
            totalPending += bd.due
            totalGst += bd.gstAmount
        }
        return FinanceSummary(
            totalRevenue = totalRevenue,
            totalCollected = totalCollected,
            totalPending = totalPending,
            totalGst = totalGst,
            count = bookings.size
        )
    }

    fun filterBookingsByRange(
        bookings: List<Booking>,
        range: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<Booking> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfToday = cal.timeInMillis
        val startOfMonth = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val start30Days = startOfToday - (30L * 86400000L)

        return bookings.filter { b ->
            if (b.status == BookingStatus.CANCELLED) return@filter false
            val ts = if (b.checkInDate > 0L) b.checkInDate else b.timestamp
            when (range) {
                "Today" -> ts >= startOfToday
                "This Month" -> ts >= startOfMonth
                "Last 30 Days" -> ts >= start30Days
                else -> true
            }
        }.sortedByDescending { it.timestamp }
    }

    fun buildUpiPayUri(upiId: String, payeeName: String = "", amount: Double = 0.0): String {
        val pa = upiId.trim()
        if (pa.isEmpty()) return ""
        val pn = payeeName.trim().ifEmpty { "StayDesk Property" }
        val base = "upi://pay?pa=${URLEncoder.encode(pa, "UTF-8")}&pn=${URLEncoder.encode(pn, "UTF-8")}&cu=INR"
        return if (amount > 0.0) "$base&am=${String.format(Locale.US, "%.2f", amount)}" else base
    }

    fun formatInr(value: Double, withSpace: Boolean = true): String {
        val nf = NumberFormat.getIntegerInstance(Locale("en", "IN"))
        val num = nf.format(value.roundToLong())
        return if (withSpace) "₹ $num" else "₹$num"
    }
}

@Composable
fun FinanceScreen(
    bookings: List<Booking>,
    rooms: List<Room>,
    initialSubTab: String = "overview"
) {
    // Exact same 3 sub-tabs as Admin Web #tab-finance
    var activeSubTab by remember(initialSubTab) { mutableStateOf(initialSubTab) }
    val subTabs = listOf(
        "overview" to "Overview & Transactions",
        "guest-ledger" to "Guest Ledger",
        "settings" to "Finance Settings"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + Sub-tabs matching Admin Web
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            shape = RoundedCornerShape(18.dp),
            colors = StayDeskGlass.cardColors(),
            border = StayDeskGlass.cardBorder(),
            elevation = StayDeskGlass.cardElevation()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "PAYMENTS & REPORTS",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = "Finance & Guest Ledger",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF0F172A)
                )
                Text(
                    text = "Revenue summary, advance collections, pending balances, guest ledger, and GST overview.",
                    fontSize = 11.5.sp,
                    color = Color(0xFF475569)
                )
                ScrollableTabRow(
                    selectedTabIndex = subTabs.indexOfFirst { it.first == activeSubTab }.coerceAtLeast(0),
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary,
                    edgePadding = 0.dp,
                    divider = {}
                ) {
                    subTabs.forEach { (key, label) ->
                        val selected = activeSubTab == key
                        Tab(
                            selected = selected,
                            onClick = { activeSubTab = key },
                            text = {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeSubTab) {
                "guest-ledger" -> GuestLedgerScreen(bookings = bookings, rooms = rooms)
                "settings" -> FinanceSettingsSubTab()
                else -> FinanceOverviewSubTab(bookings = bookings)
            }
        }
    }
}

@Composable
private fun FinanceOverviewSubTab(bookings: List<Booking>) {
    val context = LocalContext.current
    val sdf = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    // Default matches Admin Web: 'This Month'
    var selectedRange by remember { mutableStateOf("This Month") }
    var editingBooking by remember { mutableStateOf<Booking?>(null) }

    val filtered = remember(bookings, selectedRange) {
        FinanceCalculations.filterBookingsByRange(bookings, selectedRange)
    }
    val summary = remember(filtered) {
        FinanceCalculations.calculateSummary(filtered)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Date range buttons matching Admin Web
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Today", "This Month", "Last 30 Days", "All Time").forEach { range ->
                    val selected = selectedRange == range
                    FilterChip(
                        selected = selected,
                        onClick = { selectedRange = range },
                        label = {
                            Text(
                                text = range,
                                fontSize = 10.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        // Exact 4 KPI cards matching Admin Web
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceKpiCard(
                        title = "Total Revenue",
                        value = FinanceCalculations.formatInr(summary.totalRevenue),
                        subtitle = "Gross bookings",
                        icon = Icons.Default.TrendingUp,
                        accent = Color(0xFF1565C0),
                        modifier = Modifier.weight(1f)
                    )
                    FinanceKpiCard(
                        title = "Collected",
                        value = FinanceCalculations.formatInr(summary.totalCollected),
                        subtitle = "Payments received",
                        icon = Icons.Default.CheckCircle,
                        accent = Color(0xFF16A34A),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceKpiCard(
                        title = "Outstanding",
                        value = FinanceCalculations.formatInr(summary.totalPending),
                        subtitle = "Balance due",
                        icon = Icons.Default.HourglassBottom,
                        accent = Color(0xFFDC2626),
                        modifier = Modifier.weight(1f)
                    )
                    FinanceKpiCard(
                        title = "Estimated GST",
                        value = FinanceCalculations.formatInr(summary.totalGst),
                        subtitle = "Tax component (incl.)",
                        icon = Icons.Default.Receipt,
                        accent = Color(0xFF4F46E5),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Transactions Toolbar + Share Summary
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Transactions", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF0F172A))
                    Text("Booking payments and settlement status (${summary.count})", fontSize = 11.5.sp, color = Color(0xFF475569))
                }
                OutlinedButton(
                    onClick = {
                        val reportText = """
                            --- STAYDESK FINANCE ($selectedRange) ---
                            Bookings: ${summary.count}
                            Total Revenue: ${FinanceCalculations.formatInr(summary.totalRevenue)}
                            Collected: ${FinanceCalculations.formatInr(summary.totalCollected)}
                            Outstanding: ${FinanceCalculations.formatInr(summary.totalPending)}
                            Estimated GST (incl.): ${FinanceCalculations.formatInr(summary.totalGst)}
                            ---------------------------------------
                        """.trimIndent()
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "StayDesk Finance ($selectedRange)")
                            putExtra(Intent.EXTRA_TEXT, reportText)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Finance Summary"))
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Share, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share", fontSize = 12.sp)
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = StayDeskGlass.cardColors(),
                    border = StayDeskGlass.cardBorder(),
                    elevation = StayDeskGlass.cardElevation()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val bookingsLoading by com.example.staydesk.data.BookingRepository.isLoading.collectAsState()
                        if (bookingsLoading) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                com.example.staydesk.ui.common.StayDeskThrobber(size = 30.dp, strokeWidth = 3.dp)
                                Text("Loading transactions...", fontSize = 13.sp, color = Color(0xFF475569))
                            }
                        } else {
                            Text("No transactions found for $selectedRange.", fontSize = 13.sp, color = Color(0xFF475569))
                        }
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { booking ->
                val bd = FinanceCalculations.calculateBookingBreakdown(booking)
                val isSettled = bd.due <= 0.0
                val bookingRef = booking.bookingNumber.ifBlank { booking.id.takeLast(8) }
                val dateStr = if (booking.checkInDate > 0L) sdf.format(Date(booking.checkInDate)) else "—"

                Card(
                    onClick = { editingBooking = booking },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = StayDeskGlass.cardColors(),
                    border = StayDeskGlass.cardBorder(),
                    elevation = StayDeskGlass.cardElevation()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "#$bookingRef",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF0F172A)
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isSettled) Color(0xFFDCFCE7) else Color(0xFFFEF3C7),
                                border = BorderStroke(1.dp, if (isSettled) Color(0xFF86EFAC) else Color(0xFFFCD34D))
                            ) {
                                Text(
                                    text = if (isSettled) "Settled" else "Pending",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSettled) Color(0xFF166534) else Color(0xFF92400E),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(
                            text = "${booking.guestName.ifBlank { "Guest" }}${if (booking.guestPhone.isNotBlank()) " • ${booking.guestPhone}" else ""}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF1E293B),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${booking.roomType.ifBlank { "Room ${booking.roomNumber}" }} • Check-in: $dateStr",
                            fontSize = 11.5.sp,
                            color = Color(0xFF475569)
                        )

                        HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.4f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Total", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text(FinanceCalculations.formatInr(bd.total, false), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF0F172A))
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Paid", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text(FinanceCalculations.formatInr(bd.paid, false), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF16A34A))
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Balance Due", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text(
                                    FinanceCalculations.formatInr(bd.due, false),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = if (bd.due > 0.0) Color(0xFFDC2626) else Color(0xFF16A34A)
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(36.dp)) }
    }

    if (editingBooking != null) {
        AddPaymentDialog(
            booking = editingBooking!!,
            onDismiss = { editingBooking = null },
            onConfirm = { updated ->
                val targetHotelId = updated.hotelId.ifBlank { HotelSession.hotelId.value.orEmpty() }
                if (targetHotelId.isBlank()) {
                    Toast.makeText(context, "Hotel session missing", Toast.LENGTH_SHORT).show()
                } else {
                    FirebaseDatabase.getInstance("https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app")
                        .getReference("hotels")
                        .child(targetHotelId)
                        .child("bookings")
                        .child(updated.id)
                        .setValue(updated)
                        .addOnSuccessListener {
                            Toast.makeText(context, "Payment updated", Toast.LENGTH_SHORT).show()
                        }
                        .addOnFailureListener { e ->
                            Toast.makeText(context, "Update failed: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                }
                editingBooking = null
            }
        )
    }
}

@Composable
private fun FinanceKpiCard(
    title: String,
    value: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = StayDeskGlass.cardColors(),
        border = StayDeskGlass.cardBorder(),
        elevation = StayDeskGlass.cardElevation()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF334155))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(16.dp))
                }
            }
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Black, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 10.sp, color = Color(0xFF64748B))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinanceSettingsSubTab() {
    val context = LocalContext.current
    val hotelId by HotelSession.hotelId.collectAsState()
    val effectiveHotelId = hotelId?.takeIf { it.isNotBlank() }.orEmpty()
    val businessDetails by BusinessDetailsRepository.details.collectAsState()

    var accountHolder by remember { mutableStateOf("") }
    var bankName by remember { mutableStateOf("") }
    var accountNumber by remember { mutableStateOf("") }
    var ifscCode by remember { mutableStateOf("") }
    var branchName by remember { mutableStateOf("") }
    var accountType by remember { mutableStateOf("Current") }
    var accountTypeExpanded by remember { mutableStateOf(false) }
    var upiId by remember { mutableStateOf("") }
    var upiName by remember { mutableStateOf("") }
    var customQrDataUrl by remember { mutableStateOf("") }
    var showOnInvoice by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var isLoadingSettings by remember(effectiveHotelId) { mutableStateOf(effectiveHotelId.isNotBlank()) }
    var statusText by remember { mutableStateOf("") }

    // Real-time load from hotels/{hotelId}/property_config/financeSettings (exact same node as Admin Web)
    DisposableEffect(effectiveHotelId) {
        if (effectiveHotelId.isBlank()) return@DisposableEffect onDispose {}
        val ref = FinanceCalculations.firebaseRef(effectiveHotelId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                accountHolder = snapshot.child("accountHolder").getValue(String::class.java).orEmpty()
                bankName = snapshot.child("bankName").getValue(String::class.java).orEmpty()
                accountNumber = snapshot.child("accountNumber").getValue(String::class.java).orEmpty()
                ifscCode = snapshot.child("ifscCode").getValue(String::class.java).orEmpty().uppercase()
                branchName = snapshot.child("branchName").getValue(String::class.java).orEmpty()
                accountType = if (snapshot.child("accountType").getValue(String::class.java) == "Savings") "Savings" else "Current"
                upiId = snapshot.child("upiId").getValue(String::class.java).orEmpty()
                upiName = snapshot.child("upiName").getValue(String::class.java).orEmpty()
                customQrDataUrl = snapshot.child("customQrDataUrl").getValue(String::class.java).orEmpty()
                showOnInvoice = snapshot.child("showOnInvoice").getValue(Boolean::class.java) ?: true
                isLoadingSettings = false
            }

            override fun onCancelled(error: DatabaseError) {
                isLoadingSettings = false
            }
        }
        ref.addValueEventListener(listener)
        onDispose { ref.removeEventListener(listener) }
    }

    val qrPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read image")
            val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: error("Invalid image")
            val maxSide = 512f
            val scale = minOf(1f, maxSide / maxOf(original.width, original.height).toFloat())
            val w = maxOf(1, (original.width * scale).toInt())
            val h = maxOf(1, (original.height * scale).toInt())
            val scaled = Bitmap.createScaledBitmap(original, w, h, true)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 95, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            customQrDataUrl = "data:image/png;base64,$b64"
            statusText = "QR image ready. Tap Save Finance Settings."
        }.onFailure { e ->
            Toast.makeText(context, "Could not load QR: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val effectivePayeeName = upiName.trim()
        .ifEmpty { accountHolder.trim() }
        .ifEmpty { businessDetails.hotelName.trim() }
        .ifEmpty { "StayDesk Property" }

    val qrBitmap: Bitmap? = remember(customQrDataUrl, upiId, effectivePayeeName) {
        if (customQrDataUrl.isNotBlank()) {
            runCatching {
                val base64Part = customQrDataUrl.substringAfter("base64,", customQrDataUrl)
                val decoded = Base64.decode(base64Part, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(decoded, 0, decoded.size)
            }.getOrNull()
        } else if (upiId.isNotBlank()) {
            val uri = FinanceCalculations.buildUpiPayUri(upiId, effectivePayeeName)
            QRCodeGenerator.generate(uri, 420, 420)
        } else null
    }

    if (isLoadingSettings) {
        com.example.staydesk.ui.common.StayDeskLoadingView(message = "Loading finance settings...")
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Bank & UPI Details Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = StayDeskGlass.cardColors(),
            border = StayDeskGlass.cardBorder(),
            elevation = StayDeskGlass.cardElevation()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Bank Account Details", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF0F172A))

                OutlinedTextField(
                    value = accountHolder,
                    onValueChange = { accountHolder = it },
                    label = { Text("Account Holder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bankName,
                    onValueChange = { bankName = it },
                    label = { Text("Bank Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = accountNumber,
                    onValueChange = { accountNumber = it },
                    label = { Text("Account Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = ifscCode,
                        onValueChange = { ifscCode = it.uppercase() },
                        label = { Text("IFSC Code") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    ExposedDropdownMenuBox(
                        expanded = accountTypeExpanded,
                        onExpandedChange = { accountTypeExpanded = !accountTypeExpanded },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = accountType,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Account Type") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = accountTypeExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            singleLine = true
                        )
                        ExposedDropdownMenu(
                            expanded = accountTypeExpanded,
                            onDismissRequest = { accountTypeExpanded = false }
                        ) {
                            listOf("Current", "Savings").forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        accountType = option
                                        accountTypeExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = branchName,
                    onValueChange = { branchName = it },
                    label = { Text("Branch Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.5f))
                Text("UPI Details", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF0F172A))

                OutlinedTextField(
                    value = upiId,
                    onValueChange = { upiId = it },
                    label = { Text("UPI ID") },
                    placeholder = { Text("e.g. hotelname@okaxis") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = upiName,
                    onValueChange = { upiName = it },
                    label = { Text("UPI Payee Name") },
                    placeholder = { Text("Displayed when scanning QR") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show on Printed Bills", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = Color(0xFF0F172A))
                        Text("Display bank details, UPI ID, and QR code on Tax Invoices.", fontSize = 11.sp, color = Color(0xFF64748B))
                    }
                    Switch(checked = showOnInvoice, onCheckedChange = { showOnInvoice = it })
                }

                Button(
                    onClick = {
                        if (effectiveHotelId.isBlank()) {
                            Toast.makeText(context, "Hotel session missing", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        isSaving = true
                        statusText = "Saving..."
                        val payload = mapOf<String, Any>(
                            "accountHolder" to accountHolder.trim(),
                            "bankName" to bankName.trim(),
                            "accountNumber" to accountNumber.trim(),
                            "ifscCode" to ifscCode.trim().uppercase(),
                            "branchName" to branchName.trim(),
                            "accountType" to accountType,
                            "upiId" to upiId.trim(),
                            "upiName" to upiName.trim(),
                            "customQrDataUrl" to customQrDataUrl,
                            "showOnInvoice" to showOnInvoice,
                            "updatedAt" to System.currentTimeMillis()
                        )
                        FinanceCalculations.firebaseRef(effectiveHotelId).setValue(payload)
                            .addOnSuccessListener {
                                isSaving = false
                                statusText = "Finance settings saved successfully."
                                Toast.makeText(context, "Finance settings saved", Toast.LENGTH_SHORT).show()
                            }
                            .addOnFailureListener { e ->
                                isSaving = false
                                statusText = "Could not save: ${e.message}"
                                Toast.makeText(context, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                    },
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isSaving) {
                        com.example.staydesk.ui.common.StayDeskInlineThrobber(size = 18.dp, strokeWidth = 2.dp, color = Color.White)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (isSaving) "Saving..." else "Save Finance Settings", fontWeight = FontWeight.Bold)
                }

                if (statusText.isNotBlank()) {
                    Text(
                        text = statusText,
                        fontSize = 11.5.sp,
                        color = if (statusText.startsWith("Could not")) Color(0xFFDC2626) else Color(0xFF15803D)
                    )
                }
            }
        }

        // UPI QR Code Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = StayDeskGlass.cardColors(),
            border = StayDeskGlass.cardBorder(),
            elevation = StayDeskGlass.cardElevation()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("UPI QR Code", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF0F172A))

                Surface(
                    modifier = Modifier.size(190.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "UPI QR Code",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            Text(
                                text = "Enter a UPI ID or upload your QR image",
                                fontSize = 11.5.sp,
                                color = Color(0xFF64748B),
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }

                val badgeLabel = when {
                    customQrDataUrl.isNotBlank() -> "Custom Uploaded QR"
                    upiId.isNotBlank() -> "Auto-generated from UPI ID"
                    else -> "Not set"
                }
                Text(
                    text = if (customQrDataUrl.isNotBlank() || upiId.isNotBlank()) effectivePayeeName else "No UPI QR configured",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = Color(0xFF0F172A)
                )
                if (upiId.isNotBlank()) {
                    Text(upiId, fontSize = 12.sp, color = Color(0xFF475569))
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFFE0F2FE)
                ) {
                    Text(
                        text = badgeLabel,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0369A1),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { qrPickerLauncher.launch("image/*") },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Upload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upload QR Image", fontSize = 12.sp)
                    }
                    if (customQrDataUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                customQrDataUrl = ""
                                statusText = "Custom QR removed. Tap Save Finance Settings."
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Remove", fontSize = 12.sp, color = Color(0xFFDC2626))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(36.dp))
    }
}

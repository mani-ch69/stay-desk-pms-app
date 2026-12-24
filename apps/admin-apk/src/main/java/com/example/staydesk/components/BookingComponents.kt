package com.example.staydesk.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.R
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.data.model.Room
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun StatCard(label: String, value: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
        border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
        elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label, 
                    fontSize = 11.sp, 
                    color = Color.Gray, 
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = value, 
                fontSize = 20.sp, 
                fontWeight = FontWeight.Black, 
                color = Color.Black
            )
        }
    }
}

@Composable
fun BookingCard(
    booking: Booking,
    rooms: List<Room>,
    selectedDate: Long? = null,
    onEdit: (() -> Unit)? = null,
    onStatusClick: (() -> Unit)? = null,
    onPrint: (() -> Unit)? = null,
    onWhatsApp: (() -> Unit)? = null,
    onPhoneClick: (() -> Unit)? = null,
    actionButton: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val roomType = remember(booking.roomNumber, rooms, booking.roomType) {
        rooms.find { it.roomNumber == booking.roomNumber }?.roomType 
            ?: booking.roomType.ifBlank { "Deluxe Room" }
    }

    val dfDate = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val dfDateTime24 = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    val nights = remember(booking.checkInDate, booking.checkOutDate) {
        val ci = java.util.Calendar.getInstance().apply { timeInMillis = booking.checkInDate; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
        val co = java.util.Calendar.getInstance().apply { timeInMillis = booking.checkOutDate; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
        val diff = Math.round((co.timeInMillis - ci.timeInMillis) / 86400000.0).toInt()
        if (diff <= 0) 1 else diff
    }

    val perNightRate = booking.roomRent
    val baseTotal = perNightRate * nights * booking.roomQuantity
    val extraServicesTotal = booking.extraServices.sumOf { it.amount }
    val totalAmount = if (booking.totalAmount > 0 && booking.totalAmount >= baseTotal) booking.totalAmount else (baseTotal + extraServicesTotal)

    val isCancelled = booking.effectiveStatus == "Cancelled" || booking.effectiveStatus == "No-Show"
    val (statusLabel, statusBgColor, statusTextColor) = getBookingStatusDisplayInfo(booking)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (onEdit != null) {
                    Modifier.clickable { onEdit() }
                } else {
                    Modifier
                }
            ),
        shape = RoundedCornerShape(16.dp),
        colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
        border = if (isCancelled) BorderStroke(1.dp, Color(0xFFFCA5A5)) else com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
        elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header Row: Booking #, Booked Date, Edit Action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    ) {
                        Text(
                            text = "BK# ${booking.bookingNumber.ifBlank { "BK1001" }}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Booked: ${dfDate.format(Date(booking.timestamp))}",
                        fontSize = 11.sp,
                        color = Color.Gray
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = statusBgColor
                    ) {
                        Text(
                            text = statusLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusTextColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (onEdit != null) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.MoreVert, null, tint = Color.Gray, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.5f))

            // Guest Name & Mobile + Room Type & Adults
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
                        color = Color.Black
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Phone, null, modifier = Modifier.size(12.dp), tint = Color.Gray)
                        Spacer(Modifier.width(4.dp))
                        Text(text = booking.guestPhone.ifBlank { "N/A" }, fontSize = 12.sp, color = Color.Gray)
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = roomType.ifBlank { "Room ${booking.roomNumber}" },
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val roomQtySuffix = if (booking.roomQuantity > 1) " (${booking.roomQuantity} Rooms)" else ""
                    Text(
                        text = "Room ${booking.roomNumber}$roomQtySuffix • ${booking.numberOfGuests} Guests",
                        fontSize = 11.sp,
                        color = Color.DarkGray
                    )
                }
            }

            // Check-in, Check-out & Nights
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFFF8FAFC),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Check-in", fontSize = 10.sp, color = Color.Gray)
                        Text(dfDateTime24.format(Date(booking.checkInDate)), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    ) {
                        Text(
                            text = "$nights Night${if(nights > 1) "s" else ""}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text("Check-out", fontSize = 10.sp, color = Color.Gray)
                        Text(dfDateTime24.format(Date(booking.checkOutDate)), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF57C00))
                    }
                }
            }

            // Per Night Rate & Total Amount
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rate: ", fontSize = 12.sp, color = Color.Gray)
                    Text("₹ ${perNightRate.toInt()} / night", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.DarkGray)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Total: ", fontSize = 12.sp, color = Color.Gray)
                    Text("₹ ${totalAmount.toInt()}", fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color(0xFF1976D2))
                }
            }
        }
    }
}

fun isSameDay(c1: Calendar, c2: Calendar) = 
    c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) && 
    c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)

fun getBookingStatusDisplayInfo(booking: com.example.staydesk.data.model.Booking): Triple<String, Color, Color> {
    return when (booking.effectiveStatus) {
        "Confirmed" -> Triple("OK", Color(0xFFE8F5E9), Color(0xFF2E7D32)) // Greenish for OK
        "Check-In" -> Triple("Check In", Color(0xFFD1FAE5), Color(0xFF047857)) // Emerald
        "Stayover" -> Triple("Stayover", Color(0xFFE0E7FF), Color(0xFF4338CA)) // Indigo
        "Check-Out", "Completed" -> Triple("Check Out", Color(0xFFFEF3C7), Color(0xFFB45309)) // Amber
        "Cancelled", "No-Show" -> Triple("Cancel", Color(0xFFFEE2E2), Color(0xFFDC2626)) // Red
        else -> Triple("OK", Color(0xFFE8F5E9), Color(0xFF2E7D32))
    }
}

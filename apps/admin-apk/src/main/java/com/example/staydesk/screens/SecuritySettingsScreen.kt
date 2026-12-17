package com.example.staydesk.ui.settings

import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.staydesk.data.BookingRepository
import com.example.staydesk.data.BusinessDetailsRepository
import com.example.staydesk.data.HotelSession
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.ui.theme.StayDeskGlass
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

private fun isNetworkConnected(context: android.content.Context): Boolean {
    val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    if (cm != null) {
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
    return false
}

@Composable
fun SecuritySettingsScreen(
    onBackClick: () -> Unit,
    onAppLockClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val securityManager = remember { com.example.staydesk.utils.SecurityManager(context) }
    val isLockEnabled = remember { securityManager.isLockEnabled() }
    val isBiometricEnabled = remember { securityManager.useBiometric() }
    var showNoInternetDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (onAppLockClick != null) {
            item {
                Text(
                    text = "App Security",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color.Gray,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = StayDeskGlass.cardColors(),
                    elevation = StayDeskGlass.cardElevation(),
                    border = StayDeskGlass.cardBorder()
                ) {
                    SettingsMenuItem(
                        title = "App Lock & Biometric",
                        subtitle = when {
                            isLockEnabled && isBiometricEnabled -> "Active (6-digit MPIN + Fingerprint)"
                            isLockEnabled -> "Active (6-digit MPIN)"
                            else -> "Protect app with MPIN or Fingerprint"
                        },
                        icon = Icons.Default.Lock,
                        onClick = onAppLockClick
                    )
                }
            }
        }
        item {
            Text(
                text = "Backup & Reset Data",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = Color.Gray,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp)
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = StayDeskGlass.cardColors(),
                elevation = StayDeskGlass.cardElevation(),
                border = StayDeskGlass.cardBorder()
            ) {
                Column {
                    SettingsMenuItem(
                        title = "Backup Data",
                        subtitle = "Export and save hotel bookings and room records",
                        icon = Icons.Default.Backup,
                        onClick = {
                            if (!isNetworkConnected(context)) {
                                showNoInternetDialog = true
                            } else {
                                try {
                                    // Trigger immediate sync
                                    val activeHotelId = HotelSession.hotelId.value ?: "Ganga_Homes_001"
                                    HotelSession.setHotelId(activeHotelId)

                                    val bookings = BookingRepository.bookings.value
                                    val rooms = RoomRepository.rooms.value
                                    val bd = BusinessDetailsRepository.details.value

                                    val backupObj = JSONObject().apply {
                                        put("backupTimestamp", System.currentTimeMillis())
                                        put("backupDate", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                                        put("hotelId", HotelSession.hotelId.value ?: "Ganga_Homes_001")
                                        put("businessDetails", JSONObject().apply {
                                            put("hotelName", bd.hotelName)
                                            put("address", bd.address)
                                            put("phone", bd.phone)
                                            put("email", bd.email)
                                            put("gstNumber", bd.gstNumber)
                                        })
                                        val bArray = JSONArray()
                                        bookings.forEach { b ->
                                            bArray.put(JSONObject().apply {
                                                put("id", b.id)
                                                put("bookingNumber", b.bookingNumber)
                                                put("guestName", b.guestName)
                                                put("guestPhone", b.guestPhone)
                                                put("roomNumber", b.roomNumber)
                                                put("roomType", b.roomType)
                                                put("checkInDate", b.checkInDate)
                                                put("checkOutDate", b.checkOutDate)
                                                put("roomRent", b.roomRent)
                                                put("totalAmount", b.totalAmount)
                                                put("advancePaid", b.advancePaid)
                                                put("status", b.status.name)
                                            })
                                        }
                                        put("bookings", bArray)
                                        val rArray = JSONArray()
                                        rooms.forEach { r ->
                                            rArray.put(JSONObject().apply {
                                                put("roomNumber", r.roomNumber)
                                                put("roomType", r.roomType)
                                                put("totalUnits", r.totalUnits)
                                                put("isAvailable", r.isAvailable)
                                            })
                                        }
                                        put("rooms", rArray)
                                    }

                                    val df = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                                    val file = File(context.cacheDir, "StayDesk_Backup_$df.json")
                                    file.writeText(backupObj.toString(2))
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Save / Export Backup File"))
                                    Toast.makeText(context, "Data synced & backup created (${bookings.size} bookings, ${rooms.size} rooms)", Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Backup failed: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.4f))
                    SettingsMenuItem(
                        title = "Reset Data",
                        subtitle = "Permanently clear bookings and reset app records",
                        icon = Icons.Default.RestartAlt,
                        onClick = { showResetConfirmDialog = true },
                        tint = Color(0xFFD32F2F)
                    )
                }
            }
        }
    }

    if (showNoInternetDialog) {
        AlertDialog(
            onDismissRequest = { showNoInternetDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = Color(0xFFD32F2F),
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("No Internet Connection", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            },
            text = {
                Text("Internet connection is required to sync and backup your data to the cloud. Please connect to Wi-Fi or Mobile Data and try again.", fontSize = 14.sp)
            },
            confirmButton = {
                Button(
                    onClick = { showNoInternetDialog = false },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("OK", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text("Reset All Data?", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to reset your bookings? This will permanently erase all booking records from the device and database.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmDialog = false
                        BookingRepository.deleteAllBookings()
                        Toast.makeText(context, "All bookings reset successfully", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("RESET DATA", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text("CANCEL")
                }
            }
        )
    }
}

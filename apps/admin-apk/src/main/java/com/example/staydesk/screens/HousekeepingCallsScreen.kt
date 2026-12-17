package com.example.staydesk.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import com.example.staydesk.data.CallRequestsRepository
import com.example.staydesk.data.model.CallRequest
import com.example.staydesk.data.model.CallStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HousekeepingCallsScreen() {
    val context = LocalContext.current
    val liveCalls by CallRequestsRepository.callRequests.collectAsState()
    var selectedStatusFilter by remember { mutableStateOf("All") } // "All", "Pending", "Attended", "Cancelled"

    val filterOptions = listOf("All", "Pending", "Attended", "Cancelled")

    val filteredCalls = remember(liveCalls, selectedStatusFilter) {
        liveCalls.filter { call ->
            when (selectedStatusFilter) {
                "Pending" -> call.status == CallStatus.PENDING || call.status == CallStatus.RECEIVED
                "Attended" -> call.status == CallStatus.ATTENDED
                "Cancelled" -> call.status == CallStatus.CANCELLED
                else -> true
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
        ) {
            // HEADER & FILTER SECTION
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(com.example.staydesk.ui.theme.StayDeskGlass.HeaderColor)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Housekeeping & Staff Calls",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = "Manage room service calls, towels & cleaning requests",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFFFEF3C7),
                        border = BorderStroke(1.dp, Color(0xFFFDE68A))
                    ) {
                        Text(
                            text = "${liveCalls.size} Calls",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD97706),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                // FILTER CHIPS
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filterOptions) { filter ->
                        val isSelected = selectedStatusFilter == filter
                        val chipColor = when (filter) {
                            "Pending" -> Color(0xFFF59E0B)
                            "Attended" -> Color(0xFF16A34A)
                            "Cancelled" -> Color(0xFFDC2626)
                            else -> Color(0xFF0F172A)
                        }

                        Surface(
                            onClick = { selectedStatusFilter = filter },
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelected) chipColor else Color(0xFFF1F5F9),
                            border = if (isSelected) null else BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Text(
                                text = filter,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else Color(0xFF475569),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 1.dp)

            // CALLS LIST
            if (filteredCalls.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.CleaningServices,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = Color.LightGray
                        )
                        Text(
                            text = if (selectedStatusFilter == "All") "No housekeeping calls active" else "No $selectedStatusFilter calls",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color.Gray
                        )
                        Text(
                            text = "Room cleaning, towel, and housekeeping calls from guests will appear here in real time.",
                            fontSize = 12.sp,
                            color = Color.Gray,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(filteredCalls, key = { it.id }) { call ->
                        CallRequestCard(
                            call = call,
                            onUpdateStatus = { newStatus ->
                                CallRequestsRepository.updateCallStatus(call.id, newStatus)
                                Toast.makeText(context, "Call status updated to ${newStatus.name}", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }
}

@Composable
fun CallRequestCard(
    call: CallRequest,
    onUpdateStatus: (CallStatus) -> Unit
) {
    val sdf = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val formattedTime = remember(call.timestamp) { sdf.format(Date(call.timestamp)) }

    val (statusLabel, statusBgColor, statusTextColor) = when (call.status) {
        CallStatus.PENDING, CallStatus.RECEIVED -> Triple("PENDING", Color(0xFFFFFBEB), Color(0xFFD97706))
        CallStatus.ATTENDED -> Triple("ATTENDED", Color(0xFFF0FDF4), Color(0xFF16A34A))
        CallStatus.CANCELLED -> Triple("CANCELLED", Color(0xFFFEF2F2), Color(0xFFDC2626))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
        elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation(),
        border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Default.CleaningServices,
                        contentDescription = null,
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = if (call.roomNumber.isNotBlank()) "Room ${call.roomNumber}" else "Housekeeping Call",
                            fontWeight = FontWeight.Black,
                            fontSize = 17.sp,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = "$formattedTime • Housekeeping / Staff Call",
                            fontSize = 11.sp,
                            color = Color.Gray
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusBgColor,
                    border = BorderStroke(1.dp, statusTextColor.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = statusLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusTextColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            HorizontalDivider(color = Color(0xFFF1F5F9), thickness = 1.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Staff Assigned", fontSize = 10.sp, color = Color.Gray)
                    Text(
                        text = call.assignedStaffName ?: "Unassigned (Pending)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.DarkGray
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (call.status == CallStatus.PENDING || call.status == CallStatus.RECEIVED) {
                        OutlinedButton(
                            onClick = { onUpdateStatus(CallStatus.CANCELLED) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFFDC2626)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626))
                        ) {
                            Text("Cancel", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = { onUpdateStatus(CallStatus.ATTENDED) },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                        ) {
                            Text("Attend Call", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

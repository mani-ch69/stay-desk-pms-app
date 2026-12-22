package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.data.model.Room

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IcalSyncDialog(
    rooms: List<Room>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    var allRoomsExportUrl by remember { mutableStateOf("") }
    var isSyncingAll by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        RoomRepository.getOrCreateIcalExportUrl("") { url ->
            allRoomsExportUrl = url
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF8FAFC)) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Link, contentDescription = null, tint = Color(0xFF0066FF))
                                Text("Multi-Channel iCal Sync", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, contentDescription = "Close")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                    )
                }
            ) { paddingValues ->
                Column(
                    modifier = Modifier
                        .padding(paddingValues)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // All Rooms Export Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "All Rooms Export Link (.ics)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = "Share your StayDesk availability with Airbnb, Booking.com, Agoda, Google Calendar, or MakeMyTrip to prevent double bookings.",
                                fontSize = 12.sp,
                                color = Color(0xFF475569)
                            )
                            OutlinedTextField(
                                value = allRoomsExportUrl.ifBlank { "Generating link..." },
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                textStyle = LocalTextStyle.current.copy(fontSize = 11.sp),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        if (allRoomsExportUrl.isNotBlank()) {
                                            clipboardManager.setText(AnnotatedString(allRoomsExportUrl))
                                            Toast.makeText(context, "All-rooms iCal URL copied!", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    enabled = allRoomsExportUrl.isNotBlank(),
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                                ) {
                                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy All", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (isSyncingAll) return@OutlinedButton
                                        isSyncingAll = true
                                        syncStatus = "Syncing all rooms..."
                                        RoomRepository.triggerIcalSyncNow("") { ok, msg ->
                                            isSyncingAll = false
                                            syncStatus = msg
                                            Toast.makeText(
                                                context,
                                                msg,
                                                if (ok) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    },
                                    enabled = !isSyncingAll,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (isSyncingAll) {
                                        com.example.staydesk.ui.common.StayDeskInlineThrobber(size = 16.dp, strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Default.Sync, null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isSyncingAll) "Syncing..." else "Sync Now", fontSize = 12.sp)
                                }
                            }
                            if (syncStatus.isNotBlank()) {
                                Text(
                                    text = syncStatus,
                                    fontSize = 11.sp,
                                    color = if (syncStatus.startsWith("Sync complete")) Color(0xFF15803D) else Color(0xFFB45309)
                                )
                            }
                        }
                    }

                    // Per-Room Sync Cards
                    if (rooms.isEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Text(
                                text = "Add a room first to manage per-room iCal export & import links.",
                                fontSize = 13.sp,
                                color = Color.Gray,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    } else {
                        rooms.forEach { room ->
                            RoomIcalCard(room = room)
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoomIcalCard(room: Room) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val roomKey = room.roomCategoryId.ifBlank { room.roomNumber }
    val roomTitle = room.roomType.ifBlank { "Room ${room.roomNumber}" }

    var exportUrl by remember(roomKey) { mutableStateOf("") }
    var externalUrls by remember(roomKey, room.externalIcalUrls) { mutableStateOf(room.externalIcalUrls) }
    var selectedChannel by remember(roomKey) { mutableStateOf("airbnb") }
    var channelExpanded by remember { mutableStateOf(false) }
    var newUrlInput by remember(roomKey) { mutableStateOf("") }
    var isSyncing by remember(roomKey) { mutableStateOf(false) }
    var roomSyncStatus by remember(roomKey) { mutableStateOf("") }

    LaunchedEffect(roomKey) {
        if (roomKey.isNotBlank()) {
            RoomRepository.getOrCreateIcalExportUrl(roomKey) { url ->
                exportUrl = url
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = roomTitle,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFF0F172A),
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        if (isSyncing) return@OutlinedButton
                        isSyncing = true
                        roomSyncStatus = "Syncing..."
                        RoomRepository.triggerIcalSyncNow(roomKey) { ok, msg ->
                            isSyncing = false
                            roomSyncStatus = msg
                            Toast.makeText(context, msg, if (ok) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = !isSyncing,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    if (isSyncing) {
                        com.example.staydesk.ui.common.StayDeskInlineThrobber(size = 14.dp, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Sync, null, modifier = Modifier.size(14.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(if (isSyncing) "Syncing" else "Sync Room", fontSize = 11.sp)
                }
            }

            if (roomSyncStatus.isNotBlank()) {
                Text(
                    text = roomSyncStatus,
                    fontSize = 11.sp,
                    color = if (roomSyncStatus.startsWith("Sync complete")) Color(0xFF15803D) else Color(0xFFB45309)
                )
            }

            // Outbound URL row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = exportUrl.ifBlank { "Loading export URL..." },
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text("Export .ics link", fontSize = 10.sp) },
                    textStyle = LocalTextStyle.current.copy(fontSize = 11.sp),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(6.dp)
                )
                IconButton(
                    onClick = {
                        if (exportUrl.isNotBlank()) {
                            clipboardManager.setText(AnnotatedString(exportUrl))
                            Toast.makeText(context, "$roomTitle iCal link copied!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = exportUrl.isNotBlank()
                ) {
                    Icon(Icons.Default.ContentCopy, "Copy Export Link", tint = Color(0xFF0066FF))
                }
            }

            HorizontalDivider(color = Color(0xFFF1F5F9))

            // Configured inbound URLs
            Text(
                text = "Inbound External Calendar Links",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF0F172A)
            )
            if (externalUrls.isEmpty()) {
                Text("No external OTA links added yet.", fontSize = 11.sp, color = Color.Gray)
            } else {
                externalUrls.forEach { (chKey, chUrl) ->
                    val chLabel = RoomRepository.channelDisplayLabel(chKey)
                    val chColor = Color(RoomRepository.channelColorHex(chKey))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
                            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(shape = RoundedCornerShape(99.dp), color = chColor) {
                            Text(
                                text = chLabel,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = chUrl,
                            fontSize = 11.sp,
                            color = Color(0xFF334155),
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                selectedChannel = chKey
                                newUrlInput = chUrl
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Edit, "Edit URL", tint = Color(0xFF0066FF), modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                val updated = externalUrls - chKey
                                externalUrls = updated
                                RoomRepository.saveExternalIcalUrls(roomKey, updated)
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Delete, "Delete URL", tint = Color(0xFFDC2626), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Add / Update inbound URL
            ExposedDropdownMenuBox(
                expanded = channelExpanded,
                onExpandedChange = { channelExpanded = !channelExpanded }
            ) {
                val label = RoomRepository.ICAL_CHANNELS.find { it.first == selectedChannel }?.second
                    ?: RoomRepository.channelDisplayLabel(selectedChannel)
                OutlinedTextField(
                    value = label,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Channel", fontSize = 11.sp) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = channelExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                    shape = RoundedCornerShape(6.dp)
                )
                ExposedDropdownMenu(
                    expanded = channelExpanded,
                    onDismissRequest = { channelExpanded = false }
                ) {
                    RoomRepository.ICAL_CHANNELS.forEach { (key, chName) ->
                        DropdownMenuItem(
                            text = { Text(chName, fontSize = 12.sp) },
                            onClick = {
                                selectedChannel = key
                                newUrlInput = externalUrls[key].orEmpty()
                                channelExpanded = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = newUrlInput,
                onValueChange = { newUrlInput = it },
                label = { Text("Paste .ics URL from OTA", fontSize = 11.sp) },
                placeholder = { Text("https://www.airbnb.com/calendar/ical/...", fontSize = 11.sp) },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(fontSize = 12.sp),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(6.dp)
            )

            Button(
                onClick = {
                    val trimmed = newUrlInput.trim()
                    if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) {
                        Toast.makeText(context, "Enter a valid http(s) .ics URL", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val updated = externalUrls + (selectedChannel to trimmed)
                    externalUrls = updated
                    newUrlInput = ""
                    RoomRepository.saveExternalIcalUrls(roomKey, updated) { ok ->
                        Toast.makeText(
                            context,
                            if (ok) "External iCal link saved!" else "Failed to save iCal link",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F766E))
            ) {
                Icon(Icons.Default.AddLink, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (externalUrls.containsKey(selectedChannel)) "Update Channel Link" else "Add Channel Link",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

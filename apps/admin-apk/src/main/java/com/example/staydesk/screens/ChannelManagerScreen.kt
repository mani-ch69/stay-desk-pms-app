package com.example.staydesk.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.HotelSession
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import com.example.staydesk.data.model.Room
import com.example.staydesk.ui.theme.StayDeskGlass
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*

data class OtaChannelDefinition(
    val key: String,
    val name: String,
    val badge: String,
    val colorHex: Long,
    val description: String
)

data class ChannelConnectionState(
    val connected: Boolean = false,
    val propertyId: String = "",
    val icalUrl: String = "",
    val updatedAt: Long = 0L
)

object ChannelManagerDefaults {
    const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    const val ICAL_EXPORT_ENDPOINT = "https://asia-southeast1-stay-desk-pms-app.cloudfunctions.net/exportIcal"

    // Exact parity with apps/admin-html/js/admin_main.js OTA_CHANNELS
    val OTA_CHANNELS: List<OtaChannelDefinition> = listOf(
        OtaChannelDefinition("booking_com", "Booking.com", "B.", 0xFF003580L, "Sync rates, availability & reservations"),
        OtaChannelDefinition("makemytrip", "MakeMyTrip", "MMT", 0xFFE11D48L, "Indian domestic OTA distribution"),
        OtaChannelDefinition("goibibo", "Goibibo", "go", 0xFFEA580CL, "Instant inventory & booking sync"),
        OtaChannelDefinition("agoda", "Agoda", "ag", 0xFF0F766EL, "International & Asia travel channel"),
        OtaChannelDefinition("airbnb", "Airbnb", "Ab", 0xFFFF385CL, "iCal calendar & homestay listing sync"),
        OtaChannelDefinition("expedia", "Expedia", "Ex", 0xFF1E3A8AL, "Global hotel distribution network")
    )

    fun buildExportUrl(hotelId: String, token: String, roomKey: String = ""): String {
        if (hotelId.isBlank() || token.isBlank()) return ""
        val encHotel = URLEncoder.encode(hotelId, "UTF-8")
        val encToken = URLEncoder.encode(token, "UTF-8")
        val encRoom = URLEncoder.encode(roomKey.trim(), "UTF-8")
        val query = if (encRoom.isNotEmpty()) {
            "hotel=$encHotel&token=$encToken&room=$encRoom"
        } else {
            "hotel=$encHotel&token=$encToken"
        }
        return "$ICAL_EXPORT_ENDPOINT?$query"
    }
}

@Composable
fun ChannelManagerScreen(
    rooms: List<Room>,
    bookings: List<Booking> = emptyList()
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val hotelId by HotelSession.hotelId.collectAsState()
    val effectiveHotelId = hotelId?.takeIf { it.isNotBlank() }.orEmpty()

    var channelStates by remember(effectiveHotelId) { mutableStateOf<Map<String, ChannelConnectionState>>(emptyMap()) }
    var icalExportToken by remember(effectiveHotelId) { mutableStateOf("") }
    var lastSyncMessage by remember(effectiveHotelId) { mutableStateOf("") }
    var isSyncingAll by remember { mutableStateOf(false) }
    var isLoadingConfig by remember(effectiveHotelId) { mutableStateOf(effectiveHotelId.isNotBlank()) }

    val channelManagerRef = remember(effectiveHotelId) {
        if (effectiveHotelId.isBlank()) null
        else FirebaseDatabase.getInstance(ChannelManagerDefaults.DB_URL)
            .getReference("hotels")
            .child(effectiveHotelId)
            .child("channel_manager")
    }

    // Real-time sync with hotels/{hotelId}/channel_manager (exact same node as Admin Web)
    DisposableEffect(channelManagerRef) {
        if (channelManagerRef == null) return@DisposableEffect onDispose {}
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val token = snapshot.child("icalExportToken").getValue(String::class.java)?.trim().orEmpty()
                icalExportToken = token

                val metaSnap = snapshot.child("icalSyncMeta")
                val metaTime = metaSnap.child("lastSyncAt").getValue(Long::class.java)
                    ?: metaSnap.child("updatedAt").getValue(Long::class.java)
                    ?: 0L
                val metaStatus = metaSnap.child("message").getValue(String::class.java)?.trim().orEmpty()
                if (metaStatus.isNotBlank()) {
                    lastSyncMessage = metaStatus
                } else if (metaTime > 0L) {
                    val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
                    lastSyncMessage = "Last synced ${fmt.format(Date(metaTime))}"
                }

                val parsedChannels = mutableMapOf<String, ChannelConnectionState>()
                snapshot.child("channels").children.forEach { chSnap ->
                    val key = chSnap.key ?: return@forEach
                    parsedChannels[key] = ChannelConnectionState(
                        connected = chSnap.child("connected").getValue(Boolean::class.java) ?: false,
                        propertyId = chSnap.child("propertyId").getValue(String::class.java)?.trim().orEmpty(),
                        icalUrl = chSnap.child("icalUrl").getValue(String::class.java)?.trim().orEmpty(),
                        updatedAt = chSnap.child("updatedAt").getValue(Long::class.java) ?: 0L
                    )
                }
                channelStates = parsedChannels
                isLoadingConfig = false
            }

            override fun onCancelled(error: DatabaseError) {
                isLoadingConfig = false
            }
        }
        channelManagerRef.addValueEventListener(listener)
        onDispose { channelManagerRef.removeEventListener(listener) }
    }

    // Ensure export token exists on load
    LaunchedEffect(effectiveHotelId, icalExportToken) {
        if (effectiveHotelId.isNotBlank() && icalExportToken.isBlank()) {
            RoomRepository.getOrCreateIcalExportUrl("") { url ->
                val tokenMatch = Regex("[?&]token=([^&]+)").find(url)?.groupValues?.getOrNull(1)
                if (!tokenMatch.isNullOrBlank()) {
                    icalExportToken = java.net.URLDecoder.decode(tokenMatch, "UTF-8")
                }
            }
        }
    }

    val allRoomsExportUrl = remember(effectiveHotelId, icalExportToken) {
        ChannelManagerDefaults.buildExportUrl(effectiveHotelId, icalExportToken)
    }
    val connectedCount = remember(channelStates) {
        ChannelManagerDefaults.OTA_CHANNELS.count { channelStates[it.key]?.connected == true }
    }

    val activeBookingsByRoom = remember(bookings) {
        bookings
            .filter { it.status != BookingStatus.CANCELLED && it.status != BookingStatus.COMPLETED }
            .groupBy { it.roomNumber.trim().lowercase() }
    }

    fun saveChannelConfig(channelKey: String, propertyId: String, icalUrl: String, forceConnected: Boolean? = null) {
        val ref = channelManagerRef ?: run {
            Toast.makeText(context, "Hotel session missing", Toast.LENGTH_SHORT).show()
            return
        }
        val existing = channelStates[channelKey] ?: ChannelConnectionState()
        val nextConnected = forceConnected ?: (existing.connected || propertyId.isNotBlank() || icalUrl.isNotBlank())
        val payload = mapOf<String, Any>(
            "propertyId" to propertyId.trim(),
            "icalUrl" to icalUrl.trim(),
            "connected" to nextConnected,
            "updatedAt" to System.currentTimeMillis()
        )
        ref.child("channels").child(channelKey).updateChildren(payload)
            .addOnSuccessListener {
                val msg = when (forceConnected) {
                    true -> "Channel connected"
                    false -> "Channel disconnected"
                    else -> "Channel settings saved"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener { e ->
                Toast.makeText(context, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    fun regenerateToken() {
        val ref = channelManagerRef ?: return
        val newToken = UUID.randomUUID().toString().replace("-", "")
        ref.child("icalExportToken").setValue(newToken)
            .addOnSuccessListener {
                icalExportToken = newToken
                Toast.makeText(context, "Export link regenerated", Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener { e ->
                Toast.makeText(context, "Failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    if (isLoadingConfig) {
        com.example.staydesk.ui.common.StayDeskLoadingView(message = "Loading channel manager...")
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Summary KPI Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CmSummaryCard(
                    label = "Connected",
                    value = connectedCount.toString(),
                    accent = Color(0xFF16A34A),
                    modifier = Modifier.weight(1f)
                )
                CmSummaryCard(
                    label = "Rooms",
                    value = rooms.size.toString(),
                    accent = Color(0xFF2563EB),
                    modifier = Modifier.weight(1f)
                )
                CmSummaryCard(
                    label = "Sync ID",
                    value = if (effectiveHotelId.length > 10) effectiveHotelId.take(10) + "…" else effectiveHotelId.ifBlank { "—" },
                    accent = Color(0xFFD97706),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. Global iCal Calendar Export & Sync Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = StayDeskGlass.cardColors(),
                border = StayDeskGlass.cardBorder(),
                elevation = StayDeskGlass.cardElevation()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0066FF).copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, tint = Color(0xFF0066FF), modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "iCal Calendar Export & Sync",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = "Share .ics links with Airbnb, Booking.com, Agoda, MakeMyTrip or Google Calendar.",
                                fontSize = 11.5.sp,
                                color = Color(0xFF475569)
                            )
                        }
                    }

                    Text(
                        text = "All Rooms Export Link (.ics)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF334155)
                    )
                    OutlinedTextField(
                        value = allRoomsExportUrl.ifBlank { "Generating link..." },
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = if (allRoomsExportUrl.isBlank()) {
                            { com.example.staydesk.ui.common.StayDeskInlineThrobber(size = 16.dp, strokeWidth = 2.dp) }
                        } else null,
                        textStyle = LocalTextStyle.current.copy(fontSize = 11.sp),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (allRoomsExportUrl.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(allRoomsExportUrl))
                                    Toast.makeText(context, "All-rooms iCal link copied", Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = allRoomsExportUrl.isNotBlank(),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy", fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                if (isSyncingAll) return@OutlinedButton
                                isSyncingAll = true
                                lastSyncMessage = "Syncing external calendars..."
                                RoomRepository.triggerIcalSyncNow("") { ok, msg ->
                                    isSyncingAll = false
                                    lastSyncMessage = msg
                                    Toast.makeText(context, msg, if (ok) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                                }
                            },
                            enabled = !isSyncingAll,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            if (isSyncingAll) {
                                com.example.staydesk.ui.common.StayDeskInlineThrobber(size = 15.dp, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Sync, null, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(if (isSyncingAll) "Syncing" else "Sync Now", fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { regenerateToken() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Regenerate Link", modifier = Modifier.size(16.dp))
                        }
                    }

                    if (lastSyncMessage.isNotBlank()) {
                        Text(
                            text = lastSyncMessage,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (lastSyncMessage.startsWith("Sync error") || lastSyncMessage.startsWith("Sync failed")) {
                                Color(0xFFB45309)
                            } else {
                                Color(0xFF15803D)
                            }
                        )
                    }
                }
            }
        }

        // 3. Per-Room Inbound & Outbound iCal Sync
        item {
            Text(
                text = "Per-Room iCal Sync",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A),
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )
        }

        if (rooms.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = StayDeskGlass.cardColors(),
                    border = StayDeskGlass.cardBorder(),
                    elevation = StayDeskGlass.cardElevation()
                ) {
                    Text(
                        text = "Add rooms in Property Detail → Room Details to configure per-room iCal export & import URLs.",
                        fontSize = 13.sp,
                        color = Color(0xFF475569),
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(rooms, key = { it.roomCategoryId.ifBlank { it.roomNumber } }) { room ->
                val activeCount = activeBookingsByRoom[room.roomNumber.trim().lowercase()]?.size ?: 0
                RoomChannelIcalCard(
                    hotelId = effectiveHotelId,
                    token = icalExportToken,
                    room = room,
                    activeBookingCount = activeCount
                )
            }
        }

        // 4. Connected OTA Channels
        item {
            Text(
                text = "OTA Channels",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A),
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )
        }

        items(ChannelManagerDefaults.OTA_CHANNELS, key = { it.key }) { channel ->
            val state = channelStates[channel.key] ?: ChannelConnectionState()
            OtaChannelConfigCard(
                channel = channel,
                state = state,
                onSave = { propId, ical -> saveChannelConfig(channel.key, propId, ical, forceConnected = null) },
                onToggleConnection = { propId, ical ->
                    saveChannelConfig(channel.key, propId, ical, forceConnected = !state.connected)
                }
            )
        }

        // 5. Room Inventory Mapping
        item {
            Text(
                text = "Room Inventory Mapping",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A),
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = StayDeskGlass.cardColors(),
                border = StayDeskGlass.cardBorder(),
                elevation = StayDeskGlass.cardElevation()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (rooms.isEmpty()) {
                        Text("No rooms configured yet.", fontSize = 13.sp, color = Color(0xFF475569))
                    } else {
                        rooms.forEachIndexed { idx, room ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = room.roomType.ifBlank { "Room ${room.roomNumber}" },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = Color(0xFF0F172A)
                                    )
                                    Text(
                                        text = "${room.totalUnits.coerceAtLeast(1)} unit(s)",
                                        fontSize = 12.sp,
                                        color = Color(0xFF475569)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (room.isAvailable) Color(0xFFDCFCE7) else Color(0xFFFEE2E2),
                                    border = BorderStroke(
                                        1.dp,
                                        if (room.isAvailable) Color(0xFF86EFAC) else Color(0xFFFCA5A5)
                                    )
                                ) {
                                    Text(
                                        text = if (room.isAvailable) "Open" else "Closed",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (room.isAvailable) Color(0xFF166534) else Color(0xFF991B1B),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (idx < rooms.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.4f))
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(32.dp)) }
    }
}

@Composable
private fun CmSummaryCard(
    label: String,
    value: String,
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
        Column(modifier = Modifier.padding(12.dp)) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = value,
                fontWeight = FontWeight.Black,
                fontSize = 16.sp,
                color = Color(0xFF0F172A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                fontSize = 11.sp,
                color = Color(0xFF475569),
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoomChannelIcalCard(
    hotelId: String,
    token: String,
    room: Room,
    activeBookingCount: Int
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val roomKey = room.roomCategoryId.ifBlank { room.roomNumber }
    val title = room.roomType.ifBlank { "Room ${room.roomNumber}" }
    val exportUrl = remember(hotelId, token, roomKey) {
        ChannelManagerDefaults.buildExportUrl(hotelId, token, roomKey)
    }

    var expanded by remember(roomKey) { mutableStateOf(false) }
    var channelDropdownExpanded by remember { mutableStateOf(false) }
    var selectedChannel by remember(roomKey) { mutableStateOf(RoomRepository.ICAL_CHANNELS.first().first) }
    var newUrl by remember(roomKey) { mutableStateOf("") }
    var isSyncing by remember(roomKey) { mutableStateOf(false) }
    var localUrls by remember(roomKey, room.externalIcalUrls) { mutableStateOf(room.externalIcalUrls) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = StayDeskGlass.cardColors(),
        border = StayDeskGlass.cardBorder(),
        elevation = StayDeskGlass.cardElevation()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF0F172A))
                    Text(
                        text = "Room ${room.roomNumber} • $activeBookingCount active • ${localUrls.size} import(s)",
                        fontSize = 11.5.sp,
                        color = Color(0xFF475569)
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide" else "Manage", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (expanded) {
                // Outbound link
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = exportUrl.ifBlank { "Generating..." },
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("Export .ics URL", fontSize = 11.sp) },
                        textStyle = LocalTextStyle.current.copy(fontSize = 11.sp),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    IconButton(
                        onClick = {
                            if (exportUrl.isNotBlank()) {
                                clipboard.setText(AnnotatedString(exportUrl))
                                Toast.makeText(context, "$title export link copied", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(
                        onClick = {
                            if (isSyncing) return@IconButton
                            isSyncing = true
                            RoomRepository.triggerIcalSyncNow(roomKey) { ok, msg ->
                                isSyncing = false
                                Toast.makeText(context, msg, if (ok) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = !isSyncing
                    ) {
                        if (isSyncing) {
                            com.example.staydesk.ui.common.StayDeskInlineThrobber(size = 18.dp, strokeWidth = 2.dp, color = Color(0xFF0F766E))
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = "Sync room", tint = Color(0xFF0F766E))
                        }
                    }
                }

                // Existing Inbound URLs
                if (localUrls.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.4f))
                    Text("Imported External Calendars", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF334155))
                    localUrls.forEach { (chKey, url) ->
                        val color = Color(RoomRepository.channelColorHex(chKey))
                        val label = RoomRepository.channelDisplayLabel(chKey)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = color.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = color,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                            Text(
                                text = url,
                                fontSize = 11.sp,
                                color = Color(0xFF475569),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    val updated = localUrls.toMutableMap().apply { remove(chKey) }
                                    localUrls = updated
                                    RoomRepository.saveExternalIcalUrls(roomKey, updated) { ok ->
                                        Toast.makeText(context, if (ok) "$label link removed" else "Failed to remove", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove", tint = Color(0xFFDC2626), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Add / Update Inbound URL
                HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.4f))
                ExposedDropdownMenuBox(
                    expanded = channelDropdownExpanded,
                    onExpandedChange = { channelDropdownExpanded = !channelDropdownExpanded }
                ) {
                    val selectedLabel = RoomRepository.ICAL_CHANNELS.find { it.first == selectedChannel }?.second ?: selectedChannel
                    OutlinedTextField(
                        value = selectedLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Import Channel", fontSize = 11.sp) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = channelDropdownExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        singleLine = true
                    )
                    ExposedDropdownMenu(
                        expanded = channelDropdownExpanded,
                        onDismissRequest = { channelDropdownExpanded = false }
                    ) {
                        RoomRepository.ICAL_CHANNELS.forEach { (key, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    selectedChannel = key
                                    newUrl = localUrls[key].orEmpty()
                                    channelDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newUrl,
                        onValueChange = { newUrl = it },
                        label = { Text("External .ics URL", fontSize = 11.sp) },
                        placeholder = { Text("https://...", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Button(
                        onClick = {
                            val trimmed = newUrl.trim()
                            if (trimmed.isBlank()) {
                                Toast.makeText(context, "Paste a valid .ics URL first", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            val updated = localUrls.toMutableMap().apply { put(selectedChannel, trimmed) }
                            localUrls = updated
                            RoomRepository.saveExternalIcalUrls(roomKey, updated) { ok ->
                                if (ok) {
                                    newUrl = ""
                                    Toast.makeText(context, "Inbound iCal URL saved", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Could not save URL", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Save", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun OtaChannelConfigCard(
    channel: OtaChannelDefinition,
    state: ChannelConnectionState,
    onSave: (propertyId: String, icalUrl: String) -> Unit,
    onToggleConnection: (propertyId: String, icalUrl: String) -> Unit
) {
    var propertyIdInput by remember(channel.key, state.propertyId) { mutableStateOf(state.propertyId) }
    var icalUrlInput by remember(channel.key, state.icalUrl) { mutableStateOf(state.icalUrl) }
    var expanded by remember(channel.key) { mutableStateOf(false) }

    val badgeColor = Color(channel.colorHex)
    val updatedText = remember(state.updatedAt) {
        if (state.updatedAt > 0L) {
            val fmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
            "Updated ${fmt.format(Date(state.updatedAt))}"
        } else "Not configured"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = StayDeskGlass.cardColors(),
        border = StayDeskGlass.cardBorder(),
        elevation = StayDeskGlass.cardElevation()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(badgeColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = channel.badge,
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = if (channel.badge.length > 2) 11.sp else 14.sp
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(channel.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF0F172A))
                    Text(channel.description, fontSize = 11.sp, color = Color(0xFF475569), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Surface(
                    onClick = { expanded = !expanded },
                    shape = RoundedCornerShape(999.dp),
                    color = if (state.connected) Color(0xFFDCFCE7) else Color(0xFFF1F5F9),
                    border = BorderStroke(
                        1.dp,
                        if (state.connected) Color(0xFF86EFAC) else Color(0xFFCBD5E1)
                    )
                ) {
                    Text(
                        text = if (state.connected) "Connected" else "Setup",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.connected) Color(0xFF166534) else Color(0xFF475569),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (expanded) {
                OutlinedTextField(
                    value = propertyIdInput,
                    onValueChange = { propertyIdInput = it },
                    label = { Text("${channel.name} Property / Hotel ID", fontSize = 11.sp) },
                    placeholder = { Text("Enter OTA Property ID", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = icalUrlInput,
                    onValueChange = { icalUrlInput = it },
                    label = { Text("Import iCal URL (from ${channel.name})", fontSize = 11.sp) },
                    placeholder = { Text("https://...", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(updatedText, fontSize = 11.sp, color = Color(0xFF64748B))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onToggleConnection(propertyIdInput, icalUrlInput) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(if (state.connected) "Disconnect" else "Connect", fontSize = 12.sp)
                        }
                        Button(
                            onClick = { onSave(propertyIdInput, icalUrlInput) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("Save", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

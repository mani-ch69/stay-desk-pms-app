package com.example.staydesk.ui.waiter

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.data.HotelSession
import com.example.staydesk.data.model.BedItem
import com.example.staydesk.data.model.Room
import com.example.staydesk.utils.BiometricHelper
import com.example.staydesk.utils.QRCodeGenerator
import com.example.staydesk.utils.SecurityManager
import com.example.staydesk.utils.findActivity
import com.example.staydesk.ui.auth.UnlockScreen
import com.google.firebase.storage.FirebaseStorage
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.delay
import java.util.UUID
import java.io.File
import java.io.FileOutputStream
import androidx.activity.compose.BackHandler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomManagementScreen(onBackClick: () -> Unit) {
    BackHandler { onBackClick() }
    val context = LocalContext.current
    val securityManager = remember { SecurityManager(context) }
    val rooms by RoomRepository.rooms.collectAsState()
    
    var showAddDialog by remember { mutableStateOf(false) }
    var selectedRoomForDetails by remember { mutableStateOf<Room?>(null) }
    var selectedRoomForQR by remember { mutableStateOf<Room?>(null) }
    var roomToDelete by remember { mutableStateOf<String?>(null) }
    var roomPendingPinAuth by remember { mutableStateOf<String?>(null) }
    
    // Photo Upload State
    var showPhotoOptions by remember { mutableStateOf(false) }
    var selectedRoomForUpload by remember { mutableStateOf<Room?>(null) }
    var isUploading by remember { mutableStateOf(false) }

    val cameraImageUri = remember { 
        try { 
            val file = File(context.cacheDir, "temp_room_photo.jpg")
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) 
        } catch (e: Exception) { null } 
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success && cameraImageUri != null && selectedRoomForUpload != null) {
            uploadRoomPhoto(context, cameraImageUri, selectedRoomForUpload!!, { isUploading = it }) { updatedRoom ->
                RoomRepository.updateRoom(updatedRoom)
                selectedRoomForUpload = null
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && selectedRoomForUpload != null) {
            uploadRoomPhoto(context, uri, selectedRoomForUpload!!, { isUploading = it }) { updatedRoom ->
                RoomRepository.updateRoom(updatedRoom)
                selectedRoomForUpload = null
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted && cameraImageUri != null) {
            cameraLauncher.launch(cameraImageUri)
        } else {
            Toast.makeText(context, "Camera permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        containerColor = Color.Transparent
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Registered Rooms (${rooms.size})",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFF0F172A)
                                )
                            }
                            Button(
                                onClick = { showAddDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Create a new room", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create a new room", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Manage room categories, bed options, bathrooms, capacity & amenities",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }

                if (rooms.isEmpty()) {
                    item {
                        val roomsLoading by com.example.staydesk.data.RoomRepository.isLoading.collectAsState()
                        if (roomsLoading) {
                            com.example.staydesk.ui.common.StayDeskLoadingView(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                                message = "Loading rooms..."
                            )
                        } else Card(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
                            border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder(),
                            elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation()
                        ) {
                            Column(
                                modifier = Modifier.padding(32.dp).fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Default.Hotel, null, modifier = Modifier.size(48.dp), tint = Color.LightGray)
                                Text("No rooms configured yet", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.Gray)
                                Text("Click 'Create a new room' above to set up room type, beds, capacity, and amenities.", fontSize = 12.sp, color = Color.Gray)
                            }
                        }
                    }
                } else {
                    items(rooms, key = { it.roomCategoryId.ifBlank { it.roomNumber.ifBlank { it.qrToken } } }) { room ->
                        PropertyRoomCard(
                            room = room,
                            onEdit = { selectedRoomForDetails = room },
                            onDelete = { roomToDelete = room.roomCategoryId.ifBlank { room.roomNumber } },
                            onStatusToggle = { isChecked ->
                                RoomRepository.updateRoom(room.copy(isAvailable = isChecked))
                            }
                        )
                    }
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }

        if (showAddDialog) {
            AddEditRoomDialog(
                rooms = rooms,
                initialRoom = null,
                onDismiss = { showAddDialog = false },
                onConfirm = { newRoom ->
                    RoomRepository.addRoom(newRoom)
                    Toast.makeText(context, "${newRoom.roomType} saved!", Toast.LENGTH_SHORT).show()
                }
            )
        }
        if (selectedRoomForDetails != null) {
            val original = selectedRoomForDetails!!
            val oldKey = original.roomCategoryId.ifBlank { original.roomNumber }
            AddEditRoomDialog(
                rooms = rooms,
                initialRoom = original,
                onDismiss = { selectedRoomForDetails = null },
                onConfirm = { updated ->
                    // Always preserve existing roomCategoryId key so Web & APK update the exact same room
                    val merged = if (oldKey.isNotBlank()) updated.copy(roomCategoryId = oldKey) else updated
                    RoomRepository.updateRoom(merged)
                    Toast.makeText(context, "${merged.roomType} updated!", Toast.LENGTH_SHORT).show()
                    selectedRoomForDetails = null
                },
                onDeleteClick = {
                    roomToDelete = oldKey
                    selectedRoomForDetails = null
                }
            )
        }
        if (selectedRoomForQR != null) QRDialog(selectedRoomForQR!!, { selectedRoomForQR = null }, { bitmap -> shareQRCode(context, bitmap, selectedRoomForQR!!.roomNumber) })
        
        if (showPhotoOptions) {
            AlertDialog(
                onDismissRequest = { showPhotoOptions = false },
                title = { Text("Update Room Photo") },
                text = { Text("Choose a source for the room photo") },
                confirmButton = {
                    TextButton(onClick = { 
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            cameraImageUri?.let { cameraLauncher.launch(it) }
                        } else {
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                        showPhotoOptions = false 
                    }) { Text("CAMERA") }
                },
                dismissButton = {
                    TextButton(onClick = { 
                        galleryLauncher.launch("image/*")
                        showPhotoOptions = false 
                    }) { Text("GALLERY") }
                }
            )
        }

        if (isUploading) {
            Dialog(onDismissRequest = {}) {
                com.example.staydesk.ui.common.StayDeskLoadingView(
                    modifier = Modifier.wrapContentSize(),
                    message = "Uploading photo..."
                )
            }
        }

        if (roomToDelete != null) {
            val targetRoom = roomToDelete!!
            var countdown by remember(targetRoom) { mutableIntStateOf(10) }

            LaunchedEffect(targetRoom) {
                while (countdown > 0) {
                    delay(1000L)
                    countdown--
                }
            }

            AlertDialog(
                onDismissRequest = { roomToDelete = null },
                title = {
                    Text(
                        text = "Delete Room $targetRoom?",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Are you sure you want to permanently delete Room $targetRoom?")
                        Text(
                            text = if (countdown > 0) {
                                "Please wait $countdown second(s) to enable the Delete button..."
                            } else {
                                "Delete enabled. App Lock PIN or Fingerprint verification will be required next."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (countdown > 0) Color(0xFFD97706) else Color(0xFFDC2626)
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = countdown == 0,
                        onClick = {
                            roomToDelete = null
                            val hasAppPin = securityManager.hasPin()
                            val fragmentActivity = context.findActivity() as? FragmentActivity
                            val canUseBiometric = BiometricHelper.isBiometricAvailable(context) && fragmentActivity != null

                            when {
                                hasAppPin -> {
                                    roomPendingPinAuth = targetRoom
                                }
                                canUseBiometric -> {
                                    BiometricHelper.showBiometricPrompt(
                                        activity = fragmentActivity!!,
                                        title = "Verify to Delete Room",
                                        subtitle = "Authenticate with Fingerprint or Device Lock to delete Room $targetRoom",
                                        onSuccess = {
                                            RoomRepository.deleteRoom(targetRoom)
                                            Toast.makeText(context, "Room $targetRoom deleted", Toast.LENGTH_SHORT).show()
                                        },
                                        onError = { err ->
                                            Toast.makeText(context, "Verification cancelled: $err", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                                else -> {
                                    Toast.makeText(
                                        context,
                                        "Enable App Lock PIN or Device Fingerprint in Security Settings to delete rooms.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFDC2626),
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFFE2E8F0),
                            disabledContentColor = Color(0xFF94A3B8)
                        )
                    ) {
                        Text(
                            text = if (countdown > 0) "DELETE (${countdown}s)" else "DELETE",
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { roomToDelete = null }) { Text("CANCEL") }
                }
            )
        }

        if (roomPendingPinAuth != null) {
            val targetRoom = roomPendingPinAuth!!
            val userData = remember { securityManager.getUserData() }
            val email = userData["email"] ?: ""
            val maskedEmail = if (email.contains("@") && email.substringBefore("@").length > 2) {
                "${email.first()}***@${email.substringAfter("@")}"
            } else {
                email
            }

            Dialog(
                onDismissRequest = { roomPendingPinAuth = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF1F5F9)) {
                    UnlockScreen(
                        userName = userData["name"] ?: "Admin",
                        userEmail = maskedEmail,
                        useBiometric = securityManager.useBiometric() || BiometricHelper.isBiometricAvailable(context),
                        verifyPin = { input -> securityManager.verifyPin(input) },
                        onUnlockSuccess = {
                            RoomRepository.deleteRoom(targetRoom)
                            roomPendingPinAuth = null
                            Toast.makeText(context, "Room $targetRoom deleted", Toast.LENGTH_SHORT).show()
                        },
                        onLogout = { roomPendingPinAuth = null },
                        onBack = { roomPendingPinAuth = null }
                    )
                }
            }
        }
    }
}

@Composable
fun PropertyRoomCard(
    room: Room,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onStatusToggle: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
        elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation(),
        border = BorderStroke(1.dp, if (room.isAvailable) com.example.staydesk.ui.theme.StayDeskGlass.BorderColor else Color(0xFFFECACA))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header Row: Room Type & ON/OFF Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Default.MeetingRoom,
                        contentDescription = null,
                        tint = if (room.isAvailable) Color(0xFF0066FF) else Color.Gray,
                        modifier = Modifier.size(24.dp)
                    )
                    val cleanNumber = room.roomNumber.removePrefix("Room ").trim()
                    val cleanType = room.roomType.trim()
                    val hasCustomName = cleanType.isNotBlank() &&
                        !cleanType.equals("Room $cleanNumber", ignoreCase = true) &&
                        !cleanType.equals(cleanNumber, ignoreCase = true) &&
                        !cleanType.startsWith("category-", ignoreCase = true)
                    val displayTitle = when {
                        hasCustomName -> cleanType
                        cleanNumber.isNotBlank() && !cleanNumber.startsWith("category-", ignoreCase = true) -> "Room $cleanNumber"
                        else -> cleanType.ifBlank { "Room" }
                    }
                    val showRoomNoSub = hasCustomName &&
                        cleanNumber.isNotBlank() &&
                        !cleanNumber.startsWith("category-", ignoreCase = true) &&
                        !cleanNumber.startsWith("cat_", ignoreCase = true)
                    Column {
                        Text(
                            text = displayTitle,
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = buildString {
                                if (showRoomNoSub) append("Room $cleanNumber • ")
                                append("${room.totalUnits} unit")
                                if (room.totalUnits > 1) append("s")
                            },
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (room.isAvailable) "ON" else "OFF",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = if (room.isAvailable) Color(0xFF16A34A) else Color.Gray
                    )
                    Switch(
                        checked = room.isAvailable,
                        onCheckedChange = onStatusToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF16A34A),
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color.LightGray
                        )
                    )
                }
            }

            HorizontalDivider(color = Color.LightGray.copy(alpha = 0.4f))

            // Details Badges
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Bed, null, tint = Color.Gray, modifier = Modifier.size(15.dp))
                    Text("Beds: ${room.numberOfBeds}x ${room.bedType}", fontSize = 12.sp, color = Color.DarkGray)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Person, null, tint = Color.Gray, modifier = Modifier.size(15.dp))
                    Text("Guests: Max ${room.maxGuests} (${room.maxAdults} Adults, ${room.maxChildren} Child)", fontSize = 12.sp, color = Color.DarkGray)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Bathtub, null, tint = Color.Gray, modifier = Modifier.size(15.dp))
                    Text("Bathroom: ${room.numBathrooms} (${if (room.isBathroomPrivate) "Private" else "Shared"}) • ${room.floorLevel}", fontSize = 12.sp, color = Color.DarkGray)
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit Room Details", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                IconButton(
                    onClick = onDelete,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.Red),
                    modifier = Modifier
                        .background(Color(0xFFFEF2F2), RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFFFCA5A5), RoundedCornerShape(8.dp))
                        .height(40.dp)
                        .width(40.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Room")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditRoomDialog(
    rooms: List<Room>,
    initialRoom: Room?,
    onDismiss: () -> Unit,
    onConfirm: (Room) -> Unit,
    onDeleteClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val hotelId by HotelSession.hotelId.collectAsState()

    val roomTypeChoices = remember(rooms, initialRoom) {
        buildList {
            addAll(RoomRepository.WEB_ROOM_TYPES)
            rooms.map { it.roomType.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("Room ", ignoreCase = true) && it !in this }
                .forEach { add(it) }
            val existingType = initialRoom?.roomType?.trim().orEmpty()
            if (existingType.isNotEmpty() && existingType !in this) add(existingType)
        }
    }

    val initialSelectedType = remember(initialRoom, roomTypeChoices) {
        val raw = initialRoom?.roomType?.trim().orEmpty()
        when {
            raw.isEmpty() -> ""
            raw in roomTypeChoices -> raw
            else -> "custom"
        }
    }

    // Exact Web form state
    var selectedRoomTypeChoice by remember(initialRoom) { mutableStateOf(initialSelectedType) }
    var customRoomType by remember(initialRoom) {
        mutableStateOf(
            if (initialSelectedType == "custom") initialRoom?.roomType?.trim().orEmpty() else ""
        )
    }
    var roomTypeExpanded by remember { mutableStateOf(false) }

    var totalUnits by remember(initialRoom) {
        mutableIntStateOf((initialRoom?.totalUnits ?: 1).coerceIn(1, 50))
    }
    var unitsExpanded by remember { mutableStateOf(false) }

    // Dynamic Bed Arrangements matching Admin Web [{ type, count }]
    var bedRows by remember(initialRoom) {
        val parsed = when {
            initialRoom == null -> listOf(BedItem(bedType = "", count = 1))
            initialRoom.additionalBeds.isNotEmpty() -> initialRoom.additionalBeds.map {
                BedItem(bedType = it.bedType.trim(), count = it.count.coerceIn(1, 10))
            }
            initialRoom.bedType.isNotBlank() -> initialRoom.bedType.split("+").mapNotNull { part ->
                val trimmed = part.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val m = Regex("^(\\d+)\\s*x\\s*(.+)$", RegexOption.IGNORE_CASE).find(trimmed)
                if (m != null) {
                    BedItem(
                        bedType = m.groupValues[2].trim(),
                        count = (m.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 10)
                    )
                } else {
                    BedItem(bedType = trimmed, count = initialRoom.numberOfBeds.coerceIn(1, 10))
                }
            }.ifEmpty { listOf(BedItem(bedType = "", count = 1)) }
            else -> listOf(BedItem(bedType = "", count = 1))
        }
        mutableStateOf(parsed)
    }

    var maxAdults by remember(initialRoom) {
        mutableIntStateOf((initialRoom?.maxAdults ?: initialRoom?.maxGuests ?: 2).coerceIn(1, 20))
    }
    var maxAdultsExpanded by remember { mutableStateOf(false) }

    var maxChildren by remember(initialRoom) {
        mutableIntStateOf((initialRoom?.maxChildren ?: 0).coerceIn(0, 20))
    }
    var maxChildrenExpanded by remember { mutableStateOf(false) }

    var roomSizeText by remember(initialRoom) {
        val raw = initialRoom?.roomSize?.trim().orEmpty()
        val numOnly = raw.filter { it.isDigit() || it == '.' }.trim('.')
        mutableStateOf(numOnly.ifBlank { "250" })
    }

    var numBathrooms by remember(initialRoom) {
        mutableIntStateOf((initialRoom?.numBathrooms ?: 1).coerceIn(0, 10))
    }
    var bathroomsExpanded by remember { mutableStateOf(false) }
    var isBathroomPrivate by remember(initialRoom) {
        mutableStateOf(initialRoom?.isBathroomPrivate ?: true)
    }

    var amenityStates by remember(initialRoom) {
        val map = linkedMapOf<String, Boolean>()
        val existing = initialRoom?.amenities.orEmpty()
        RoomRepository.WEB_ROOM_AMENITIES.forEach { (id, _, _) ->
            map[id] = existing[id] == true
        }
        mutableStateOf(map.toMap())
    }

    val dialogTitle = if (initialRoom == null) {
        "Create a new room"
    } else {
        "Edit room: ${initialRoom.roomType.ifBlank { "Room" }}"
    }
    val saveButtonLabel = if (initialRoom == null) "Save Room" else "Update Room"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF8FAFC)) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(dialogTitle, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                        navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") } },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                    )
                },
                bottomBar = {
                    Column(
                        modifier = Modifier
                            .background(Color.White)
                            .padding(16.dp)
                            .fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                val resolvedRoomType = if (selectedRoomTypeChoice == "custom") {
                                    customRoomType.trim()
                                } else {
                                    selectedRoomTypeChoice.trim()
                                }
                                if (resolvedRoomType.isEmpty() || resolvedRoomType.length > 60) {
                                    Toast.makeText(
                                        context,
                                        "Select or enter a valid room type.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                val parsedRoomSize = roomSizeText.trim().toDoubleOrNull()
                                if (parsedRoomSize == null || parsedRoomSize <= 0.0) {
                                    Toast.makeText(
                                        context,
                                        "Enter a valid room size (sq. ft.).",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                val cleanBeds = bedRows.map {
                                    BedItem(bedType = it.bedType.trim(), count = it.count.coerceIn(1, 10))
                                }
                                if (cleanBeds.isEmpty() || cleanBeds.any { it.bedType.isEmpty() }) {
                                    Toast.makeText(
                                        context,
                                        "Please select a bed arrangement for every row.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                val existingKey = initialRoom?.roomCategoryId?.trim().orEmpty()
                                val baseKey = RoomRepository.makeRoomCategoryId(resolvedRoomType)
                                val existingIds = rooms.map { it.roomCategoryId.ifBlank { it.roomNumber } }.toSet()
                                val finalKey = if (existingKey.isNotBlank()) {
                                    existingKey
                                } else if (baseKey in existingIds) {
                                    "$baseKey-${java.lang.Long.toString(System.currentTimeMillis(), 36)}"
                                } else {
                                    baseKey
                                }

                                val bedTypeString = cleanBeds.joinToString(" + ") { "${it.count} x ${it.bedType}" }
                                val totalBeds = cleanBeds.sumOf { it.count }
                                val selectedLabels = RoomRepository.WEB_ROOM_AMENITIES
                                    .filter { amenityStates[it.first] == true }
                                    .map { it.second }
                                val formattedSize = if (parsedRoomSize % 1.0 == 0.0) {
                                    parsedRoomSize.toInt().toString()
                                } else {
                                    parsedRoomSize.toString()
                                }
                                val base = initialRoom ?: Room(qrToken = UUID.randomUUID().toString())
                                val keptRoomNumber = base.roomNumber.trim().ifBlank { finalKey }

                                onConfirm(
                                    base.copy(
                                        roomCategoryId = finalKey,
                                        roomNumber = keptRoomNumber,
                                        roomType = resolvedRoomType,
                                        totalUnits = totalUnits.coerceIn(1, 50),
                                        bedType = bedTypeString,
                                        numberOfBeds = totalBeds,
                                        additionalBeds = cleanBeds,
                                        maxAdults = maxAdults.coerceIn(1, 20),
                                        maxChildren = maxChildren.coerceIn(0, 20),
                                        maxGuests = (maxAdults + maxChildren).coerceAtLeast(1),
                                        numBathrooms = numBathrooms.coerceIn(0, 10),
                                        isBathroomPrivate = isBathroomPrivate,
                                        roomSize = formattedSize,
                                        amenities = amenityStates,
                                        selectedAmenities = selectedLabels,
                                        hasAc = amenityStates["airConditioning"] == true,
                                        hasGeyser = amenityStates["hotWater"] == true,
                                        hasKettle = amenityStates["electricKettle"] == true,
                                        hotelId = hotelId ?: base.hotelId
                                    )
                                )
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                        ) {
                            Text(saveButtonLabel, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                        }
                    }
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
                    // ==========================================
                    // SECTION 1: Room Category (Exact Web Parity)
                    // ==========================================
                    SectionContainer(title = "Room Category") {
                        Text("Room type", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        ExposedDropdownMenuBox(
                            expanded = roomTypeExpanded,
                            onExpandedChange = { roomTypeExpanded = !roomTypeExpanded }
                        ) {
                            val shownLabel = when (selectedRoomTypeChoice) {
                                "" -> "Please select"
                                "custom" -> "Other room type"
                                else -> selectedRoomTypeChoice
                            }
                            OutlinedTextField(
                                value = shownLabel,
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = roomTypeExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = roomTypeExpanded,
                                onDismissRequest = { roomTypeExpanded = false }
                            ) {
                                roomTypeChoices.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option, fontSize = 13.sp) },
                                        onClick = {
                                            selectedRoomTypeChoice = option
                                            customRoomType = ""
                                            roomTypeExpanded = false
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Other room type", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) },
                                    onClick = {
                                        selectedRoomTypeChoice = "custom"
                                        roomTypeExpanded = false
                                    }
                                )
                            }
                        }

                        if (selectedRoomTypeChoice == "custom") {
                            OutlinedTextField(
                                value = customRoomType,
                                onValueChange = { if (it.length <= 60) customRoomType = it },
                                placeholder = { Text("Enter room type") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            )
                        }

                        Text("Number of rooms in this category", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        ExposedDropdownMenuBox(
                            expanded = unitsExpanded,
                            onExpandedChange = { unitsExpanded = !unitsExpanded }
                        ) {
                            OutlinedTextField(
                                value = totalUnits.toString(),
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitsExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = unitsExpanded,
                                onDismissRequest = { unitsExpanded = false }
                            ) {
                                (1..50).forEach { count ->
                                    DropdownMenuItem(
                                        text = { Text(count.toString(), fontSize = 13.sp) },
                                        onClick = {
                                            totalUnits = count
                                            unitsExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // ==========================================
                    // SECTION 2: Bed options (Exact Web Parity)
                    // ==========================================
                    SectionContainer(title = "Bed options") {
                        bedRows.forEachIndexed { idx, rowItem ->
                            var bedExp by remember(idx, bedRows.size) { mutableStateOf(false) }
                            var countExp by remember(idx, bedRows.size) { mutableStateOf(false) }
                            val bedOptions = remember(rowItem.bedType) {
                                if (rowItem.bedType.isNotBlank() && rowItem.bedType !in RoomRepository.WEB_BED_TYPES) {
                                    RoomRepository.WEB_BED_TYPES + rowItem.bedType
                                } else {
                                    RoomRepository.WEB_BED_TYPES
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFF8FAFC), RoundedCornerShape(8.dp))
                                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Column(modifier = Modifier.weight(1.6f)) {
                                        Text("Bed arrangement", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                                        ExposedDropdownMenuBox(
                                            expanded = bedExp,
                                            onExpandedChange = { bedExp = !bedExp }
                                        ) {
                                            OutlinedTextField(
                                                value = rowItem.bedType.ifBlank { "Please select" },
                                                onValueChange = {},
                                                readOnly = true,
                                                textStyle = LocalTextStyle.current.copy(fontSize = 12.sp),
                                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = bedExp) },
                                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            ExposedDropdownMenu(
                                                expanded = bedExp,
                                                onDismissRequest = { bedExp = false }
                                            ) {
                                                bedOptions.forEach { bOpt ->
                                                    DropdownMenuItem(
                                                        text = { Text(bOpt, fontSize = 13.sp) },
                                                        onClick = {
                                                            bedRows = bedRows.toMutableList().also {
                                                                it[idx] = rowItem.copy(bedType = bOpt)
                                                            }
                                                            bedExp = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Column(modifier = Modifier.weight(0.9f)) {
                                        Text("Number of beds", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                                        ExposedDropdownMenuBox(
                                            expanded = countExp,
                                            onExpandedChange = { countExp = !countExp }
                                        ) {
                                            OutlinedTextField(
                                                value = rowItem.count.toString(),
                                                onValueChange = {},
                                                readOnly = true,
                                                textStyle = LocalTextStyle.current.copy(fontSize = 12.sp),
                                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = countExp) },
                                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            ExposedDropdownMenu(
                                                expanded = countExp,
                                                onDismissRequest = { countExp = false }
                                            ) {
                                                (1..10).forEach { c ->
                                                    DropdownMenuItem(
                                                        text = { Text(c.toString(), fontSize = 13.sp) },
                                                        onClick = {
                                                            bedRows = bedRows.toMutableList().also {
                                                                it[idx] = rowItem.copy(count = c)
                                                            }
                                                            countExp = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (idx > 0) {
                                    TextButton(
                                        onClick = {
                                            bedRows = bedRows.toMutableList().also { it.removeAt(idx) }
                                        },
                                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFDC2626))
                                    ) {
                                        Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Remove", fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { bedRows = bedRows + BedItem(bedType = "", count = 1) },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add another bed", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // ==========================================
                    // SECTION 3: Guest capacity (Exact Web Parity)
                    // ==========================================
                    SectionContainer(title = "Guest capacity") {
                        Text("Maximum number of adults (per room)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        ExposedDropdownMenuBox(
                            expanded = maxAdultsExpanded,
                            onExpandedChange = { maxAdultsExpanded = !maxAdultsExpanded }
                        ) {
                            OutlinedTextField(
                                value = maxAdults.toString(),
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = maxAdultsExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = maxAdultsExpanded,
                                onDismissRequest = { maxAdultsExpanded = false }
                            ) {
                                (1..20).forEach { a ->
                                    DropdownMenuItem(
                                        text = { Text(a.toString(), fontSize = 13.sp) },
                                        onClick = {
                                            maxAdults = a
                                            maxAdultsExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Text("Maximum number of children (per room)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        ExposedDropdownMenuBox(
                            expanded = maxChildrenExpanded,
                            onExpandedChange = { maxChildrenExpanded = !maxChildrenExpanded }
                        ) {
                            OutlinedTextField(
                                value = maxChildren.toString(),
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = maxChildrenExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = maxChildrenExpanded,
                                onDismissRequest = { maxChildrenExpanded = false }
                            ) {
                                (0..20).forEach { ch ->
                                    DropdownMenuItem(
                                        text = { Text(ch.toString(), fontSize = 13.sp) },
                                        onClick = {
                                            maxChildren = ch
                                            maxChildrenExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Text("Room size (sq. ft.)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        OutlinedTextField(
                            value = roomSizeText,
                            onValueChange = { input -> roomSizeText = input.filter { it.isDigit() || it == '.' }.take(8) },
                            placeholder = { Text("250") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(6.dp)
                        )
                    }

                    // ==========================================
                    // SECTION 4: Bathroom options (Exact Web Parity)
                    // ==========================================
                    SectionContainer(title = "Bathroom options") {
                        Text("Number of bathrooms (per room)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        ExposedDropdownMenuBox(
                            expanded = bathroomsExpanded,
                            onExpandedChange = { bathroomsExpanded = !bathroomsExpanded }
                        ) {
                            OutlinedTextField(
                                value = numBathrooms.toString(),
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = bathroomsExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = bathroomsExpanded,
                                onDismissRequest = { bathroomsExpanded = false }
                            ) {
                                (0..10).forEach { b ->
                                    DropdownMenuItem(
                                        text = { Text(b.toString(), fontSize = 13.sp) },
                                        onClick = {
                                            numBathrooms = b
                                            bathroomsExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Text("Is the bathroom private?", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { isBathroomPrivate = true }) {
                                RadioButton(selected = isBathroomPrivate, onClick = { isBathroomPrivate = true })
                                Text("Yes", fontSize = 13.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { isBathroomPrivate = false }) {
                                RadioButton(selected = !isBathroomPrivate, onClick = { isBathroomPrivate = false })
                                Text("No", fontSize = 13.sp)
                            }
                        }
                    }

                    // ==========================================
                    // SECTION 5: Room amenities (Exact Web Parity)
                    // ==========================================
                    SectionContainer(title = "Room amenities") {
                        Text(
                            text = "Choose amenities for this room.",
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                        RoomRepository.WEB_ROOM_AMENITIES.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { (id, label, emoji) ->
                                    val checked = amenityStates[id] == true
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (checked) Color(0xFFEFF6FF) else Color(0xFFF8FAFC))
                                            .border(
                                                1.dp,
                                                if (checked) Color(0xFF93C5FD) else Color(0xFFE2E8F0),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable {
                                                amenityStates = amenityStates + (id to !checked)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { isOn ->
                                                amenityStates = amenityStates + (id to isOn)
                                            }
                                        )
                                        Text(
                                            text = "$emoji $label",
                                            fontSize = 11.sp,
                                            color = Color(0xFF1E293B),
                                            maxLines = 2
                                        )
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(40.dp))
                }
            }
        }
    }
}

@Composable
fun SectionContainer(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(1.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF0F172A)
            )
            HorizontalDivider(color = Color(0xFFF1F5F9), thickness = 1.dp)
            content()
        }
    }
}

private fun uploadRoomPhoto(
    context: Context, 
    uri: Uri, 
    room: Room, 
    setLoading: (Boolean) -> Unit,
    onSuccess: (Room) -> Unit
) {
    setLoading(true)
    val storageRef = FirebaseStorage.getInstance().reference
        .child("hotels")
        .child(room.hotelId)
        .child("rooms")
        .child(room.roomNumber)
        .child("${UUID.randomUUID()}.jpg")

    storageRef.putFile(uri)
        .addOnSuccessListener {
            storageRef.downloadUrl.addOnSuccessListener { downloadUri ->
                val updatedRoom = room.copy(imageUrl = downloadUri.toString())
                onSuccess(updatedRoom)
                setLoading(false)
                Toast.makeText(context, "Photo uploaded successfully", Toast.LENGTH_SHORT).show()
            }
        }
        .addOnFailureListener {
            setLoading(false)
            Toast.makeText(context, "Failed to upload photo: ${it.message}", Toast.LENGTH_SHORT).show()
        }
}

private fun shareQRCode(context: Context, bitmap: Bitmap, roomNumber: String) {
    try {
        val path = File(context.cacheDir, "images"); path.mkdirs()
        val file = File(path, "room_$roomNumber.png")
        val stream = FileOutputStream(file); bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream); stream.close()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); setDataAndType(uri, context.contentResolver.getType(uri)); putExtra(Intent.EXTRA_STREAM, uri) }, "Share Room $roomNumber QR"))
    } catch (e: Exception) { e.printStackTrace() }
}

@Composable
fun QRDialog(room: Room, onDismiss: () -> Unit, onShare: (Bitmap) -> Unit) {
    val qrBitmap = remember(room) { 
        QRCodeGenerator.generate(room.generateWebPortalLink()) 
    }
    Dialog(onDismissRequest = onDismiss) {
        Card(modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(24.dp)) {
            Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("R-${room.roomNumber}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Scan to open app", color = Color.Gray)
                Spacer(modifier = Modifier.height(24.dp))
                qrBitmap?.let { Image(it.asImageBitmap(), null, Modifier.size(200.dp)) }
                Spacer(modifier = Modifier.height(24.dp))
                Button({ qrBitmap?.let { onShare(it) } }, Modifier.fillMaxWidth()) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text("Share or Print") }
                TextButton(onDismiss, Modifier.fillMaxWidth()) { Text("Close") }
            }
        }
    }
}

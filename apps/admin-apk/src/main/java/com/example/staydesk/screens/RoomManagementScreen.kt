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
                                Icon(Icons.Default.Add, contentDescription = "Add Room", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Room", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Manage room numbers, bed options, bathrooms, capacity & location",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }

                if (rooms.isEmpty()) {
                    item {
                        Card(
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
                                Text("Click '+ Add Room' above to set up room numbers, beds, capacity, and location.", fontSize = 12.sp, color = Color.Gray)
                            }
                        }
                    }
                } else {
                    items(rooms, key = { it.roomNumber.ifBlank { it.qrToken } }) { room ->
                        PropertyRoomCard(
                            room = room,
                            onEdit = { selectedRoomForDetails = room },
                            onDelete = { roomToDelete = room.roomNumber },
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
                    Toast.makeText(context, "Room ${newRoom.roomNumber} added!", Toast.LENGTH_SHORT).show()
                }
            )
        }
        if (selectedRoomForDetails != null) {
            val oldRoomNumber = selectedRoomForDetails!!.roomNumber
            AddEditRoomDialog(
                rooms = rooms, 
                initialRoom = selectedRoomForDetails, 
                onDismiss = { selectedRoomForDetails = null }, 
                onConfirm = { updated ->
                    if (oldRoomNumber.isNotBlank() && oldRoomNumber != updated.roomNumber) {
                        RoomRepository.deleteRoom(oldRoomNumber)
                    }
                    RoomRepository.updateRoom(updated)
                    selectedRoomForDetails = null 
                },
                onDeleteClick = {
                    roomToDelete = selectedRoomForDetails!!.roomNumber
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
                Box(
                    modifier = Modifier.size(100.dp).background(Color.White, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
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
                    Column {
                        Text(
                            text = if (cleanNumber.isNotBlank()) "Room $cleanNumber" else room.roomType.ifBlank { "Room" },
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = "${room.floorLevel} • ${room.smokingPolicy}",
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Payments, null, tint = Color(0xFF0066FF), modifier = Modifier.size(15.dp))
                    Text("Base Price: ₹${room.basePrice.toInt()} / night", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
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
    val smokingOptions = listOf(
        "Non-smoking",
        "Smoking allowed",
        "I have both smoking and non-smoking options for this room type"
    )

    val floorLevelOptions = listOf(
        "No selection",
        "Ground floor",
        "Upper floors",
        "Both ground and upper floors"
    )

    val allFloorCheckboxes = listOf(
        "Ground floor (0)",
        "1st floor (1)",
        "2nd floor (2)",
        "3rd floor (3)",
        "4th floor (4)"
    )

    val bedTypeOptions = listOf(
        "Twin bed(s) / 90-130 cm wide",
        "Single bed / 90-130 cm wide",
        "Double bed / 131-150 cm wide",
        "Large double bed (King size) / 151-180 cm wide",
        "Extra-large double bed (Super King size) / 181-210 cm wide",
        "Bunk bed",
        "Sofa bed"
    )

    val roomNumberOptions = remember { (101..199).map { it.toString() } }
    val existingRoomNumbers = remember(rooms) {
        rooms.map { it.roomNumber.removePrefix("Room ").trim() }.filter { it.isNotBlank() }.toSet()
    }
    val nextAvailableRoomNumber = remember(existingRoomNumbers, roomNumberOptions) {
        roomNumberOptions.firstOrNull { it !in existingRoomNumbers } ?: (101 + rooms.size).toString()
    }
    val context = LocalContext.current

    val initialCleanNumber = initialRoom?.roomNumber?.removePrefix("Room ")?.trim().orEmpty()
    val initialValidNumber = if (RoomRepository.isValidRoomNumber(initialCleanNumber)) initialCleanNumber else nextAvailableRoomNumber

    // STATE VARIABLES
    var roomNumber by remember(initialRoom, nextAvailableRoomNumber) {
        mutableStateOf(initialValidNumber)
    }
    var basePriceText by remember(initialRoom) {
        mutableStateOf((initialRoom?.basePrice ?: 1500.0).toInt().toString())
    }
    var smokingPolicy by remember(initialRoom) { mutableStateOf(initialRoom?.smokingPolicy ?: "Non-smoking") }
    var floorLevel by remember(initialRoom) { mutableStateOf(initialRoom?.floorLevel ?: "Ground floor") }
    var selectedFloors by remember(initialRoom) { mutableStateOf(initialRoom?.selectedFloors?.ifEmpty { listOf("Ground floor (0)") } ?: listOf("Ground floor (0)")) }
    
    var bedType by remember(initialRoom) { mutableStateOf(initialRoom?.bedType ?: "Large double bed (King size) / 151-180 cm wide") }
    var numberOfBeds by remember(initialRoom) { mutableIntStateOf(initialRoom?.numberOfBeds ?: 1) }
    var additionalBeds by remember(initialRoom) { mutableStateOf(initialRoom?.additionalBeds ?: emptyList()) }
    var showAlternativeArrangement by remember(initialRoom) { mutableStateOf(false) }

    var maxGuests by remember(initialRoom) { mutableIntStateOf(initialRoom?.maxGuests ?: 2) }
    var maxAdults by remember(initialRoom) { mutableIntStateOf(initialRoom?.maxAdults ?: 2) }
    var maxChildren by remember(initialRoom) { mutableIntStateOf(initialRoom?.maxChildren ?: 0) }
    var showAdvancedGuests by remember(initialRoom) { mutableStateOf(false) }

    var numBathrooms by remember(initialRoom) { mutableIntStateOf(initialRoom?.numBathrooms ?: 1) }
    var isBathroomPrivate by remember(initialRoom) { mutableStateOf(initialRoom?.isBathroomPrivate ?: true) }

    // Dropdown Expansion States
    var roomNumberExpanded by remember { mutableStateOf(false) }
    var smokingExpanded by remember { mutableStateOf(false) }
    var floorLevelExpanded by remember { mutableStateOf(false) }
    var bedTypeExpanded by remember { mutableStateOf(false) }

    val hotelId by HotelSession.hotelId.collectAsState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF8FAF4)) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(if (initialRoom == null) "Room details setup" else "Edit Room Details", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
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
                        // Yellow Notice Card
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                            border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "When you click Continue, don't forget to add availability & prices, photos, and amenities right after!",
                                fontSize = 11.sp,
                                color = Color(0xFF92400E),
                                modifier = Modifier.padding(12.dp)
                            )
                        }

                        Button(
                            onClick = {
                                val cleanNumber = roomNumber.removePrefix("Room ").trim()
                                if (!RoomRepository.isValidRoomNumber(cleanNumber)) {
                                    Toast.makeText(
                                        context,
                                        "Please enter a valid room number (e.g. 101)",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                val initialCleanNum = initialRoom?.roomNumber?.removePrefix("Room ")?.trim()
                                if (cleanNumber in existingRoomNumbers && !cleanNumber.equals(initialCleanNum, ignoreCase = true)) {
                                    Toast.makeText(
                                        context,
                                        "Room $cleanNumber already exists! Choose another room number.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                val parsedBasePrice = basePriceText.toDoubleOrNull()
                                if (parsedBasePrice == null || parsedBasePrice < 0.0) {
                                    Toast.makeText(
                                        context,
                                        "Please enter a valid room price per night.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                val base = initialRoom ?: Room(qrToken = UUID.randomUUID().toString())
                                onConfirm(base.copy(
                                    roomNumber = cleanNumber,
                                    roomType = if (base.roomType.isNotBlank() && !base.roomType.startsWith("Room ")) base.roomType else "Room $cleanNumber",
                                    totalUnits = base.totalUnits.coerceAtLeast(1),
                                    basePrice = parsedBasePrice,
                                    smokingPolicy = smokingPolicy,
                                    floorLevel = floorLevel,
                                    selectedFloors = selectedFloors,
                                    bedType = bedType,
                                    numberOfBeds = numberOfBeds,
                                    additionalBeds = additionalBeds,
                                    maxGuests = maxGuests,
                                    maxAdults = maxAdults,
                                    maxChildren = maxChildren,
                                    numBathrooms = numBathrooms,
                                    isBathroomPrivate = isBathroomPrivate,
                                    hotelId = hotelId ?: base.hotelId
                                ))
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                        ) {
                            Text("Continue", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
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
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // ==========================================
                    // SECTION 1: Please Select (General Room Info)
                    // ==========================================
                    SectionContainer(title = "Please select") {
                        // Room Number Dropdown (101 to 199, auto-suggesting next free room)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text("Room number", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                            ExposedDropdownMenuBox(
                                expanded = roomNumberExpanded,
                                onExpandedChange = { roomNumberExpanded = !roomNumberExpanded }
                            ) {
                                OutlinedTextField(
                                    value = roomNumber,
                                    onValueChange = { input ->
                                        roomNumber = input.removePrefix("Room ").trim()
                                    },
                                    prefix = { Text("Room ", fontSize = 13.sp, color = Color.Gray) },
                                    placeholder = { Text("e.g. 101") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = roomNumberExpanded) },
                                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                                    shape = RoundedCornerShape(6.dp),
                                    singleLine = true
                                )
                                ExposedDropdownMenu(
                                    expanded = roomNumberExpanded,
                                    onDismissRequest = { roomNumberExpanded = false }
                                ) {
                                    roomNumberOptions.forEach { option ->
                                        val isTaken = option in existingRoomNumbers && option != initialRoom?.roomNumber?.removePrefix("Room ")?.trim()
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (isTaken) "Room $option (Added)" else "Room $option",
                                                    color = if (isTaken) Color.Gray else Color.Unspecified
                                                )
                                            },
                                            onClick = {
                                                roomNumber = option
                                                roomNumberExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // Room Price / Night
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text("Room price per night (₹)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                            OutlinedTextField(
                                value = basePriceText,
                                onValueChange = { input ->
                                    basePriceText = input.filter { it.isDigit() }.take(6)
                                },
                                prefix = { Text("₹ ", fontWeight = FontWeight.Bold, color = Color(0xFF0066FF)) },
                                placeholder = { Text("e.g. 1500") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp),
                                singleLine = true
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        // Smoking Policy Dropdown
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text("Smoking policy", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                            ExposedDropdownMenuBox(
                                expanded = smokingExpanded,
                                onExpandedChange = { smokingExpanded = !smokingExpanded }
                            ) {
                                OutlinedTextField(
                                    value = smokingPolicy,
                                    onValueChange = {},
                                    readOnly = true,
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = smokingExpanded) },
                                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                                    shape = RoundedCornerShape(6.dp)
                                )
                                ExposedDropdownMenu(
                                    expanded = smokingExpanded,
                                    onDismissRequest = { smokingExpanded = false }
                                ) {
                                    smokingOptions.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(option, fontSize = 12.sp) },
                                            onClick = {
                                                smokingPolicy = option
                                                smokingExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ==========================================
                    // SECTION 2: Room Location
                    // ==========================================
                    SectionContainer(title = "Room location") {
                        Text("Floor Level", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        ExposedDropdownMenuBox(
                            expanded = floorLevelExpanded,
                            onExpandedChange = { floorLevelExpanded = !floorLevelExpanded }
                        ) {
                            OutlinedTextField(
                                value = floorLevel,
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = floorLevelExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = floorLevelExpanded,
                                onDismissRequest = { floorLevelExpanded = false }
                            ) {
                                floorLevelOptions.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option) },
                                        onClick = {
                                            floorLevel = option
                                            floorLevelExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Text(
                            text = "This feature will help your guests understand which floor this option is available on. Guests can make a special request for their preferred floor based on availability.",
                            fontSize = 11.sp,
                            color = Color.Gray,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }

                    // ==========================================
                    // SECTION 3: Bed Options
                    // ==========================================
                    SectionContainer(title = "Bed options") {
                        Text("All fields required", fontSize = 11.sp, color = Color.Gray)

                        // Standard Arrangement Card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F5F9)),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Standard Arrangement", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFF1E293B))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Kind of beds dropdown
                                    Column(modifier = Modifier.weight(1.8f)) {
                                        Text("What kind of beds are available in this room?", fontSize = 11.sp, color = Color.DarkGray)
                                        ExposedDropdownMenuBox(
                                            expanded = bedTypeExpanded,
                                            onExpandedChange = { bedTypeExpanded = !bedTypeExpanded }
                                        ) {
                                            OutlinedTextField(
                                                value = bedType,
                                                onValueChange = {},
                                                readOnly = true,
                                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = bedTypeExpanded) },
                                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            ExposedDropdownMenu(
                                                expanded = bedTypeExpanded,
                                                onDismissRequest = { bedTypeExpanded = false }
                                            ) {
                                                bedTypeOptions.forEach { option ->
                                                    DropdownMenuItem(
                                                        text = { Text(option, fontSize = 12.sp) },
                                                        onClick = {
                                                            bedType = option
                                                            bedTypeExpanded = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Number of beds dropdown
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Number of beds", fontSize = 11.sp, color = Color.DarkGray)
                                        OutlinedTextField(
                                            value = numberOfBeds.toString(),
                                            onValueChange = { numberOfBeds = it.toIntOrNull()?.coerceAtLeast(1) ?: 1 },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                    }
                                }

                                // Additional beds list
                                additionalBeds.forEachIndexed { index, bedItem ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = bedItem.bedType,
                                            onValueChange = { newType ->
                                                additionalBeds = additionalBeds.toMutableList().apply {
                                                    this[index] = bedItem.copy(bedType = newType)
                                                }
                                            },
                                            modifier = Modifier.weight(1.5f),
                                            label = { Text("Extra Bed") },
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        OutlinedTextField(
                                            value = bedItem.count.toString(),
                                            onValueChange = { newCount ->
                                                additionalBeds = additionalBeds.toMutableList().apply {
                                                    this[index] = bedItem.copy(count = newCount.toIntOrNull()?.coerceAtLeast(1) ?: 1)
                                                }
                                            },
                                            modifier = Modifier.weight(0.7f),
                                            label = { Text("Qty") },
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        IconButton(onClick = {
                                            additionalBeds = additionalBeds.toMutableList().apply { removeAt(index) }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Remove Bed", tint = Color.Red)
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        additionalBeds = additionalBeds + BedItem()
                                    },
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Icon(Icons.Default.AddCircleOutline, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add another bed", fontSize = 12.sp)
                                }
                            }
                        }

                        // Alternative arrangement button
                        Column(modifier = Modifier.padding(top = 8.dp)) {
                            Text("Do you need to add a different bed arrangement for this room?", fontSize = 12.sp, color = Color.Gray)
                            Text("For example, you can have a double room with 2 twin beds or 1 queen bed.", fontSize = 11.sp, color = Color.LightGray)
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { showAlternativeArrangement = !showAlternativeArrangement },
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(if (showAlternativeArrangement) "Remove alternative arrangement" else "Add alternative arrangement", fontSize = 12.sp)
                            }
                        }
                    }

                    // ==========================================
                    // SECTION 4: Guest Capacity
                    // ==========================================
                    SectionContainer(title = "What's the total number of guests that can stay here?") {
                        // Guest Stepper Box
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Default.Groups, contentDescription = null, tint = Color.DarkGray, modifier = Modifier.size(24.dp))
                                    Column {
                                        Text("Total number of guests", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("includes adults, children, and infants", fontSize = 11.sp, color = Color.Gray)
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedIconButton(
                                        onClick = { if (maxGuests > 1) maxGuests-- },
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.size(36.dp)
                                    ) { Text("-", fontWeight = FontWeight.Bold, fontSize = 18.sp) }

                                    Text(
                                        text = maxGuests.toString(),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )

                                    OutlinedIconButton(
                                        onClick = { maxGuests++ },
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.size(36.dp),
                                        border = BorderStroke(1.dp, Color(0xFF0066FF))
                                    ) { Text("+", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color(0xFF0066FF)) }
                                }
                            }
                        }

                        // Callout Card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("This room will appear in searches for:", fontSize = 11.sp, color = Color.Gray)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.Person, null, tint = Color(0xFF0066FF), modifier = Modifier.size(18.dp))
                                    Text("$maxGuests guest(s)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF0F172A))
                                }
                                Text("Infants are included in the total number of guests.", fontSize = 10.sp, color = Color.Gray)
                            }
                        }

                        // Advanced View Toggle
                        TextButton(onClick = { showAdvancedGuests = !showAdvancedGuests }) {
                            Text(if (showAdvancedGuests) "v Hide advanced view" else "> Show advanced view", fontSize = 12.sp, color = Color(0xFF0066FF))
                        }

                        if (showAdvancedGuests) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(start = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Adults limit", fontSize = 13.sp)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { if (maxAdults > 1) maxAdults-- }) { Icon(Icons.Default.Remove, null) }
                                        Text(maxAdults.toString(), fontWeight = FontWeight.Bold)
                                        IconButton(onClick = { maxAdults++ }) { Icon(Icons.Default.Add, null) }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Children limit", fontSize = 13.sp)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { if (maxChildren > 0) maxChildren-- }) { Icon(Icons.Default.Remove, null) }
                                        Text(maxChildren.toString(), fontWeight = FontWeight.Bold)
                                        IconButton(onClick = { maxChildren++ }) { Icon(Icons.Default.Add, null) }
                                    }
                                }
                            }
                        }
                    }

                    // ==========================================
                    // SECTION 5: Bathroom Options
                    // ==========================================
                    SectionContainer(title = "Bathroom options") {
                        Text("Number of bathrooms", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        OutlinedTextField(
                            value = numBathrooms.toString(),
                            onValueChange = { numBathrooms = it.toIntOrNull()?.coerceAtLeast(1) ?: 1 },
                            modifier = Modifier.fillMaxWidth(0.5f),
                            shape = RoundedCornerShape(6.dp)
                        )

                        // Bathroom 1 details card
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F5F9)),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Bathroom 1", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("Is the bathroom private? (not shared with host or other guests)", fontSize = 12.sp, color = Color.DarkGray)

                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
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

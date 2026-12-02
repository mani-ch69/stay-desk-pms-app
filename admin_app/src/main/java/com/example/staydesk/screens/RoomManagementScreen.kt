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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.ui.tooling.preview.Preview
import coil.compose.AsyncImage
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.data.HotelSession
import com.example.staydesk.data.model.Room
import com.example.staydesk.utils.QRCodeGenerator
import com.example.staydesk.ui.theme.StayDeskTheme
import com.google.firebase.storage.FirebaseStorage
import java.util.UUID
import java.io.File
import java.io.FileOutputStream
import androidx.activity.compose.BackHandler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomManagementScreen(onBackClick: () -> Unit) {
    BackHandler { onBackClick() }
    val context = LocalContext.current
    val rooms by RoomRepository.rooms.collectAsState()
    
    var showAddDialog by remember { mutableStateOf(false) }
    var selectedRoomForDetails by remember { mutableStateOf<Room?>(null) }
    var selectedRoomForQR by remember { mutableStateOf<Room?>(null) }
    var roomToDelete by remember { mutableStateOf<String?>(null) }
    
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
        containerColor = Color(0xFFF8FAFC)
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Registered Rooms (${rooms.size})",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF0F172A)
                            )
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add Room",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clickable { showAddDialog = true }
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Manage hotel rooms, capacity & status",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }

                if (rooms.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                            Text("No rooms added yet", color = Color.Gray)
                        }
                    }
                } else {
                    items(rooms) { room ->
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

        if (showAddDialog) AddEditRoomDialog(rooms, null, { showAddDialog = false }, { RoomRepository.addRoom(it) })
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
        if (selectedRoomForQR != null) QRDialog(selectedRoomForQR!!, { selectedRoomForQR = null }, { bitmap -> shareQRCode(context, bitmap, selectedRoomForQR!!.roomType) })
        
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
            AlertDialog(
                onDismissRequest = { roomToDelete = null },
                title = { Text("Delete Room") },
                text = { Text("Are you sure you want to delete room $roomToDelete?") },
                confirmButton = {
                    Button(onClick = {
                        RoomRepository.deleteRoom(roomToDelete!!)
                        roomToDelete = null
                        Toast.makeText(context, "Deleted", Toast.LENGTH_SHORT).show()
                    }, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) {
                        Text("DELETE")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { roomToDelete = null }) { Text("CANCEL") }
                }
            )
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
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp),
        border = BorderStroke(1.dp, if (room.isAvailable) Color(0xFFE2E8F0) else Color(0xFFFECACA))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header Row: Room Number & ON/OFF Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Default.MeetingRoom,
                        contentDescription = null,
                        tint = if (room.isAvailable) MaterialTheme.colorScheme.primary else Color.Gray,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = "Room ${room.roomNumber}",
                            fontWeight = FontWeight.Black,
                            fontSize = 19.sp,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = if (room.isAvailable) "ON • Active / Available" else "OFF • Disabled / Inactive",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (room.isAvailable) Color(0xFF16A34A) else Color(0xFFDC2626)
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

            // Capacity Hierarchy
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = "Max Guest: ${room.maxGuests} Guests", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }

            // Action Buttons: Edit Room & Delete Room (Photo button REMOVED)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit Room", fontWeight = FontWeight.Bold)
                }

                IconButton(
                    onClick = onDelete,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.Red),
                    modifier = Modifier.background(Color(0xFFFEF2F2), RoundedCornerShape(8.dp)).border(1.dp, Color(0xFFFCA5A5), RoundedCornerShape(8.dp)).height(44.dp).width(44.dp)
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
    val availableTopAmenities = remember {
        listOf(
            "Air Conditioning (AC)",
            "Free High-Speed Wi-Fi",
            "Smart TV / LED TV",
            "Geyser / Hot Water",
            "Electric Kettle & Tea Maker",
            "Private Attached Bathroom",
            "Balcony / View",
            "Mini Fridge",
            "Room Service / Intercom",
            "Work Desk & Chair"
        )
    }

    val nextAutoRoomNumber = remember(rooms) {
        val maxNum = rooms.mapNotNull { it.roomNumber.filter { char -> char.isDigit() }.toIntOrNull() }.maxOrNull() ?: 100
        (maxNum + 1).toString()
    }

    var roomNumber by remember { mutableStateOf(initialRoom?.roomNumber ?: nextAutoRoomNumber) }
    var maxGuests by remember { mutableIntStateOf(initialRoom?.maxGuests ?: 4) }
    var selectedAmenitiesList by remember {
        mutableStateOf(
            initialRoom?.selectedAmenities?.filter { !it.contains("TV", ignoreCase = true) }?.ifEmpty { null }
            ?: listOf("Air Conditioning (AC)", "Free High-Speed Wi-Fi", "Geyser / Hot Water", "Private Attached Bathroom")
        )
    }
    
    val hotelId by HotelSession.hotelId.collectAsState()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
            Column {
                TopAppBar(
                    title = { Text(if (initialRoom == null) "Add Room" else "Edit Room Details", fontWeight = FontWeight.Bold) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, null) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                )

                Column(modifier = Modifier.padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Auto Selected Room Number starting from 101
                    OutlinedTextField(
                        value = roomNumber,
                        onValueChange = { roomNumber = it },
                        label = { Text("Room Number (Auto Selected)") },
                        leadingIcon = { Icon(Icons.Default.MeetingRoom, null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )

                    // FIELD 1: MAX GUEST
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Max Guest", fontWeight = FontWeight.Black, fontSize = 14.sp)
                            Text("Max total guests allowed (Default 4)", fontSize = 11.sp, color = Color.Gray)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { if(maxGuests > 1) maxGuests-- }) { Icon(Icons.Default.Remove, null) }
                            Text(maxGuests.toString(), fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 12.dp))
                            IconButton(onClick = { maxGuests++ }) { Icon(Icons.Default.Add, null) }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    
                    Button(
                        onClick = { 
                            val trimmedNum = roomNumber.trim()
                            if (trimmedNum.isNotBlank()) {
                                val base = initialRoom ?: Room()
                                onConfirm(base.copy(
                                    roomNumber = trimmedNum,
                                    roomType = "Room $trimmedNum",
                                    totalUnits = 1,
                                    maxGuests = maxGuests,
                                    maxAdults = maxGuests,
                                    maxChildren = 0,
                                    selectedAmenities = selectedAmenitiesList,
                                    hotelId = hotelId ?: base.hotelId
                                ))
                                onDismiss()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save Room Details", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
            }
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

package com.example.staydesk.ui.waiter

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.PropertyConfigRepository
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.ui.common.PhotoGallerySection
import com.example.staydesk.ui.theme.StayDeskGlass

@Composable
fun PropertyPhotosScreen() {
    val context = LocalContext.current
    val rooms by RoomRepository.rooms.collectAsState()
    val config by PropertyConfigRepository.config.collectAsState()
    val roomTypes = remember(rooms) { RoomRepository.extractRoomNumberLabels(rooms) }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = All photos, 1 = Room photos
    var uploadTargetRoomType by remember { mutableStateOf<String?>(null) }
    var isUploading by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            isUploading = true
            val targetRoom = uploadTargetRoomType
            val folder = targetRoom?.replace(" ", "_") ?: "main"
            PropertyConfigRepository.uploadPhotoToStorage(
                uri = uri,
                folder = folder,
                onSuccess = { url ->
                    if (targetRoom == null) {
                        PropertyConfigRepository.addMainPhotoUrl(url) { ok ->
                            isUploading = false
                            Toast.makeText(context, if (ok) "Photo uploaded" else "Saved locally", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        PropertyConfigRepository.addRoomPhotoUrl(targetRoom, url) { ok ->
                            isUploading = false
                            Toast.makeText(context, if (ok) "Room photo uploaded" else "Failed to save", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onFailure = { err ->
                    isUploading = false
                    Toast.makeText(context, "Upload failed: $err", Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    val mainPhotos = config.mainPhotos
    val roomPhotosMap = config.roomPhotos

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        if (isUploading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                com.example.staydesk.ui.common.StayDeskInlineThrobber(size = 18.dp, strokeWidth = 2.2.dp)
                Text("Uploading photo...", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "Property Photos",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E293B)
                )

                Row(modifier = Modifier.padding(top = 12.dp)) {
                    PhotoTabItem("All photos", selectedTab == 0) { selectedTab = 0 }
                    PhotoTabItem("Room photos", selectedTab == 1) { selectedTab = 1 }
                }
                Spacer(Modifier.height(8.dp))
            }

            item {
                Surface(
                    color = StayDeskGlass.CardColor,
                    shape = RoundedCornerShape(12.dp),
                    border = StayDeskGlass.cardBorder()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, null, tint = Color(0xFF64748B), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "High quality photos help guests decide where to stay. Upload photos directly to cloud storage.",
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }
            }

            if (selectedTab == 0) {
                item {
                    PhotoGallerySection(
                        title = "Main gallery",
                        photoCount = mainPhotos.size,
                        photos = mainPhotos,
                        onAddClick = {
                            uploadTargetRoomType = null
                            imagePickerLauncher.launch("image/*")
                        },
                        onDeleteClick = { url ->
                            PropertyConfigRepository.removeMainPhotoUrl(url)
                        }
                    )
                }
            }

            items(roomTypes) { type ->
                val photos = roomPhotosMap[type] ?: emptyList()
                PhotoGallerySection(
                    title = type,
                    photoCount = photos.size,
                    photos = photos,
                    onAddClick = {
                        uploadTargetRoomType = type
                        imagePickerLauncher.launch("image/*")
                    },
                    onDeleteClick = { url ->
                        PropertyConfigRepository.removeRoomPhotoUrl(type, url)
                    }
                )
            }

            item {
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
fun PhotoTabItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) Color(0xFF1976D2).copy(alpha = 0.1f) else Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .padding(end = 8.dp)
            .clickable { onClick() }
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color(0xFF1976D2) else Color.Gray
        )
    }
}

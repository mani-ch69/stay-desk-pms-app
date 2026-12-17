package com.example.staydesk.ui.waiter

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.staydesk.data.BusinessDetailsRepository
import com.example.staydesk.ui.theme.StayDeskGlass
import com.google.android.gms.location.LocationServices

@Composable
fun GeneralInfoStatusScreen() {
    val businessDetails by BusinessDetailsRepository.details.collectAsState()
    val isPropertyOpen = businessDetails.isPropertyOpen
    var showEditDialog by remember { mutableStateOf(false) }

    val storedLocation = businessDetails.gpsLocation.ifBlank { businessDetails.city }
    var editName by remember(businessDetails) { mutableStateOf(businessDetails.hotelName) }
    var editAddress by remember(businessDetails) { mutableStateOf(businessDetails.address) }
    var editPhone by remember(businessDetails) { mutableStateOf(businessDetails.phone) }
    var editLocation by remember(businessDetails) { mutableStateOf(storedLocation) }

    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true || permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            try {
                val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
                fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                    if (loc != null) {
                        val latLng = String.format(java.util.Locale.US, "%.6f, %.6f", loc.latitude, loc.longitude)
                        editLocation = latLng
                        Toast.makeText(context, "GPS Location Detected: $latLng", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Turn ON GPS Location on your device", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(context, "GPS Error: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "Location permission required to auto-detect GPS", Toast.LENGTH_SHORT).show()
        }
    }

    fun detectGPSLocation() {
        val fineGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        
        if (fineGranted || coarseGranted) {
            try {
                val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
                fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                    if (loc != null) {
                        val latLng = String.format(java.util.Locale.US, "%.6f, %.6f", loc.latitude, loc.longitude)
                        editLocation = latLng
                        Toast.makeText(context, "GPS Location Detected: $latLng", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Turn ON GPS Location on your device", Toast.LENGTH_LONG).show()
                    }
                }.addOnFailureListener {
                    Toast.makeText(context, "Failed to get GPS location", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "GPS Error: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        } else {
            locationPermissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "General Info",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1E293B),
            modifier = Modifier.padding(bottom = 8.dp)
        )

        // General Info Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = StayDeskGlass.cardColors(),
            elevation = StayDeskGlass.cardElevation(),
            border = StayDeskGlass.cardBorder()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Card Header Row with Edit Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Property Information",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedButton(
                        onClick = {
                            editName = businessDetails.hotelName
                            editAddress = businessDetails.address
                            editPhone = businessDetails.phone
                            editLocation = businessDetails.gpsLocation.ifBlank { businessDetails.city }
                            showEditDialog = true
                        },
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit", modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Edit Details", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                HorizontalDivider(color = Color(0xFFE2E8F0))

                // Property Name
                Column {
                    Text(
                        text = "Property name:",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                    Text(
                        text = businessDetails.hotelName.ifBlank { "StayDesk Hotel" },
                        fontSize = 15.sp,
                        color = Color.DarkGray
                    )
                }

                HorizontalDivider(color = Color(0xFFE2E8F0))

                // Property Address
                Column {
                    Text(
                        text = "Property address:",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                    Text(
                        text = businessDetails.address.ifBlank { "Not specified" },
                        fontSize = 15.sp,
                        color = Color.DarkGray
                    )
                }

                HorizontalDivider(color = Color(0xFFE2E8F0))

                // Property Contact Phone
                Column {
                    Text(
                        text = "Property contact phone:",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                    Text(
                        text = businessDetails.phone.ifBlank { "Not specified" },
                        fontSize = 15.sp,
                        color = Color.DarkGray
                    )
                }

                HorizontalDivider(color = Color(0xFFE2E8F0))

                // Property Location
                val currentLocationStr = businessDetails.gpsLocation.ifBlank {
                    businessDetails.city.ifBlank { "Not specified" }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Property location:",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                    Text(
                        text = "$currentLocationStr (on Google Maps and OpenStreetMap)",
                        fontSize = 14.sp,
                        color = Color.DarkGray
                    )
                    Row(
                        modifier = Modifier
                            .clickable {
                                val mapUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(currentLocationStr)}")
                                val mapIntent = Intent(Intent.ACTION_VIEW, mapUri)
                                try {
                                    context.startActivity(mapIntent)
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Could not open Google Maps", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Map, null, tint = Color(0xFF0066CC), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Open in Google Maps",
                            fontSize = 13.sp,
                            color = Color(0xFF0066CC),
                            fontWeight = FontWeight.Bold,
                            textDecoration = TextDecoration.Underline
                        )
                    }
                }
            }
        }

        // Property Status Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = StayDeskGlass.cardColors(),
            elevation = StayDeskGlass.cardElevation(),
            border = StayDeskGlass.cardBorder()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Property status",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black
                )
                
                Surface(
                    color = if (isPropertyOpen) Color(0xFF2E7D32) else Color.Red,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = if (isPropertyOpen) "Open/Bookable" else "Closed",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "Guests can see and book your property. If you want to pause, you can close your property temporarily without changing anything in your calendar and schedule your reopening.",
                    fontSize = 13.sp,
                    color = Color.DarkGray,
                    lineHeight = 18.sp
                )

                Button(
                    onClick = {
                        val updated = businessDetails.copy(isPropertyOpen = !isPropertyOpen)
                        BusinessDetailsRepository.updateDetails(updated) { success ->
                            Toast.makeText(
                                context,
                                if (success) {
                                    if (updated.isPropertyOpen) "Property is now Open/Bookable" else "Property closed temporarily"
                                } else {
                                    "Failed to update property status"
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isPropertyOpen) Color(0xFF0066CC) else Color(0xFF2E7D32)
                    ),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Text(
                        text = if (isPropertyOpen) "Close temporarily" else "Open Property",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showEditDialog) {
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Change Property Details", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Property / Hotel Name *") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )
                    OutlinedTextField(
                        value = editAddress,
                        onValueChange = { editAddress = it },
                        label = { Text("Property Address") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )
                    OutlinedTextField(
                        value = editPhone,
                        onValueChange = { editPhone = it },
                        label = { Text("Contact Phone") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )
                    
                    // Property Location with Auto-Detect GPS Button
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Property Location (GPS / Maps)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            TextButton(
                                onClick = { detectGPSLocation() },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Default.MyLocation, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(4.dp))
                                Text("Auto-Detect GPS", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedTextField(
                            value = editLocation,
                            onValueChange = { editLocation = it },
                            placeholder = { Text("e.g. 25.325088, 83.005356") },
                            leadingIcon = { Icon(Icons.Default.LocationOn, null, modifier = Modifier.size(18.dp), tint = Color(0xFF1976D2)) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            singleLine = true
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editName.isNotBlank()) {
                            val updated = businessDetails.copy(
                                hotelName = editName,
                                address = editAddress,
                                phone = editPhone,
                                gpsLocation = editLocation
                            )
                            BusinessDetailsRepository.updateDetails(updated) { success ->
                                if (success) {
                                    Toast.makeText(context, "Property details updated successfully", Toast.LENGTH_SHORT).show()
                                }
                            }
                            showEditDialog = false
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

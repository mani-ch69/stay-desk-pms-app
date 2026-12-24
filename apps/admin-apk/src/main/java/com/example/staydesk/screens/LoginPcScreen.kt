package com.example.staydesk.screens

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.components.WebQRScannerDialog
import com.example.staydesk.data.LinkedPcRepository
import com.example.staydesk.ui.theme.StayDeskGlass
import com.example.staydesk.utils.SecurityManager
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginPcScreen(
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val linkedPcs by LinkedPcRepository.linkedPcs.collectAsState()
    var showScanner by remember { mutableStateOf(false) }
    var showNameDialog by remember { mutableStateOf(false) }
    var pcNameInput by remember { mutableStateOf("") }

    val securityManager = remember { SecurityManager(context) }
    val adminName = securityManager.getUserData()["name"] ?: "Admin"

    val sdf = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PC & Web Login", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.Black) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.Black)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StayDeskGlass.BarColor)
            )
        },
        containerColor = Color.Transparent
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // HERO / ACTION CARD
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(64.dp),
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.2f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Computer, null, tint = Color.White, modifier = Modifier.size(32.dp))
                            }
                        }
                        Text(
                            text = "Connect PC Browser",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Scan the QR code on your PC or Laptop browser (stay-desk admin portal) to instantly log in securely.",
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { showScanner = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.QrCodeScanner, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("LOGIN PC", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }

            // LINKED PCS SECTION HEADER
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Connected PCs (${linkedPcs.size})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A)
                    )
                }
            }

            if (linkedPcs.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = StayDeskGlass.cardColors(),
                        border = StayDeskGlass.cardBorder(),
                        elevation = StayDeskGlass.cardElevation()
                    ) {
                        Box(modifier = Modifier.padding(32.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.LaptopMac, null, modifier = Modifier.size(48.dp), tint = Color.LightGray)
                                Text("No PCs connected yet", color = Color.Gray, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Tap 'LOGIN PC' above to link your browser.", color = Color(0xFF64748B), fontSize = 12.sp)
                            }
                        }
                    }
                }
            } else {
                items(linkedPcs, key = { it.id }) { pc ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = StayDeskGlass.cardColors(),
                        border = StayDeskGlass.cardBorder(),
                        elevation = StayDeskGlass.cardElevation()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(44.dp),
                                shape = CircleShape,
                                color = Color(0xFFEFF6FF)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.DesktopWindows, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pc.pcName.ifBlank { "Desktop PC" },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color(0xFF0F172A)
                                )
                                Text(
                                    text = "Linked by ${pc.adminName} · ${sdf.format(Date(pc.connectedAt))}",
                                    fontSize = 11.5.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                            IconButton(
                                onClick = {
                                    LinkedPcRepository.removePc(pc.id)
                                    Toast.makeText(context, "PC disconnected successfully", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Disconnect PC", tint = Color(0xFFDC2626))
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    if (showScanner) {
        WebQRScannerDialog(
            onDismiss = { showScanner = false },
            onSuccess = { sessionId ->
                showScanner = false
                pcNameInput = "Front Desk PC #${(10..99).random()}"
                showNameDialog = true
            }
        )
    }

    if (showNameDialog) {
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = { Text("Name This PC", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter a friendly name for this PC / Laptop browser session:", fontSize = 13.sp, color = Color(0xFF475569))
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = pcNameInput,
                        onValueChange = { pcNameInput = it },
                        label = { Text("PC Name (e.g. Reception Desk)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = pcNameInput.trim().ifBlank { "Desktop PC" }
                        LinkedPcRepository.addPc(name, adminName)
                        showNameDialog = false
                        Toast.makeText(context, "PC '$name' successfully added & logged in!", Toast.LENGTH_LONG).show()
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Save & Add PC", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

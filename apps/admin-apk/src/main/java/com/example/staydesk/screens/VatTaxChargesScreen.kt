package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.BusinessDetailsRepository
import com.example.staydesk.ui.theme.StayDeskGlass

@Composable
fun VatTaxChargesScreen() {
    val context = LocalContext.current
    val details by BusinessDetailsRepository.details.collectAsState()
    var showEditDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VAT/Tax/Charges",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E293B)
                        )
                        Text(
                            text = "Manage GST slabs, GSTIN, and service charges for ${details.hotelName.ifBlank { "your property" }}.",
                            fontSize = 12.sp,
                            color = Color.Gray,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    OutlinedButton(onClick = { showEditDialog = true }) {
                        Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = StayDeskGlass.cardColors(),
                    elevation = StayDeskGlass.cardElevation(),
                    shape = RoundedCornerShape(14.dp),
                    border = StayDeskGlass.cardBorder()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("GST Registration", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF0F172A))
                        Text(
                            text = if (details.gstNumber.isNotBlank()) "GSTIN: ${details.gstNumber}" else "GSTIN not configured yet",
                            fontSize = 13.sp,
                            color = if (details.gstNumber.isNotBlank()) Color(0xFF16A34A) else Color.Gray
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))
                        Text("Progressive GST Rates", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF0F172A))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("Room Tariff Range", modifier = Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                            Text("GST %", modifier = Modifier.weight(0.5f), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("₹0 - ₹${details.gstThresholdAmount.toInt()}", modifier = Modifier.weight(1f), fontSize = 13.sp)
                            Text("${details.gstSlabLowPercent}%", modifier = Modifier.weight(0.5f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("₹${details.gstThresholdAmount.toInt() + 1} and above", modifier = Modifier.weight(1f), fontSize = 13.sp)
                            Text("${details.gstSlabHighPercent}%", modifier = Modifier.weight(0.5f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Service Charge", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("${details.serviceChargePercent}%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0066FF))
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        var gstNum by remember(details) { mutableStateOf(details.gstNumber) }
        var lowPct by remember(details) { mutableStateOf(details.gstSlabLowPercent.toString()) }
        var highPct by remember(details) { mutableStateOf(details.gstSlabHighPercent.toString()) }
        var threshold by remember(details) { mutableStateOf(details.gstThresholdAmount.toInt().toString()) }
        var serviceCharge by remember(details) { mutableStateOf(details.serviceChargePercent.toString()) }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Tax & GST Settings", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = gstNum,
                        onValueChange = { gstNum = it.uppercase() },
                        label = { Text("GSTIN Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = threshold,
                        onValueChange = { if (it.all { c -> c.isDigit() }) threshold = it },
                        label = { Text("Tariff Threshold (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = lowPct,
                            onValueChange = { if (it.all { c -> c.isDigit() || c == '.' }) lowPct = it },
                            label = { Text("Low Slab %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = highPct,
                            onValueChange = { if (it.all { c -> c.isDigit() || c == '.' }) highPct = it },
                            label = { Text("High Slab %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = serviceCharge,
                        onValueChange = { if (it.all { c -> c.isDigit() || c == '.' }) serviceCharge = it },
                        label = { Text("Service Charge %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val updated = details.copy(
                        gstNumber = gstNum.trim(),
                        gstThresholdAmount = threshold.toDoubleOrNull() ?: details.gstThresholdAmount,
                        gstSlabLowPercent = lowPct.toDoubleOrNull() ?: details.gstSlabLowPercent,
                        gstSlabHighPercent = highPct.toDoubleOrNull() ?: details.gstSlabHighPercent,
                        serviceChargePercent = serviceCharge.toDoubleOrNull() ?: details.serviceChargePercent
                    )
                    BusinessDetailsRepository.updateDetails(updated) { ok ->
                        Toast.makeText(context, if (ok) "Tax settings saved" else "Save failed", Toast.LENGTH_SHORT).show()
                    }
                    showEditDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditDialog = false }) { Text("Cancel") } }
        )
    }
}

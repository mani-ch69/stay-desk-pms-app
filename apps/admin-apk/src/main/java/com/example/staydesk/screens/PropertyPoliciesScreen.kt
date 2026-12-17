package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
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
import com.example.staydesk.data.PropertyConfigRepository
import com.example.staydesk.ui.theme.StayDeskGlass

@Composable
fun PropertyPoliciesScreen() {
    val context = LocalContext.current
    val config by PropertyConfigRepository.config.collectAsState()
    val policies = config.propertyPolicies

    var showEditChildrenDialog by remember { mutableStateOf(false) }
    var showEditBedsDialog by remember { mutableStateOf(false) }
    var showEditHouseRulesDialog by remember { mutableStateOf(false) }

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
                Text(
                    text = "Property policies",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E293B)
                )
                Text(
                    text = "All your property-related policy info is here. Changes are saved to your property profile.",
                    fontSize = 12.sp,
                    color = Color.Gray,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            item {
                Text(
                    text = "Children & Extra Beds",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E293B),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            item {
                Surface(
                    color = Color(0xFFFFF7E6),
                    border = BorderStroke(1.dp, Color(0xFFFFD591)),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Info, null, tint = Color(0xFFFAAD14), modifier = Modifier.size(20.dp))
                        Text(
                            text = "Configure child rates, extra beds, and house rules so guests know your policies before booking.",
                            fontSize = 12.sp,
                            color = Color(0xFF874D00)
                        )
                    }
                }
            }

            item {
                PolicySectionCard(
                    title = "Children policies",
                    subSections = listOf(
                        PolicySubSection(
                            title = "Child policies",
                            items = listOf("Children ${policies.minChildAge} and older are allowed.")
                        ),
                        PolicySubSection(
                            title = "Children rates",
                            items = listOf("Children stay for ${String.format(java.util.Locale.US, "%.2f", policies.childRatePercent)}% of the adult price per child, per night.")
                        )
                    ),
                    onEditClick = { showEditChildrenDialog = true }
                )
            }

            item {
                PolicySectionCard(
                    title = "Extra bed & crib options",
                    subSections = listOf(
                        PolicySubSection(
                            title = "Cribs",
                            items = listOf(if (policies.cribsAvailable) "Cribs are available on request." else "No cribs available.")
                        ),
                        PolicySubSection(
                            title = "Extra beds",
                            items = listOf(
                                if (policies.extraBedAvailable)
                                    "Extra beds available at ₹${policies.extraBedCharge.toInt()} per night."
                                else "No extra beds available."
                            )
                        )
                    ),
                    onEditClick = { showEditBedsDialog = true }
                )
            }

            item {
                PolicySectionCard(
                    title = "House rules",
                    subSections = listOf(
                        PolicySubSection(
                            title = "Pets & Smoking",
                            items = listOf(
                                if (policies.petsAllowed) "Pets are allowed." else "Pets are not allowed.",
                                if (policies.smokingAllowed) "Smoking is permitted in designated areas." else "Non-smoking property."
                            )
                        )
                    ),
                    onEditClick = { showEditHouseRulesDialog = true }
                )
            }

            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    if (showEditChildrenDialog) {
        var ageStr by remember { mutableStateOf(policies.minChildAge.toString()) }
        var rateStr by remember { mutableStateOf(policies.childRatePercent.toString()) }

        AlertDialog(
            onDismissRequest = { showEditChildrenDialog = false },
            title = { Text("Edit Children Policy", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = ageStr,
                        onValueChange = { if (it.all { c -> c.isDigit() }) ageStr = it },
                        label = { Text("Minimum Child Age (years)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = rateStr,
                        onValueChange = { if (it.all { c -> c.isDigit() || c == '.' }) rateStr = it },
                        label = { Text("Child Rate (% of adult price)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val updated = policies.copy(
                        minChildAge = ageStr.toIntOrNull() ?: policies.minChildAge,
                        childRatePercent = rateStr.toDoubleOrNull() ?: policies.childRatePercent
                    )
                    PropertyConfigRepository.savePropertyPolicies(updated) { ok ->
                        Toast.makeText(context, if (ok) "Children policy saved" else "Save failed", Toast.LENGTH_SHORT).show()
                    }
                    showEditChildrenDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditChildrenDialog = false }) { Text("Cancel") } }
        )
    }

    if (showEditBedsDialog) {
        var cribs by remember { mutableStateOf(policies.cribsAvailable) }
        var extraBed by remember { mutableStateOf(policies.extraBedAvailable) }
        var chargeStr by remember { mutableStateOf(policies.extraBedCharge.toInt().toString()) }

        AlertDialog(
            onDismissRequest = { showEditBedsDialog = false },
            title = { Text("Extra Beds & Cribs", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Cribs available", modifier = Modifier.weight(1f))
                        Switch(checked = cribs, onCheckedChange = { cribs = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Extra beds available", modifier = Modifier.weight(1f))
                        Switch(checked = extraBed, onCheckedChange = { extraBed = it })
                    }
                    if (extraBed) {
                        OutlinedTextField(
                            value = chargeStr,
                            onValueChange = { if (it.all { c -> c.isDigit() || c == '.' }) chargeStr = it },
                            label = { Text("Extra Bed Charge (₹ / night)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val updated = policies.copy(
                        cribsAvailable = cribs,
                        extraBedAvailable = extraBed,
                        extraBedCharge = chargeStr.toDoubleOrNull() ?: policies.extraBedCharge
                    )
                    PropertyConfigRepository.savePropertyPolicies(updated) { ok ->
                        Toast.makeText(context, if (ok) "Bed options saved" else "Save failed", Toast.LENGTH_SHORT).show()
                    }
                    showEditBedsDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditBedsDialog = false }) { Text("Cancel") } }
        )
    }

    if (showEditHouseRulesDialog) {
        var pets by remember { mutableStateOf(policies.petsAllowed) }
        var smoking by remember { mutableStateOf(policies.smokingAllowed) }

        AlertDialog(
            onDismissRequest = { showEditHouseRulesDialog = false },
            title = { Text("House Rules", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Pets allowed", modifier = Modifier.weight(1f))
                        Switch(checked = pets, onCheckedChange = { pets = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Smoking allowed", modifier = Modifier.weight(1f))
                        Switch(checked = smoking, onCheckedChange = { smoking = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val updated = policies.copy(petsAllowed = pets, smokingAllowed = smoking)
                    PropertyConfigRepository.savePropertyPolicies(updated) { ok ->
                        Toast.makeText(context, if (ok) "House rules saved" else "Save failed", Toast.LENGTH_SHORT).show()
                    }
                    showEditHouseRulesDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditHouseRulesDialog = false }) { Text("Cancel") } }
        )
    }
}

data class PolicySubSection(
    val title: String,
    val items: List<String>
)

@Composable
fun PolicySectionCard(
    title: String,
    subSections: List<PolicySubSection>,
    onEditClick: () -> Unit = {}
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        shape = RoundedCornerShape(14.dp),
        border = StayDeskGlass.cardBorder()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StayDeskGlass.HeaderColor)
                    .padding(12.dp)
            ) {
                Text(text = title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }

            Column(modifier = Modifier.padding(16.dp)) {
                subSections.forEach { sub ->
                    Column(modifier = Modifier.padding(bottom = 16.dp)) {
                        Text(text = sub.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                        Spacer(Modifier.height(8.dp))
                        sub.items.forEach { item ->
                            Row(verticalAlignment = Alignment.Top) {
                                Text("•", modifier = Modifier.padding(end = 8.dp), color = Color.Gray)
                                Text(text = item, fontSize = 12.sp, color = Color.DarkGray)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = onEditClick,
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066CC)),
                    modifier = Modifier.height(36.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp)
                ) {
                    Text("Edit", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

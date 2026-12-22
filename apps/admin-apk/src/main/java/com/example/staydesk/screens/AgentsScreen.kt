package com.example.staydesk.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.AgentPartner
import com.example.staydesk.data.PropertyConfigRepository
import com.example.staydesk.data.model.Booking
import com.example.staydesk.ui.theme.StayDeskGlass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentsScreen(bookings: List<Booking>) {
    val context = LocalContext.current
    val config by PropertyConfigRepository.config.collectAsState()
    val agents = remember(config.agents) {
        config.agents.ifEmpty { com.example.staydesk.data.PropertyConfig.defaultAgents() }
    }

    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filteredAgents = remember(agents, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) agents
        else agents.filter {
            it.name.lowercase().contains(q) ||
                it.phone.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
        }
    }

    val activeOtas = remember(agents) {
        agents.count { it.category.equals("OTA", ignoreCase = true) && it.isActive }
    }

    val statsByAgentId = remember(agents, bookings) {
        agents.associate { agent ->
            val target = agent.name.lowercase()
            val matched = bookings.filter { b ->
                val src = (b.bookingSource.ifBlank { b.bookingAgent }).lowercase()
                src.isNotBlank() && (src.contains(target) || target.contains(src))
            }
            val rev = matched.sumOf { it.totalAmount }
            val commStr = agent.commission.trim()
            val commAmt = if (commStr.contains("%")) {
                val pct = commStr.replace("%", "").trim().toDoubleOrNull() ?: 0.0
                (rev * pct) / 100.0
            } else {
                val fixed = commStr.replace("₹", "").replace(",", "").trim().toDoubleOrNull() ?: 0.0
                fixed * matched.size
            }
            agent.id to Triple(matched.size, rev, commAmt)
        }
    }

    val totalAgentBookings = statsByAgentId.values.sumOf { it.first }
    val totalCommission = statsByAgentId.values.sumOf { it.third }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = StayDeskGlass.cardColors(),
                    border = StayDeskGlass.cardBorder(),
                    elevation = StayDeskGlass.cardElevation()
                ) {
                    Row(
                        modifier = Modifier
                            .padding(16.dp)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PARTNERS & CHANNELS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF1D4ED8),
                                letterSpacing = 0.6.sp
                            )
                            Text(
                                text = "Agents & Sources",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = "Manage travel agents, OTAs & commissions.",
                                fontSize = 11.5.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                        Button(
                            onClick = { showAddDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1D4ED8))
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            // KPI Summary Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AgentKpiCard("Partners", agents.size.toString(), Color(0xFF1D4ED8), Modifier.weight(1f))
                    AgentKpiCard("OTAs", activeOtas.toString(), Color(0xFF0F766E), Modifier.weight(1f))
                    AgentKpiCard("Bookings", totalAgentBookings.toString(), Color(0xFF7C3AED), Modifier.weight(1f))
                    AgentKpiCard("Comm.", "₹${totalCommission.toInt()}", Color(0xFFB45309), Modifier.weight(1f))
                }
            }

            // Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search agent name or phone...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = Color(0xFF64748B)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StayDeskGlass.CardColor,
                        unfocusedContainerColor = StayDeskGlass.CardColor,
                        unfocusedBorderColor = StayDeskGlass.BorderColor
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Agent Cards
            items(filteredAgents, key = { it.id.ifBlank { it.name } }) { agent ->
                val (bkCount, revenue, commAmt) = statsByAgentId[agent.id] ?: Triple(0, 0.0, 0.0)
                val isProtected = agent.isDefault || agent.id == "ag_direct" || agent.id == "ag_website"

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = StayDeskGlass.cardColors(),
                    border = StayDeskGlass.cardBorder(),
                    elevation = StayDeskGlass.cardElevation()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = agent.name.ifBlank { "Unnamed Agent" },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color(0xFF0F172A)
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(99.dp),
                                        color = Color(0xFFEFF6FF),
                                        border = BorderStroke(1.dp, Color(0xFFBFDBFE))
                                    ) {
                                        Text(
                                            text = agent.category.ifBlank { "Travel Agent" },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF1D4ED8),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(99.dp),
                                        color = if (agent.isActive) Color(0xFFDCFCE7) else Color(0xFFF1F5F9)
                                    ) {
                                        Text(
                                            text = if (agent.isActive) "Active" else "Inactive",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (agent.isActive) Color(0xFF166534) else Color(0xFF64748B),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            if (!isProtected) {
                                IconButton(
                                    onClick = {
                                        val updated = agents.filterNot { it.id == agent.id }
                                        PropertyConfigRepository.saveAgents(updated)
                                        Toast.makeText(context, "${agent.name} removed", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, "Remove Agent", tint = Color(0xFFDC2626))
                                }
                            }
                        }

                        HorizontalDivider(color = Color(0xFFE2E8F0).copy(alpha = 0.6f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Commission", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text(
                                    text = agent.commission.ifBlank { "0%" },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1D4ED8)
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Bookings", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text(
                                    text = bkCount.toString(),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF0F172A)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Revenue", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text(
                                    text = "₹${revenue.toInt()}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF0F766E)
                                )
                            }
                        }

                        if ((agent.phone.isNotBlank() && agent.phone != "—") ||
                            (agent.email.isNotBlank() && agent.email != "—") ||
                            commAmt > 0.0
                        ) {
                            Text(
                                text = buildString {
                                    if (agent.phone.isNotBlank() && agent.phone != "—") append("📞 ${agent.phone}  ")
                                    if (agent.email.isNotBlank() && agent.email != "—") append("✉ ${agent.email}")
                                    if (commAmt > 0.0) {
                                        if (isNotEmpty()) append("\n")
                                        append("Est. Commission: ₹${commAmt.toInt()}")
                                    }
                                },
                                fontSize = 11.sp,
                                color = Color(0xFF475569)
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    if (showAddDialog) {
        AddAgentDialog(
            onDismiss = { showAddDialog = false },
            onSave = { newAgent ->
                val updated = agents + newAgent
                PropertyConfigRepository.saveAgents(updated)
                Toast.makeText(context, "${newAgent.name} added & synced!", Toast.LENGTH_SHORT).show()
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun AgentKpiCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = StayDeskGlass.cardColors(),
        border = StayDeskGlass.cardBorder(),
        elevation = StayDeskGlass.cardElevation()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, fontSize = 15.sp, fontWeight = FontWeight.Black, color = accent, maxLines = 1)
            Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = Color(0xFF475569), maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAgentDialog(
    onDismiss: () -> Unit,
    onSave: (AgentPartner) -> Unit
) {
    val context = LocalContext.current
    val categoryOptions = listOf("Travel Agent", "OTA", "Corporate", "Direct / Walk-in")
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Travel Agent") }
    var categoryExpanded by remember { mutableStateOf(false) }
    var commission by remember { mutableStateOf("10%") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add New Agent", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Agent / Company Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { categoryExpanded = !categoryExpanded }
                ) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false }
                    ) {
                        categoryOptions.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt) },
                                onClick = {
                                    category = opt
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = commission,
                    onValueChange = { commission = it },
                    label = { Text("Commission (e.g. 15% or ₹500)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isEmpty()) {
                        Toast.makeText(context, "Enter agent name", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    onSave(
                        AgentPartner(
                            id = "ag_${System.currentTimeMillis()}",
                            name = cleanName,
                            category = category,
                            commission = commission.trim().ifBlank { "0%" },
                            phone = phone.trim().ifBlank { "—" },
                            email = email.trim().ifBlank { "—" },
                            isActive = true,
                            isDefault = false
                        )
                    )
                }
            ) {
                Text("Save Agent", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

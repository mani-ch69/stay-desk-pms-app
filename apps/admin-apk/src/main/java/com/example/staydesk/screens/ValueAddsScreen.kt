package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.staydesk.data.PropertyConfigRepository
import com.example.staydesk.data.ValueAddItem
import com.example.staydesk.ui.theme.StayDeskGlass

@Composable
fun ValueAddsScreen() {
    val context = LocalContext.current
    val config by PropertyConfigRepository.config.collectAsState()
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    val tabs = listOf("About", "Manage value adds")

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = StayDeskGlass.BarColor,
            contentColor = Color(0xFF1976D2),
            indicator = { tabPositions ->
                TabRowDefaults.Indicator(
                    Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                    color = Color(0xFF1976D2)
                )
            },
            divider = { HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0)) }
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = {
                        Text(
                            title,
                            fontSize = 13.sp,
                            fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                )
            }
        }

        if (selectedTabIndex == 0) {
            AboutValueAddsTab(
                onCreateClick = {
                    selectedTabIndex = 1
                    showCreateDialog = true
                }
            )
        } else {
            ManageValueAddsTab(
                items = config.valueAdds,
                onCreateClick = { showCreateDialog = true },
                onToggleActive = { item ->
                    val updated = config.valueAdds.map {
                        if (it.id == item.id) it.copy(isActive = !it.isActive) else it
                    }
                    PropertyConfigRepository.saveValueAdds(updated)
                },
                onDelete = { item ->
                    val updated = config.valueAdds.filterNot { it.id == item.id }
                    PropertyConfigRepository.saveValueAdds(updated) { ok ->
                        if (ok) Toast.makeText(context, "Value add removed", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }

    if (showCreateDialog) {
        var title by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        var priceText by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Value Add", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Offer Title (e.g. Airport Pickup)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { if (it.all { c -> c.isDigit() || c == '.' }) priceText = it },
                        label = { Text("Price (₹, 0 for Free)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            val newItem = ValueAddItem(
                                title = title.trim(),
                                description = description.trim(),
                                price = priceText.toDoubleOrNull() ?: 0.0,
                                isActive = true
                            )
                            PropertyConfigRepository.saveValueAdds(config.valueAdds + newItem) { ok ->
                                Toast.makeText(context, if (ok) "Value add created" else "Save failed", Toast.LENGTH_SHORT).show()
                            }
                            showCreateDialog = false
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun ManageValueAddsTab(
    items: List<ValueAddItem>,
    onCreateClick: () -> Unit,
    onToggleActive: (ValueAddItem) -> Unit,
    onDelete: (ValueAddItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Button(
                onClick = onCreateClick,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066CC))
            ) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add New Value Add", fontWeight = FontWeight.Bold)
            }
        }
        if (items.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("No value adds created yet.", color = Color.Gray)
                }
            }
        } else {
            items(items, key = { it.id }) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = StayDeskGlass.cardColors(),
                    elevation = StayDeskGlass.cardElevation(),
                    border = StayDeskGlass.cardBorder()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.LocalOffer, null, tint = Color(0xFF0066CC))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            if (item.description.isNotBlank()) {
                                Text(item.description, fontSize = 12.sp, color = Color.Gray)
                            }
                            Text(
                                text = if (item.price <= 0.0) "Complimentary" else "₹${item.price.toInt()}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF16A34A)
                            )
                        }
                        Switch(checked = item.isActive, onCheckedChange = { onToggleActive(item) })
                        IconButton(onClick = { onDelete(item) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFDC2626))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutValueAddsTab(onCreateClick: () -> Unit = {}) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(24.dp)
    ) {
        Text(
            text = "About",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.Black
        )

        Spacer(Modifier.height(40.dp))

        Box(
            modifier = Modifier.fillMaxWidth().height(250.dp),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = "https://i.ibb.co/VvzK2mB/value-adds-illustration.png",
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(Modifier.height(32.dp))

        Text(
            text = "Introducing value adds",
            fontSize = 13.sp,
            color = Color.Gray,
            fontWeight = FontWeight.Medium
        )

        Spacer(Modifier.height(12.dp))

        Text(
            text = "Boost revenue and attract more guests with value adds",
            fontSize = 28.sp,
            fontWeight = FontWeight.Black,
            lineHeight = 36.sp,
            color = Color(0xFF1E293B)
        )

        Spacer(Modifier.height(24.dp))

        Button(
            onClick = onCreateClick,
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066CC)),
            modifier = Modifier.height(44.dp).padding(horizontal = 4.dp)
        ) {
            Text("Create value adds", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }

        Spacer(Modifier.height(40.dp))
    }
}

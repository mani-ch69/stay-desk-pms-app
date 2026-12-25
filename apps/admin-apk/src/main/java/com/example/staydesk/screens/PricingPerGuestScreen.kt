package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ThumbDownOffAlt
import androidx.compose.material.icons.filled.ThumbUpOffAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.model.Room
import com.example.staydesk.ui.theme.StayDeskGlass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PricingPerGuestScreen(
    rooms: List<Room>,
    onBackClick: () -> Unit
) {
    BackHandler { onBackClick() }
    val context = LocalContext.current

    // Live rooms with fallback defaults so the screen is never blank
    val liveRooms by com.example.staydesk.data.RoomRepository.rooms.collectAsState()
    val effectiveRooms = remember(rooms, liveRooms) {
        val r = if (liveRooms.isNotEmpty()) liveRooms else rooms
        if (r.isNotEmpty()) r else listOf(
            Room(roomNumber = "101", roomType = "Deluxe Room", maxGuests = 3),
            Room(roomNumber = "102", roomType = "Standard Room", maxGuests = 2),
            Room(roomNumber = "103", roomType = "Suite Room", maxGuests = 4)
        )
    }

    val roomTypes = remember(effectiveRooms) {
        effectiveRooms.mapNotNull { room ->
            val cleanNum = room.roomNumber.removePrefix("Room ").trim()
            when {
                com.example.staydesk.data.RoomRepository.isValidRoomNumber(cleanNum) -> "Room $cleanNum"
                room.roomType.isNotBlank() -> room.roomType.trim()
                room.roomNumber.isNotBlank() -> room.roomNumber.trim()
                else -> null
            }
        }.distinct()
    }
    var selectedRoomType by remember(roomTypes) {
        mutableStateOf(roomTypes.firstOrNull() ?: "Room 101")
    }

    LaunchedEffect(roomTypes) {
        if (selectedRoomType.isBlank() || !roomTypes.contains(selectedRoomType)) {
            selectedRoomType = roomTypes.firstOrNull() ?: "Room 101"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        // Room Selection (Responsive Horizontal Chips)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = StayDeskGlass.BarColor,
            shadowElevation = 0.dp
        ) {
            Column(modifier = Modifier.padding(vertical = 10.dp)) {
                Text(
                    text = "SELECT ROOM NUMBER",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF64748B),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(roomTypes) { type ->
                        val isSelected = type == selectedRoomType
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedRoomType = type },
                            label = {
                                Text(
                                    text = type,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White,
                                containerColor = Color(0xFFF1F5F9),
                                labelColor = Color(0xFF334155)
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFFCBD5E1)
                            )
                        )
                    }
                }
            }
        }

        // Main Content Area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) {
            if (selectedRoomType.isNotBlank()) {
                val cleanSelectedNum = selectedRoomType.removePrefix("Room ").trim()
                val currentRoom = effectiveRooms.firstOrNull {
                    it.roomNumber.removePrefix("Room ").trim().equals(cleanSelectedNum, ignoreCase = true) ||
                        it.roomType.trim().equals(selectedRoomType.trim(), ignoreCase = true)
                }
                val maxGuests = currentRoom?.maxGuests?.coerceAtLeast(1) ?: 2
                PricingDetailArea(
                    room = currentRoom,
                    roomType = selectedRoomType,
                    maxGuests = maxGuests,
                    onSave = { updatedPrice, updatedOcc, updatedMode, updatedPct ->
                        val matchingRooms = effectiveRooms.filter {
                            it.roomNumber.removePrefix("Room ").trim().equals(cleanSelectedNum, ignoreCase = true) ||
                                it.roomType.trim().equals(selectedRoomType.trim(), ignoreCase = true) ||
                                it.roomNumber.trim().equals(selectedRoomType.trim(), ignoreCase = true)
                        }
                        val targetRooms = if (matchingRooms.isNotEmpty()) matchingRooms else effectiveRooms

                        if (targetRooms.isNotEmpty()) {
                            targetRooms.forEach { r ->
                                val updated = r.copy(
                                    basePrice = updatedPrice,
                                    baseOccupancy = updatedOcc,
                                    pricingMode = updatedMode,
                                    priceAdjustmentPct = updatedPct
                                )
                                com.example.staydesk.data.RoomRepository.updateRoom(updated)
                            }
                        } else {
                            val newNum = cleanSelectedNum.ifBlank { "101" }
                            com.example.staydesk.data.RoomRepository.addRoom(
                                Room(
                                    roomNumber = newNum,
                                    roomType = "Room $newNum",
                                    basePrice = updatedPrice,
                                    baseOccupancy = updatedOcc,
                                    pricingMode = updatedMode,
                                    priceAdjustmentPct = updatedPct
                                )
                            )
                        }

                        // Save to SharedPreferences synchronously as local backup
                        val prefs = context.getSharedPreferences("StayDeskPricingPrefs", android.content.Context.MODE_PRIVATE)
                        prefs.edit()
                            .putFloat("basePrice_$selectedRoomType", updatedPrice.toFloat())
                            .putInt("baseOcc_$selectedRoomType", updatedOcc)
                            .putString("pricingMode_$selectedRoomType", updatedMode)
                            .putFloat("pricePct_$selectedRoomType", updatedPct.toFloat())
                            .commit()

                        Toast.makeText(context, "Pricing rules saved: ₹ ${updatedPrice.toInt()} Standard Rate!", Toast.LENGTH_SHORT).show()
                    }
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Select a room type to manage pricing", color = Color.Gray)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PricingDetailArea(
    room: Room?,
    roomType: String,
    maxGuests: Int,
    onSave: (basePrice: Double, baseOccupancy: Int, pricingMode: String, priceAdjustmentPct: Double) -> Unit
) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("StayDeskPricingPrefs", android.content.Context.MODE_PRIVATE)
    
    val savedPrice = prefs.getFloat("basePrice_$roomType", -1f)
    val savedOcc = prefs.getInt("baseOcc_$roomType", -1)
    val savedMode = prefs.getString("pricingMode_$roomType", null)
    val savedPct = prefs.getFloat("pricePct_$roomType", -1f)

    val initialPrice = when {
        room != null && room.basePrice >= 0.0 -> room.basePrice.toInt().toString()
        savedPrice >= 0f -> savedPrice.toInt().toString()
        else -> "1500"
    }
    val initialOcc = when {
        room != null && room.baseOccupancy > 0 -> room.baseOccupancy.toString()
        savedOcc > 0 -> savedOcc.toString()
        else -> "1"
    }
    val initialMode = room?.pricingMode?.takeIf { it.isNotBlank() } ?: savedMode ?: "Recommended"
    val initialPct = when {
        room != null && room.priceAdjustmentPct >= 0.0 -> room.priceAdjustmentPct.toInt().toString()
        savedPct >= 0f -> savedPct.toInt().toString()
        else -> "10"
    }

    var baseOccupancy by remember(roomType, room?.baseOccupancy) { mutableStateOf(initialOcc) }
    var basePrice by remember(roomType, room?.basePrice) { mutableStateOf(initialPrice) }
    var pricingMode by remember(roomType, room?.pricingMode) { mutableStateOf(initialMode) }
    var selectedRecPercentage by remember(roomType, room?.priceAdjustmentPct) { mutableStateOf(initialPct) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Feedback row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = roomType,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1E293B)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Helpful?", fontSize = 11.sp, color = Color.Gray)
                IconButton(onClick = {}, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.ThumbUpOffAlt, null, modifier = Modifier.size(16.dp), tint = Color.Gray)
                }
                IconButton(onClick = {}, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.ThumbDownOffAlt, null, modifier = Modifier.size(16.dp), tint = Color.Gray)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = StayDeskGlass.cardColors(),
            shape = RoundedCornerShape(16.dp),
            elevation = StayDeskGlass.cardElevation(),
            border = StayDeskGlass.cardBorder()
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Standard rate", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.Black)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Base occupancy: $baseOccupancy guests • Max occupancy: $maxGuests guests",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                    Icon(Icons.Default.KeyboardArrowUp, null, tint = Color.Gray)
                }

                Spacer(Modifier.height(20.dp))

                Text(
                    "What's the base occupancy you want to use for this rate?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color(0xFF1E293B)
                )
                Text(
                    "Base occupancy is how many guests you want to include for your normal price. The normal price is the baseline for your pricing per guest calculations.",
                    fontSize = 12.sp,
                    color = Color.Gray,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )

                Spacer(Modifier.height(12.dp))

                // Base Occupancy Dropdown & Base Price Set Box (Side-by-side)
                var occExp by remember { mutableStateOf(false) }
                val occupancies = remember(maxGuests) { (1..maxGuests.coerceAtLeast(1)).map { it.toString() } }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Base Occupancy Dropdown Box (Left)
                    Box(modifier = Modifier.weight(1f)) {
                        ExposedDropdownMenuBox(
                            expanded = occExp,
                            onExpandedChange = { occExp = !occExp }
                        ) {
                            OutlinedTextField(
                                value = "$baseOccupancy guests",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Base occupancy", fontWeight = FontWeight.Bold) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(occExp) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = occExp,
                                onDismissRequest = { occExp = false },
                                modifier = Modifier.background(Color.White)
                            ) {
                                occupancies.forEach { occ ->
                                    DropdownMenuItem(
                                        text = { Text("$occ guests", fontWeight = FontWeight.Bold) },
                                        onClick = {
                                            baseOccupancy = occ
                                            occExp = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // 2. Base Price Set Box (Right / Bagal me)
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = basePrice,
                            onValueChange = { input ->
                                if (input.all { char -> char.isDigit() }) {
                                    basePrice = input
                                }
                            },
                            label = { Text("Standard Rate", fontWeight = FontWeight.Bold) },
                            placeholder = { Text("e.g. 2000", fontSize = 13.sp) },
                            prefix = { Text("₹ ", fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary) },
                            singleLine = true,
                            maxLines = 1,
                            textStyle = LocalTextStyle.current.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp,
                                color = Color(0xFF0F172A)
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))

                Text(
                    "Set prices per guest",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color(0xFF1E293B)
                )
                Text(
                    "Adjust your prices based on the number of guests in the group. You can manually set your prices for different occupancies, or automate the calculation by setting a percent increase or decrease.",
                    fontSize = 12.sp,
                    color = Color.Gray,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )

                Spacer(Modifier.height(12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = pricingMode == "Recommended",
                        onClick = { 
                            pricingMode = "Recommended"
                            baseOccupancy = "1"
                        }
                    )
                    Text("Recommended", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    Spacer(Modifier.width(16.dp))
                    RadioButton(
                        selected = pricingMode == "Custom",
                        onClick = { pricingMode = "Custom" }
                    )
                    Text("Custom (Set Manually)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }

                var selectedRecPercentage by remember(roomType) { mutableStateOf("10") }

                if (pricingMode == "Custom") {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFEFF6FF),
                        border = BorderStroke(1.dp, Color(0xFFBFDBFE))
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Custom Mode: Enter custom rate/percentage for each guest count manually below.",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1E40AF)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Table Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF8FAFC), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text("Occupancy", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFF475569))
                    Text("Price adjustment", modifier = Modifier.weight(2f), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFF475569))
                }

                val currentBase = remember(baseOccupancy, pricingMode) {
                    if (pricingMode == "Recommended") 1 else (baseOccupancy.toIntOrNull() ?: 1)
                }
                val stepPct = selectedRecPercentage.toDoubleOrNull() ?: 10.0
                val basePriceNum = basePrice.toDoubleOrNull() ?: 500.0

                // Show rows from Max down to 1
                for (i in maxGuests.coerceAtLeast(1) downTo 1) {
                    key(i) {
                        when {
                            i == currentBase -> {
                                PricingRow(
                                    occupancy = "$i ${if (i > 1) "Guests" else "Guest"}",
                                    label = "Standard Price (Set above)",
                                    defaultValue = "",
                                    calcPriceText = "₹ ${basePriceNum.toInt()} / night",
                                    isSwitchOn = null,
                                    readOnly = true
                                )
                            }
                            i > currentBase -> {
                                val calcPct = if (pricingMode == "Recommended") {
                                    i * 10 // 2 -> 20%, 3 -> 30%, 4 -> 40%, 5 -> 50%
                                } else {
                                    val diff = i - currentBase
                                    (diff * stepPct).toInt()
                                }
                                val calcPrice = (basePriceNum * (1.0 + (calcPct / 100.0))).toInt()

                                PricingRow(
                                    occupancy = "$i ${if (i > 1) "Guests" else "Guest"}",
                                    label = if (pricingMode == "Recommended") "Normal price increased (+ $calcPct%)" else "Custom adjustment for $i guests",
                                    defaultValue = if (pricingMode == "Recommended") "+$calcPct" else "",
                                    calcPriceText = "₹ $calcPrice / night",
                                    isSwitchOn = true,
                                    readOnly = (pricingMode == "Recommended")
                                )
                            }
                            else -> {
                                val calcPct = if (pricingMode == "Recommended") {
                                    0 // Should not happen since currentBase = 1
                                } else {
                                    val diff = currentBase - i
                                    (diff * stepPct).toInt()
                                }
                                val calcPrice = (basePriceNum * (1.0 - (calcPct / 100.0))).toInt().coerceAtLeast(0)

                                PricingRow(
                                    occupancy = "$i ${if (i > 1) "Guests" else "Guest"}",
                                    label = if (pricingMode == "Recommended") "Normal price reduced (- $calcPct%)" else "Custom adjustment for $i guest",
                                    defaultValue = if (pricingMode == "Recommended") "-$calcPct" else "",
                                    calcPriceText = "₹ $calcPrice / night",
                                    isSwitchOn = true,
                                    readOnly = (pricingMode == "Recommended")
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))

                Button(
                    onClick = {
                        val priceVal = basePrice.toDoubleOrNull() ?: 500.0
                        val occVal = baseOccupancy.toIntOrNull() ?: 1
                        val pctVal = selectedRecPercentage.toDoubleOrNull() ?: 10.0
                        onSave(priceVal, occVal, pricingMode, pctVal)
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text("Save changes", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }

        Spacer(Modifier.height(30.dp))
    }
}

@Composable
fun PricingRow(
    occupancy: String,
    label: String,
    defaultValue: String,
    calcPriceText: String = "",
    isSwitchOn: Boolean?,
    readOnly: Boolean = false
) {
    var value by remember(defaultValue) { mutableStateOf(defaultValue) }
    var isOn by remember(isSwitchOn) { mutableStateOf(isSwitchOn ?: true) }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (isOn) Color(0xFFF8FAFC) else Color(0xFFF1F5F9),
        border = BorderStroke(1.dp, if (isOn) Color(0xFFE2E8F0) else Color(0xFFCBD5E1))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Header Row: Occupancy + Calculated Rate Badge + Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = occupancy,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF0F172A)
                    )
                    if (calcPriceText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFE8F5E9),
                            border = BorderStroke(1.dp, Color(0xFFBBF7D0))
                        ) {
                            Text(
                                text = calcPriceText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF16A34A),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (isSwitchOn != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (isOn) "ON" else "OFF",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isOn) MaterialTheme.colorScheme.primary else Color.Gray
                        )
                        Switch(
                            checked = isOn,
                            onCheckedChange = { isOn = it },
                            modifier = Modifier.scale(0.8f)
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.4f))

            // Sub-row: Adjustment Label + Percentage Box
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF334155),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )

                if (defaultValue.isNotEmpty() || !readOnly) {
                    if (readOnly) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFF1F5F9),
                            border = BorderStroke(1.dp, Color(0xFFCBD5E1))
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (value.endsWith("%")) value else "$value%",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFF0F172A)
                                )
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = value,
                            onValueChange = { value = it },
                            singleLine = true,
                            maxLines = 1,
                            textStyle = LocalTextStyle.current.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp,
                                color = Color(0xFF0F172A)
                            ),
                            suffix = { Text("%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Gray) },
                            modifier = Modifier.width(95.dp).height(52.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White
                            )
                        )
                    }
                }
            }
        }
    }
}

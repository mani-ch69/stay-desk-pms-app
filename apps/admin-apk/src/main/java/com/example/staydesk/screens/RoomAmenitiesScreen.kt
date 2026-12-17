package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.AmenityConfig
import com.example.staydesk.data.PropertyConfigRepository
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.ui.theme.StayDeskGlass

@Composable
fun RoomAmenitiesScreen() {
    val context = LocalContext.current
    val rooms by RoomRepository.rooms.collectAsState()
    val config by PropertyConfigRepository.config.collectAsState()
    val roomNumbers = remember(rooms) { RoomRepository.extractRoomNumberLabels(rooms) }

    val topAmenities = remember {
        listOf(
            "Air conditioning", "Balcony", "View", "Flat-screen TV",
            "Terrace", "Electric kettle", "Toilet paper", "Towels", "Linens"
        )
    }

    val selections = remember { mutableStateMapOf<String, AmenityState>() }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(config.amenities) {
        topAmenities.forEach { amenity ->
            val saved = config.amenities[amenity]
            selections[amenity] = if (saved != null) {
                AmenityState(
                    selection = saved.selection.ifBlank { "None" },
                    selectedRoomTypes = saved.selectedRoomTypes.toSet()
                )
            } else {
                selections[amenity] ?: AmenityState(selection = "None")
            }
        }
    }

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
                    text = "Top Amenities",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E293B)
                )
                Text(
                    text = "Let guests know which amenities are available across your rooms.",
                    fontSize = 13.sp,
                    color = Color.Gray,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
            }

            items(topAmenities) { amenity ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = StayDeskGlass.cardColors(),
                    elevation = StayDeskGlass.cardElevation(),
                    border = StayDeskGlass.cardBorder()
                ) {
                    Box(modifier = Modifier.padding(14.dp)) {
                        AmenityItem(
                            label = amenity,
                            state = selections[amenity] ?: AmenityState(selection = "None"),
                            roomNumbers = roomNumbers,
                            onStateChange = { newState -> selections[amenity] = newState }
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = {
                        isSaving = true
                        val payload = selections.mapValues { (_, st) ->
                            AmenityConfig(
                                selection = st.selection,
                                selectedRoomTypes = if (st.selection == "Some") {
                                    st.selectedRoomTypes.filter { it in roomNumbers }.toList()
                                } else {
                                    emptyList()
                                }
                            )
                        }
                        PropertyConfigRepository.saveAmenities(payload) { success ->
                            isSaving = false
                            Toast.makeText(
                                context,
                                if (success) "Amenities saved successfully" else "Failed to save amenities",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1976D2))
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text("Save Amenities", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

data class AmenityState(
    val selection: String, // "All", "Some", "None"
    val selectedRoomTypes: Set<String> = emptySet()
)

@Composable
fun AmenityItem(
    label: String,
    state: AmenityState,
    roomNumbers: List<String>,
    onStateChange: (AmenityState) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )

            Row(
                modifier = Modifier
                    .border(1.dp, Color(0xFF1976D2), RoundedCornerShape(4.dp))
                    .height(36.dp)
            ) {
                listOf("All", "Some", "None").forEachIndexed { index, option ->
                    val isSelected = state.selection == option
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(72.dp)
                            .background(
                                if (isSelected) Color(0xFF1976D2) else Color.Transparent,
                                when (index) {
                                    0 -> RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp)
                                    2 -> RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)
                                    else -> RoundedCornerShape(0.dp)
                                }
                            )
                            .clickable { onStateChange(state.copy(selection = option)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = option,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) Color.White else Color(0xFF1976D2)
                        )
                    }
                    if (index < 2) {
                        VerticalDivider(color = Color(0xFF1976D2), thickness = 1.dp)
                    }
                }
            }
        }

        if (state.selection == "Some") {
            Column(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = if (roomNumbers.isEmpty()) "No room numbers added yet." else "Select the room numbers where this amenity is available.",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                roomNumbers.forEach { roomLabel ->
                    val isChecked = state.selectedRoomTypes.contains(roomLabel)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val newList = if (isChecked) state.selectedRoomTypes - roomLabel
                                else state.selectedRoomTypes + roomLabel
                                onStateChange(state.copy(selectedRoomTypes = newList))
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFF1976D2))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = roomLabel, fontSize = 13.sp, color = Color.DarkGray)
                    }
                }
            }
        }
    }
}

package com.example.staydesk.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.staydesk.data.HotelSession
import com.example.staydesk.data.StaffRepository
import com.example.staydesk.data.model.Staff

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffSectionScreen(onBackClick: () -> Unit = {}) {
    val context = LocalContext.current
    val staffList by StaffRepository.staffList.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var selectedStaffForEdit by remember { mutableStateOf<Staff?>(null) }
    var staffToDelete by remember { mutableStateOf<Staff?>(null) }

    val filteredStaff = remember(staffList, searchQuery) {
        staffList.filter { staff ->
            searchQuery.isBlank() ||
                    staff.name.contains(searchQuery, ignoreCase = true) ||
                    staff.phone.contains(searchQuery, ignoreCase = true) ||
                    staff.role.contains(searchQuery, ignoreCase = true) ||
                    staff.code.contains(searchQuery, ignoreCase = true)
        }
    }

    Scaffold(
        containerColor = Color.Transparent
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
        ) {
            // HEADER SECTION
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(com.example.staydesk.ui.theme.StayDeskGlass.HeaderColor)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Staff Management",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = "Manage staff profiles, roles, 4-digit PINs & access",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }

                    Button(
                        onClick = { showAddDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add Staff", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Staff", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                // SEARCH BAR
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search by name, role, phone or PIN...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.Gray) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color(0xFFF1F5F9),
                        focusedContainerColor = Color.White
                    )
                )
            }

            HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 1.dp)

            // STAFF LIST
            if (filteredStaff.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Badge,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = Color.LightGray
                        )
                        Text(
                            text = "No staff members found",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color.Gray
                        )
                        Text(
                            text = "Click '+ Add Staff' above to register new hotel staff members and assign login PINs.",
                            fontSize = 12.sp,
                            color = Color.Gray,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(filteredStaff, key = { it.id }) { staff ->
                        StaffMemberCard(
                            staff = staff,
                            onEdit = { selectedStaffForEdit = staff },
                            onDelete = { staffToDelete = staff },
                            onToggleStatus = { isChecked ->
                                StaffRepository.updateStaff(staff.copy(isAvailable = isChecked))
                            }
                        )
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }

        // DIALOGS
        if (showAddDialog) {
            AddEditStaffDialog(
                initialStaff = null,
                onDismiss = { showAddDialog = false },
                onConfirm = { newStaff ->
                    StaffRepository.addStaff(newStaff)
                    Toast.makeText(context, "Staff added successfully", Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (selectedStaffForEdit != null) {
            AddEditStaffDialog(
                initialStaff = selectedStaffForEdit,
                onDismiss = { selectedStaffForEdit = null },
                onConfirm = { updatedStaff ->
                    StaffRepository.updateStaff(updatedStaff)
                    Toast.makeText(context, "Staff details updated", Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (staffToDelete != null) {
            AlertDialog(
                onDismissRequest = { staffToDelete = null },
                title = { Text("Delete Staff Member") },
                text = { Text("Are you sure you want to delete ${staffToDelete!!.name}?") },
                confirmButton = {
                    Button(
                        onClick = {
                            StaffRepository.deleteStaff(staffToDelete!!.id)
                            staffToDelete = null
                            Toast.makeText(context, "Staff deleted", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                    ) {
                        Text("DELETE")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { staffToDelete = null }) { Text("CANCEL") }
                }
            )
        }
    }
}

@Composable
fun StaffMemberCard(
    staff: Staff,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleStatus: (Boolean) -> Unit
) {
    val roleColor = when (staff.role.uppercase()) {
        "MANAGER" -> Color(0xFF7C3AED)
        "RECEPTIONIST" -> Color(0xFF0066FF)
        "WAITER" -> Color(0xFF16A34A)
        "HOUSEKEEPING" -> Color(0xFFD97706)
        else -> Color(0xFF475569)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = com.example.staydesk.ui.theme.StayDeskGlass.cardColors(),
        elevation = com.example.staydesk.ui.theme.StayDeskGlass.cardElevation(),
        border = com.example.staydesk.ui.theme.StayDeskGlass.cardBorder()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = roleColor.copy(alpha = 0.15f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Badge,
                                contentDescription = null,
                                tint = roleColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = staff.name.ifBlank { "Staff Member" },
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            color = Color(0xFF0F172A)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = roleColor.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = staff.role.ifBlank { "STAFF" }.uppercase(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = roleColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }

                            if (staff.code.isNotBlank()) {
                                Text(
                                    text = "PIN: ${staff.code}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.DarkGray
                                )
                            }
                        }
                    }
                }

                Switch(
                    checked = staff.isAvailable,
                    onCheckedChange = onToggleStatus,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF16A34A),
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color.LightGray
                    )
                )
            }

            if (staff.phone.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Phone, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(14.dp))
                    Text(text = staff.phone, fontSize = 12.sp, color = Color(0xFF475569))
                }
            }

            HorizontalDivider(color = Color(0xFFF1F5F9), thickness = 1.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit Details", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                IconButton(
                    onClick = onDelete,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.Red)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Staff", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditStaffDialog(
    initialStaff: Staff?,
    onDismiss: () -> Unit,
    onConfirm: (Staff) -> Unit
) {
    val roleOptions = listOf("Manager", "Receptionist", "Waiter / Dining", "Housekeeping", "Security / Maintenance")

    var name by remember(initialStaff) { mutableStateOf(initialStaff?.name ?: "") }
    var phone by remember(initialStaff) { mutableStateOf(initialStaff?.phone ?: "") }
    var role by remember(initialStaff) { mutableStateOf(initialStaff?.role ?: "Waiter / Dining") }
    var code by remember(initialStaff) { mutableStateOf(initialStaff?.code ?: (1000..9999).random().toString()) }

    var roleExpanded by remember { mutableStateOf(false) }
    val activeHotelId by HotelSession.hotelId.collectAsState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initialStaff == null) "Add New Staff" else "Edit Staff Details",
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        color = Color(0xFF0F172A)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 1.dp)

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Staff Full Name") },
                    leadingIcon = { Icon(Icons.Default.Person, null, tint = Color(0xFF0066FF)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Mobile Number") },
                    leadingIcon = { Icon(Icons.Default.Phone, null, tint = Color(0xFF16A34A)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                // Role Selector
                Column {
                    Text("Select Role", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.DarkGray)
                    ExposedDropdownMenuBox(
                        expanded = roleExpanded,
                        onExpandedChange = { roleExpanded = !roleExpanded }
                    ) {
                        OutlinedTextField(
                            value = role,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = roleExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = roleExpanded,
                            onDismissRequest = { roleExpanded = false }
                        ) {
                            roleOptions.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        role = option
                                        roleExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // 4-Digit PIN
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { if (it.length <= 6) code = it },
                        label = { Text("4-Digit Login PIN") },
                        leadingIcon = { Icon(Icons.Default.Lock, null, tint = Color(0xFFD97706)) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )

                    OutlinedButton(
                        onClick = { code = (1000..9999).random().toString() },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Auto PIN", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        if (trimmedName.isNotBlank()) {
                            val base = initialStaff ?: Staff()
                            onConfirm(base.copy(
                                name = trimmedName,
                                phone = phone.trim(),
                                role = role,
                                code = code.trim(),
                                hotelId = activeHotelId ?: "Ganga_Homes_001"
                            ))
                            onDismiss()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                ) {
                    Text("Save Staff Member", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                }
            }
        }
    }
}

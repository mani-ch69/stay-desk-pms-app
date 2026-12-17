package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import com.example.staydesk.data.CancellationPolicyItem
import com.example.staydesk.data.PropertyConfigRepository
import com.example.staydesk.ui.theme.StayDeskGlass

@Composable
fun ReservationPoliciesScreen() {
    val context = LocalContext.current
    val config by PropertyConfigRepository.config.collectAsState()
    val policies = config.cancellationPolicies

    var editingPolicy by remember { mutableStateOf<CancellationPolicyItem?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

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
                    text = "Reservation policies",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E293B)
                )
                Text(
                    text = "Manage your cancellation and prepayment policies.",
                    fontSize = 12.sp,
                    color = Color.Gray,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            item {
                Text(
                    text = "Cancellation & Prepayment Policies",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E293B),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            items(policies, key = { it.id }) { policy ->
                PolicyDetailCard(
                    policy = policy,
                    onEdit = { editingPolicy = policy },
                    onDelete = {
                        val updated = policies.filterNot { it.id == policy.id }
                        PropertyConfigRepository.saveCancellationPolicies(updated) { ok ->
                            Toast.makeText(context, if (ok) "Policy deleted" else "Delete failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = StayDeskGlass.cardColors(),
                    elevation = StayDeskGlass.cardElevation(),
                    shape = RoundedCornerShape(14.dp),
                    border = StayDeskGlass.cardBorder()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Button(
                            onClick = { showCreateDialog = true },
                            shape = RoundedCornerShape(4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1976D2)),
                            modifier = Modifier.fillMaxWidth().height(40.dp)
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Create new cancellation policy", fontSize = 13.sp)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    val dialogTarget = editingPolicy
    if (showCreateDialog || dialogTarget != null) {
        var title by remember(dialogTarget) { mutableStateOf(dialogTarget?.title ?: "") }
        var daysStr by remember(dialogTarget) { mutableStateOf((dialogTarget?.freeCancelDays ?: 3).toString()) }
        var prepayment by remember(dialogTarget) { mutableStateOf(dialogTarget?.prepaymentRequired ?: false) }
        var nonRefundable by remember(dialogTarget) { mutableStateOf(dialogTarget?.isNonRefundable ?: false) }
        var desc by remember(dialogTarget) { mutableStateOf(dialogTarget?.description ?: "") }

        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                editingPolicy = null
            },
            title = { Text(if (dialogTarget == null) "New Cancellation Policy" else "Edit Policy", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Policy Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = daysStr,
                        onValueChange = { if (it.all { c -> c.isDigit() }) daysStr = it },
                        label = { Text("Free Cancel Before (days)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Policy Terms") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Prepayment required", modifier = Modifier.weight(1f))
                        Switch(checked = prepayment, onCheckedChange = { prepayment = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Non-refundable", modifier = Modifier.weight(1f))
                        Switch(checked = nonRefundable, onCheckedChange = { nonRefundable = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (title.isNotBlank()) {
                        val item = (dialogTarget ?: CancellationPolicyItem()).copy(
                            title = title.trim(),
                            freeCancelDays = daysStr.toIntOrNull() ?: 0,
                            prepaymentRequired = prepayment,
                            isNonRefundable = nonRefundable,
                            description = desc.trim().ifBlank {
                                if (nonRefundable) "Total reservation price is charged on cancellation."
                                else "Free cancellation up to ${daysStr.toIntOrNull() ?: 0} days before arrival."
                            }
                        )
                        val updated = if (dialogTarget == null) {
                            policies + item
                        } else {
                            policies.map { if (it.id == item.id) item else it }
                        }
                        PropertyConfigRepository.saveCancellationPolicies(updated) { ok ->
                            Toast.makeText(context, if (ok) "Policy saved" else "Save failed", Toast.LENGTH_SHORT).show()
                        }
                        showCreateDialog = false
                        editingPolicy = null
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    editingPolicy = null
                }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun PolicyDetailCard(
    policy: CancellationPolicyItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        shape = RoundedCornerShape(14.dp),
        border = StayDeskGlass.cardBorder()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = policy.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(bottom = 6.dp)) {
                Text("•", modifier = Modifier.padding(end = 8.dp), color = Color.Gray)
                Text(text = policy.description, fontSize = 12.sp, color = Color.DarkGray, lineHeight = 16.sp)
            }
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(bottom = 12.dp)) {
                Text("•", modifier = Modifier.padding(end = 8.dp), color = Color.Gray)
                Text(
                    text = if (policy.prepaymentRequired) "Prepayment required." else "No prepayment is needed.",
                    fontSize = 12.sp,
                    color = Color.DarkGray
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onEdit,
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1976D2)),
                    modifier = Modifier.height(32.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)
                ) {
                    Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDelete,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, Color(0xFFC62828)),
                    modifier = Modifier.height(32.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)
                ) {
                    Text("Delete", fontSize = 12.sp, color = Color(0xFFC62828), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

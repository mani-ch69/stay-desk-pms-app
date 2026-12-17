package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.data.BusinessDetailsRepository
import com.example.staydesk.data.MessageTemplateItem
import com.example.staydesk.data.MessagingConfig
import com.example.staydesk.data.PropertyConfigRepository
import com.example.staydesk.ui.theme.StayDeskGlass

@Composable
fun MessagingPreferencesScreen(onBackClick: (() -> Unit)? = null) {
    val context = LocalContext.current
    val config by PropertyConfigRepository.config.collectAsState()
    val details by BusinessDetailsRepository.details.collectAsState()
    val messaging = config.messaging

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("General settings", "Message templates", "Automatic replies", "Template scheduler", "Security settings")

    fun saveMessaging(updated: MessagingConfig, toastMsg: String? = null) {
        PropertyConfigRepository.saveMessagingConfig(updated) { ok ->
            if (toastMsg != null) {
                Toast.makeText(context, if (ok) toastMsg else "Save failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.background(StayDeskGlass.BarColor).padding(top = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = if (onBackClick != null) 4.dp else 16.dp)
            ) {
                if (onBackClick != null) {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color(0xFF1E293B)
                        )
                    }
                }
                Text(
                    "Messaging Preferences",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E293B)
                )
            }
            Text(
                "Make changes to your guest templates, replies, and notifications from here",
                fontSize = 12.sp,
                color = Color.Gray,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
            )

            ScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = Color.Transparent,
                contentColor = Color(0xFF1976D2),
                edgePadding = 16.dp,
                divider = {},
                indicator = { tabPositions ->
                    TabRowDefaults.Indicator(
                        Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                        color = Color(0xFF1976D2)
                    )
                }
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        text = { Text(title, fontSize = 12.sp, fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Medium) }
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when (selectedTabIndex) {
                0 -> GeneralSettingsTab(messaging) { saveMessaging(it, "Notification preferences saved") }
                1 -> MessageTemplatesTab(messaging) { saveMessaging(it, "Templates updated") }
                2 -> AutomaticRepliesTab(messaging) { saveMessaging(it, "Auto-reply preferences updated") }
                3 -> TemplateSchedulerTab(messaging) { saveMessaging(it, "Scheduler updated") }
                4 -> SecuritySettingsTab(messaging, details.email) { saveMessaging(it, "Messaging security saved") }
            }
        }
    }
}

@Composable
fun GeneralSettingsTab(messaging: MessagingConfig, onSave: (MessagingConfig) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = StayDeskGlass.cardColors(),
                elevation = StayDeskGlass.cardElevation(),
                border = StayDeskGlass.cardBorder(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Notifications", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Control the new message notifications sent to your reservations email address.", fontSize = 12.sp, color = Color.Gray)

                    Spacer(Modifier.height(24.dp))

                    NotificationSwitchRow("Email me when:", "A guest sends a message", messaging.emailOnMessage) {
                        onSave(messaging.copy(emailOnMessage = it))
                    }
                    NotificationSwitchRow("", "A guest request gets an automatic reply", messaging.emailOnAutoReply) {
                        onSave(messaging.copy(emailOnAutoReply = it))
                    }

                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))
                    Spacer(Modifier.height(16.dp))

                    NotificationSwitchRow(
                        "Daily reminder email",
                        "Stay on top of guest messages with a morning summary.",
                        messaging.dailyReminderEmail
                    ) {
                        onSave(messaging.copy(dailyReminderEmail = it))
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationSwitchRow(
    label: String,
    subLabel: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Column(modifier = Modifier.weight(1f)) {
            if (label.isNotEmpty()) Text(label, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(subLabel, fontSize = 12.sp, color = if (label.isEmpty()) Color.Black else Color.Gray)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFF1976D2))
            )
            Text(if (checked) "On" else "Off", fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
fun MessageTemplatesTab(messaging: MessagingConfig, onSave: (MessagingConfig) -> Unit) {
    var showCreateDialog by remember { mutableStateOf(false) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Templates", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Create, update, and manage guest message templates", fontSize = 12.sp, color = Color.Gray)
                }
                Button(onClick = { showCreateDialog = true }, shape = RoundedCornerShape(4.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1976D2))) {
                    Text("Create template", fontSize = 12.sp)
                }
            }
        }
        if (messaging.templates.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = StayDeskGlass.cardColors(),
                    elevation = StayDeskGlass.cardElevation(),
                    border = StayDeskGlass.cardBorder(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("No message templates created yet.", modifier = Modifier.padding(20.dp), color = Color.Gray, fontSize = 13.sp)
                }
            }
        } else {
            items(messaging.templates, key = { it.id }) { tpl ->
                TemplateCard(
                    template = tpl,
                    onDelete = {
                        onSave(messaging.copy(templates = messaging.templates.filterNot { it.id == tpl.id }))
                    },
                    onToggleSchedule = {
                        onSave(messaging.copy(templates = messaging.templates.map {
                            if (it.id == tpl.id) it.copy(isScheduled = !it.isScheduled) else it
                        }))
                    }
                )
            }
        }
    }

    if (showCreateDialog) {
        var category by remember { mutableStateOf("Reservation") }
        var title by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Message Template", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Template Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Message Content") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (title.isNotBlank() && content.isNotBlank()) {
                        val item = MessageTemplateItem(
                            category = category.trim().ifBlank { "Reservation" },
                            title = title.trim(),
                            content = content.trim()
                        )
                        onSave(messaging.copy(templates = messaging.templates + item))
                        showCreateDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun TemplateCard(
    template: MessageTemplateItem,
    onDelete: () -> Unit,
    onToggleSchedule: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        border = StayDeskGlass.cardBorder(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().background(StayDeskGlass.HeaderColor).padding(12.dp)) {
                Text(template.category, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Column(modifier = Modifier.padding(16.dp)) {
                Text(template.title, color = Color(0xFF1976D2), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Text(template.content, fontSize = 12.sp, color = Color.DarkGray)
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onDelete() }) {
                        Icon(Icons.Default.Delete, null, tint = Color(0xFFDC2626), modifier = Modifier.size(14.dp))
                        Text(" Delete", fontSize = 11.sp, color = Color(0xFFDC2626))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onToggleSchedule() }) {
                        Icon(Icons.Default.Schedule, null, tint = Color(0xFF1976D2), modifier = Modifier.size(14.dp))
                        Text(
                            if (template.isScheduled) " Scheduled (${template.triggerEvent})" else " Add to schedule",
                            fontSize = 11.sp,
                            color = Color(0xFF1976D2)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AutomaticRepliesTab(messaging: MessagingConfig, onSave: (MessagingConfig) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = StayDeskGlass.cardColors(),
                elevation = StayDeskGlass.cardElevation(),
                border = StayDeskGlass.cardBorder(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Automatic Replies", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Toggle automatic replies for common guest requests.", fontSize = 12.sp, color = Color.Gray)
                    Spacer(Modifier.height(16.dp))

                    messaging.autoReplies.forEach { (topic, enabled) ->
                        AutoReplyRow(topic, enabled) { newVal ->
                            val updatedMap = messaging.autoReplies.toMutableMap()
                            updatedMap[topic] = newVal
                            onSave(messaging.copy(autoReplies = updatedMap))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AutoReplyRow(topic: String, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (enabled) Icons.Default.Check else Icons.Default.Close, null, tint = if (enabled) Color(0xFF10B981) else Color(0xFFEF4444), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(topic, modifier = Modifier.weight(1f), fontSize = 13.sp)
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
    HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))
}

@Composable
fun TemplateSchedulerTab(messaging: MessagingConfig, onSave: (MessagingConfig) -> Unit) {
    val scheduled = messaging.templates.filter { it.isScheduled }
    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = StayDeskGlass.cardColors(),
                elevation = StayDeskGlass.cardElevation(),
                border = StayDeskGlass.cardBorder(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Template Scheduler", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Templates below are automatically triggered for guests.", fontSize = 12.sp, color = Color.Gray)
                }
            }
        }
        if (scheduled.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = StayDeskGlass.cardColors(),
                    elevation = StayDeskGlass.cardElevation(),
                    border = StayDeskGlass.cardBorder(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("No scheduled templates yet. Enable scheduling from the Templates tab.", modifier = Modifier.padding(20.dp), color = Color.Gray, fontSize = 13.sp)
                }
            }
        } else {
            items(scheduled, key = { it.id }) { tpl ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = StayDeskGlass.cardColors(),
                    elevation = StayDeskGlass.cardElevation(),
                    border = StayDeskGlass.cardBorder(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(tpl.triggerEvent, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF1976D2))
                        Text(tpl.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(tpl.content, fontSize = 12.sp, color = Color.Gray)
                        Spacer(Modifier.height(12.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                onSave(messaging.copy(templates = messaging.templates.map {
                                    if (it.id == tpl.id) it.copy(isScheduled = false) else it
                                }))
                            }
                        ) {
                            Icon(Icons.Default.RemoveCircle, null, tint = Color(0xFFDC2626), modifier = Modifier.size(16.dp))
                            Text(" Remove from scheduler", fontSize = 12.sp, color = Color(0xFFDC2626))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SecuritySettingsTab(
    messaging: MessagingConfig,
    fallbackEmail: String,
    onSave: (MessagingConfig) -> Unit
) {
    var emailInput by remember(messaging.approvedEmail, fallbackEmail) {
        mutableStateOf(messaging.approvedEmail.ifBlank { fallbackEmail })
    }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Text("Security settings", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("Specify which email address can send messages to guests.", fontSize = 12.sp, color = Color.Gray)
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = StayDeskGlass.cardColors(),
                elevation = StayDeskGlass.cardElevation(),
                border = StayDeskGlass.cardBorder(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Approved Sender Email", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        label = { Text("Email") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(4.dp),
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { onSave(messaging.copy(approvedEmail = emailInput.trim())) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1976D2)),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text("Save Approved Email", fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(20.dp))
                    HorizontalDivider(thickness = 0.5.dp)
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Block all email communication", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Prevent any email address from sending messages to guests.", fontSize = 12.sp, color = Color.Gray)
                        }
                        Switch(
                            checked = messaging.blockAllEmails,
                            onCheckedChange = { onSave(messaging.copy(blockAllEmails = it)) }
                        )
                    }
                }
            }
        }
    }
}

package com.example.staydesk.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.ui.theme.StayDeskGlass

@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    onGeneralSettingsClick: () -> Unit,
    onSecuritySettingsClick: () -> Unit,
    onInboxClick: () -> Unit = {}
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = StayDeskGlass.cardColors(),
                elevation = StayDeskGlass.cardElevation(),
                border = StayDeskGlass.cardBorder()
            ) {
                Column {
                    SettingsMenuItem(
                        title = "General Setting",
                        subtitle = "App Sync, Profile and Business details",
                        icon = Icons.Default.Settings,
                        onClick = onGeneralSettingsClick
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.4f))
                    SettingsMenuItem(
                        title = "App Security",
                        subtitle = "App Lock, PIN, and Biometric security",
                        icon = Icons.Default.Security,
                        onClick = onSecuritySettingsClick
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsMenuItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    tint: Color? = null
) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), color = Color.Transparent) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint ?: MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = tint ?: Color.Black
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = if (tint != null) tint.copy(alpha = 0.7f) else Color.Gray
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = Color.LightGray,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun SettingsCardItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    SettingsMenuItem(title = title, subtitle = subtitle, icon = icon, onClick = onClick)
}

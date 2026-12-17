package com.example.staydesk.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.staydesk.ui.theme.StayDeskGlass
import com.example.staydesk.utils.SecurityManager

@Composable
fun GeneralSettingsScreen(
    onBackClick: () -> Unit,
    onEditProfileClick: () -> Unit,
    onBusinessDetailsClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val securityManager = remember { SecurityManager(context) }
    var autoPrintEnabled by remember { mutableStateOf(securityManager.isAutoPrintPreviewEnabled()) }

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
                        title = "Edit Profile",
                        subtitle = "Change hotel name, admin name, etc.",
                        icon = Icons.Default.Person,
                        onClick = onEditProfileClick
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.4f))
                    SettingsMenuItem(
                        title = "Business Details",
                        subtitle = "Hotel name, address, GST, contact info",
                        icon = Icons.Default.Business,
                        onClick = onBusinessDetailsClick
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.4f))
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column {
                                Text(
                                    text = "Auto-Show Bill Print Preview",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color.Black
                                )
                                Text(
                                    text = "Automatically open bill print preview after saving a booking",
                                    fontSize = 12.sp,
                                    color = Color.Gray
                                )
                            }
                        }
                        Switch(
                            checked = autoPrintEnabled,
                            onCheckedChange = { checked ->
                                autoPrintEnabled = checked
                                securityManager.setAutoPrintPreviewEnabled(checked)
                            }
                        )
                    }
                }
            }
        }
    }
}

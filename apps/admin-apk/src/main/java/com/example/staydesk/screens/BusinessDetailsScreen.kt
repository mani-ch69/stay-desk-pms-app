package com.example.staydesk.ui.settings

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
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
import com.example.staydesk.data.BusinessDetailsRepository
import com.example.staydesk.ui.setup.SetupDropdownField
import com.example.staydesk.ui.setup.SetupFormSection
import com.example.staydesk.ui.setup.SetupTextField
import com.example.staydesk.ui.theme.StayDeskGlass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusinessDetailsScreen(
    onBackClick: () -> Unit
) {
    BackHandler { onBackClick() }
    val context = LocalContext.current
    val details by BusinessDetailsRepository.details.collectAsState()

    var hotelName by remember(details) { mutableStateOf(details.hotelName) }
    var hotelType by remember(details) { mutableStateOf(details.hotelType.ifBlank { "Hotel" }) }
    var starCategory by remember(details) { mutableStateOf(details.starCategory.ifBlank { "3 Star" }) }
    var address by remember(details) { mutableStateOf(details.address) }
    var city by remember(details) { mutableStateOf(details.city) }
    var state by remember(details) { mutableStateOf(details.state.ifBlank { "UP" }) }
    var pinCode by remember(details) { mutableStateOf(details.pinCode) }

    var phone by remember(details) { mutableStateOf(details.phone) }
    var email by remember(details) { mutableStateOf(details.email) }
    var whatsapp by remember(details) { mutableStateOf(details.whatsappNumber) }
    var website by remember(details) { mutableStateOf(details.website) }
    var gstNumber by remember(details) { mutableStateOf(details.gstNumber) }

    val stateOptions = listOf("Delhi", "UP", "Mumbai", "Maharashtra", "Karnataka", "Rajasthan", "Goa", "Gujarat", "Varanasi", "Other")

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Business Details", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Hotel setup & business information", fontSize = 12.sp, color = Color.Gray)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.Black)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StayDeskGlass.BarColor)
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StayDeskGlass.BarColor,
                shadowElevation = 0.dp
            ) {
                Box(modifier = Modifier.padding(16.dp)) {
                    Button(
                        onClick = {
                            if (hotelName.trim().isBlank()) {
                                Toast.makeText(context, "Please enter Hotel Name", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            BusinessDetailsRepository.updateDetails(
                                details.copy(
                                    hotelName = hotelName.trim(),
                                    hotelType = hotelType,
                                    starCategory = starCategory,
                                    address = address.trim(),
                                    city = city.trim(),
                                    state = state,
                                    pinCode = pinCode.trim(),
                                    phone = phone.trim(),
                                    email = email.trim(),
                                    whatsappNumber = whatsapp.trim(),
                                    website = website.trim(),
                                    gstNumber = gstNumber.trim(),
                                    isSetupComplete = true
                                )
                            ) {
                                Toast.makeText(context, "Business Details saved successfully", Toast.LENGTH_SHORT).show()
                                onBackClick()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Business Details", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // BASIC INFORMATION SECTION (Same as Hotel Setup Step 1)
            item {
                SetupFormSection(
                    title = "Basic Information",
                    subtitle = "Tell us about your hotel",
                    icon = Icons.Default.Business,
                    iconBg = Color(0xFFE3F2FD),
                    iconTint = Color(0xFF1976D2)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SetupTextField(
                            value = hotelName,
                            onValueChange = { hotelName = it },
                            label = "Hotel Name",
                            placeholder = "Enter hotel name",
                            icon = Icons.Default.Domain
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(modifier = Modifier.weight(1f)) {
                                SetupDropdownField(
                                    label = "Hotel Type",
                                    options = listOf("Hotel", "Resort", "Guest House", "Villa", "Homestay", "Lodge", "B&B"),
                                    selected = hotelType,
                                    onSelect = { hotelType = it }
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                SetupDropdownField(
                                    label = "Star Category",
                                    options = listOf("1 Star", "2 Star", "3 Star", "4 Star", "5 Star", "Standard"),
                                    selected = starCategory,
                                    onSelect = { starCategory = it }
                                )
                            }
                        }

                        SetupTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = "Address",
                            placeholder = "Enter full address",
                            icon = Icons.Default.LocationOn
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(modifier = Modifier.weight(1f)) {
                                SetupTextField(
                                    value = city,
                                    onValueChange = { city = it },
                                    label = "City",
                                    placeholder = "Enter city",
                                    icon = Icons.Default.Domain
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                SetupDropdownField(
                                    label = "State",
                                    options = stateOptions,
                                    selected = state,
                                    onSelect = { state = it }
                                )
                            }
                            Box(modifier = Modifier.weight(0.8f)) {
                                SetupTextField(
                                    value = pinCode,
                                    onValueChange = { pinCode = it },
                                    label = "PIN Code",
                                    placeholder = "Enter PIN",
                                    icon = Icons.Default.Numbers,
                                    keyboardType = KeyboardType.Number
                                )
                            }
                        }
                    }
                }
            }

            // CONTACT & TAX INFORMATION SECTION (Same as Hotel Setup Step 1 + GSTIN for bills)
            item {
                SetupFormSection(
                    title = "Contact & Tax Information",
                    subtitle = "How can guests reach you & billing details?",
                    icon = Icons.Default.ContactPhone,
                    iconBg = Color(0xFFE8F5E9),
                    iconTint = Color(0xFF2E7D32)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SetupTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = "Phone Number",
                            placeholder = "Enter phone number",
                            icon = Icons.Default.Phone,
                            keyboardType = KeyboardType.Phone
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(modifier = Modifier.weight(1f)) {
                                SetupTextField(
                                    value = email,
                                    onValueChange = { email = it },
                                    label = "Email Address",
                                    placeholder = "Enter email address",
                                    icon = Icons.Default.Email,
                                    keyboardType = KeyboardType.Email
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                SetupTextField(
                                    value = whatsapp,
                                    onValueChange = { whatsapp = it },
                                    label = "WhatsApp Number",
                                    placeholder = "Enter WhatsApp number",
                                    icon = Icons.Default.Message,
                                    keyboardType = KeyboardType.Phone
                                )
                            }
                        }

                        SetupTextField(
                            value = website,
                            onValueChange = { website = it },
                            label = "Website (Optional)",
                            placeholder = "Enter website URL",
                            icon = Icons.Default.Language,
                            isRequired = false
                        )

                        SetupTextField(
                            value = gstNumber,
                            onValueChange = { gstNumber = it },
                            label = "GSTIN / Tax Number (Optional)",
                            placeholder = "Enter GST number for bill printing",
                            icon = Icons.Default.ReceiptLong,
                            isRequired = false
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(30.dp)) }
        }
    }
}

package com.example.staydesk.ui.waiter

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.staydesk.data.DateRestrictionConfig
import com.example.staydesk.data.PropertyConfigRepository
import com.example.staydesk.data.model.Room
import com.example.staydesk.ui.common.CommonDateRangePicker
import com.example.staydesk.ui.common.DateRangeUtils
import com.example.staydesk.ui.theme.StayDeskGlass
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class BulkEditSection {
    ROOMS_TO_SELL,
    PRICES,
    ROOM_STATUS,
    RESTRICTIONS
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BulkEditCalendarDialog(
    rooms: List<Room>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sdfIso = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val sdfPretty = remember { SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()) }

    val initialFrom = remember { System.currentTimeMillis() }
    val initialTo = remember {
        Calendar.getInstance().apply { add(Calendar.MONTH, 1) }.timeInMillis
    }

    var fromDateMillis by remember { mutableLongStateOf(initialFrom) }
    var toDateMillis by remember { mutableLongStateOf(initialTo) }
    var showDateRangePicker by remember { mutableStateOf(false) }

    val weekDaysList = remember {
        listOf(
            "Mon" to Calendar.MONDAY,
            "Tue" to Calendar.TUESDAY,
            "Wed" to Calendar.WEDNESDAY,
            "Thu" to Calendar.THURSDAY,
            "Fri" to Calendar.FRIDAY,
            "Sat" to Calendar.SATURDAY,
            "Sun" to Calendar.SUNDAY
        )
    }
    val selectedDaysOfWeek = remember {
        mutableStateListOf(
            Calendar.MONDAY,
            Calendar.TUESDAY,
            Calendar.WEDNESDAY,
            Calendar.THURSDAY,
            Calendar.FRIDAY,
            Calendar.SATURDAY,
            Calendar.SUNDAY
        )
    }

    var expandedSection by remember { mutableStateOf<BulkEditSection?>(null) }

    // 1. Rooms to Sell state
    var roomsToSellInput by remember { mutableStateOf("") }

    // 2. Prices state
    val priceRatePlans = remember { listOf("Standard Rate", "Base Rate") }
    var selectedPriceRatePlan by remember { mutableStateOf("") }
    var priceRatePlanExpanded by remember { mutableStateOf(false) }
    var bulkPriceInput by remember { mutableStateOf("") }

    // 3. Room Status state
    var selectedRoomStatus by remember { mutableStateOf<String?>(null) } // "Open Room" or "Close Room"

    // 4. Restrictions state
    val restrictionRatePlans = remember {
        listOf("Standard Rate", "Base Rate", "Flexible Rate", "Non-refundable Rate")
    }
    val restrictionTypes = remember {
        listOf(
            "Minimum length of stay",
            "Maximum length of stay",
            "Minimum advance booking",
            "Closed to arrival (CTA)",
            "Closed to departure (CTD)"
        )
    }
    var selectedRestrictionPlan by remember { mutableStateOf("") }
    var restrictionPlanExpanded by remember { mutableStateOf(false) }
    val restrictionRows = remember {
        mutableStateListOf(
            DateRestrictionConfig(
                ratePlan = "Standard Rate",
                restrictionType = "Minimum length of stay",
                restrictionValue = "1 night"
            )
        )
    }

    val defaultBaseRate = remember(rooms) {
        rooms.firstOrNull { it.basePrice > 0.0 }?.basePrice ?: 1500.0
    }
    val dateRangeSummaryText = remember(fromDateMillis, toDateMillis) {
        "Changes will be made to the date range: ${sdfPretty.format(Date(fromDateMillis))} - ${sdfPretty.format(Date(toDateMillis))}"
    }

    fun matchingKeys(): List<String> {
        return PropertyConfigRepository.generateMatchingDateKeys(
            fromMillis = fromDateMillis,
            toMillis = toDateMillis,
            enabledDaysOfWeek = selectedDaysOfWeek.toSet()
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF1F5F9)) {
            Scaffold(
                containerColor = Color(0xFFF1F5F9),
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = "Bulk edit",
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                color = Color(0xFF0F172A)
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color(0xFF0066FF)
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                    )
                }
            ) { paddingValues ->
                Column(
                    modifier = Modifier
                        .padding(paddingValues)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    // TOP HEADER: Date Range + Days of Week
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BulkDateInputBox(
                                label = "From:",
                                value = sdfIso.format(Date(fromDateMillis)),
                                onClick = { showDateRangePicker = true },
                                modifier = Modifier.weight(1f)
                            )
                            BulkDateInputBox(
                                label = "Up to and including:",
                                value = sdfIso.format(Date(toDateMillis)),
                                onClick = { showDateRangePicker = true },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        Text(
                            text = "Which days of the week do you want to apply changes to?",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF1E293B)
                        )

                        Spacer(Modifier.height(8.dp))

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            weekDaysList.forEach { (label, dayConstant) ->
                                val isChecked = selectedDaysOfWeek.contains(dayConstant)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clickable {
                                            if (isChecked) selectedDaysOfWeek.remove(dayConstant)
                                            else selectedDaysOfWeek.add(dayConstant)
                                        }
                                        .padding(end = 6.dp)
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            if (checked && !selectedDaysOfWeek.contains(dayConstant)) {
                                                selectedDaysOfWeek.add(dayConstant)
                                            } else if (!checked) {
                                                selectedDaysOfWeek.remove(dayConstant)
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = Color(0xFF0066FF),
                                            uncheckedColor = Color(0xFF64748B)
                                        )
                                    )
                                    Text(
                                        text = label,
                                        fontSize = 13.sp,
                                        color = Color(0xFF0F172A)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 1.dp)

                    // ACCORDION SECTIONS CARD
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = StayDeskGlass.cardColors().let {
                            CardDefaults.cardColors(containerColor = Color.White)
                        },
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // 1. Rooms to Sell
                            BulkAccordionSection(
                                title = "Rooms to Sell",
                                subtitle = "Update the number of rooms to sell",
                                expanded = expandedSection == BulkEditSection.ROOMS_TO_SELL,
                                onToggle = {
                                    expandedSection = if (expandedSection == BulkEditSection.ROOMS_TO_SELL) {
                                        null
                                    } else {
                                        BulkEditSection.ROOMS_TO_SELL
                                    }
                                }
                            ) {
                                val qty = roomsToSellInput.toIntOrNull()
                                val canSave = qty != null && qty >= 0 && selectedDaysOfWeek.isNotEmpty()
                                OutlinedTextField(
                                    value = roomsToSellInput,
                                    onValueChange = { input ->
                                        roomsToSellInput = input.filter { it.isDigit() }.take(3)
                                    },
                                    suffix = {
                                        Text(
                                            text = "| Room(s)",
                                            fontSize = 13.sp,
                                            color = Color(0xFF475569)
                                        )
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(0.65f),
                                    shape = RoundedCornerShape(6.dp)
                                )

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = dateRangeSummaryText,
                                    fontSize = 12.sp,
                                    color = Color(0xFF64748B)
                                )
                                Spacer(Modifier.height(14.dp))

                                BulkSaveCancelButtons(
                                    saveEnabled = canSave,
                                    onSave = {
                                        val keys = matchingKeys()
                                        val value = qty ?: return@BulkSaveCancelButtons
                                        PropertyConfigRepository.applyBulkDateUpdate(
                                            dateKeys = keys,
                                            defaultBasePrice = defaultBaseRate,
                                            transform = { cur -> cur.copy(roomsToSell = value) }
                                        ) { ok ->
                                            Toast.makeText(
                                                context,
                                                if (ok) "Updated rooms to sell ($value) for ${keys.size} date(s)"
                                                else "Failed to save bulk room quantity",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            if (ok) expandedSection = null
                                        }
                                    },
                                    onCancel = { expandedSection = null }
                                )
                            }

                            HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 0.8.dp)

                            // 2. Prices (Standard Rate, Base Rate)
                            BulkAccordionSection(
                                title = "Prices",
                                subtitle = "Edit the prices of any rate plans for rooms",
                                expanded = expandedSection == BulkEditSection.PRICES,
                                onToggle = {
                                    expandedSection = if (expandedSection == BulkEditSection.PRICES) {
                                        null
                                    } else {
                                        BulkEditSection.PRICES
                                    }
                                }
                            ) {
                                ExposedDropdownMenuBox(
                                    expanded = priceRatePlanExpanded,
                                    onExpandedChange = { priceRatePlanExpanded = !priceRatePlanExpanded }
                                ) {
                                    OutlinedTextField(
                                        value = selectedPriceRatePlan.ifBlank { "Select a rate plan" },
                                        onValueChange = {},
                                        readOnly = true,
                                        trailingIcon = {
                                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = priceRatePlanExpanded)
                                        },
                                        modifier = Modifier.menuAnchor().fillMaxWidth(0.78f),
                                        shape = RoundedCornerShape(6.dp),
                                        singleLine = true
                                    )
                                    ExposedDropdownMenu(
                                        expanded = priceRatePlanExpanded,
                                        onDismissRequest = { priceRatePlanExpanded = false }
                                    ) {
                                        priceRatePlans.forEach { plan ->
                                            DropdownMenuItem(
                                                text = { Text(plan) },
                                                onClick = {
                                                    selectedPriceRatePlan = plan
                                                    priceRatePlanExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(12.dp))

                                val priceVal = bulkPriceInput.toDoubleOrNull()
                                OutlinedTextField(
                                    value = bulkPriceInput,
                                    onValueChange = { input ->
                                        bulkPriceInput = input.filter { it.isDigit() }.take(6)
                                    },
                                    suffix = {
                                        Text(
                                            text = "| ₹",
                                            fontSize = 14.sp,
                                            color = Color(0xFF475569)
                                        )
                                    },
                                    placeholder = { Text("Enter amount") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(0.78f),
                                    shape = RoundedCornerShape(6.dp)
                                )

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = dateRangeSummaryText,
                                    fontSize = 12.sp,
                                    color = Color(0xFF64748B)
                                )
                                Spacer(Modifier.height(14.dp))

                                BulkSaveCancelButtons(
                                    saveEnabled = selectedPriceRatePlan.isNotBlank() &&
                                        priceVal != null && priceVal > 0.0 &&
                                        selectedDaysOfWeek.isNotEmpty(),
                                    onSave = {
                                        val keys = matchingKeys()
                                        val amount = priceVal ?: return@BulkSaveCancelButtons
                                        PropertyConfigRepository.applyBulkDateUpdate(
                                            dateKeys = keys,
                                            defaultBasePrice = defaultBaseRate,
                                            transform = { cur ->
                                                val updatedPrices = cur.ratePlanPrices.toMutableMap()
                                                updatedPrices[selectedPriceRatePlan] = amount
                                                cur.copy(
                                                    basePrice = amount,
                                                    ratePlanPrices = updatedPrices
                                                )
                                            }
                                        ) { ok ->
                                            Toast.makeText(
                                                context,
                                                if (ok) "$selectedPriceRatePlan ₹${amount.toInt()} saved for ${keys.size} date(s)"
                                                else "Failed to update prices",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            if (ok) expandedSection = null
                                        }
                                    },
                                    onCancel = { expandedSection = null }
                                )
                            }

                            HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 0.8.dp)

                            // 3. Room Status (Open Room / Close Room)
                            BulkAccordionSection(
                                title = "Room Status",
                                subtitle = "Open or close room availability",
                                expanded = expandedSection == BulkEditSection.ROOM_STATUS,
                                onToggle = {
                                    expandedSection = if (expandedSection == BulkEditSection.ROOM_STATUS) {
                                        null
                                    } else {
                                        BulkEditSection.ROOM_STATUS
                                    }
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedRoomStatus = "Open Room" }
                                        .padding(vertical = 4.dp)
                                ) {
                                    RadioButton(
                                        selected = selectedRoomStatus == "Open Room",
                                        onClick = { selectedRoomStatus = "Open Room" },
                                        colors = RadioButtonDefaults.colors(selectedColor = Color(0xFF0066FF))
                                    )
                                    Text("Open Room", fontSize = 14.sp, color = Color(0xFF0F172A))
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedRoomStatus = "Close Room" }
                                        .padding(vertical = 4.dp)
                                ) {
                                    RadioButton(
                                        selected = selectedRoomStatus == "Close Room",
                                        onClick = { selectedRoomStatus = "Close Room" },
                                        colors = RadioButtonDefaults.colors(selectedColor = Color(0xFF0066FF))
                                    )
                                    Text("Close Room", fontSize = 14.sp, color = Color(0xFF0F172A))
                                }

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = dateRangeSummaryText,
                                    fontSize = 12.sp,
                                    color = Color(0xFF64748B)
                                )
                                Spacer(Modifier.height(14.dp))

                                BulkSaveCancelButtons(
                                    saveEnabled = selectedRoomStatus != null && selectedDaysOfWeek.isNotEmpty(),
                                    onSave = {
                                        val open = selectedRoomStatus == "Open Room"
                                        val keys = matchingKeys()
                                        PropertyConfigRepository.applyBulkDateUpdate(
                                            dateKeys = keys,
                                            defaultBasePrice = defaultBaseRate,
                                            transform = { cur -> cur.copy(isOpen = open) }
                                        ) { ok ->
                                            Toast.makeText(
                                                context,
                                                if (ok) "${if (open) "Opened" else "Closed"} rooms for ${keys.size} date(s)"
                                                else "Failed to update room status",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            if (ok) expandedSection = null
                                        }
                                    },
                                    onCancel = { expandedSection = null }
                                )
                            }

                            HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 0.8.dp)

                            // 4. Restrictions (Rate Plan)
                            BulkAccordionSection(
                                title = "Restrictions",
                                subtitle = "Edit, add or remove restrictions for any rate plan",
                                expanded = expandedSection == BulkEditSection.RESTRICTIONS,
                                onToggle = {
                                    expandedSection = if (expandedSection == BulkEditSection.RESTRICTIONS) {
                                        null
                                    } else {
                                        BulkEditSection.RESTRICTIONS
                                    }
                                }
                            ) {
                                ExposedDropdownMenuBox(
                                    expanded = restrictionPlanExpanded,
                                    onExpandedChange = { restrictionPlanExpanded = !restrictionPlanExpanded }
                                ) {
                                    OutlinedTextField(
                                        value = selectedRestrictionPlan.ifBlank { "Select a rate plan" },
                                        onValueChange = {},
                                        readOnly = true,
                                        trailingIcon = {
                                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = restrictionPlanExpanded)
                                        },
                                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                                        shape = RoundedCornerShape(6.dp),
                                        singleLine = true
                                    )
                                    ExposedDropdownMenu(
                                        expanded = restrictionPlanExpanded,
                                        onDismissRequest = { restrictionPlanExpanded = false }
                                    ) {
                                        restrictionRatePlans.forEach { plan ->
                                            DropdownMenuItem(
                                                text = { Text(plan) },
                                                onClick = {
                                                    selectedRestrictionPlan = plan
                                                    restrictionPlanExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }

                                if (selectedRestrictionPlan.isNotBlank()) {
                                    Spacer(Modifier.height(12.dp))
                                    restrictionRows.forEachIndexed { index, item ->
                                        var typeExpanded by remember(index) { mutableStateOf(false) }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ExposedDropdownMenuBox(
                                                expanded = typeExpanded,
                                                onExpandedChange = { typeExpanded = !typeExpanded },
                                                modifier = Modifier.weight(1.4f)
                                            ) {
                                                OutlinedTextField(
                                                    value = item.restrictionType,
                                                    onValueChange = {},
                                                    readOnly = true,
                                                    trailingIcon = {
                                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded)
                                                    },
                                                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                                                    shape = RoundedCornerShape(6.dp),
                                                    singleLine = true
                                                )
                                                ExposedDropdownMenu(
                                                    expanded = typeExpanded,
                                                    onDismissRequest = { typeExpanded = false }
                                                ) {
                                                    restrictionTypes.forEach { rType ->
                                                        DropdownMenuItem(
                                                            text = { Text(rType, fontSize = 13.sp) },
                                                            onClick = {
                                                                restrictionRows[index] = item.copy(
                                                                    restrictionType = rType
                                                                )
                                                                typeExpanded = false
                                                            }
                                                        )
                                                    }
                                                }
                                            }

                                            OutlinedTextField(
                                                value = item.restrictionValue,
                                                onValueChange = { newVal ->
                                                    restrictionRows[index] = item.copy(restrictionValue = newVal)
                                                },
                                                placeholder = { Text("Value") },
                                                modifier = Modifier.weight(0.9f),
                                                shape = RoundedCornerShape(6.dp),
                                                singleLine = true
                                            )

                                            if (restrictionRows.size > 1) {
                                                IconButton(
                                                    onClick = { restrictionRows.removeAt(index) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.DeleteOutline,
                                                        contentDescription = "Remove",
                                                        tint = Color(0xFFDC2626)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clickable {
                                            if (selectedRestrictionPlan.isBlank()) {
                                                selectedRestrictionPlan = restrictionRatePlans.first()
                                            }
                                            restrictionRows.add(
                                                DateRestrictionConfig(
                                                    ratePlan = selectedRestrictionPlan.ifBlank { "Standard Rate" },
                                                    restrictionType = "Minimum length of stay",
                                                    restrictionValue = "1 night"
                                                )
                                            )
                                        }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AddCircleOutline,
                                        contentDescription = "Add more",
                                        tint = Color(0xFF0066FF),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Add more",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF0066FF)
                                    )
                                }

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = dateRangeSummaryText,
                                    fontSize = 12.sp,
                                    color = Color(0xFF64748B)
                                )
                                Spacer(Modifier.height(14.dp))

                                BulkSaveCancelButtons(
                                    saveEnabled = selectedRestrictionPlan.isNotBlank() &&
                                        restrictionRows.isNotEmpty() &&
                                        selectedDaysOfWeek.isNotEmpty(),
                                    onSave = {
                                        val keys = matchingKeys()
                                        val resolvedPlan = selectedRestrictionPlan.ifBlank { "Standard Rate" }
                                        val payload = restrictionRows.map {
                                            it.copy(ratePlan = resolvedPlan)
                                        }
                                        PropertyConfigRepository.applyBulkDateUpdate(
                                            dateKeys = keys,
                                            defaultBasePrice = defaultBaseRate,
                                            transform = { cur ->
                                                val keptOtherPlans = cur.restrictions.filterNot {
                                                    it.ratePlan.equals(resolvedPlan, ignoreCase = true)
                                                }
                                                cur.copy(restrictions = keptOtherPlans + payload)
                                            }
                                        ) { ok ->
                                            Toast.makeText(
                                                context,
                                                if (ok) "Saved restrictions for $resolvedPlan (${keys.size} dates)"
                                                else "Failed to save restrictions",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            if (ok) expandedSection = null
                                        }
                                    },
                                    onCancel = { expandedSection = null }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }

    if (showDateRangePicker) {
        val dateRangePickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = fromDateMillis,
            initialSelectedEndDateMillis = toDateMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return DateRangeUtils.isSelectableFromToday(utcTimeMillis)
                }
            }
        )
        CommonDateRangePicker(
            state = dateRangePickerState,
            onDismiss = { showDateRangePicker = false },
            onConfirm = { start, end ->
                start?.let { fromDateMillis = it }
                end?.let { toDateMillis = it }
            }
        )
    }
}

@Composable
private fun BulkDateInputBox(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(label, fontSize = 12.sp, color = Color(0xFF475569))
        Spacer(Modifier.height(6.dp))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clickable { onClick() }
                .border(1.dp, Color(0xFF94A3B8), RoundedCornerShape(6.dp)),
            shape = RoundedCornerShape(6.dp),
            color = Color.White
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = value,
                    fontSize = 15.sp,
                    color = Color(0xFF0F172A)
                )
            }
        }
    }
}

@Composable
private fun BulkAccordionSection(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle() }
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = Color(0xFF0F172A)
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = Color(0xFF475569)
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = Color(0xFF475569)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun BulkSaveCancelButtons(
    saveEnabled: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = onSave,
            enabled = saveEnabled,
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF0066FF),
                contentColor = Color.White,
                disabledContainerColor = Color(0xFFCBD5E1),
                disabledContentColor = Color(0xFF64748B)
            )
        ) {
            Text("Save changes", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, Color(0xFFCBD5E1))
        ) {
            Text("Cancel", fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color(0xFF334155))
        }
    }
}

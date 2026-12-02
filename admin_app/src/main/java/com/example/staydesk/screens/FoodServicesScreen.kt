package com.example.staydesk.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.staydesk.data.FoodServicesRepository
import com.example.staydesk.data.model.MenuItem

enum class CatalogViewMode {
    LARGE_GRID,
    MEDIUM_GRID,
    LIST_VIEW,
    COMPACT_DETAIL
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodServicesScreen() {
    val context = LocalContext.current
    val foodItems by FoodServicesRepository.foodItems.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var activeViewMode by remember { mutableStateOf(CatalogViewMode.LIST_VIEW) }

    var showAddDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryInput by remember { mutableStateOf("") }
    var selectedItemForEdit by remember { mutableStateOf<MenuItem?>(null) }
    var itemToDelete by remember { mutableStateOf<MenuItem?>(null) }

    val defaultCategories = remember { listOf("Breakfast", "Lunch", "Dinner", "Beverages", "Room Service", "Laundry", "Cleaning", "Extra Bed", "Custom") }
    val customCategoriesList = remember { mutableStateListOf<String>() }

    val categories = remember(foodItems, customCategoriesList.toList()) {
        val dynamicFromItems = foodItems.map { it.category }.filter { it.isNotBlank() }
        (defaultCategories + customCategoriesList + dynamicFromItems).distinct()
    }

    val filteredItems = remember(foodItems, searchQuery, selectedCategory) {
        foodItems.filter { item ->
            val matchesCategory = if (selectedCategory == "All") true else item.category.equals(selectedCategory, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() ||
                    item.name.contains(searchQuery, ignoreCase = true) ||
                    item.category.contains(searchQuery, ignoreCase = true) ||
                    item.itemNumber.contains(searchQuery, ignoreCase = true)
            matchesCategory && matchesSearch
        }.sortedBy { it.name }
    }

    val pairedItems = remember(filteredItems) { filteredItems.chunked(2) }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFFF8FAFC))) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // SEARCH BAR
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search food or service item...") },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = Color.Gray) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White
                    )
                )
            }

            // CATEGORY FILTER CHIPS WITH '+' BUTTON TO THE LEFT OF 'ALL'
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // '+' Add Category Icon Button (Left of "All")
                    Surface(
                        onClick = { showAddCategoryDialog = true },
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFE3F2FD),
                        border = BorderStroke(1.dp, Color(0xFF90CAF9)),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "Add Category",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // "All" Filter Chip
                    FilterChip(
                        selected = selectedCategory == "All",
                        onClick = { selectedCategory = "All" },
                        label = { Text("All", fontSize = 11.sp, fontWeight = if (selectedCategory == "All") FontWeight.Bold else FontWeight.Normal) },
                        shape = RoundedCornerShape(8.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White
                        )
                    )

                    // Dynamic Categories Chips
                    categories.forEach { cat ->
                        val isSelected = selectedCategory == cat
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                            shape = RoundedCornerShape(8.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            // ITEMS LIST COUNT & VIEW MODE SELECTOR BAR
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Catalog Items (${filteredItems.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // VIEW MODE ICON TOGGLES
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFF1F5F9),
                            border = BorderStroke(0.5.dp, Color.LightGray)
                        ) {
                            Row(
                                modifier = Modifier.padding(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Large Grid
                                IconButton(
                                    onClick = { activeViewMode = CatalogViewMode.LARGE_GRID },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.GridView,
                                        contentDescription = "Large Grid",
                                        tint = if (activeViewMode == CatalogViewMode.LARGE_GRID) MaterialTheme.colorScheme.primary else Color.Gray,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                // Medium Grid
                                IconButton(
                                    onClick = { activeViewMode = CatalogViewMode.MEDIUM_GRID },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.GridOn,
                                        contentDescription = "Medium Grid",
                                        tint = if (activeViewMode == CatalogViewMode.MEDIUM_GRID) MaterialTheme.colorScheme.primary else Color.Gray,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                // List View
                                IconButton(
                                    onClick = { activeViewMode = CatalogViewMode.LIST_VIEW },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.ViewList,
                                        contentDescription = "List View",
                                        tint = if (activeViewMode == CatalogViewMode.LIST_VIEW) MaterialTheme.colorScheme.primary else Color.Gray,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                // Compact Detail
                                IconButton(
                                    onClick = { activeViewMode = CatalogViewMode.COMPACT_DETAIL },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.TableRows,
                                        contentDescription = "Compact Detail",
                                        tint = if (activeViewMode == CatalogViewMode.COMPACT_DETAIL) MaterialTheme.colorScheme.primary else Color.Gray,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        // Add Item Button
                        Button(
                            onClick = { showAddDialog = true },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("Add", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // ITEMS CARDS RENDERED BY VIEW MODE
            if (filteredItems.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(32.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.RestaurantMenu, null, modifier = Modifier.size(48.dp), tint = Color.LightGray)
                            Text("No food or service items found", color = Color.Gray, fontSize = 14.sp)
                            Text("Tap 'Add' above to add items to your catalog", color = Color.LightGray, fontSize = 12.sp)
                        }
                    }
                }
            } else {
                when (activeViewMode) {
                    // 1. LARGE GRID VIEW
                    CatalogViewMode.LARGE_GRID -> {
                        items(filteredItems, key = { it.id }) { item ->
                            LargeGridCatalogCard(
                                item = item,
                                onEdit = { selectedItemForEdit = item }
                            )
                        }
                    }

                    // 2. MEDIUM GRID VIEW (2 COLUMNS PER ROW)
                    CatalogViewMode.MEDIUM_GRID -> {
                        items(pairedItems, key = { it.first().id }) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MediumGridCatalogCard(
                                    item = pair[0],
                                    onEdit = { selectedItemForEdit = pair[0] },
                                    modifier = Modifier.weight(1f)
                                )
                                if (pair.size > 1) {
                                    MediumGridCatalogCard(
                                        item = pair[1],
                                        onEdit = { selectedItemForEdit = pair[1] },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // 3. STANDARD LIST VIEW
                    CatalogViewMode.LIST_VIEW -> {
                        items(filteredItems, key = { it.id }) { item ->
                            ListCatalogCard(
                                item = item,
                                onEdit = { selectedItemForEdit = item }
                            )
                        }
                    }

                    // 4. COMPACT DETAIL VIEW
                    CatalogViewMode.COMPACT_DETAIL -> {
                        items(filteredItems, key = { it.id }) { item ->
                            CompactDetailCatalogRow(
                                item = item,
                                onEdit = { selectedItemForEdit = item }
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(60.dp)) }
        }
    }

    // ADD / EDIT ITEM DIALOG
    if (showAddDialog || selectedItemForEdit != null) {
        val isEditing = selectedItemForEdit != null
        val initial = selectedItemForEdit

        var name by remember { mutableStateOf(initial?.name ?: "") }
        var itemNumber by remember { mutableStateOf(initial?.itemNumber ?: "") }
        var priceStr by remember { mutableStateOf(initial?.price?.toInt()?.toString() ?: "") }
        var category by remember { mutableStateOf(initial?.category?.ifBlank { "Breakfast" } ?: "Breakfast") }
        var unit by remember { mutableStateOf(initial?.unit?.ifBlank { "plate" } ?: "plate") }
        var description by remember { mutableStateOf(initial?.description ?: "") }
        var itemPhotoUri by remember { mutableStateOf<Uri?>(initial?.imageUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }) }

        val imagePickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            if (uri != null) {
                itemPhotoUri = uri
            }
        }

        var categoryExpanded by remember { mutableStateOf(false) }
        var unitExpanded by remember { mutableStateOf(false) }

        val categoryList = listOf("Breakfast", "Lunch", "Dinner", "Beverages", "Room Service", "Laundry", "Cleaning", "Extra Bed", "Custom")
        val unitList = listOf("plate", "pc", "kg", "liter", "service")

        AlertDialog(
            onDismissRequest = { showAddDialog = false; selectedItemForEdit = null },
            title = { Text(if (isEditing) "Edit Catalog Item" else "Add Food / Service Item", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Item Photo Picker Box
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Color.LightGray, RoundedCornerShape(10.dp))
                            .background(Color(0xFFF8FAFC))
                            .clickable { imagePickerLauncher.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        if (itemPhotoUri != null) {
                            AsyncImage(
                                model = itemPhotoUri,
                                contentDescription = "Item Photo",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.CloudUpload, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                                Spacer(Modifier.height(4.dp))
                                Text("Tap to Upload Item Photo", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = itemNumber,
                            onValueChange = { itemNumber = it },
                            label = { Text("Item Code / #") },
                            placeholder = { Text("ITM101") },
                            modifier = Modifier.weight(0.9f),
                            shape = RoundedCornerShape(8.dp),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Item Name *") },
                            placeholder = { Text("Veg Paratha") },
                            modifier = Modifier.weight(1.1f),
                            shape = RoundedCornerShape(8.dp),
                            singleLine = true
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = priceStr,
                            onValueChange = { priceStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Price *") },
                            prefix = { Text("₹ ") },
                            placeholder = { Text("250") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )

                        // Unit Dropdown
                        ExposedDropdownMenuBox(
                            expanded = unitExpanded,
                            onExpandedChange = { unitExpanded = !unitExpanded },
                            modifier = Modifier.weight(0.9f)
                        ) {
                            OutlinedTextField(
                                value = unit,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Unit") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(unitExpanded) },
                                modifier = Modifier.menuAnchor(),
                                shape = RoundedCornerShape(8.dp)
                            )
                            ExposedDropdownMenu(expanded = unitExpanded, onDismissRequest = { unitExpanded = false }) {
                                unitList.forEach { u ->
                                    DropdownMenuItem(text = { Text(u) }, onClick = { unit = u; unitExpanded = false })
                                }
                            }
                        }
                    }

                    // Category Dropdown
                    ExposedDropdownMenuBox(
                        expanded = categoryExpanded,
                        onExpandedChange = { categoryExpanded = !categoryExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Category *") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        )
                        ExposedDropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                            categoryList.forEach { cat ->
                                DropdownMenuItem(text = { Text(cat) }, onClick = { category = cat; categoryExpanded = false })
                            }
                        }
                    }

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description / Note (Optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val p = priceStr.toDoubleOrNull() ?: 0.0
                        if (name.isNotBlank() && p > 0.0) {
                            val newItem = (initial ?: MenuItem()).copy(
                                name = name,
                                itemNumber = itemNumber,
                                price = p,
                                category = category,
                                unit = unit,
                                description = description,
                                imageUrl = itemPhotoUri?.toString() ?: initial?.imageUrl ?: ""
                            )
                            if (isEditing) {
                                FoodServicesRepository.updateFoodItem(newItem)
                                Toast.makeText(context, "Item updated", Toast.LENGTH_SHORT).show()
                            } else {
                                FoodServicesRepository.addFoodItem(newItem)
                                Toast.makeText(context, "Item added to catalog", Toast.LENGTH_SHORT).show()
                            }
                            showAddDialog = false
                            selectedItemForEdit = null
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isEditing) {
                        OutlinedButton(
                            onClick = {
                                itemToDelete = initial
                                showAddDialog = false
                                selectedItemForEdit = null
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red),
                            border = BorderStroke(1.dp, Color.Red.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                    TextButton(onClick = { showAddDialog = false; selectedItemForEdit = null }) { 
                        Text("Cancel") 
                    }
                }
            }
        )
    }

    // DELETE CONFIRMATION DIALOG
    if (itemToDelete != null) {
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Delete Catalog Item?", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to delete '${itemToDelete!!.name}' from your catalog?") },
            confirmButton = {
                Button(
                    onClick = {
                        FoodServicesRepository.deleteFoodItem(itemToDelete!!.id)
                        Toast.makeText(context, "Item deleted", Toast.LENGTH_SHORT).show()
                        itemToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) { Text("Cancel") }
            }
        )
    }

    // ADD NEW CATEGORY DIALOG
    if (showAddCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false; newCategoryInput = "" },
            title = { Text("Add New Category", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter category name (e.g. Spa, Bar, Bakery, Transport):", fontSize = 13.sp, color = Color.Gray)
                    OutlinedTextField(
                        value = newCategoryInput,
                        onValueChange = { newCategoryInput = it },
                        label = { Text("Category Name *") },
                        placeholder = { Text("e.g. Spa & Wellness") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newCategoryInput.trim()
                        if (trimmed.isNotBlank()) {
                            if (!customCategoriesList.contains(trimmed)) {
                                customCategoriesList.add(trimmed)
                            }
                            selectedCategory = trimmed
                            Toast.makeText(context, "Category '$trimmed' added!", Toast.LENGTH_SHORT).show()
                            showAddCategoryDialog = false
                            newCategoryInput = ""
                        }
                    }
                ) {
                    Text("Add Category")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategoryDialog = false; newCategoryInput = "" }) {
                    Text("Cancel")
                }
            }
        )
    }
}

// 1. LARGE GRID CARD COMPOSABLE
@Composable
fun LargeGridCatalogCard(
    item: MenuItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit = {}
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                if (item.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = item.imageUrl,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = when (item.category) {
                            "Breakfast", "Lunch", "Dinner", "Beverages" -> Icons.Default.Fastfood
                            "Laundry" -> Icons.Default.LocalLaundryService
                            "Cleaning" -> Icons.Default.CleaningServices
                            "Room Service" -> Icons.Default.RoomService
                            else -> Icons.Default.RestaurantMenu
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.itemNumber.isNotBlank()) {
                            Surface(
                                color = Color(0xFFE2E8F0),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Text("#${item.itemNumber}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF475569), modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                            }
                        }
                        Text(item.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.Black)
                    }

                    Switch(
                        checked = item.isAvailable,
                        onCheckedChange = { FoodServicesRepository.toggleAvailability(item.id) },
                        modifier = Modifier.scale(0.75f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${item.category} • ₹ ${item.price.toInt()} / ${item.unit}", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

                    IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color.Gray, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

// 2. MEDIUM GRID CARD COMPOSABLE (2 COLUMNS)
@Composable
fun MediumGridCatalogCard(
    item: MenuItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(1.5.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(85.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                if (item.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = item.imageUrl,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = when (item.category) {
                            "Breakfast", "Lunch", "Dinner", "Beverages" -> Icons.Default.Fastfood
                            "Laundry" -> Icons.Default.LocalLaundryService
                            "Cleaning" -> Icons.Default.CleaningServices
                            "Room Service" -> Icons.Default.RoomService
                            else -> Icons.Default.RestaurantMenu
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("₹ ${item.price.toInt()} / ${item.unit}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = item.isAvailable,
                        onCheckedChange = { FoodServicesRepository.toggleAvailability(item.id) },
                        modifier = Modifier.scale(0.7f)
                    )
                    IconButton(onClick = onEdit, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color.Gray, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

// 3. STANDARD LIST CARD COMPOSABLE
@Composable
fun ListCatalogCard(
    item: MenuItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit = {}
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(1.5.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                ) {
                    if (item.imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = item.imageUrl,
                            contentDescription = item.name,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (item.category) {
                                    "Breakfast", "Lunch", "Dinner", "Beverages" -> Icons.Default.Fastfood
                                    "Laundry" -> Icons.Default.LocalLaundryService
                                    "Cleaning" -> Icons.Default.CleaningServices
                                    "Room Service" -> Icons.Default.RoomService
                                    else -> Icons.Default.RestaurantMenu
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.itemNumber.isNotBlank()) {
                            Surface(
                                color = Color(0xFFE2E8F0),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Text("#${item.itemNumber}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF475569), modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                            }
                        }
                        Text(item.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.Black)
                    }
                    Text("${item.category} • ₹ ${item.price.toInt()} / ${item.unit}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    if (item.description.isNotBlank()) {
                        Text(item.description, fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = item.isAvailable,
                    onCheckedChange = { FoodServicesRepository.toggleAvailability(item.id) },
                    modifier = Modifier.scale(0.75f)
                )
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color.Gray, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// 4. COMPACT DETAIL ROW COMPOSABLE
@Composable
fun CompactDetailCatalogRow(
    item: MenuItem,
    onEdit: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (item.itemNumber.isNotBlank()) {
                    Surface(
                        color = Color(0xFFE2E8F0),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text("#${item.itemNumber}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF475569), modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                    }
                }
                Text(item.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.Black, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("₹ ${item.price.toInt()}", fontSize = 13.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = item.isAvailable,
                    onCheckedChange = { FoodServicesRepository.toggleAvailability(item.id) },
                    modifier = Modifier.scale(0.65f)
                )
                IconButton(onClick = onEdit, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color.Gray, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

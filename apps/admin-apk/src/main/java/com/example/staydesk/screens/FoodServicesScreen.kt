package com.example.staydesk.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.staydesk.R
import com.example.staydesk.data.FoodServicesRepository
import com.example.staydesk.data.model.MenuCategoryNode
import com.example.staydesk.data.model.MenuItem
import com.example.staydesk.ui.theme.StayDeskGlass
import java.util.UUID

enum class CatalogViewMode {
    LARGE_GRID,
    MEDIUM_GRID,
    LIST_VIEW,
    COMPACT_DETAIL
}

enum class MenuSortOption(val label: String) {
    NAME_ASC("A-Z"),
    PRICE_LOW_HIGH("Price ↑"),
    PRICE_HIGH_LOW("Price ↓"),
    AVAILABLE_FIRST("Available First")
}

enum class AvailabilityFilter(val label: String) {
    ALL("All"),
    AVAILABLE_ONLY("Available"),
    UNAVAILABLE_ONLY("Out of Stock")
}

@Composable
internal fun CompactGlassSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (value.isNotEmpty()) Color.White.copy(alpha = 0.85f) else StayDeskGlass.CardColor,
        border = StayDeskGlass.cardBorder(),
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 13.sp,
                        color = Color(0xFF64748B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF0F172A)
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                Icon(
                    Icons.Default.Clear,
                    contentDescription = "Clear",
                    tint = Color(0xFF64748B),
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { onValueChange("") }
                )
            }
        }
    }
}

fun resolveMenuImageModel(imageUrl: String): Any? {
    if (imageUrl.isBlank()) return null
    return when (imageUrl) {
        "drawable://menu_breakfast" -> R.drawable.menu_breakfast
        "drawable://menu_lunch" -> R.drawable.menu_lunch
        "drawable://menu_dinner" -> R.drawable.menu_dinner
        "drawable://sub_banarasi" -> R.drawable.sub_banarasi
        "drawable://sub_lakhnawi" -> R.drawable.sub_lakhnawi
        "drawable://sub_gujarati" -> R.drawable.sub_gujarati
        "drawable://sub_south_indian" -> R.drawable.sub_south_indian
        "drawable://item_aloo_kachori" -> R.drawable.item_aloo_kachori
        "drawable://item_puri_sabji" -> R.drawable.item_puri_sabji
        "drawable://item_jalebi" -> R.drawable.item_jalebi
        else -> imageUrl
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodServicesScreen() {
    val context = LocalContext.current
    val foodItems by FoodServicesRepository.foodItems.collectAsState()
    val menuCategories by FoodServicesRepository.menuCategories.collectAsState()

    var selectedMainMenu by remember { mutableStateOf<String?>(null) }
    var selectedSubMenu by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var isFilterPanelVisible by remember { mutableStateOf(false) }
    var sortOption by remember { mutableStateOf(MenuSortOption.NAME_ASC) }
    var availabilityFilter by remember { mutableStateOf(AvailabilityFilter.ALL) }
    var activeViewMode by remember { mutableStateOf(CatalogViewMode.LIST_VIEW) }

    var showItemDialog by remember { mutableStateOf(false) }
    var selectedItemForEdit by remember { mutableStateOf<MenuItem?>(null) }
    var itemToDelete by remember { mutableStateOf<MenuItem?>(null) }

    var showCategoryDialog by remember { mutableStateOf(false) }
    var categoryDialogParent by remember { mutableStateOf("") } // "" = Main Menu, non-blank = Sub Menu parent
    var categoryToEdit by remember { mutableStateOf<MenuCategoryNode?>(null) }
    var categoryToDelete by remember { mutableStateOf<MenuCategoryNode?>(null) }

    BackHandler(enabled = selectedMainMenu != null || selectedSubMenu != null) {
        when {
            selectedSubMenu != null -> selectedSubMenu = null
            selectedMainMenu != null -> selectedMainMenu = null
        }
    }

    // Build Main Menu & Sub Menu lists cleanly (merging stored nodes + any custom item categories)
    val mainMenuNodes = remember(menuCategories, foodItems) {
        val storedMain = menuCategories.filter { it.parentMainMenu.isBlank() }
        val knownNames = storedMain.map { it.name.lowercase() }.toSet()
        val extraMain = foodItems
            .map { it.category.trim() }
            .filter { it.isNotBlank() && it.lowercase() !in knownNames }
            .distinct()
            .map { name ->
                MenuCategoryNode(
                    id = "auto_main_${name.lowercase().replace(" ", "_")}",
                    name = name,
                    parentMainMenu = "",
                    imageUrl = "drawable://menu_breakfast",
                    displayOrder = 99
                )
            }
        storedMain + extraMain
    }

    val subMenuNodesForCurrentMain = remember(menuCategories, foodItems, selectedMainMenu) {
        val parent = selectedMainMenu ?: return@remember emptyList()
        val storedSubs = menuCategories.filter { it.parentMainMenu.equals(parent, ignoreCase = true) }
        val knownSubNames = storedSubs.map { it.name.lowercase() }.toSet()
        val extraSubs = foodItems
            .filter { it.category.equals(parent, ignoreCase = true) && it.subCategory.isNotBlank() }
            .map { it.subCategory.trim() }
            .filter { it.lowercase() !in knownSubNames }
            .distinct()
            .map { subName ->
                MenuCategoryNode(
                    id = "auto_sub_${parent}_${subName}".lowercase().replace(" ", "_"),
                    name = subName,
                    parentMainMenu = parent,
                    imageUrl = "drawable://sub_banarasi",
                    displayOrder = 99
                )
            }
        storedSubs + extraSubs
    }

    val hasActiveSortOrFilter = sortOption != MenuSortOption.NAME_ASC || availabilityFilter != AvailabilityFilter.ALL

    fun applySortAndAvailability(items: List<MenuItem>): List<MenuItem> {
        val filteredByAvailability = when (availabilityFilter) {
            AvailabilityFilter.ALL -> items
            AvailabilityFilter.AVAILABLE_ONLY -> items.filter { it.isAvailable }
            AvailabilityFilter.UNAVAILABLE_ONLY -> items.filter { !it.isAvailable }
        }
        return when (sortOption) {
            MenuSortOption.NAME_ASC -> filteredByAvailability.sortedBy { it.name.lowercase() }
            MenuSortOption.PRICE_LOW_HIGH -> filteredByAvailability.sortedBy { it.price }
            MenuSortOption.PRICE_HIGH_LOW -> filteredByAvailability.sortedByDescending { it.price }
            MenuSortOption.AVAILABLE_FIRST -> filteredByAvailability.sortedWith(
                compareByDescending<MenuItem> { it.isAvailable }.thenBy { it.name.lowercase() }
            )
        }
    }

    val currentLevelItems = remember(
        foodItems,
        selectedMainMenu,
        selectedSubMenu,
        searchQuery,
        sortOption,
        availabilityFilter
    ) {
        val scoped = when {
            searchQuery.isNotBlank() || (hasActiveSortOrFilter && selectedSubMenu == null) -> foodItems.filter { item ->
                val matchesMain = selectedMainMenu == null || item.category.equals(selectedMainMenu, ignoreCase = true)
                val matchesSub = selectedSubMenu == null || item.subCategory.equals(selectedSubMenu, ignoreCase = true)
                val matchesQuery = searchQuery.isBlank() ||
                    item.name.contains(searchQuery, ignoreCase = true) ||
                    item.category.contains(searchQuery, ignoreCase = true) ||
                    item.subCategory.contains(searchQuery, ignoreCase = true) ||
                    item.itemNumber.contains(searchQuery, ignoreCase = true)
                matchesMain && matchesSub && matchesQuery
            }
            selectedMainMenu != null && selectedSubMenu != null -> foodItems.filter {
                it.category.equals(selectedMainMenu, ignoreCase = true) &&
                    it.subCategory.equals(selectedSubMenu, ignoreCase = true)
            }
            selectedMainMenu != null -> foodItems.filter {
                it.category.equals(selectedMainMenu, ignoreCase = true) &&
                    it.subCategory.isBlank()
            }
            else -> emptyList()
        }
        applySortAndAvailability(scoped)
    }

    val showDirectItemsMode = selectedSubMenu != null || searchQuery.isNotBlank() || hasActiveSortOrFilter

    Column(modifier = Modifier.fillMaxSize()) {
        // COMPACT SEARCH BAR + FILTER/SORT ICON ROW
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompactGlassSearchBar(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search dishes, cuisine...",
                modifier = Modifier.weight(1f)
            )

            Surface(
                onClick = { isFilterPanelVisible = !isFilterPanelVisible },
                modifier = Modifier.size(46.dp),
                shape = RoundedCornerShape(12.dp),
                color = if (isFilterPanelVisible || hasActiveSortOrFilter) {
                    MaterialTheme.colorScheme.primary
                } else {
                    StayDeskGlass.CardColor
                },
                border = if (isFilterPanelVisible || hasActiveSortOrFilter) null else StayDeskGlass.cardBorder(),
                shadowElevation = 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = "Filter & Sort Menu",
                        tint = if (isFilterPanelVisible || hasActiveSortOrFilter) Color.White else Color(0xFF0F172A),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // COLLAPSIBLE SORT & FILTER PANEL
        AnimatedVisibility(visible = isFilterPanelVisible) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(16.dp),
                color = StayDeskGlass.CardColor,
                border = StayDeskGlass.cardBorder(),
                shadowElevation = 0.dp
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sort & Filter", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                        if (hasActiveSortOrFilter) {
                            Text(
                                text = "Reset",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable {
                                    sortOption = MenuSortOption.NAME_ASC
                                    availabilityFilter = AvailabilityFilter.ALL
                                }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MenuSortOption.entries.forEach { opt ->
                            val selected = sortOption == opt
                            FilterChip(
                                selected = selected,
                                onClick = { sortOption = opt },
                                label = { Text(opt.label, fontSize = 11.sp) },
                                shape = RoundedCornerShape(8.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = Color.White,
                                    containerColor = Color.White.copy(alpha = 0.65f)
                                )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AvailabilityFilter.entries.forEach { af ->
                                val selected = availabilityFilter == af
                                FilterChip(
                                    selected = selected,
                                    onClick = { availabilityFilter = af },
                                    label = { Text(af.label, fontSize = 11.sp) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF0F172A),
                                        selectedLabelColor = Color.White,
                                        containerColor = Color.White.copy(alpha = 0.65f)
                                    )
                                )
                            }
                        }

                        // Compact View Mode Toggle
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.7f),
                            border = BorderStroke(0.5.dp, StayDeskGlass.BorderColor)
                        ) {
                            Row(modifier = Modifier.padding(2.dp)) {
                                IconButton(
                                    onClick = { activeViewMode = CatalogViewMode.LARGE_GRID },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        Icons.Default.GridView,
                                        contentDescription = "Large Grid",
                                        tint = if (activeViewMode == CatalogViewMode.LARGE_GRID) MaterialTheme.colorScheme.primary else Color.Gray,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { activeViewMode = CatalogViewMode.MEDIUM_GRID },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        Icons.Default.GridOn,
                                        contentDescription = "Grid",
                                        tint = if (activeViewMode == CatalogViewMode.MEDIUM_GRID) MaterialTheme.colorScheme.primary else Color.Gray,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { activeViewMode = CatalogViewMode.LIST_VIEW },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        Icons.Default.ViewList,
                                        contentDescription = "List",
                                        tint = if (activeViewMode == CatalogViewMode.LIST_VIEW) MaterialTheme.colorScheme.primary else Color.Gray,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { activeViewMode = CatalogViewMode.COMPACT_DETAIL },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        Icons.Default.TableRows,
                                        contentDescription = "Compact",
                                        tint = if (activeViewMode == CatalogViewMode.COMPACT_DETAIL) MaterialTheme.colorScheme.primary else Color.Gray,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // BREADCRUMB NAVIGATION & CONTEXT ACTION ROW
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = RoundedCornerShape(12.dp),
            color = StayDeskGlass.CardColor,
            border = StayDeskGlass.cardBorder(),
            shadowElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (selectedMainMenu != null || selectedSubMenu != null) {
                        IconButton(
                            onClick = {
                                if (selectedSubMenu != null) {
                                    selectedSubMenu = null
                                } else {
                                    selectedMainMenu = null
                                }
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Text(
                        text = "Main Menu",
                        fontSize = 12.sp,
                        fontWeight = if (selectedMainMenu == null) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (selectedMainMenu == null) MaterialTheme.colorScheme.primary else Color(0xFF475569),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                selectedMainMenu = null
                                selectedSubMenu = null
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )

                    if (selectedMainMenu != null) {
                        Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF64748B), modifier = Modifier.size(16.dp))
                        Text(
                            text = selectedMainMenu!!,
                            fontSize = 12.sp,
                            fontWeight = if (selectedSubMenu == null) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (selectedSubMenu == null) MaterialTheme.colorScheme.primary else Color(0xFF475569),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { selectedSubMenu = null }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }

                    if (selectedSubMenu != null) {
                        Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF64748B), modifier = Modifier.size(16.dp))
                        Text(
                            text = selectedSubMenu!!,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }

                // Contextual Add Button
                val (addLabel, addAction) = when {
                    selectedSubMenu != null -> "+ Item" to {
                        selectedItemForEdit = null
                        showItemDialog = true
                    }
                    selectedMainMenu != null -> "+ Sub Menu" to {
                        categoryToEdit = null
                        categoryDialogParent = selectedMainMenu!!
                        showCategoryDialog = true
                    }
                    else -> "+ Main Menu" to {
                        categoryToEdit = null
                        categoryDialogParent = ""
                        showCategoryDialog = true
                    }
                }
                Button(
                    onClick = addAction,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(addLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // MAIN CONTENT LIST (3 LEVELS OR SEARCH RESULTS)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 72.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (showDirectItemsMode) {
                val heading = if (selectedSubMenu != null) {
                    "$selectedSubMenu Items (${currentLevelItems.size})"
                } else {
                    "Filtered Dishes (${currentLevelItems.size})"
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(heading, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Color(0xFF0F172A))
                        if (selectedSubMenu != null) {
                            TextButton(
                                onClick = {
                                    selectedItemForEdit = null
                                    showItemDialog = true
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Dish", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (currentLevelItems.isEmpty()) {
                    item {
                        EmptyMenuGlassCard(
                            title = if (searchQuery.isNotBlank()) "No matching dishes found" else "No dishes in $selectedSubMenu yet",
                            subtitle = if (searchQuery.isNotBlank()) "Try another search keyword or reset filters" else "Tap '+ Item' above to add dishes with photos"
                        )
                    }
                } else {
                    renderMenuItemsByViewMode(
                        items = currentLevelItems,
                        viewMode = activeViewMode,
                        onEdit = { selectedItemForEdit = it }
                    )
                }
            } else if (selectedMainMenu == null) {
                // LEVEL 1: MAIN MENUS WITH PHOTOS (Breakfast, Lunch, Dinner, ...)
                val mainPairs = mainMenuNodes.chunked(2)
                items(mainPairs, key = { it.first().id }) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { node ->
                            val subCount = menuCategories.count { it.parentMainMenu.equals(node.name, ignoreCase = true) }
                            val itemCount = foodItems.count { it.category.equals(node.name, ignoreCase = true) }
                            MenuPhotoCategoryCard(
                                title = node.name,
                                subtitle = "$subCount Sub Menus • $itemCount Items",
                                imageUrl = node.imageUrl,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    selectedMainMenu = node.name
                                    selectedSubMenu = null
                                },
                                onEditClick = {
                                    categoryToEdit = node
                                    categoryDialogParent = ""
                                    showCategoryDialog = true
                                }
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                // LEVEL 2: SUB MENUS INSIDE SELECTED MAIN MENU (e.g. Banarasi, Lakhnawi, Gujarati, South Indian)
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "$selectedMainMenu • Cuisines / Sub Menus",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = Color(0xFF0F172A)
                        )
                        TextButton(
                            onClick = {
                                selectedItemForEdit = null
                                showItemDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Item", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (subMenuNodesForCurrentMain.isEmpty() && currentLevelItems.isEmpty()) {
                    item {
                        EmptyMenuGlassCard(
                            title = "No sub menus in $selectedMainMenu yet",
                            subtitle = "Tap '+ Sub Menu' above to add cuisine categories with photos"
                        )
                    }
                } else {
                    val subPairs = subMenuNodesForCurrentMain.chunked(2)
                    items(subPairs, key = { it.first().id }) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { subNode ->
                                val itemCount = foodItems.count {
                                    it.category.equals(selectedMainMenu, ignoreCase = true) &&
                                        it.subCategory.equals(subNode.name, ignoreCase = true)
                                }
                                MenuPhotoCategoryCard(
                                    title = subNode.name,
                                    subtitle = "$itemCount Dishes",
                                    imageUrl = subNode.imageUrl,
                                    modifier = Modifier.weight(1f),
                                    onClick = { selectedSubMenu = subNode.name },
                                    onEditClick = {
                                        categoryToEdit = subNode
                                        categoryDialogParent = selectedMainMenu ?: ""
                                        showCategoryDialog = true
                                    }
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }

                    // Show any uncategorized items belonging directly to this Main Menu
                    if (currentLevelItems.isNotEmpty()) {
                        item {
                            Text(
                                "Other $selectedMainMenu Items (${currentLevelItems.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color(0xFF334155),
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        renderMenuItemsByViewMode(
                            items = currentLevelItems,
                            viewMode = activeViewMode,
                            onEdit = { selectedItemForEdit = it }
                        )
                    }
                }
            }
        }
    }

    // ADD / EDIT FOOD ITEM DIALOG
    if (showItemDialog || selectedItemForEdit != null) {
        val initial = selectedItemForEdit
        val isEditing = initial != null

        var name by remember { mutableStateOf(initial?.name ?: "") }
        var itemNumber by remember { mutableStateOf(initial?.itemNumber ?: "") }
        var priceStr by remember { mutableStateOf(initial?.price?.takeIf { it > 0 }?.toInt()?.toString() ?: "") }
        var mainCategory by remember {
            mutableStateOf(
                initial?.category?.ifBlank { selectedMainMenu ?: "Breakfast" }
                    ?: selectedMainMenu
                    ?: "Breakfast"
            )
        }
        var subCategory by remember {
            mutableStateOf(
                initial?.subCategory?.ifBlank { selectedSubMenu ?: "" }
                    ?: selectedSubMenu
                    ?: ""
            )
        }
        var unit by remember { mutableStateOf(initial?.unit?.ifBlank { "plate" } ?: "plate") }
        var description by remember { mutableStateOf(initial?.description ?: "") }
        var imageUrl by remember { mutableStateOf(initial?.imageUrl ?: "") }
        var pickedLocalUri by remember { mutableStateOf<Uri?>(null) }
        var isUploadingPhoto by remember { mutableStateOf(false) }

        val photoPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            if (uri != null) {
                pickedLocalUri = uri
                isUploadingPhoto = true
                FoodServicesRepository.uploadMenuPhoto(
                    uri = uri,
                    folder = "menu_items",
                    onSuccess = { url ->
                        imageUrl = url
                        isUploadingPhoto = false
                    },
                    onFailure = {
                        imageUrl = uri.toString()
                        isUploadingPhoto = false
                    }
                )
            }
        }

        var mainMenuExpanded by remember { mutableStateOf(false) }
        var subMenuExpanded by remember { mutableStateOf(false) }
        var unitExpanded by remember { mutableStateOf(false) }

        val mainOptions = remember(mainMenuNodes) { mainMenuNodes.map { it.name }.ifEmpty { listOf("Breakfast", "Lunch", "Dinner") } }
        val subOptions = remember(menuCategories, mainCategory) {
            menuCategories
                .filter { it.parentMainMenu.equals(mainCategory, ignoreCase = true) }
                .map { it.name }
                .distinct()
        }
        val unitList = listOf("plate", "pc", "bowl", "cup", "kg", "liter", "service")

        AlertDialog(
            onDismissRequest = {
                showItemDialog = false
                selectedItemForEdit = null
            },
            title = {
                Text(
                    if (isEditing) "Edit Dish / Item" else "Add Dish / Item",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Dish Photo Picker
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(12.dp))
                            .background(Color(0xFFF8FAFC))
                            .clickable { photoPickerLauncher.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        val previewModel: Any? = pickedLocalUri ?: resolveMenuImageModel(imageUrl)
                        if (previewModel != null) {
                            AsyncImage(
                                model = previewModel,
                                contentDescription = "Dish Photo",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                                Spacer(Modifier.height(4.dp))
                                Text("Tap to Upload Dish Photo", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (isUploadingPhoto) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = itemNumber,
                            onValueChange = { itemNumber = it },
                            label = { Text("Code #") },
                            placeholder = { Text("BN01") },
                            modifier = Modifier.weight(0.8f),
                            shape = RoundedCornerShape(8.dp),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Dish Name *") },
                            placeholder = { Text("Aloo Kachori") },
                            modifier = Modifier.weight(1.2f),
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
                            placeholder = { Text("60") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true
                        )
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

                    // Main Menu Picker
                    ExposedDropdownMenuBox(
                        expanded = mainMenuExpanded,
                        onExpandedChange = { mainMenuExpanded = !mainMenuExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = mainCategory,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Main Menu *") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(mainMenuExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        )
                        ExposedDropdownMenu(expanded = mainMenuExpanded, onDismissRequest = { mainMenuExpanded = false }) {
                            mainOptions.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat) },
                                    onClick = {
                                        mainCategory = cat
                                        mainMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // Sub Menu Picker
                    ExposedDropdownMenuBox(
                        expanded = subMenuExpanded,
                        onExpandedChange = { subMenuExpanded = !subMenuExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = subCategory.ifBlank { "General (No Sub Menu)" },
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Sub Menu (Cuisine)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(subMenuExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        )
                        ExposedDropdownMenu(expanded = subMenuExpanded, onDismissRequest = { subMenuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("General (No Sub Menu)") },
                                onClick = {
                                    subCategory = ""
                                    subMenuExpanded = false
                                }
                            )
                            subOptions.forEach { sub ->
                                DropdownMenuItem(
                                    text = { Text(sub) },
                                    onClick = {
                                        subCategory = sub
                                        subMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description (Optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isUploadingPhoto,
                    onClick = {
                        val p = priceStr.toDoubleOrNull() ?: 0.0
                        if (name.isBlank() || p <= 0.0) {
                            Toast.makeText(context, "Enter Dish Name & Price", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val finalPhoto = imageUrl.ifBlank { pickedLocalUri?.toString() ?: "" }
                        val savedItem = (initial ?: MenuItem()).copy(
                            name = name.trim(),
                            itemNumber = itemNumber.trim(),
                            price = p,
                            category = mainCategory.trim(),
                            subCategory = subCategory.trim(),
                            unit = unit,
                            description = description.trim(),
                            imageUrl = finalPhoto
                        )
                        if (isEditing) {
                            FoodServicesRepository.updateFoodItem(savedItem)
                            Toast.makeText(context, "Dish updated", Toast.LENGTH_SHORT).show()
                        } else {
                            FoodServicesRepository.addFoodItem(savedItem)
                            Toast.makeText(context, "Dish added", Toast.LENGTH_SHORT).show()
                        }
                        showItemDialog = false
                        selectedItemForEdit = null
                    }
                ) {
                    Text(if (isUploadingPhoto) "Uploading..." else "Save")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isEditing) {
                        OutlinedButton(
                            onClick = {
                                itemToDelete = initial
                                showItemDialog = false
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
                    TextButton(onClick = {
                        showItemDialog = false
                        selectedItemForEdit = null
                    }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // ADD / EDIT MAIN MENU OR SUB MENU DIALOG WITH PHOTO
    if (showCategoryDialog) {
        val editingNode = categoryToEdit
        val isSub = categoryDialogParent.isNotBlank()
        var catName by remember(editingNode) { mutableStateOf(editingNode?.name ?: "") }
        var catImageUrl by remember(editingNode) { mutableStateOf(editingNode?.imageUrl ?: "") }
        var pickedCatUri by remember(editingNode) { mutableStateOf<Uri?>(null) }
        var isUploadingCatPhoto by remember { mutableStateOf(false) }

        val catPhotoPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            if (uri != null) {
                pickedCatUri = uri
                isUploadingCatPhoto = true
                FoodServicesRepository.uploadMenuPhoto(
                    uri = uri,
                    folder = if (isSub) "sub_menus" else "main_menus",
                    onSuccess = { url ->
                        catImageUrl = url
                        isUploadingCatPhoto = false
                    },
                    onFailure = {
                        catImageUrl = uri.toString()
                        isUploadingCatPhoto = false
                    }
                )
            }
        }

        AlertDialog(
            onDismissRequest = {
                showCategoryDialog = false
                categoryToEdit = null
            },
            title = {
                val titlePrefix = if (editingNode != null) "Edit" else "Add"
                val kind = if (isSub) "Sub Menu ($categoryDialogParent)" else "Main Menu"
                Text("$titlePrefix $kind", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(12.dp))
                            .background(Color(0xFFF8FAFC))
                            .clickable { catPhotoPicker.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        val preview: Any? = pickedCatUri ?: resolveMenuImageModel(catImageUrl)
                        if (preview != null) {
                            AsyncImage(
                                model = preview,
                                contentDescription = "Category Photo",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                                Spacer(Modifier.height(4.dp))
                                Text("Tap to Upload Menu Photo", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (isUploadingCatPhoto) {
                            Box(
                                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                    }

                    OutlinedTextField(
                        value = catName,
                        onValueChange = { catName = it },
                        label = { Text(if (isSub) "Sub Menu Name *" else "Main Menu Name *") },
                        placeholder = { Text(if (isSub) "e.g. Banarasi, South Indian" else "e.g. Breakfast, Snacks") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isUploadingCatPhoto,
                    onClick = {
                        val trimmed = catName.trim()
                        if (trimmed.isBlank()) {
                            Toast.makeText(context, "Please enter menu name", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val node = (editingNode ?: MenuCategoryNode(
                            id = UUID.randomUUID().toString(),
                            displayOrder = menuCategories.size + 1
                        )).copy(
                            name = trimmed,
                            parentMainMenu = categoryDialogParent,
                            imageUrl = catImageUrl.ifBlank { pickedCatUri?.toString() ?: "" }
                        )
                        FoodServicesRepository.saveCategoryNode(node)
                        Toast.makeText(context, "$trimmed saved", Toast.LENGTH_SHORT).show()
                        showCategoryDialog = false
                        categoryToEdit = null
                    }
                ) {
                    Text(if (isUploadingCatPhoto) "Uploading..." else "Save")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (editingNode != null) {
                        OutlinedButton(
                            onClick = {
                                categoryToDelete = editingNode
                                showCategoryDialog = false
                                categoryToEdit = null
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red),
                            border = BorderStroke(1.dp, Color.Red.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                    TextButton(onClick = {
                        showCategoryDialog = false
                        categoryToEdit = null
                    }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // DELETE ITEM CONFIRMATION DIALOG
    if (itemToDelete != null) {
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Delete Dish?", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to delete '${itemToDelete!!.name}'?") },
            confirmButton = {
                Button(
                    onClick = {
                        FoodServicesRepository.deleteFoodItem(itemToDelete!!.id)
                        Toast.makeText(context, "Dish deleted", Toast.LENGTH_SHORT).show()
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

    // DELETE CATEGORY CONFIRMATION DIALOG
    if (categoryToDelete != null) {
        AlertDialog(
            onDismissRequest = { categoryToDelete = null },
            title = { Text("Delete Menu Category?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove '${categoryToDelete!!.name}' from the menu?") },
            confirmButton = {
                Button(
                    onClick = {
                        val target = categoryToDelete!!
                        FoodServicesRepository.deleteCategoryNode(target.id)
                        if (selectedMainMenu.equals(target.name, ignoreCase = true)) {
                            selectedMainMenu = null
                            selectedSubMenu = null
                        } else if (selectedSubMenu.equals(target.name, ignoreCase = true)) {
                            selectedSubMenu = null
                        }
                        Toast.makeText(context, "${target.name} removed", Toast.LENGTH_SHORT).show()
                        categoryToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { categoryToDelete = null }) { Text("Cancel") }
            }
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.renderMenuItemsByViewMode(
    items: List<MenuItem>,
    viewMode: CatalogViewMode,
    onEdit: (MenuItem) -> Unit
) {
    when (viewMode) {
        CatalogViewMode.LARGE_GRID -> {
            items(items, key = { it.id }) { item ->
                LargeGridCatalogCard(item = item, onEdit = { onEdit(item) })
            }
        }
        CatalogViewMode.MEDIUM_GRID -> {
            val paired = items.chunked(2)
            items(paired, key = { it.first().id }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MediumGridCatalogCard(
                        item = pair[0],
                        onEdit = { onEdit(pair[0]) },
                        modifier = Modifier.weight(1f)
                    )
                    if (pair.size > 1) {
                        MediumGridCatalogCard(
                            item = pair[1],
                            onEdit = { onEdit(pair[1]) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        CatalogViewMode.LIST_VIEW -> {
            items(items, key = { it.id }) { item ->
                ListCatalogCard(item = item, onEdit = { onEdit(item) })
            }
        }
        CatalogViewMode.COMPACT_DETAIL -> {
            items(items, key = { it.id }) { item ->
                CompactDetailCatalogRow(item = item, onEdit = { onEdit(item) })
            }
        }
    }
}

@Composable
fun MenuPhotoCategoryCard(
    title: String,
    subtitle: String,
    imageUrl: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onEditClick: () -> Unit
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        border = StayDeskGlass.cardBorder()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(115.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                val model = resolveMenuImageModel(imageUrl)
                if (model != null) {
                    AsyncImage(
                        model = model,
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        Icons.Default.RestaurantMenu,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(38.dp)
                    )
                }

                // Subtle top-right Edit Photo button
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.25f))
                            )
                        )
                )

                Surface(
                    onClick = onEditClick,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "Edit $title",
                            tint = Color(0xFF0F172A),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = Color(0xFF0F172A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF475569),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun EmptyMenuGlassCard(title: String, subtitle: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        border = StayDeskGlass.cardBorder(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(28.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.RestaurantMenu, null, modifier = Modifier.size(44.dp), tint = Color(0xFF64748B))
            Text(title, color = Color(0xFF0F172A), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color(0xFF475569), fontSize = 12.sp)
        }
    }
}

// 1. LARGE GRID CARD COMPOSABLE
@Composable
fun LargeGridCatalogCard(
    item: MenuItem,
    onEdit: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        border = StayDeskGlass.cardBorder()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                val model = resolveMenuImageModel(item.imageUrl)
                if (model != null) {
                    AsyncImage(
                        model = model,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Fastfood,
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
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        if (item.itemNumber.isNotBlank()) {
                            Surface(
                                color = Color(0xFFE2E8F0),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Text("#${item.itemNumber}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF475569), modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                            }
                        }
                        Text(item.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF0F172A))
                    }

                    Switch(
                        checked = item.isAvailable,
                        onCheckedChange = { FoodServicesRepository.toggleAvailability(item.id) },
                        modifier = Modifier.scale(0.75f)
                    )
                }

                val pathLabel = listOf(item.category, item.subCategory).filter { it.isNotBlank() }.joinToString(" › ")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "$pathLabel • ₹ ${item.price.toInt()} / ${item.unit}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )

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
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        border = StayDeskGlass.cardBorder()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(95.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                val model = resolveMenuImageModel(item.imageUrl)
                if (model != null) {
                    AsyncImage(
                        model = model,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Fastfood,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF0F172A), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    onEdit: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        border = StayDeskGlass.cardBorder()
    ) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    modifier = Modifier.size(56.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                ) {
                    val model = resolveMenuImageModel(item.imageUrl)
                    if (model != null) {
                        AsyncImage(
                            model = model,
                            contentDescription = item.name,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Fastfood,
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
                        Text(item.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF0F172A), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val pathLabel = listOf(item.category, item.subCategory).filter { it.isNotBlank() }.joinToString(" › ")
                    Text("$pathLabel • ₹ ${item.price.toInt()} / ${item.unit}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    if (item.description.isNotBlank()) {
                        Text(item.description, fontSize = 11.sp, color = Color(0xFF475569), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = item.isAvailable,
                    onCheckedChange = { FoodServicesRepository.toggleAvailability(item.id) },
                    modifier = Modifier.scale(0.75f)
                )
                IconButton(onClick = onEdit, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color.Gray, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// 4. COMPACT DETAIL ROW COMPOSABLE (WITH MINI PHOTO)
@Composable
fun CompactDetailCatalogRow(
    item: MenuItem,
    onEdit: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        border = StayDeskGlass.cardBorder()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    modifier = Modifier.size(32.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                ) {
                    val model = resolveMenuImageModel(item.imageUrl)
                    if (model != null) {
                        AsyncImage(
                            model = model,
                            contentDescription = item.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Fastfood, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                if (item.itemNumber.isNotBlank()) {
                    Surface(
                        color = Color(0xFFE2E8F0),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text("#${item.itemNumber}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF475569), modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                    }
                }
                Text(item.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF0F172A), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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

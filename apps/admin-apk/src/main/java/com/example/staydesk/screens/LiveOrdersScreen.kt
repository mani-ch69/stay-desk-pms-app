package com.example.staydesk.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.staydesk.data.FoodServicesRepository
import com.example.staydesk.data.OrdersRepository
import com.example.staydesk.data.RoomRepository
import com.example.staydesk.data.model.MenuItem
import com.example.staydesk.data.model.Order
import com.example.staydesk.data.model.OrderItem
import com.example.staydesk.data.model.OrderStatus
import com.example.staydesk.data.model.StatusUpdate
import com.example.staydesk.ui.theme.StayDeskGlass
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveOrdersScreen() {
    val context = LocalContext.current
    val liveOrders by OrdersRepository.orders.collectAsState()
    val foodItems by FoodServicesRepository.foodItems.collectAsState()
    val menuCategories by FoodServicesRepository.menuCategories.collectAsState()
    val rooms by RoomRepository.rooms.collectAsState()

    var selectedSection by remember { mutableStateOf("MenuItems") } // "MenuItems" or "LiveOrders"
    var selectedStatusFilter by remember { mutableStateOf("All") }
    var menuSearchQuery by remember { mutableStateOf("") }
    var selectedMainMenuFilter by remember { mutableStateOf("All") }
    var selectedSubMenuFilter by remember { mutableStateOf("All") }

    // Draft quantities keyed by MenuItem.id so user can add items from Orders -> Restaurant Items OR Get Order dialog
    val draftQuantities = remember { mutableStateMapOf<String, Int>() }
    var showManualOrderDialog by remember { mutableStateOf(false) }

    val filterOptions = listOf("All", "Pending", "Accepted", "Delivered", "Cancelled")

    val filteredOrders = remember(liveOrders, selectedStatusFilter) {
        liveOrders.filter { order ->
            when (selectedStatusFilter) {
                "Pending" -> order.status == OrderStatus.PENDING || order.status == OrderStatus.CART_DRAFT
                "Accepted" -> order.status == OrderStatus.ACCEPTED || order.status == OrderStatus.PROCESSING || order.status == OrderStatus.READY
                "Delivered" -> order.status == OrderStatus.DELIVERED || order.status == OrderStatus.PICKED_UP || order.status == OrderStatus.ARRIVED
                "Cancelled" -> order.status == OrderStatus.CANCELLED || order.status == OrderStatus.NOT_ACCEPTED
                else -> true
            }
        }
    }

    val mainMenuOptions = remember(menuCategories, foodItems) {
        val fromNodes = menuCategories.filter { it.parentMainMenu.isBlank() }.map { it.name }
        val fromItems = foodItems.map { it.category.trim() }.filter { it.isNotBlank() }
        listOf("All") + (fromNodes + fromItems).distinct()
    }

    val subMenuOptions = remember(menuCategories, foodItems, selectedMainMenuFilter) {
        val fromNodes = menuCategories
            .filter {
                it.parentMainMenu.isNotBlank() &&
                    (selectedMainMenuFilter == "All" || it.parentMainMenu.equals(selectedMainMenuFilter, ignoreCase = true))
            }
            .map { it.name }
        val fromItems = foodItems
            .filter {
                it.subCategory.isNotBlank() &&
                    (selectedMainMenuFilter == "All" || it.category.equals(selectedMainMenuFilter, ignoreCase = true))
            }
            .map { it.subCategory.trim() }
        listOf("All") + (fromNodes + fromItems).distinct()
    }

    val filteredMenuItems = remember(foodItems, menuSearchQuery, selectedMainMenuFilter, selectedSubMenuFilter) {
        foodItems.filter { item ->
            val matchesMain = selectedMainMenuFilter == "All" || item.category.equals(selectedMainMenuFilter, ignoreCase = true)
            val matchesSub = selectedSubMenuFilter == "All" || item.subCategory.equals(selectedSubMenuFilter, ignoreCase = true)
            val matchesSearch = menuSearchQuery.isBlank() ||
                item.name.contains(menuSearchQuery, ignoreCase = true) ||
                item.category.contains(menuSearchQuery, ignoreCase = true) ||
                item.subCategory.contains(menuSearchQuery, ignoreCase = true) ||
                item.itemNumber.contains(menuSearchQuery, ignoreCase = true)
            matchesMain && matchesSub && matchesSearch
        }.sortedWith(compareByDescending<MenuItem> { it.isAvailable }.thenBy { it.name.lowercase() })
    }

    val draftItemsCount = draftQuantities.values.sum()
    val draftTotalAmount = remember(draftQuantities.toMap(), foodItems) {
        draftQuantities.entries.sumOf { (id, qty) ->
            val price = foodItems.find { it.id == id }?.price ?: 0.0
            price * qty
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // HEADER + GET ORDER BUTTON + TABS
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StayDeskGlass.HeaderColor)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Restaurant Food Orders",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = "Menu items & live / manual orders",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }

                    Button(
                        onClick = { showManualOrderDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Get Order", tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Get Order", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
                    }
                }

                // SECTION SWITCHER: RESTAURANT ITEMS vs LIVE ORDERS
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isMenuSelected = selectedSection == "MenuItems"
                    Surface(
                        onClick = { selectedSection = "MenuItems" },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMenuSelected) MaterialTheme.colorScheme.primary else StayDeskGlass.CardColor,
                        border = if (isMenuSelected) null else StayDeskGlass.cardBorder()
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.RestaurantMenu,
                                contentDescription = null,
                                tint = if (isMenuSelected) Color.White else Color(0xFF0F172A),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Restaurant Items (${foodItems.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isMenuSelected) Color.White else Color(0xFF0F172A),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    val isOrdersSelected = selectedSection == "LiveOrders"
                    Surface(
                        onClick = { selectedSection = "LiveOrders" },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isOrdersSelected) MaterialTheme.colorScheme.primary else StayDeskGlass.CardColor,
                        border = if (isOrdersSelected) null else StayDeskGlass.cardBorder()
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.ReceiptLong,
                                contentDescription = null,
                                tint = if (isOrdersSelected) Color.White else Color(0xFF0F172A),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Live Orders (${liveOrders.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isOrdersSelected) Color.White else Color(0xFF0F172A),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (selectedSection == "MenuItems") {
                    CompactGlassSearchBar(
                        value = menuSearchQuery,
                        onValueChange = { menuSearchQuery = it },
                        placeholder = "Search restaurant items...",
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Main Menu Chips
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        mainMenuOptions.forEach { mainName ->
                            val selected = selectedMainMenuFilter == mainName
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedMainMenuFilter = mainName
                                    selectedSubMenuFilter = "All"
                                },
                                label = { Text(mainName, fontSize = 11.sp) },
                                shape = RoundedCornerShape(8.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = Color.White,
                                    containerColor = Color.White.copy(alpha = 0.7f)
                                )
                            )
                        }
                    }

                    // Sub Menu Chips (when available)
                    if (subMenuOptions.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            subMenuOptions.forEach { subName ->
                                val selected = selectedSubMenuFilter == subName
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedSubMenuFilter = subName },
                                    label = { Text(subName, fontSize = 11.sp) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF0F172A),
                                        selectedLabelColor = Color.White,
                                        containerColor = Color.White.copy(alpha = 0.6f)
                                    )
                                )
                            }
                        }
                    }
                } else {
                    // ORDER STATUS FILTER CHIPS
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filterOptions) { filter ->
                            val isSelected = selectedStatusFilter == filter
                            val chipColor = when (filter) {
                                "Pending" -> Color(0xFFF59E0B)
                                "Accepted" -> Color(0xFF0066FF)
                                "Delivered" -> Color(0xFF16A34A)
                                "Cancelled" -> Color(0xFFDC2626)
                                else -> Color(0xFF0F172A)
                            }
                            Surface(
                                onClick = { selectedStatusFilter = filter },
                                shape = RoundedCornerShape(20.dp),
                                color = if (isSelected) chipColor else Color.White.copy(alpha = 0.7f),
                                border = if (isSelected) null else StayDeskGlass.cardBorder()
                            ) {
                                Text(
                                    text = filter,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else Color(0xFF475569),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = StayDeskGlass.BorderColor, thickness = 1.dp)

            if (selectedSection == "MenuItems") {
                if (filteredMenuItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.RestaurantMenu, null, modifier = Modifier.size(48.dp), tint = Color(0xFF64748B))
                            Text("No restaurant items found", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF0F172A))
                            Text("Add dishes under More -> Restaurant Menu", fontSize = 12.sp, color = Color(0xFF475569))
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = if (draftItemsCount > 0) 92.dp else 72.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredMenuItems, key = { it.id }) { menuItem ->
                            val qty = draftQuantities[menuItem.id] ?: 0
                            OrderSelectableMenuItemCard(
                                item = menuItem,
                                quantity = qty,
                                onAdd = {
                                    if (menuItem.isAvailable) {
                                        draftQuantities[menuItem.id] = qty + 1
                                    } else {
                                        Toast.makeText(context, "${menuItem.name} is currently unavailable", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onRemove = {
                                    if (qty <= 1) draftQuantities.remove(menuItem.id)
                                    else draftQuantities[menuItem.id] = qty - 1
                                }
                            )
                        }
                    }
                }
            } else {
                // LIVE ORDERS LIST
                if (filteredOrders.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.ReceiptLong, null, modifier = Modifier.size(48.dp), tint = Color(0xFF64748B))
                            Text(
                                text = if (selectedStatusFilter == "All") "No food orders yet" else "No $selectedStatusFilter orders",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = "Tap '+ Get Order' to take a manual order or view Restaurant Items.",
                                fontSize = 12.sp,
                                color = Color(0xFF475569),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Button(
                                onClick = { showManualOrderDialog = true },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Take Manual Order", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(filteredOrders, key = { it.id }) { order ->
                            AdminOrderCard(
                                order = order,
                                onUpdateStatus = { newStatus ->
                                    OrdersRepository.updateOrderStatus(order.id, newStatus)
                                    Toast.makeText(context, "Order status updated to ${newStatus.name}", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                        item { Spacer(Modifier.height(80.dp)) }
                    }
                }
            }
        }

        // FLOATING DRAFT ORDER BAR (when items selected from Restaurant Items tab)
        AnimatedVisibility(
            visible = selectedSection == "MenuItems" && draftItemsCount > 0,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF0F172A),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "$draftItemsCount Item${if (draftItemsCount > 1) "s" else ""} Selected",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.sp
                        )
                        Text(
                            "₹ ${draftTotalAmount.toInt()}",
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            fontSize = 17.sp
                        )
                    }
                    Button(
                        onClick = { showManualOrderDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                    ) {
                        Text("Proceed to Order", fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Default.ArrowForward, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }

    // MANUAL ORDER DIALOG (triggered by "+ Get Order" or "Proceed to Order")
    if (showManualOrderDialog) {
        ManualOrderDialog(
            foodItems = foodItems,
            menuCategories = menuCategories,
            roomNumbers = rooms.map { it.roomNumber }.filter { it.isNotBlank() }.distinct(),
            initialQuantities = draftQuantities.toMap(),
            onDismiss = { showManualOrderDialog = false },
            onPlaceOrder = { newOrder ->
                OrdersRepository.addOrder(newOrder) { ok ->
                    if (!ok) {
                        Toast.makeText(context, "Saved locally; syncing when online", Toast.LENGTH_SHORT).show()
                    }
                }
                draftQuantities.clear()
                showManualOrderDialog = false
                selectedSection = "LiveOrders"
                selectedStatusFilter = "All"
                Toast.makeText(context, "Manual order placed for ${newOrder.roomNumber}", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
fun OrderSelectableMenuItemCard(
    item: MenuItem,
    quantity: Int,
    onAdd: () -> Unit,
    onRemove: () -> Unit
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
                            Icon(Icons.Default.Fastfood, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                        }
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!item.isAvailable) {
                            Spacer(Modifier.width(6.dp))
                            Surface(color = Color(0xFFFEE2E2), shape = RoundedCornerShape(4.dp)) {
                                Text("Out", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFFDC2626), modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                            }
                        }
                    }
                    val path = listOf(item.category, item.subCategory).filter { it.isNotBlank() }.joinToString(" › ")
                    if (path.isNotBlank()) {
                        Text(path, fontSize = 11.sp, color = Color(0xFF475569), fontWeight = FontWeight.Medium)
                    }
                    Text(
                        text = "₹ ${item.price.toInt()} / ${item.unit}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            if (quantity <= 0) {
                OutlinedButton(
                    onClick = onAdd,
                    enabled = item.isAvailable,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("Add", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = quantity.toString(),
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                        IconButton(onClick = onAdd, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Add, contentDescription = "Increase", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualOrderDialog(
    foodItems: List<MenuItem>,
    menuCategories: List<com.example.staydesk.data.model.MenuCategoryNode>,
    roomNumbers: List<String>,
    initialQuantities: Map<String, Int>,
    onDismiss: () -> Unit,
    onPlaceOrder: (Order) -> Unit
) {
    val context = LocalContext.current
    val quantities = remember { mutableStateMapOf<String, Int>().apply { putAll(initialQuantities) } }

    var roomOrTable by remember { mutableStateOf(roomNumbers.firstOrNull() ?: "Walk-in / Table 1") }
    var guestName by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("Cash on Delivery") }

    var searchQuery by remember { mutableStateOf("") }
    var selectedMainMenu by remember { mutableStateOf("All") }
    var selectedSubMenu by remember { mutableStateOf("All") }

    val mainMenus = remember(menuCategories, foodItems) {
        val fromNodes = menuCategories.filter { it.parentMainMenu.isBlank() }.map { it.name }
        val fromItems = foodItems.map { it.category.trim() }.filter { it.isNotBlank() }
        listOf("All") + (fromNodes + fromItems).distinct()
    }

    val subMenus = remember(menuCategories, foodItems, selectedMainMenu) {
        val fromNodes = menuCategories
            .filter {
                it.parentMainMenu.isNotBlank() &&
                    (selectedMainMenu == "All" || it.parentMainMenu.equals(selectedMainMenu, ignoreCase = true))
            }
            .map { it.name }
        val fromItems = foodItems
            .filter {
                it.subCategory.isNotBlank() &&
                    (selectedMainMenu == "All" || it.category.equals(selectedMainMenu, ignoreCase = true))
            }
            .map { it.subCategory.trim() }
        listOf("All") + (fromNodes + fromItems).distinct()
    }

    val visibleItems = remember(foodItems, searchQuery, selectedMainMenu, selectedSubMenu) {
        foodItems.filter { item ->
            val matchesMain = selectedMainMenu == "All" || item.category.equals(selectedMainMenu, ignoreCase = true)
            val matchesSub = selectedSubMenu == "All" || item.subCategory.equals(selectedSubMenu, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() ||
                item.name.contains(searchQuery, ignoreCase = true) ||
                item.category.contains(searchQuery, ignoreCase = true) ||
                item.subCategory.contains(searchQuery, ignoreCase = true)
            matchesMain && matchesSub && matchesSearch
        }.sortedWith(compareByDescending<MenuItem> { it.isAvailable }.thenBy { it.name.lowercase() })
    }

    val totalCount = quantities.values.sum()
    val subtotal = quantities.entries.sumOf { (id, qty) ->
        (foodItems.find { it.id == id }?.price ?: 0.0) * qty
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            containerColor = Color(0xFFE2ECF5),
            topBar = {
                TopAppBar(
                    title = { Text("Get Manual Order", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    },
                    actions = {
                        if (totalCount > 0) {
                            TextButton(onClick = { quantities.clear() }) {
                                Text("Clear", fontWeight = FontWeight.Bold)
                            }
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
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("$totalCount Item${if (totalCount == 1) "" else "s"}", fontSize = 12.sp, color = Color(0xFF475569))
                            Text("Total: ₹ ${subtotal.toInt()}", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color(0xFF16A34A))
                        }

                        Button(
                            onClick = {
                                if (totalCount == 0) {
                                    Toast.makeText(context, "Please add at least 1 dish", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                val orderItems = quantities.entries.mapNotNull { (id, qty) ->
                                    val menuItem = foodItems.find { it.id == id }
                                    if (menuItem != null && qty > 0) {
                                        OrderItem(
                                            menuItemId = menuItem.id,
                                            name = menuItem.name,
                                            price = menuItem.price,
                                            quantity = qty
                                        )
                                    } else null
                                }
                                val now = System.currentTimeMillis()
                                val combinedNotes = listOfNotNull(
                                    guestName.trim().takeIf { it.isNotBlank() }?.let { "Guest: $it" },
                                    notes.trim().takeIf { it.isNotBlank() }
                                ).joinToString(" • ")

                                val order = Order(
                                    id = UUID.randomUUID().toString(),
                                    roomNumber = roomOrTable.trim().ifBlank { "Walk-in" },
                                    items = orderItems,
                                    subtotal = subtotal,
                                    tax = 0.0,
                                    totalAmount = subtotal,
                                    paymentMethod = paymentMethod,
                                    status = OrderStatus.ACCEPTED,
                                    timestamp = now,
                                    notes = combinedNotes,
                                    statusHistory = listOf(StatusUpdate(OrderStatus.ACCEPTED, now))
                                )
                                onPlaceOrder(order)
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                        ) {
                            Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Place Order", fontWeight = FontWeight.Bold)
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // ROOM / TABLE & PAYMENT DETAILS CARD
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = StayDeskGlass.cardColors(),
                        elevation = StayDeskGlass.cardElevation(),
                        border = StayDeskGlass.cardBorder()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Order Destination & Payment", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF0F172A))

                            // Quick Room / Walk-in Chips
                            val targetChips = listOf("Walk-in / Table 1", "Table 2") + roomNumbers
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                targetChips.distinct().forEach { chip ->
                                    val isSel = roomOrTable == chip
                                    FilterChip(
                                        selected = isSel,
                                        onClick = { roomOrTable = chip },
                                        label = { Text(if (chip.all { it.isDigit() }) "Room $chip" else chip, fontSize = 11.sp) }
                                    )
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = roomOrTable,
                                    onValueChange = { roomOrTable = it },
                                    label = { Text("Room / Table *") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                OutlinedTextField(
                                    value = guestName,
                                    onValueChange = { guestName = it },
                                    label = { Text("Guest Name") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("Cash on Delivery", "UPI / QR", "Add to Room Bill").forEach { mode ->
                                    FilterChip(
                                        selected = paymentMethod == mode,
                                        onClick = { paymentMethod = mode },
                                        label = { Text(mode, fontSize = 11.sp) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Kitchen Note (Optional)") },
                                placeholder = { Text("e.g. Less spicy, extra butter") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                    }
                }

                // SEARCH & MENU FILTERS
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactGlassSearchBar(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Search dish to add...",
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            mainMenus.forEach { main ->
                                FilterChip(
                                    selected = selectedMainMenu == main,
                                    onClick = {
                                        selectedMainMenu = main
                                        selectedSubMenu = "All"
                                    },
                                    label = { Text(main, fontSize = 11.sp) }
                                )
                            }
                        }

                        if (subMenus.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                subMenus.forEach { sub ->
                                    FilterChip(
                                        selected = selectedSubMenu == sub,
                                        onClick = { selectedSubMenu = sub },
                                        label = { Text(sub, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }
                }

                // MENU DISHES WITH PHOTO & QUANTITY STEPPER
                items(visibleItems, key = { it.id }) { item ->
                    val qty = quantities[item.id] ?: 0
                    OrderSelectableMenuItemCard(
                        item = item,
                        quantity = qty,
                        onAdd = {
                            if (item.isAvailable) {
                                quantities[item.id] = qty + 1
                            } else {
                                Toast.makeText(context, "${item.name} is unavailable", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onRemove = {
                            if (qty <= 1) quantities.remove(item.id)
                            else quantities[item.id] = qty - 1
                        }
                    )
                }

                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
fun AdminOrderCard(
    order: Order,
    onUpdateStatus: (OrderStatus) -> Unit
) {
    val sdf = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val formattedTime = remember(order.timestamp) { sdf.format(Date(order.timestamp)) }

    val (statusLabel, statusBgColor, statusTextColor) = when (order.status) {
        OrderStatus.PENDING, OrderStatus.CART_DRAFT -> Triple("PENDING", Color(0xFFFFFBEB), Color(0xFFD97706))
        OrderStatus.ACCEPTED, OrderStatus.PROCESSING, OrderStatus.READY -> Triple("ACCEPTED", Color(0xFFEFF6FF), Color(0xFF0066FF))
        OrderStatus.DELIVERED, OrderStatus.PICKED_UP, OrderStatus.ARRIVED -> Triple("COMPLETED", Color(0xFFF0FDF4), Color(0xFF16A34A))
        else -> Triple("CANCELLED", Color(0xFFFEF2F2), Color(0xFFDC2626))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = StayDeskGlass.cardColors(),
        elevation = StayDeskGlass.cardElevation(),
        border = StayDeskGlass.cardBorder()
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Default.DinnerDining,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        val destText = when {
                            order.roomNumber.isBlank() -> "Order #${order.id.take(6).uppercase()}"
                            order.roomNumber.startsWith("Room", ignoreCase = true) ||
                                order.roomNumber.startsWith("Table", ignoreCase = true) ||
                                order.roomNumber.startsWith("Walk", ignoreCase = true) -> order.roomNumber
                            else -> "Room ${order.roomNumber}"
                        }
                        Text(
                            text = destText,
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = "$formattedTime • #${order.id.take(6).uppercase()} • ${order.paymentMethod}",
                            fontSize = 11.sp,
                            color = Color(0xFF475569)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusBgColor,
                    border = BorderStroke(1.dp, statusTextColor.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = statusLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusTextColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 1.dp)

            if (order.items.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    order.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${item.quantity}x ${item.name}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = "₹${(item.price * item.quantity).toInt()}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F172A)
                            )
                        }
                    }
                }
            } else {
                Text("Food Items Details", fontSize = 12.sp, color = Color.Gray)
            }

            if (order.notes.isNotBlank()) {
                Surface(
                    color = Color(0xFFFFFBEB),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Note: ${order.notes}",
                        fontSize = 11.sp,
                        color = Color(0xFF92400E),
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 1.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Total Amount", fontSize = 10.sp, color = Color(0xFF475569))
                    Text("₹${order.totalAmount.toInt()}", fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color(0xFF16A34A))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (order.status == OrderStatus.PENDING || order.status == OrderStatus.CART_DRAFT) {
                        OutlinedButton(
                            onClick = { onUpdateStatus(OrderStatus.CANCELLED) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFFDC2626)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626))
                        ) {
                            Text("Cancel", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = { onUpdateStatus(OrderStatus.ACCEPTED) },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF))
                        ) {
                            Text("Accept Order", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else if (order.status == OrderStatus.ACCEPTED || order.status == OrderStatus.PROCESSING || order.status == OrderStatus.READY) {
                        Button(
                            onClick = { onUpdateStatus(OrderStatus.DELIVERED) },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                        ) {
                            Text("Mark Delivered", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

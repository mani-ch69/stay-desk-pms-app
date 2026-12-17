package com.example.staydesk.data

import android.net.Uri
import com.example.staydesk.data.model.MenuCategoryNode
import com.example.staydesk.data.model.MenuItem
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

object FoodServicesRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private var itemsDb: DatabaseReference? = null
    private var categoriesDb: DatabaseReference? = null

    private val _foodItems = MutableStateFlow<List<MenuItem>>(emptyList())
    val foodItems: StateFlow<List<MenuItem>> = _foodItems.asStateFlow()

    private val _menuCategories = MutableStateFlow<List<MenuCategoryNode>>(emptyList())
    val menuCategories: StateFlow<List<MenuCategoryNode>> = _menuCategories.asStateFlow()

    private var itemsListener: ValueEventListener? = null
    private var categoriesListener: ValueEventListener? = null
    private var activeHotelId: String? = null
    private val seededHotels = ConcurrentHashMap.newKeySet<String>()

    fun startListening(hotelId: String) {
        val uid = hotelId.ifBlank { HotelSession.hotelId.value ?: "Ganga_Homes_001" }
        if (activeHotelId == uid && itemsListener != null && categoriesListener != null) return

        stopListening()
        activeHotelId = uid

        val hotelRef = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(uid)
        val foodRef = hotelRef.child("food_services")
        val catRef = hotelRef.child("food_menu_categories")
        itemsDb = foodRef
        categoriesDb = catRef
        foodRef.keepSynced(true)
        catRef.keepSynced(true)

        itemsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { child ->
                    try {
                        child.getValue(MenuItem::class.java)
                    } catch (e: Exception) {
                        android.util.Log.e("FoodServicesRepo", "Failed to parse menu item ${child.key}", e)
                        null
                    }
                }
                if (list.isEmpty() && seededHotels.add("${uid}_items")) {
                    seedDefaultMenuItems(foodRef)
                } else {
                    _foodItems.value = list
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }

        categoriesListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { child ->
                    try {
                        child.getValue(MenuCategoryNode::class.java)
                    } catch (e: Exception) {
                        android.util.Log.e("FoodServicesRepo", "Failed to parse category ${child.key}", e)
                        null
                    }
                }.sortedBy { it.displayOrder }
                if (list.isEmpty() && seededHotels.add("${uid}_categories")) {
                    seedDefaultCategories(catRef)
                    seedDefaultMenuItems(foodRef)
                } else {
                    _menuCategories.value = list
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }

        foodRef.addValueEventListener(itemsListener!!)
        catRef.addValueEventListener(categoriesListener!!)
    }

    private fun seedDefaultCategories(catRef: DatabaseReference) {
        val defaults = listOf(
            // Main Menus
            MenuCategoryNode(id = "main_breakfast", name = "Breakfast", parentMainMenu = "", imageUrl = "drawable://menu_breakfast", displayOrder = 1),
            MenuCategoryNode(id = "main_lunch", name = "Lunch", parentMainMenu = "", imageUrl = "drawable://menu_lunch", displayOrder = 2),
            MenuCategoryNode(id = "main_dinner", name = "Dinner", parentMainMenu = "", imageUrl = "drawable://menu_dinner", displayOrder = 3),
            // Breakfast Sub Menus
            MenuCategoryNode(id = "sub_bf_banarasi", name = "Banarasi", parentMainMenu = "Breakfast", imageUrl = "drawable://sub_banarasi", displayOrder = 1),
            MenuCategoryNode(id = "sub_bf_lakhnawi", name = "Lakhnawi", parentMainMenu = "Breakfast", imageUrl = "drawable://sub_lakhnawi", displayOrder = 2),
            MenuCategoryNode(id = "sub_bf_gujarati", name = "Gujarati", parentMainMenu = "Breakfast", imageUrl = "drawable://sub_gujarati", displayOrder = 3),
            MenuCategoryNode(id = "sub_bf_south_indian", name = "South Indian", parentMainMenu = "Breakfast", imageUrl = "drawable://sub_south_indian", displayOrder = 4),
            // Lunch Sub Menus
            MenuCategoryNode(id = "sub_ln_banarasi", name = "Banarasi", parentMainMenu = "Lunch", imageUrl = "drawable://sub_banarasi", displayOrder = 1),
            MenuCategoryNode(id = "sub_ln_lakhnawi", name = "Lakhnawi", parentMainMenu = "Lunch", imageUrl = "drawable://sub_lakhnawi", displayOrder = 2),
            MenuCategoryNode(id = "sub_ln_gujarati", name = "Gujarati", parentMainMenu = "Lunch", imageUrl = "drawable://sub_gujarati", displayOrder = 3),
            MenuCategoryNode(id = "sub_ln_south_indian", name = "South Indian", parentMainMenu = "Lunch", imageUrl = "drawable://sub_south_indian", displayOrder = 4),
            // Dinner Sub Menus
            MenuCategoryNode(id = "sub_dn_banarasi", name = "Banarasi", parentMainMenu = "Dinner", imageUrl = "drawable://sub_banarasi", displayOrder = 1),
            MenuCategoryNode(id = "sub_dn_lakhnawi", name = "Lakhnawi", parentMainMenu = "Dinner", imageUrl = "drawable://sub_lakhnawi", displayOrder = 2),
            MenuCategoryNode(id = "sub_dn_gujarati", name = "Gujarati", parentMainMenu = "Dinner", imageUrl = "drawable://sub_gujarati", displayOrder = 3),
            MenuCategoryNode(id = "sub_dn_south_indian", name = "South Indian", parentMainMenu = "Dinner", imageUrl = "drawable://sub_south_indian", displayOrder = 4)
        )
        _menuCategories.value = defaults
        defaults.forEach { node ->
            catRef.child(node.id).setValue(node)
        }
    }

    private fun seedDefaultMenuItems(foodRef: DatabaseReference) {
        val defaults = listOf(
            MenuItem(
                id = "seed_bf_banarasi_kachori",
                itemNumber = "BN01",
                name = "Aloo Kachori",
                price = 60.0,
                unit = "plate",
                category = "Breakfast",
                subCategory = "Banarasi",
                description = "Hot crispy khasta aloo kachori with tangy chutney",
                imageUrl = "drawable://item_aloo_kachori"
            ),
            MenuItem(
                id = "seed_bf_banarasi_puri",
                itemNumber = "BN02",
                name = "Puri Sabji",
                price = 80.0,
                unit = "plate",
                category = "Breakfast",
                subCategory = "Banarasi",
                description = "Puffed golden puris with spiced Banarasi aloo sabzi",
                imageUrl = "drawable://item_puri_sabji"
            ),
            MenuItem(
                id = "seed_bf_banarasi_jalebi",
                itemNumber = "BN03",
                name = "Jalebi",
                price = 50.0,
                unit = "plate",
                category = "Breakfast",
                subCategory = "Banarasi",
                description = "Crispy hot saffron jalebi",
                imageUrl = "drawable://item_jalebi"
            )
        )
        val existingIds = _foodItems.value.map { it.id }.toSet()
        val missingDefaults = defaults.filterNot { it.id in existingIds }
        if (missingDefaults.isNotEmpty()) {
            _foodItems.value = (_foodItems.value + missingDefaults).distinctBy { it.id }
            missingDefaults.forEach { item ->
                foodRef.child(item.id).setValue(item)
            }
        }
    }

    private fun stopListening() {
        itemsListener?.let { itemsDb?.removeEventListener(it) }
        categoriesListener?.let { categoriesDb?.removeEventListener(it) }
        itemsListener = null
        categoriesListener = null
        activeHotelId = null
    }

    fun addFoodItem(item: MenuItem) {
        val hId = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("food_services")
        targetDb.child(item.id).setValue(item)
    }

    fun updateFoodItem(item: MenuItem) {
        val hId = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("food_services")
        targetDb.child(item.id).setValue(item)
    }

    fun deleteFoodItem(id: String) {
        val hId = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("food_services")
        targetDb.child(id).removeValue()
    }

    fun toggleAvailability(id: String) {
        val item = _foodItems.value.find { it.id == id }
        item?.let {
            val hId = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
            val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("food_services")
            targetDb.child(id).child("isAvailable").setValue(!it.isAvailable)
        }
    }

    fun saveCategoryNode(node: MenuCategoryNode) {
        val hId = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("food_menu_categories")
        targetDb.child(node.id).setValue(node)
    }

    fun deleteCategoryNode(id: String) {
        val hId = HotelSession.hotelId.value?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"
        val targetDb = FirebaseDatabase.getInstance(DB_URL).getReference("hotels").child(hId).child("food_menu_categories")
        targetDb.child(id).removeValue()
    }

    fun uploadMenuPhoto(
        uri: Uri,
        folder: String,
        onSuccess: (String) -> Unit,
        onFailure: (String) -> Unit
    ) {
        PropertyConfigRepository.uploadPhotoToStorage(uri, folder, onSuccess, onFailure)
    }

    fun clearData() {
        stopListening()
        _foodItems.value = emptyList()
        _menuCategories.value = emptyList()
    }
}

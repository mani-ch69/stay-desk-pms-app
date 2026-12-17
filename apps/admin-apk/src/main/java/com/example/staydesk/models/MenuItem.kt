package com.example.staydesk.data.model

import java.util.UUID

enum class SelectionType {
    QUANTITY,
    SINGLE_REQUEST
}

data class MenuItem(
    var id: String = UUID.randomUUID().toString(),
    var itemNumber: String = "", // e.g. ITM101, BN01
    var name: String = "",
    var price: Double = 0.0,
    var unit: String = "plate", // liter, kg, pc, plate
    var category: String = "", // Main menu: Breakfast, Lunch, Dinner, etc.
    var subCategory: String = "", // Sub menu: Banarasi, Lakhnawi, Gujarati, South Indian, etc.
    var description: String = "",
    var isAvailable: Boolean = true,
    var selectionType: SelectionType = SelectionType.QUANTITY,
    var freeLimit: Int = 0,
    var priceAfterLimit: Double = 0.0,
    var imageUrl: String = "",
    var stock: Int = -1, // -1 means infinite/menu item, >= 0 means inventory item
    var itemType: String = "RESTAURANT" // RESTAURANT or SHOP
)

/**
 * Represents either a Main Menu (parentMainMenu blank) or Sub Menu (parentMainMenu = Main Menu name),
 * each with its own cover photo.
 */
data class MenuCategoryNode(
    var id: String = UUID.randomUUID().toString(),
    var name: String = "",
    var parentMainMenu: String = "",
    var imageUrl: String = "",
    var displayOrder: Int = 0
)

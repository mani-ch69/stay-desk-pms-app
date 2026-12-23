package com.example.staydesk.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CatalogItem(
    val id: String = "",
    val name: String = "",
    val category: String = "",
    val price: Double = 0.0,
    val isAvailable: Boolean = true
)

object FoodServicesRepository {
    private val _foodItems = MutableStateFlow<List<CatalogItem>>(emptyList())
    val foodItems: StateFlow<List<CatalogItem>> = _foodItems
}
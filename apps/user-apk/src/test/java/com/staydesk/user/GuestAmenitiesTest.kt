package com.staydesk.user

import com.staydesk.user.data.model.PropertyAmenityConfig
import com.staydesk.user.data.model.RoomAmenitiesCatalog
import com.staydesk.user.data.model.RoomCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuestAmenitiesTest {

    @Test
    fun `resolvePropertyAmenities shows exact amenities configured in Admin APK`() {
        val adminAmenities = linkedMapOf(
            "Air conditioning" to PropertyAmenityConfig("Air conditioning", "All"),
            "Balcony" to PropertyAmenityConfig("Balcony", "Some", listOf("Room 101")),
            "View" to PropertyAmenityConfig("View", "All"),
            "Flat-screen TV" to PropertyAmenityConfig("Flat-screen TV", "None"),
            "Towels" to PropertyAmenityConfig("Towels", "All"),
            "Linens" to PropertyAmenityConfig("Linens", "Some", listOf("Room 102"))
        )

        val resolved = RoomAmenitiesCatalog.resolvePropertyAmenities(
            adminAmenities = adminAmenities,
            fallbackBusinessAmenities = mapOf("wifi" to true)
        )

        assertEquals(
            listOf("Air conditioning", "Balcony", "View", "Towels", "Linens"),
            resolved.map { it.label }
        )
    }

    @Test
    fun `resolveRoomAmenities respects All, Some, and None per room`() {
        val adminAmenities = linkedMapOf(
            "Air conditioning" to PropertyAmenityConfig("Air conditioning", "All"),
            "Balcony" to PropertyAmenityConfig("Balcony", "Some", listOf("Room 101")),
            "Electric kettle" to PropertyAmenityConfig("Electric kettle", "None")
        )

        val room101 = RoomCategory(
            roomCategoryId = "101",
            roomNumber = "101",
            roomType = "Room 101",
            amenities = mapOf("wifi" to true, "electricKettle" to true)
        )
        val room102 = RoomCategory(
            roomCategoryId = "102",
            roomNumber = "102",
            roomType = "Room 102",
            amenities = mapOf("wifi" to true)
        )

        assertEquals(
            listOf("Air conditioning", "Balcony"),
            RoomAmenitiesCatalog.resolveRoomAmenities(room101, adminAmenities, emptyMap()).map { it.label }
        )
        assertEquals(
            listOf("Air conditioning"),
            RoomAmenitiesCatalog.resolveRoomAmenities(room102, adminAmenities, emptyMap()).map { it.label }
        )
    }

    @Test
    fun `resolvePropertyAmenities returns empty when admin sets all amenities to None`() {
        val adminAmenities = mapOf(
            "Air conditioning" to PropertyAmenityConfig("Air conditioning", "None"),
            "View" to PropertyAmenityConfig("View", "None")
        )
        val resolved = RoomAmenitiesCatalog.resolvePropertyAmenities(
            adminAmenities = adminAmenities,
            fallbackBusinessAmenities = mapOf("wifi" to true, "airConditioning" to true)
        )
        assertTrue(resolved.isEmpty())
    }
}

package com.example.staydesk.data.model

data class LinkedPc(
    val id: String = "",
    val pcName: String = "",
    val connectedAt: Long = System.currentTimeMillis(),
    val adminName: String = ""
)

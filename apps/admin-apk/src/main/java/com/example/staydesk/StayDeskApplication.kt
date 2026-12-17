package com.example.staydesk

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.database.FirebaseDatabase

class StayDeskApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        try {
            FirebaseApp.initializeApp(this)

            // Configure persistence before any repository touches FirebaseDatabase
            try {
                val db = FirebaseDatabase.getInstance("https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app")
                db.setPersistenceEnabled(true)
                db.setPersistenceCacheSizeBytes(100 * 1024 * 1024L)
            } catch (e: Exception) {
                android.util.Log.w("StayDeskApp", "Firebase persistence already configured: ${e.message}")
            }

            com.example.staydesk.data.BusinessDetailsRepository.init(this)
            com.example.staydesk.utils.AnalyticsHelper.init(this)
            com.example.staydesk.utils.NotificationHelper.init(this)
            val hasSession = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null ||
                com.example.staydesk.utils.SecurityManager(this).isLoggedIn()
            if (hasSession) {
                com.example.staydesk.services.BookingMonitorService.start(this)
            }
        } catch (e: Exception) {
            android.util.Log.e(
                "StayDeskApp",
                "Firebase initialization failed. Ensure configuration file is present in the app module.",
                e
            )
        }
    }
}

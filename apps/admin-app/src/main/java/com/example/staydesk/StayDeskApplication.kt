package com.example.staydesk

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.database.FirebaseDatabase

class StayDeskApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        
        // Manual Firebase initialization
        try {
            com.example.staydesk.data.BusinessDetailsRepository.init(this)
            FirebaseApp.initializeApp(this)
            com.example.staydesk.utils.AnalyticsHelper.init(this)
            
            // Explicitly set database URL & 100 MB Offline Disk Cache for long-term offline usage
            val db = FirebaseDatabase.getInstance("https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app/")
            db.setPersistenceEnabled(true)
            db.setPersistenceCacheSizeBytes(100 * 1024 * 1024L) // 100 MB Offline Cache Size
        } catch (e: Exception) {
            android.util.Log.e("StayDeskApp", "Firebase initialization failed. " +
                "Ensure configuration file is present in the app module.", e)
        }
    }
}

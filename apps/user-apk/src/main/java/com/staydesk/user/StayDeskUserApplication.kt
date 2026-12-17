package com.staydesk.user

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.database.FirebaseDatabase

class StayDeskUserApplication : Application() {

    companion object {
        const val FIREBASE_PROJECT_ID = "stay-desk-pms-app"
        const val FIREBASE_APP_ID = "1:160367544031:android:e0dca576462895b1d30b6a"
        const val FIREBASE_API_KEY = "AIzaSyD9sg9lUjnG8ECyvmOnrYYt3yLyn6y3WeA"
        const val FIREBASE_DATABASE_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
        const val FIREBASE_STORAGE_BUCKET = "stay-desk-pms-app.firebasestorage.app"
        const val FIREBASE_SENDER_ID = "160367544031"
        const val FIREBASE_FUNCTIONS_REGION = "asia-southeast1"
        const val MARKETPLACE_HOTEL_ID = "ALL"
        const val DEFAULT_HOTEL_ID = MARKETPLACE_HOTEL_ID
    }

    override fun onCreate() {
        super.onCreate()
        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                val options = FirebaseOptions.Builder()
                    .setProjectId(FIREBASE_PROJECT_ID)
                    .setApplicationId(FIREBASE_APP_ID)
                    .setApiKey(FIREBASE_API_KEY)
                    .setDatabaseUrl(FIREBASE_DATABASE_URL)
                    .setStorageBucket(FIREBASE_STORAGE_BUCKET)
                    .setGcmSenderId(FIREBASE_SENDER_ID)
                    .build()
                FirebaseApp.initializeApp(this, options)
            }
            val database = FirebaseDatabase.getInstance(FIREBASE_DATABASE_URL)
            database.setPersistenceEnabled(true)
            database.setPersistenceCacheSizeBytes(50 * 1024 * 1024L)
        } catch (e: Exception) {
            Log.e("StayDeskUserApp", "Firebase initialization failed", e)
        }
    }
}

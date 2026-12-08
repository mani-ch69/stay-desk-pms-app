package com.example.staydesk.utils

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.ktx.analytics
import com.google.firebase.ktx.Firebase

object AnalyticsHelper {
    private var analytics: FirebaseAnalytics? = null

    fun init(context: Context) {
        try {
            analytics = Firebase.analytics
            analytics?.setAnalyticsCollectionEnabled(true)
        } catch (e: Exception) {
            android.util.Log.e("AnalyticsHelper", "Analytics init failed", e)
        }
    }

    fun logScreenView(screenName: String) {
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.SCREEN_NAME, screenName)
                putString(FirebaseAnalytics.Param.SCREEN_CLASS, screenName)
            }
            analytics?.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle)
        } catch (e: Exception) {
            android.util.Log.e("AnalyticsHelper", "Error logging screen view", e)
        }
    }

    fun logBookingCreated(bookingId: String, totalAmount: Double, roomType: String) {
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.TRANSACTION_ID, bookingId)
                putDouble(FirebaseAnalytics.Param.VALUE, totalAmount)
                putString(FirebaseAnalytics.Param.CURRENCY, "INR")
                putString(FirebaseAnalytics.Param.ITEM_CATEGORY, roomType)
            }
            analytics?.logEvent(FirebaseAnalytics.Event.PURCHASE, bundle)
        } catch (e: Exception) {
            android.util.Log.e("AnalyticsHelper", "Error logging booking purchase", e)
        }
    }

    fun logLogin(method: String) {
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.METHOD, method)
            }
            analytics?.logEvent(FirebaseAnalytics.Event.LOGIN, bundle)
        } catch (e: Exception) {
            android.util.Log.e("AnalyticsHelper", "Error logging login", e)
        }
    }

    fun logCustomEvent(eventName: String, params: Bundle? = null) {
        try {
            analytics?.logEvent(eventName, params)
        } catch (e: Exception) {
            android.util.Log.e("AnalyticsHelper", "Error logging custom event $eventName", e)
        }
    }

    fun setUserHotelProperty(hotelId: String) {
        try {
            analytics?.setUserProperty("hotel_id", hotelId)
        } catch (e: Exception) {
            android.util.Log.e("AnalyticsHelper", "Error setting user property", e)
        }
    }
}

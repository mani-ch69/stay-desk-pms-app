package com.example.staydesk.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import com.example.staydesk.data.HotelSession
import com.example.staydesk.utils.NotificationHelper
import com.example.staydesk.utils.SecurityManager
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps Firebase Realtime Database booking & notification listeners alive
 * in the background even when the device is locked or in a pocket.
 */
class BookingMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var keepAliveJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.init(this)
        val notification = NotificationHelper.buildMonitorServiceNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                MONITOR_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(MONITOR_NOTIFICATION_ID, notification)
        }
        startMonitoring()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startMonitoring()
        return START_STICKY
    }

    private fun startMonitoring() {
        val securityManager = SecurityManager(this)
        val hotelId = securityManager.getHotelId()?.ifBlank { "Ganga_Homes_001" } ?: "Ganga_Homes_001"

        try {
            FirebaseDatabase.getInstance(DB_URL).goOnline()
        } catch (_: Exception) {
        }
        HotelSession.setHotelId(hotelId)

        if (keepAliveJob?.isActive != true) {
            keepAliveJob = serviceScope.launch {
                while (isActive) {
                    try {
                        FirebaseDatabase.getInstance(DB_URL).goOnline()
                    } catch (_: Exception) {
                    }
                    delay(25_000L)
                }
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        try {
            val securityManager = SecurityManager(this)
            if (!securityManager.isLoggedIn()) return
            val restartIntent = Intent(applicationContext, BookingMonitorService::class.java)
            val pending = PendingIntent.getService(
                applicationContext,
                2001,
                restartIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarmManager = getSystemService(ALARM_SERVICE) as? AlarmManager
            alarmManager?.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 1_500L,
                pending
            )
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        keepAliveJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val MONITOR_NOTIFICATION_ID = 7001
        private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"

        fun start(context: Context) {
            try {
                val intent = Intent(context.applicationContext, BookingMonitorService::class.java)
                context.applicationContext.startForegroundService(intent)
            } catch (_: Exception) {
                // Background start may be restricted on some OS states; Activity start will retry
            }
        }

        fun stop(context: Context) {
            try {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, BookingMonitorService::class.java)
                )
            } catch (_: Exception) {
            }
        }
    }
}

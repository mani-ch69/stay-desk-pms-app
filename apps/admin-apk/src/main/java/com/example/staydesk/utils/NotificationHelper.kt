package com.example.staydesk.utils

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.staydesk.AdminActivity
import com.example.staydesk.R
import com.example.staydesk.data.model.Booking
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Configures StayDesk's custom notification channel with the cash-register "ka-ching" sound
 * and posts lock-screen-visible Android system notifications for incoming bookings & alerts.
 */
object NotificationHelper {
    private val LEGACY_CHANNEL_IDS = listOf("staydesk_alerts_kaching_v1", "staydesk_alerts_kaching_v2")
    const val CHANNEL_ID = "staydesk_alerts_kaching_v3"
    const val CHANNEL_NAME = "StayDesk Alerts"

    const val SERVICE_CHANNEL_ID = "staydesk_background_sync_v1"
    const val SERVICE_CHANNEL_NAME = "StayDesk Live Booking Monitor"

    const val EXTRA_OPEN_TAB = "open_tab"
    const val TAB_BOOKINGS = "reservations"

    @Volatile
    private var appContext: Context? = null

    private val recentBookingAlerts = ConcurrentHashMap<String, Long>()

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        ensureNotificationChannel(app)
        ensureServiceChannel(app)
    }

    fun getSoundUri(context: Context): Uri {
        return Uri.parse(
            "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/${R.raw.cash_register_purchase}"
        )
    }

    fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        LEGACY_CHANNEL_IDS.forEach { oldId ->
            if (manager.getNotificationChannel(oldId) != null) {
                manager.deleteNotificationChannel(oldId)
            }
        }

        val soundUri = getSoundUri(context)
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .build()

        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null || existing.sound != soundUri || existing.importance < NotificationManager.IMPORTANCE_HIGH) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Realtime User APK booking & order alerts with StayDesk notification sound"
                setSound(soundUri, audioAttributes)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 250L, 120L, 250L)
                enableLights(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun ensureServiceChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(SERVICE_CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                SERVICE_CHANNEL_ID,
                SERVICE_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Keeps live booking alerts active when the phone is locked"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun buildMonitorServiceNotification(context: Context): Notification {
        ensureServiceChannel(context)
        val intent = Intent(context, AdminActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, SERVICE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("StayDesk Live Alerts Active")
            .setContentText("Monitoring incoming User APK bookings")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun showNewBookingNotification(booking: Booking) {
        val context = appContext ?: return
        if (!hasNotificationPermission(context)) return

        val bookingNumberKey = booking.bookingNumber.ifBlank { booking.id }
        val now = System.currentTimeMillis()
        recentBookingAlerts[bookingNumberKey] = now
        pruneOldAlerts(now)

        val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val guestName = booking.guestName.ifBlank { "Guest" }
        val roomLabel = booking.roomType.ifBlank { "Room ${booking.roomNumber}" }
        val nights = if (booking.checkInDate > 0L && booking.checkOutDate > booking.checkInDate) {
            ((booking.checkOutDate - booking.checkInDate) / 86_400_000L).toInt().coerceAtLeast(1)
        } else 1
        val checkInStr = if (booking.checkInDate > 0L) dateFormat.format(Date(booking.checkInDate)) else ""
        val checkOutStr = if (booking.checkOutDate > 0L) dateFormat.format(Date(booking.checkOutDate)) else ""
        val amountStr = if (booking.totalAmount > 0.0) "₹${booking.totalAmount.toInt()}" else "Pay at Desk"

        val title = "New Booking • $guestName"
        val summary = "BK# $bookingNumberKey • $roomLabel • $amountStr"
        val details = buildString {
            append("New Booking")
            if (booking.bookingAgent.isNotBlank()) append(" (${booking.bookingAgent})")
            append("\nGuest: $guestName")
            if (booking.guestPhone.isNotBlank()) append(" • ${booking.guestPhone}")
            append("\nBooking ID: #$bookingNumberKey")
            append("\nRoom: $roomLabel (${booking.roomNumber}) • ${booking.roomQuantity} Room(s)")
            if (checkInStr.isNotEmpty() && checkOutStr.isNotEmpty()) {
                append("\nStay: $checkInStr → $checkOutStr ($nights Night${if (nights > 1) "s" else ""})")
            }
            append("\nGuests: ${booking.numberOfGuests} • Total: $amountStr")
            if (booking.paymentMode.isNotBlank()) append(" (${booking.paymentMode})")
        }

        dispatchAlertNotification(
            context = context,
            title = title,
            collapsedText = summary,
            expandedText = details,
            subText = booking.bookingAgent.ifBlank { "User APK" },
            notificationKey = "booking_$bookingNumberKey",
            openTab = TAB_BOOKINGS
        )
    }

    fun wasBookingRecentlyNotified(text: String): Boolean {
        val now = System.currentTimeMillis()
        pruneOldAlerts(now)
        if (text.isBlank()) return false
        return recentBookingAlerts.keys.any { key ->
            key.isNotBlank() && text.contains(key, ignoreCase = true)
        }
    }

    fun showSystemNotification(title: String, message: String, notificationKey: String) {
        val context = appContext ?: return
        if (!hasNotificationPermission(context)) return

        dispatchAlertNotification(
            context = context,
            title = title.ifBlank { "StayDesk Alert" },
            collapsedText = message,
            expandedText = message,
            subText = null,
            notificationKey = notificationKey,
            openTab = null
        )
    }

    private fun dispatchAlertNotification(
        context: Context,
        title: String,
        collapsedText: String,
        expandedText: String,
        subText: String?,
        notificationKey: String,
        openTab: String?
    ) {
        ensureNotificationChannel(context)
        acquireShortWakeLock(context)

        val intent = Intent(context, AdminActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (openTab != null) {
                putExtra(EXTRA_OPEN_TAB, openTab)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationKey.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(collapsedText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setSound(getSoundUri(context))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (!subText.isNullOrBlank()) {
            builder.setSubText(subText)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationKey.hashCode(), builder.build())
        } catch (_: SecurityException) {
            // Permission revoked between check and notify call
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun acquireShortWakeLock(context: Context) {
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "StayDesk:BookingAlertWakeLock"
            )
            wakeLock.acquire(4_000L)
        } catch (_: Exception) {
            // WakeLock optional if restricted by OEM
        }
    }

    private fun pruneOldAlerts(now: Long) {
        recentBookingAlerts.entries.removeIf { now - it.value > 120_000L }
    }
}

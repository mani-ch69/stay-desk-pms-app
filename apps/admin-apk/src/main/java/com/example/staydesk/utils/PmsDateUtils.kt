package com.example.staydesk.utils

import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BookingStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object PmsDateUtils {
    private val IST_TIMEZONE = TimeZone.getTimeZone("Asia/Kolkata")

    fun getIstCalendar(tsMs: Long = System.currentTimeMillis()): Calendar {
        return Calendar.getInstance(IST_TIMEZONE, Locale.getDefault()).apply {
            timeInMillis = tsMs
        }
    }

    fun istStartOfDay(tsMs: Long): Calendar {
        return getIstCalendar(tsMs).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun istStartOfDayMs(tsMs: Long): Long {
        return istStartOfDay(tsMs).timeInMillis
    }

    fun istDateKey(tsMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = IST_TIMEZONE
        }
        return sdf.format(Date(if (tsMs > 0L) tsMs else System.currentTimeMillis()))
    }

    fun addDaysToDateKey(dateKey: String, days: Int): String {
        return try {
            val parts = dateKey.split("-")
            val cal = Calendar.getInstance(IST_TIMEZONE, Locale.US).apply {
                set(Calendar.YEAR, parts[0].toInt())
                set(Calendar.MONTH, parts[1].toInt() - 1)
                set(Calendar.DAY_OF_MONTH, parts[2].toInt())
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_MONTH, days)
            }
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = IST_TIMEZONE }.format(cal.time)
        } catch (e: Exception) {
            dateKey
        }
    }

    fun getBookingDateRange(booking: Booking): Pair<String, String> {
        val ciTs = if (booking.checkInDate > 0L) booking.checkInDate else booking.timestamp
        val ciKey = istDateKey(ciTs)
        val coTs = if (booking.checkOutDate > 0L) booking.checkOutDate else ciTs
        val coRawKey = istDateKey(coTs)
        val coKey = if (coRawKey > ciKey) coRawKey else addDaysToDateKey(ciKey, 1)
        return Pair(ciKey, coKey)
    }

    fun getNightCount(ciKey: String, coKey: String): Int {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = IST_TIMEZONE }
            val d1 = sdf.parse(ciKey)?.time ?: 0L
            val d2 = sdf.parse(coKey)?.time ?: 0L
            val diffDays = ((d2 - d1) / 86400000L).toInt()
            if (diffDays <= 0) 1 else diffDays
        } catch (e: Exception) {
            1
        }
    }

    fun isOverlap(nCiKey: String, nCoKey: String, bCiKey: String, bCoKey: String): Boolean {
        return (nCiKey < bCoKey) && (nCoKey > bCiKey)
    }

    fun isNightOccupied(dayKey: String, booking: Booking): Boolean {
        if (booking.status == BookingStatus.CANCELLED) return false
        val (ciKey, coKey) = getBookingDateRange(booking)
        return (ciKey <= dayKey) && (dayKey < coKey)
    }

    fun getTimelyOperationalStatus(booking: Booking, nowMs: Long = System.currentTimeMillis()): String {
        if (booking.status == BookingStatus.CANCELLED) return "Cancelled"
        if (booking.status == BookingStatus.COMPLETED) return "Completed"
        if (booking.status == BookingStatus.BLOCKED) return "Blocked"

        val (ciKey, coKey) = getBookingDateRange(booking)
        val todayKey = istDateKey(nowMs)
        val calNow = getIstCalendar(nowMs)
        val nowMins = calNow.get(Calendar.HOUR_OF_DAY) * 60 + calNow.get(Calendar.MINUTE)

        if (todayKey < ciKey) {
            return "Confirmed"
        } else if (todayKey == ciKey && nowMins < 720) {
            return "Check-In"
        } else if ((todayKey == ciKey && nowMins >= 720) || (todayKey > ciKey && todayKey < coKey)) {
            return "Stayover"
        } else if (todayKey == coKey && nowMins < 720) {
            return "Check-Out"
        } else if ((todayKey == coKey && nowMins >= 720) || todayKey > coKey) {
            return "Completed"
        }
        return "Confirmed"
    }
}

package com.example.staydesk.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.staydesk.utils.SecurityManager

/**
 * Restarts the background booking alert monitor after device reboot or app update
 * when an admin session is active.
 */
class BootMonitorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val securityManager = SecurityManager(context)
            if (securityManager.isLoggedIn()) {
                BookingMonitorService.start(context)
            }
        }
    }
}

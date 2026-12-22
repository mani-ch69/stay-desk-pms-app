package com.example.staydesk.utils

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class SecurityManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("StayDeskPrefs", Context.MODE_PRIVATE)

    fun isLoggedIn(): Boolean = prefs.getBoolean(KEY_IS_LOGGED_IN, false)

    fun getUserData(): Map<String, String?> {
        return mapOf(
            "email" to prefs.getString(KEY_USER_EMAIL, ""),
            "phone" to prefs.getString(KEY_USER_PHONE, ""),
            "name" to prefs.getString(KEY_USER_NAME, "Admin"),
            "photo" to prefs.getString(KEY_USER_PHOTO, null),
            "hotelId" to prefs.getString(KEY_HOTEL_ID, null),
            "role" to prefs.getString(KEY_USER_ROLE, "ADMIN"),
            "uid" to prefs.getString(KEY_USER_UID, null)
        )
    }

    fun getHotelId(): String? = prefs.getString(KEY_HOTEL_ID, null)?.takeIf { it.isNotBlank() }

    fun updateHotelId(hotelId: String) {
        prefs.edit().putString(KEY_HOTEL_ID, hotelId).apply()
    }

    fun setLoggedIn(
        isLoggedIn: Boolean,
        id: String? = null,
        name: String? = null,
        photo: String? = null,
        phone: String? = null,
        role: String? = "ADMIN",
        hotelId: String? = null,
        uid: String? = null
    ) {
        val editor = prefs.edit()
        editor.putBoolean(KEY_IS_LOGGED_IN, isLoggedIn)
        id?.let { editor.putString(KEY_USER_EMAIL, it) }
        name?.let { editor.putString(KEY_USER_NAME, it) }
        photo?.let { editor.putString(KEY_USER_PHOTO, it) }
        phone?.let { editor.putString(KEY_USER_PHONE, it) }
        role?.let { editor.putString(KEY_USER_ROLE, it) }
        hotelId?.let { editor.putString(KEY_HOTEL_ID, it) }
        uid?.let { editor.putString(KEY_USER_UID, it) }
        editor.apply()
    }

    fun setAppLock(pin: String?, useBiometric: Boolean) {
        val editor = prefs.edit()
        if (pin.isNullOrEmpty()) {
            editor.putBoolean(KEY_LOCK_ENABLED, false)
                .remove(KEY_LOCK_PIN)
                .remove(KEY_LOCK_PIN_HASH)
                .remove(KEY_LOCK_PIN_SALT)
                .putBoolean(KEY_USE_BIOMETRIC, false)
        } else {
            val salt = generateSalt()
            val hash = hashPin(pin, salt)
            editor.putBoolean(KEY_LOCK_ENABLED, true)
                .remove(KEY_LOCK_PIN) // Never keep plaintext PIN
                .putString(KEY_LOCK_PIN_SALT, salt)
                .putString(KEY_LOCK_PIN_HASH, hash)
                .putBoolean(KEY_USE_BIOMETRIC, useBiometric)
        }
        editor.apply()
    }

    fun setBiometricEnabled(useBiometric: Boolean) {
        prefs.edit().putBoolean(KEY_USE_BIOMETRIC, useBiometric).apply()
    }

    fun isLockEnabled(): Boolean = prefs.getBoolean(KEY_LOCK_ENABLED, false)

    fun hasPin(): Boolean {
        val hash = prefs.getString(KEY_LOCK_PIN_HASH, null)
        val legacyPin = prefs.getString(KEY_LOCK_PIN, null)
        return !hash.isNullOrEmpty() || !legacyPin.isNullOrEmpty()
    }

    fun verifyPin(inputPin: String): Boolean {
        if (inputPin.isBlank()) return false
        val savedHash = prefs.getString(KEY_LOCK_PIN_HASH, null)
        val savedSalt = prefs.getString(KEY_LOCK_PIN_SALT, null)
        if (!savedHash.isNullOrEmpty() && !savedSalt.isNullOrEmpty()) {
            return MessageDigest.isEqual(
                hashPin(inputPin, savedSalt).toByteArray(Charsets.UTF_8),
                savedHash.toByteArray(Charsets.UTF_8)
            )
        }
        // Seamless migration from legacy plaintext PIN on older installs
        val legacyPin = prefs.getString(KEY_LOCK_PIN, null)
        if (!legacyPin.isNullOrEmpty() && legacyPin == inputPin) {
            setAppLock(inputPin, useBiometric())
            return true
        }
        return false
    }

    fun disableLock() {
        prefs.edit()
            .putBoolean(KEY_LOCK_ENABLED, false)
            .remove(KEY_LOCK_PIN)
            .remove(KEY_LOCK_PIN_HASH)
            .remove(KEY_LOCK_PIN_SALT)
            .putBoolean(KEY_USE_BIOMETRIC, false)
            .apply()
    }

    fun useBiometric(): Boolean = prefs.getBoolean(KEY_USE_BIOMETRIC, false)

    fun isAutoPrintPreviewEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_PRINT_PREVIEW, true)

    fun setAutoPrintPreviewEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_PRINT_PREVIEW, enabled).apply()
    }

    fun isWhatsAppMessagingEnabled(): Boolean = prefs.getBoolean(KEY_WHATSAPP_MESSAGING, true)

    fun setWhatsAppMessagingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WHATSAPP_MESSAGING, enabled).apply()
    }

    fun logout() {
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_PHOTO)
            .remove(KEY_USER_PHONE)
            .remove(KEY_USER_ROLE)
            .remove(KEY_HOTEL_ID)
            .remove(KEY_USER_UID)
            .apply()
    }

    companion object {
        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_USER_PHOTO = "user_photo"
        private const val KEY_USER_PHONE = "user_phone"
        private const val KEY_USER_ROLE = "user_role"
        private const val KEY_HOTEL_ID = "hotel_id"
        private const val KEY_USER_UID = "user_uid"
        private const val KEY_LOCK_ENABLED = "lock_enabled"
        private const val KEY_LOCK_PIN = "lock_pin"
        private const val KEY_LOCK_PIN_HASH = "lock_pin_hash"
        private const val KEY_LOCK_PIN_SALT = "lock_pin_salt"
        private const val KEY_USE_BIOMETRIC = "use_biometric"
        private const val KEY_AUTO_PRINT_PREVIEW = "auto_print_preview"
        private const val KEY_WHATSAPP_MESSAGING = "whatsapp_messaging"

        internal fun generateSalt(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            return Base64.getEncoder().encodeToString(bytes)
        }

        internal fun hashPin(pin: String, salt: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(salt.toByteArray(Charsets.UTF_8))
            val hashed = digest.digest(pin.toByteArray(Charsets.UTF_8))
            return Base64.getEncoder().encodeToString(hashed)
        }
    }
}

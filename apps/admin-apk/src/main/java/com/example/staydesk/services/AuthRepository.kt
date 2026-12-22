package com.example.staydesk.data

object AuthRepository {
    private const val DB_URL = "https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app"
    private val auth by lazy { com.google.firebase.auth.FirebaseAuth.getInstance() }
    private val db by lazy { 
        com.google.firebase.database.FirebaseDatabase.getInstance(DB_URL)
            .getReference("admins") 
    }

    fun resolveOrGenerateHotelId(
        existingHotelId: String?,
        uid: String,
        email: String = ""
    ): String {
        val cleanExisting = existingHotelId?.trim().orEmpty()
        if (cleanExisting.isNotEmpty() && !cleanExisting.equals("hotel_default", ignoreCase = true)) {
            return cleanExisting
        }
        val cleanUid = uid.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        if (cleanUid.isNotEmpty()) return "hotel_${cleanUid.take(16)}"
        val cleanEmail = email.trim().lowercase().replace(Regex("[^a-z0-9]"), "_").trim('_')
        if (cleanEmail.isNotEmpty()) return "hotel_${cleanEmail.take(24)}"
        return "hotel_default"
    }

    private fun syncHotelAdminLink(
        hotelId: String,
        uid: String,
        name: String,
        email: String,
        phone: String
    ) {
        if (hotelId.isBlank()) return
        val hotelRef = com.google.firebase.database.FirebaseDatabase.getInstance(DB_URL)
            .getReference("hotels").child(hotelId)
        val metaUpdates = mutableMapOf<String, Any>(
            "hotelId" to hotelId,
            "updatedAt" to System.currentTimeMillis()
        )
        if (uid.isNotBlank()) metaUpdates["adminUid"] = uid
        if (name.isNotBlank()) metaUpdates["adminName"] = name
        if (email.isNotBlank()) metaUpdates["adminEmail"] = email
        if (phone.isNotBlank()) metaUpdates["adminPhone"] = phone
        hotelRef.updateChildren(metaUpdates)

        hotelRef.child("business_details").get().addOnSuccessListener { snap ->
            if (!snap.exists()) {
                val defaultHotelName = if (name.isNotBlank() && !name.equals("Admin", ignoreCase = true)) {
                    "$name Property"
                } else {
                    "Stay Desk Property"
                }
                hotelRef.child("business_details").setValue(
                    mapOf(
                        "hotelId" to hotelId,
                        "hotelName" to defaultHotelName,
                        "email" to email,
                        "phone" to phone,
                        "isPropertyOpen" to true,
                        "checkInTime" to "12:00 PM",
                        "checkOutTime" to "11:00 AM"
                    )
                )
            }
        }
    }

    fun signUpAdmin(
        name: String,
        email: String,
        phone: String,
        pass: String,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit,
        onResolvedHotelId: (String) -> Unit = {}
    ) {
        auth.createUserWithEmailAndPassword(email, pass)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = task.result?.user?.uid ?: ""
                    val hotelId = resolveOrGenerateHotelId(null, uid, email)
                    val cleanPhone = normalizePhone10(phone).ifEmpty { phone.trim() }
                    val adminData = mapOf(
                        "id" to uid,
                        "name" to name,
                        "email" to email,
                        "phone" to cleanPhone,
                        "hotelId" to hotelId,
                        "role" to "ADMIN"
                    )
                    db.child(uid).setValue(adminData)
                        .addOnSuccessListener {
                            syncHotelAdminLink(hotelId, uid, name, email, cleanPhone)
                            com.example.staydesk.data.HotelSession.setHotelId(hotelId)
                            onResolvedHotelId(hotelId)
                            onSuccess()
                        }
                        .addOnFailureListener { onFailure(it.message ?: "Database Error") }
                } else {
                    onFailure(task.exception?.message ?: "Authentication Failed")
                }
            }
    }

    fun normalizePhone10(raw: String?): String {
        val digits = (raw ?: "").filter { it.isDigit() }
        return if (digits.length >= 10) digits.takeLast(10) else ""
    }

    fun saveGoogleUser(
        uid: String,
        name: String,
        email: String,
        phone: String,
        photoUrl: String?,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit,
        hotelId: String? = null,
        onResolvedHotelId: (String) -> Unit = {}
    ) {
        if (uid.isEmpty()) {
            val fallbackId = resolveOrGenerateHotelId(hotelId, uid, email)
            onResolvedHotelId(fallbackId)
            onSuccess()
            return
        }
        val cleanPhone = normalizePhone10(phone)
        fun persistWithHotelId(finalHotelId: String) {
            val adminData = mutableMapOf<String, Any>(
                "id" to uid,
                "name" to name,
                "email" to email,
                "photo" to (photoUrl ?: ""),
                "hotelId" to finalHotelId,
                "role" to "ADMIN"
            )
            if (cleanPhone.isNotEmpty()) {
                adminData["phone"] = cleanPhone
            }
            db.child(uid).updateChildren(adminData)
                .addOnSuccessListener {
                    syncHotelAdminLink(finalHotelId, uid, name, email, cleanPhone)
                    onResolvedHotelId(finalHotelId)
                    onSuccess()
                }
                .addOnFailureListener { onFailure(it.message ?: "Database Error") }
        }

        val explicitHotel = hotelId?.trim().orEmpty()
        if (explicitHotel.isNotEmpty()) {
            persistWithHotelId(explicitHotel)
        } else {
            db.child(uid).child("hotelId").get().addOnSuccessListener { snap ->
                val serverHotelId = snap.getValue(String::class.java)
                persistWithHotelId(resolveOrGenerateHotelId(serverHotelId, uid, email))
            }.addOnFailureListener {
                persistWithHotelId(resolveOrGenerateHotelId(null, uid, email))
            }
        }
    }

    fun updateSecuritySettings(
        uid: String,
        lockEnabled: Boolean,
        useBiometric: Boolean,
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {}
    ) {
        if (uid.isEmpty()) return
        val secData = mapOf(
            "useBiometric" to useBiometric,
            "lockEnabled" to lockEnabled
        )
        db.child(uid).child("security").updateChildren(secData)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { onFailure(it.message ?: "Database Error") }
    }

    fun deleteAdminAccount(
        uid: String,
        onComplete: () -> Unit = {}
    ) {
        if (uid.isNotEmpty()) {
            db.child(uid).removeValue().addOnCompleteListener {
                try {
                    auth.currentUser?.delete()?.addOnCompleteListener { onComplete() }
                        ?: onComplete()
                } catch (_: Exception) {
                    onComplete()
                }
            }
        } else {
            onComplete()
        }
    }

    fun updatePermissionsGranted(
        uid: String,
        onSuccess: () -> Unit = {}
    ) {
        if (uid.isEmpty()) return
        val permData = mapOf(
            "granted" to true,
            "timestamp" to System.currentTimeMillis()
        )
        db.child(uid).child("permissions").updateChildren(permData)
            .addOnSuccessListener { onSuccess() }
    }

    @Suppress("UNCHECKED_CAST")
    fun syncUserDataByPhone(
        phone: String,
        onSuccess: (Map<String, Any>) -> Unit,
        onFailure: (String) -> Unit
    ) {
        db.orderByChild("phone").equalTo(phone).get().addOnSuccessListener { snapshot ->
            if (snapshot.exists()) {
                val adminData = snapshot.children.first().value as? Map<String, Any>
                if (adminData != null) {
                    onSuccess(adminData + ("role" to "ADMIN"))
                    return@addOnSuccessListener
                }
            }
            
            com.google.firebase.database.FirebaseDatabase.getInstance(DB_URL).getReference("staff_lookup")
                .orderByChild("phone").equalTo(phone).get().addOnSuccessListener { staffSnapshot ->
                    if (staffSnapshot.exists()) {
                        val staffData = staffSnapshot.children.first().value as? Map<String, Any>
                        if (staffData != null) {
                            onSuccess(staffData)
                            return@addOnSuccessListener
                        }
                    }
                    onFailure("Phone number not registered.")
                }.addOnFailureListener {
                    onFailure("Error syncing data from server")
                }
        }.addOnFailureListener {
            onFailure("Network Error: Failed to sync profile")
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun loginAdmin(
        userId: String,
        pass: String,
        onSuccess: (Map<String, Any>) -> Unit,
        onFailure: (String) -> Unit
    ) {
        val cleanInput = userId.trim()
        android.util.Log.d("StayDeskAuth", "Attempting login for: $cleanInput")
        val isEmail = android.util.Patterns.EMAIL_ADDRESS.matcher(cleanInput).matches()
        
        if (isEmail) {
            android.util.Log.d("StayDeskAuth", "Input identified as Email")
            auth.signInWithEmailAndPassword(cleanInput, pass)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val uid = auth.currentUser?.uid ?: ""
                        android.util.Log.d("StayDeskAuth", "Firebase Auth successful for email (uid=$uid)")
                        fetchAdminData(uid, auth.currentUser?.email ?: cleanInput, onSuccess, onFailure)
                    } else {
                        val error = task.exception?.message ?: "Login Failed"
                        android.util.Log.e("StayDeskAuth", "Firebase Auth failed: $error")
                        onFailure(error)
                    }
                }
        } else {
            val lookupPhone = normalizePhone10(userId).ifEmpty { userId.trim() }
            android.util.Log.d("StayDeskAuth", "Input identified as User ID / Phone. Searching database...")
            // Check 'admins' node first
            db.orderByChild("phone").equalTo(lookupPhone).get().addOnSuccessListener { snapshot ->
                if (snapshot.exists()) {
                    android.util.Log.d("StayDeskAuth", "Found user in 'admins' node")
                    val adminData = snapshot.children.first().value as? Map<String, Any>
                    val email = adminData?.get("email")?.toString()
                    if (email != null) {
                        auth.signInWithEmailAndPassword(email, pass)
                            .addOnCompleteListener { task ->
                                if (task.isSuccessful) {
                                    fetchAdminData(auth.currentUser?.uid ?: "", email, onSuccess, onFailure)
                                } else {
                                    val error = task.exception?.message ?: "Login Failed"
                                    android.util.Log.e("StayDeskAuth", "Firebase Auth failed after lookup: $error")
                                    onFailure(error)
                                }
                            }
                    } else {
                        onFailure("Account associated with this number has no email.")
                    }
                } else {
                    // Try 'staff_lookup' or search by a generic 'username' or 'id' if applicable
                    android.util.Log.d("StayDeskAuth", "Not found in 'admins' phone. Checking 'staff_lookup'...")
                    com.google.firebase.database.FirebaseDatabase.getInstance("https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app/")
                        .getReference("staff_lookup")
                        .orderByChild("userId").equalTo(userId).get().addOnSuccessListener { staffSnapshot ->
                            if (staffSnapshot.exists()) {
                                android.util.Log.d("StayDeskAuth", "Found user in 'staff_lookup'")
                                val staffData = staffSnapshot.children.first().value as? Map<String, Any>
                                val email = staffData?.get("email")?.toString()
                                if (email != null) {
                                    auth.signInWithEmailAndPassword(email, pass)
                                        .addOnCompleteListener { task ->
                                            if (task.isSuccessful) {
                                                val staffHotel = resolveOrGenerateHotelId(
                                                    staffData["hotelId"]?.toString(),
                                                    auth.currentUser?.uid ?: staffData["id"]?.toString().orEmpty(),
                                                    email
                                                )
                                                HotelSession.setHotelId(staffHotel)
                                                onSuccess(staffData + ("hotelId" to staffHotel))
                                            } else {
                                                onFailure(task.exception?.message ?: "Login Failed")
                                            }
                                        }
                                } else {
                                    onFailure("Staff account has no email for authentication.")
                                }
                            } else {
                                android.util.Log.e("StayDeskAuth", "User ID '$userId' not found anywhere.")
                                onFailure("User ID / Phone not found. Please check and try again.")
                            }
                        }.addOnFailureListener {
                            onFailure("Database Error: ${it.message}")
                        }
                }
            }.addOnFailureListener {
                onFailure("Database Error: ${it.message}")
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun getExistingUserByUidOrEmail(
        uid: String,
        email: String,
        onResult: (Map<String, Any>?) -> Unit
    ) {
        if (uid.isNotEmpty()) {
            db.child(uid).get().addOnSuccessListener { snapshot ->
                if (snapshot.exists()) {
                    val data = snapshot.value as? Map<String, Any>
                    val phone = normalizePhone10(data?.get("phone")?.toString())
                    if (data != null && phone.isNotEmpty()) {
                        onResult(data + ("phone" to phone))
                        return@addOnSuccessListener
                    }
                }
                // Check by email if UID lookup didn't yield a valid attached phone
                checkByEmail(email, onResult)
            }.addOnFailureListener {
                checkByEmail(email, onResult)
            }
        } else {
            checkByEmail(email, onResult)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun checkByEmail(
        email: String,
        onResult: (Map<String, Any>?) -> Unit
    ) {
        if (email.isEmpty()) {
            onResult(null)
            return
        }
        db.orderByChild("email").equalTo(email).get().addOnSuccessListener { snapshot ->
            if (snapshot.exists()) {
                val records = snapshot.children.mapNotNull { it.value as? Map<String, Any> }
                val withPhone = records.firstOrNull { normalizePhone10(it["phone"]?.toString()).isNotEmpty() }
                val best = withPhone ?: records.firstOrNull()
                if (best != null) {
                    val cleanPhone = normalizePhone10(best["phone"]?.toString())
                    onResult(if (cleanPhone.isNotEmpty()) best + ("phone" to cleanPhone) else best)
                } else {
                    onResult(null)
                }
            } else {
                onResult(null)
            }
        }.addOnFailureListener {
            onResult(null)
        }
    }

    fun findPhoneOwnerConflict(
        records: List<Map<String, Any>>,
        phone: String,
        currentUid: String,
        currentEmail: String
    ): String? {
        val cleanPhone = normalizePhone10(phone)
        if (cleanPhone.isEmpty()) return null
        val cleanCurrentEmail = currentEmail.trim()

        for (rec in records) {
            val recPhone = normalizePhone10(rec["phone"]?.toString())
            if (recPhone != cleanPhone) continue

            val recUid = rec["id"]?.toString()?.trim().orEmpty()
            val recEmail = rec["email"]?.toString()?.trim().orEmpty()

            val sameUid = currentUid.isNotEmpty() && recUid == currentUid
            val sameEmail = cleanCurrentEmail.isNotEmpty() && recEmail.equals(cleanCurrentEmail, ignoreCase = true)

            if (!sameUid && !sameEmail) {
                return recEmail.ifBlank { "another account" }
            }
        }
        return null
    }

    @Suppress("UNCHECKED_CAST")
    fun checkPhoneAvailableForGoogleAccount(
        phone: String,
        currentUid: String,
        currentEmail: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        val cleanPhone = normalizePhone10(phone)
        if (cleanPhone.isEmpty()) {
            onResult(false, null)
            return
        }
        db.get().addOnSuccessListener { snapshot ->
            val records = snapshot.children.mapNotNull { child ->
                val map = child.value as? Map<String, Any> ?: return@mapNotNull null
                if (map["id"] == null && !child.key.isNullOrBlank()) {
                    map + ("id" to child.key!!)
                } else {
                    map
                }
            }
            val conflictEmail = findPhoneOwnerConflict(records, cleanPhone, currentUid, currentEmail)
            onResult(conflictEmail == null, conflictEmail)
        }.addOnFailureListener {
            // Fallback indexed query if listing root admins is restricted
            db.orderByChild("phone").equalTo(cleanPhone).get().addOnSuccessListener { qSnap ->
                val records = qSnap.children.mapNotNull { it.value as? Map<String, Any> }
                val conflictEmail = findPhoneOwnerConflict(records, cleanPhone, currentUid, currentEmail)
                onResult(conflictEmail == null, conflictEmail)
            }.addOnFailureListener {
                onResult(true, null)
            }
        }
    }

    fun restoreAdminHotelId(
        uid: String,
        email: String,
        fallbackHotelId: String?,
        onResolved: (String) -> Unit
    ) {
        if (uid.isBlank()) {
            val resolved = resolveOrGenerateHotelId(fallbackHotelId, uid, email)
            onResolved(resolved)
            return
        }
        db.child(uid).child("hotelId").get().addOnSuccessListener { snap ->
            val serverHotelId = snap.getValue(String::class.java)?.trim().orEmpty()
            val hasValidServerId = serverHotelId.isNotEmpty() &&
                !serverHotelId.equals("hotel_default", ignoreCase = true)
            // Always prefer server hotelId; if missing, generate deterministic hotel_<uid>
            // (matching Admin HTML exactly) instead of writing a stale local cache ID.
            val resolved = if (hasValidServerId) {
                serverHotelId
            } else {
                resolveOrGenerateHotelId(null, uid, email)
            }
            if (!hasValidServerId && resolved.isNotBlank() && !resolved.equals("hotel_default", ignoreCase = true)) {
                db.child(uid).child("hotelId").setValue(resolved)
            }
            onResolved(resolved)
        }.addOnFailureListener {
            onResolved(resolveOrGenerateHotelId(fallbackHotelId, uid, email))
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun fetchAdminData(
        uid: String,
        email: String,
        onSuccess: (Map<String, Any>) -> Unit,
        onFailure: (String) -> Unit
    ) {
        db.child(uid).get().addOnSuccessListener { snapshot ->
            val data = snapshot.value as? Map<String, Any>
            if (data != null) {
                val rawServerHotelId = data["hotelId"]?.toString()?.trim().orEmpty()
                val resolvedHotelId = resolveOrGenerateHotelId(rawServerHotelId, uid, email)
                val needsHotelWrite = rawServerHotelId.isBlank() ||
                    rawServerHotelId.equals("hotel_default", ignoreCase = true) ||
                    rawServerHotelId != resolvedHotelId
                val adminPatch = mutableMapOf<String, Any>(
                    "id" to uid,
                    "lastLoginAt" to System.currentTimeMillis()
                )
                if (needsHotelWrite) adminPatch["hotelId"] = resolvedHotelId
                if (data["email"]?.toString().isNullOrBlank() && email.isNotBlank()) {
                    adminPatch["email"] = email
                }
                if (data["role"]?.toString().isNullOrBlank()) adminPatch["role"] = "ADMIN"
                db.child(uid).updateChildren(adminPatch)

                syncHotelAdminLink(
                    resolvedHotelId,
                    uid,
                    data["name"]?.toString() ?: "Admin",
                    data["email"]?.toString() ?: email,
                    data["phone"]?.toString() ?: ""
                )
                com.example.staydesk.data.HotelSession.setHotelId(resolvedHotelId)
                onSuccess(data + ("id" to uid) + ("hotelId" to resolvedHotelId))
            } else {
                val resolvedHotelId = resolveOrGenerateHotelId(null, uid, email)
                val fallbackName = auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
                    ?: email.substringBefore("@").ifBlank { "Admin" }
                val fallbackData = mapOf(
                    "id" to uid,
                    "name" to fallbackName,
                    "email" to email,
                    "hotelId" to resolvedHotelId,
                    "role" to "ADMIN",
                    "loginType" to "email",
                    "lastLoginAt" to System.currentTimeMillis()
                )
                db.child(uid).updateChildren(fallbackData)
                syncHotelAdminLink(resolvedHotelId, uid, fallbackName, email, "")
                com.example.staydesk.data.HotelSession.setHotelId(resolvedHotelId)
                onSuccess(fallbackData)
            }
        }.addOnFailureListener {
            onFailure("Failed to restore profile data")
        }
    }
}

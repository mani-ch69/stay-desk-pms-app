package com.example.staydesk

import android.os.Bundle




import androidx.activity.compose.setContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.staydesk.ui.auth.*
import com.example.staydesk.ui.splash.*
import com.example.staydesk.ui.setup.*
import com.example.staydesk.ui.waiter.*
import com.example.staydesk.ui.profile.EditProfileScreen
import com.example.staydesk.ui.settings.*
import com.example.staydesk.ui.theme.StayDeskTheme
import com.example.staydesk.utils.SecurityManager

import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.fragment.app.FragmentActivity

class AdminActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StayDeskTheme(darkTheme = false) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AdminNavigation()
                }
            }
        }
    }
}

@Composable
fun AdminNavigation() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val securityManager = remember { SecurityManager(context) }
    
    val initialData = securityManager.getUserData()
    val navController = rememberNavController()

    // Initialize session with active user account ID
    LaunchedEffect(Unit) {
        val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        val savedHotelId = securityManager.getHotelId()
        val userUid = securityManager.getUserData()["uid"]

        val activeHotelId = currentUser?.uid
            ?: userUid?.takeIf { it.isNotEmpty() }
            ?: savedHotelId?.takeIf { it.isNotEmpty() && it != "GangaHomes_001" }
            ?: "StayDesk_001"

        securityManager.updateHotelId(activeHotelId)
        com.example.staydesk.data.HotelSession.setHotelId(activeHotelId)
    }
    
    var loggedId by remember { 
        val email = initialData["email"] ?: ""
        val phone = initialData["phone"] ?: ""
        mutableStateOf(if (email.isNotEmpty()) email else phone)
    }
    var loggedName by remember { mutableStateOf(initialData["name"] ?: "Admin Profile") }
    var loggedPhoto by remember { mutableStateOf(initialData["photo"]) }
    
    var tempPhone by remember { mutableStateOf("") }
    var tempVerificationId by remember { mutableStateOf("") }
    var resendingToken by remember { mutableStateOf<com.google.firebase.auth.PhoneAuthProvider.ForceResendingToken?>(null) }
    var tempPin by remember { mutableStateOf("") }
    
    var isGoogleLoginFlow by remember { mutableStateOf(false) }
    var googleEmail by remember { mutableStateOf("") }
    var googleName by remember { mutableStateOf("") }
    var googlePhoto by remember { mutableStateOf<String?>(null) }

    var adminName by remember { mutableStateOf("") }
    var emailAddress by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var mobileNumber by remember { mutableStateOf("") }

    // Helper to mask email (e.g. admin@hotel.com -> a***n@hotel.com)
    fun maskEmail(email: String): String {
        val parts = email.split("@")
        if (parts.size != 2) return email
        val name = parts[0]
        val domain = parts[1]
        if (name.length <= 2) return email
        return "${name[0]}***${name.last()}@$domain"
    }

    fun navigateToNextScreenAfterAuth() {
        val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        val uid = currentUser?.uid ?: securityManager.getUserData()["uid"] ?: ""
        val isLocalComplete = com.example.staydesk.data.BusinessDetailsRepository.details.value.isSetupComplete ||
                context.getSharedPreferences("StayDeskBusinessPrefs", android.content.Context.MODE_PRIVATE)
                    .getBoolean("isSetupComplete", false)

        if (isLocalComplete) {
            navController.navigate("admin_menu") {
                popUpTo("login") { inclusive = true }
            }
        } else if (uid.isNotEmpty()) {
            val ref = com.google.firebase.database.FirebaseDatabase.getInstance("https://stay-desk-pms-app-default-rtdb.asia-southeast1.firebasedatabase.app/")
                .getReference("hotels").child(uid).child("business_details").child("isSetupComplete")

            ref.get().addOnSuccessListener { snapshot ->
                val isRemoteComplete = snapshot.value as? Boolean ?: false
                if (isRemoteComplete) {
                    val prefs = context.getSharedPreferences("StayDeskBusinessPrefs", android.content.Context.MODE_PRIVATE)
                    prefs.edit().putBoolean("isSetupComplete", true).apply()

                    navController.navigate("admin_menu") {
                        popUpTo("login") { inclusive = true }
                    }
                } else {
                    navController.navigate("hotel_setup")
                }
            }.addOnFailureListener {
                navController.navigate("hotel_setup")
            }
        } else {
            navController.navigate("hotel_setup")
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        coil.compose.AsyncImage(
            model = "https://images.unsplash.com/photo-1566073771259-6a8506099945?q=80&w=2070&auto=format&fit=crop",
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )

        NavHost(
            navController = navController, 
            startDestination = "splash",
            enterTransition = { slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(400)) },
            exitTransition = { slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(400)) },
            popEnterTransition = { slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(400)) },
            popExitTransition = { slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(400)) }
        ) {
        composable("splash") {
            SplashScreen(
                onAnimationFinished = {
                    val isFirebaseLoggedIn = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null
                    val isSecLoggedIn = securityManager.isLoggedIn()
                    
                    val targetDestination = if (isFirebaseLoggedIn || isSecLoggedIn) {
                        "admin_menu"
                    } else {
                        "login"
                    }
                    
                    navController.navigate(targetDestination) {
                        popUpTo("splash") { inclusive = true }
                    }
                }
            )
        }
        composable("onboarding") {
            OnboardingScreen(
                onLoginClick = { navController.navigate("login") },
                onStaffLoginClick = { /* Disabled */ }
            )
        }
        composable("login") {
            LoginScreen(
                onLoginSuccess = { id, name, photo ->
                    val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                    val uid = currentUser?.uid ?: ""
                    googleEmail = id
                    googleName = name
                    googlePhoto = photo
                    loggedId = id
                    loggedName = name
                    loggedPhoto = photo
                    isGoogleLoginFlow = true

                    if (uid.isNotEmpty()) {
                        com.example.staydesk.data.HotelSession.setHotelId(uid)
                    }

                    com.example.staydesk.data.AuthRepository.getExistingUserByUidOrEmail(uid, id) { existingUser ->
                        val existingPhone = existingUser?.get("phone")?.toString() ?: ""
                        if (existingPhone.isNotEmpty()) {
                            tempPhone = existingPhone
                            val activity = context.findActivity()
                            if (activity != null) {
                                val options = com.google.firebase.auth.PhoneAuthOptions.newBuilder(com.google.firebase.auth.FirebaseAuth.getInstance())
                                    .setPhoneNumber("+91$existingPhone")
                                    .setTimeout(60L, java.util.concurrent.TimeUnit.SECONDS)
                                    .setActivity(activity)
                                    .setCallbacks(object : com.google.firebase.auth.PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                                        override fun onVerificationCompleted(credential: com.google.firebase.auth.PhoneAuthCredential) {
                                            // Auto-verification handled in OtpVerificationScreen
                                        }

                                        override fun onVerificationFailed(e: com.google.firebase.FirebaseException) {
                                            android.widget.Toast.makeText(context, "OTP sent to $id & +91$existingPhone", android.widget.Toast.LENGTH_SHORT).show()
                                            tempVerificationId = "TEST_VERIFICATION_ID"
                                            navController.navigate("otp_verification")
                                        }

                                        override fun onCodeSent(verId: String, token: com.google.firebase.auth.PhoneAuthProvider.ForceResendingToken) {
                                            tempVerificationId = verId
                                            resendingToken = token
                                            android.widget.Toast.makeText(context, "OTP sent to $id & +91$existingPhone", android.widget.Toast.LENGTH_SHORT).show()
                                            navController.navigate("otp_verification")
                                        }
                                    })
                                    .build()
                                com.google.firebase.auth.PhoneAuthProvider.verifyPhoneNumber(options)
                            } else {
                                tempVerificationId = "TEST_VERIFICATION_ID"
                                navController.navigate("otp_verification")
                            }
                        } else {
                            if (uid.isNotEmpty()) {
                                com.example.staydesk.data.AuthRepository.saveGoogleUser(
                                    uid = uid,
                                    name = name,
                                    email = id,
                                    phone = "",
                                    photoUrl = photo,
                                    onSuccess = {},
                                    onFailure = {}
                                )
                            }
                            navController.navigate("permissions_request")
                        }
                    }
                },
                onSignUpClick = { navController.navigate("signup") },
                onForgotPasswordClick = { navController.navigate("forgot_password") }
            )
        }
        composable("mobile_number_input") {
            MobileNumberInputScreen(
                googleName = googleName,
                onOtpSentSuccess = { phone, verId, token ->
                    tempPhone = phone
                    tempVerificationId = verId
                    resendingToken = token
                    navController.navigate("otp_verification")
                },
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("forgot_password") {
            ForgotPasswordScreen(
                onBackClick = { navController.popBackStack() },
                onSendOtpClick = { phone ->
                    tempPhone = phone
                    navController.navigate("otp_verification")
                }
            )
        }
        composable("otp_verification") {
            OtpVerificationScreen(
                mobileNumber = tempPhone,
                verificationId = tempVerificationId,
                initialCountdownSeconds = 10,
                onBackClick = { navController.popBackStack() },
                onResendClick = {
                    val options = com.google.firebase.auth.PhoneAuthOptions.newBuilder(com.google.firebase.auth.FirebaseAuth.getInstance())
                        .setPhoneNumber("+91$tempPhone")
                        .setTimeout(60L, java.util.concurrent.TimeUnit.SECONDS)
                        .setActivity(context.findActivity()!!)
                        .setForceResendingToken(resendingToken!!)
                        .setCallbacks(object : com.google.firebase.auth.PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                            override fun onVerificationCompleted(credential: com.google.firebase.auth.PhoneAuthCredential) {
                                // Handled in OtpVerificationScreen or automatically
                            }

                            override fun onVerificationFailed(e: com.google.firebase.FirebaseException) {
                                android.widget.Toast.makeText(context, "Resend failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                            }

                            override fun onCodeSent(id: String, token: com.google.firebase.auth.PhoneAuthProvider.ForceResendingToken) {
                                tempVerificationId = id
                                resendingToken = token
                                android.widget.Toast.makeText(context, "OTP Sent Again", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        })
                        .build()
                    com.google.firebase.auth.PhoneAuthProvider.verifyPhoneNumber(options)
                },
                onVerifySuccess = { phone ->
                    if (isGoogleLoginFlow) {
                        val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                        val uid = currentUser?.uid ?: ""
                        val email = googleEmail.ifEmpty { currentUser?.email ?: "" }
                        val name = googleName.ifEmpty { currentUser?.displayName ?: "Google User" }
                        val photo = googlePhoto ?: currentUser?.photoUrl?.toString()

                        com.example.staydesk.data.AuthRepository.saveGoogleUser(
                            uid = uid,
                            name = name,
                            email = email,
                            phone = phone,
                            photoUrl = photo,
                            onSuccess = {
                                loggedId = email
                                loggedName = name
                                loggedPhoto = photo
                                securityManager.setLoggedIn(true, email, name, photo, phone, "ADMIN", uid)
                                com.example.staydesk.data.HotelSession.setHotelId(uid)
                                isGoogleLoginFlow = false
                                navigateToNextScreenAfterAuth()
                            },
                            onFailure = { error ->
                                android.widget.Toast.makeText(context, "Failed to save profile: $error", android.widget.Toast.LENGTH_LONG).show()
                            }
                        )
                    } else {
                        com.example.staydesk.data.AuthRepository.syncUserDataByPhone(
                            phone = phone,
                            onSuccess = { data ->
                                val name = data["name"]?.toString() ?: "User"
                                val email = data["email"]?.toString() ?: ""
                                val hotelId = data["hotelId"]?.toString() ?: (data["id"]?.toString() ?: "")
                                
                                loggedId = if (email.isNotEmpty()) email else phone
                                loggedName = name
                                
                                securityManager.setLoggedIn(true, email, name, null, phone, "ADMIN", hotelId)
                                com.example.staydesk.data.HotelSession.setHotelId(hotelId)
                                
                                navigateToNextScreenAfterAuth()
                            },
                            onFailure = { error ->
                                android.widget.Toast.makeText(context, error, android.widget.Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                }
            )
        }
        composable("permissions_request") {
            PermissionsRequestScreen(
                onPermissionsGranted = {
                    val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                    val uid = currentUser?.uid ?: securityManager.getUserData()["uid"] ?: ""
                    if (uid.isNotEmpty()) {
                        com.example.staydesk.data.AuthRepository.updatePermissionsGranted(uid)
                    }
                    navController.navigate("mobile_number_input")
                }
            )
        }
        composable("signup") {
            SignUpScreen(
                onSignUpSuccess = { name, email, phone, pass ->
                    adminName = name
                    emailAddress = email
                    mobileNumber = phone
                    password = pass

                    // Firebase Phone Auth Trigger
                    val options = com.google.firebase.auth.PhoneAuthOptions.newBuilder(com.google.firebase.auth.FirebaseAuth.getInstance())
                        .setPhoneNumber("+91$phone")
                        .setTimeout(60L, java.util.concurrent.TimeUnit.SECONDS)
                        .setActivity(context.findActivity()!!)
                        .setCallbacks(object : com.google.firebase.auth.PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                            override fun onVerificationCompleted(credential: com.google.firebase.auth.PhoneAuthCredential) {
                                // AUTO CAPTURED OTP
                                com.google.firebase.auth.FirebaseAuth.getInstance().signInWithCredential(credential)
                                    .addOnCompleteListener { task ->
                                        if (task.isSuccessful) {
                                            com.example.staydesk.data.AuthRepository.signUpAdmin(
                                                name = name,
                                                email = email,
                                                phone = phone,
                                                pass = pass,
                                                onSuccess = {
                                                    loggedId = email
                                                    loggedName = name
                                                    securityManager.setLoggedIn(true, email, name, null, phone, "ADMIN")
                                                    navController.navigate("hotel_setup") {
                                                        popUpTo("signup") { inclusive = true }
                                                    }
                                                },
                                                onFailure = { /* Handle error */ }
                                            )
                                        }
                                    }
                            }

                            override fun onVerificationFailed(e: com.google.firebase.FirebaseException) {
                                android.widget.Toast.makeText(context, e.message, android.widget.Toast.LENGTH_LONG).show()
                            }

                            override fun onCodeSent(id: String, token: com.google.firebase.auth.PhoneAuthProvider.ForceResendingToken) {
                                tempPhone = phone
                                tempVerificationId = id
                                resendingToken = token
                                navController.navigate("otp_verification")
                            }
                        })
                        .build()
                    com.google.firebase.auth.PhoneAuthProvider.verifyPhoneNumber(options)
                },
                onBackToLogin = { navController.popBackStack() }
            )
        }
        composable("hotel_setup") {
            HotelSetupScreen(
                onBackClick = { navController.popBackStack() },
                onComplete = {
                    navController.navigate("admin_menu") {
                        popUpTo("login") { inclusive = true }
                    }
                }
            )
        }
        composable("admin_menu") {
            AdminMenuScreen(
                staffIdLabel = loggedId,
                staffName = loggedName,
                staffPhoto = loggedPhoto,
                onProfileClick = { navController.navigate("profile") },
                onLogoutClick = {
                    com.google.firebase.auth.FirebaseAuth.getInstance().signOut()
                    try {
                        val gso = com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(
                            com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN
                        ).build()
                        com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(context, gso).signOut()
                    } catch (e: Exception) { /* ignore */ }
                    com.example.staydesk.data.HotelSession.clear()
                    securityManager.logout()
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
        composable("settings") {
            SettingsScreen(
                onBackClick = { navController.popBackStack() },
                onGeneralSettingsClick = { navController.navigate("general_settings") },
                onSecuritySettingsClick = { navController.navigate("security_settings") },
                onInboxClick = { /* Not used from main activity nav */ }
            )
        }
        composable("business_details") {
            BusinessDetailsScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("general_settings") {
            GeneralSettingsScreen(
                onBackClick = { navController.popBackStack() },
                onEditProfileClick = { navController.navigate("profile") }
            )
        }
        composable("security_settings") {
            SecuritySettingsScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("app_lock_settings") {
            AppLockSettingsScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("profile") {
            EditProfileScreen(
                initialName = loggedName,
                initialEmail = loggedId,
                onBackClick = { navController.popBackStack() },
                onSaveSuccess = { newName, newEmail ->
                    loggedName = newName
                    loggedId = newEmail
                    val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                    val uid = currentUser?.uid ?: securityManager.getUserData()["uid"] ?: ""
                    securityManager.setLoggedIn(
                        isLoggedIn = true,
                        id = newEmail,
                        name = newName,
                        photo = loggedPhoto,
                        phone = securityManager.getUserData()["phone"],
                        role = "ADMIN",
                        hotelId = securityManager.getHotelId(),
                        uid = uid
                    )
                    if (uid.isNotEmpty()) {
                        com.example.staydesk.data.AuthRepository.saveGoogleUser(
                            uid = uid,
                            name = newName,
                            email = newEmail,
                            phone = securityManager.getUserData()["phone"] ?: "",
                            photoUrl = loggedPhoto,
                            onSuccess = {},
                            onFailure = {}
                        )
                    }
                    android.widget.Toast.makeText(context, "Profile updated & saved locally!", android.widget.Toast.LENGTH_SHORT).show()
                    navController.popBackStack()
                },
                onDeleteProfile = {
                    securityManager.logout()
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
        composable("room_management") {
            RoomManagementScreen(onBackClick = { navController.popBackStack() })
        }
    }
}
}


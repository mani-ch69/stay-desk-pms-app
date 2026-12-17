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
import com.example.staydesk.ui.waiter.*
import com.example.staydesk.ui.profile.EditProfileScreen
import com.example.staydesk.ui.settings.*
import com.example.staydesk.ui.theme.StayDeskTheme
import com.example.staydesk.utils.SecurityManager

import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.fragment.app.FragmentActivity
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.staydesk.services.BookingMonitorService
import com.example.staydesk.utils.NotificationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class AdminActivity : FragmentActivity() {
    private val _pendingOpenTab = MutableStateFlow<String?>(null)
    private val pendingOpenTab: StateFlow<String?> = _pendingOpenTab

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _pendingOpenTab.value = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)
        setContent {
            StayDeskTheme(darkTheme = false) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AdminNavigation(
                        pendingOpenTab = pendingOpenTab,
                        onOpenTabConsumed = { _pendingOpenTab.value = null }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val hasSession = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null ||
            SecurityManager(this).isLoggedIn()
        if (hasSession) {
            BookingMonitorService.start(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)?.let { tab ->
            _pendingOpenTab.value = tab
        }
    }
}

@Composable
fun AdminNavigation(
    pendingOpenTab: StateFlow<String?> = MutableStateFlow(null),
    onOpenTabConsumed: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val securityManager = remember { SecurityManager(context) }
    val requestedTab by pendingOpenTab.collectAsState()
    
    val initialData = securityManager.getUserData()
    val navController = rememberNavController()

    // Initialize session with this admin's persisted hotel ID (never overwrite with a shared global ID)
    LaunchedEffect(Unit) {
        val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        val savedHotelId = securityManager.getHotelId()
        if (currentUser != null) {
            com.example.staydesk.data.AuthRepository.restoreAdminHotelId(
                uid = currentUser.uid,
                email = currentUser.email.orEmpty(),
                fallbackHotelId = savedHotelId
            ) { resolvedHotelId ->
                securityManager.updateHotelId(resolvedHotelId)
                com.example.staydesk.data.HotelSession.setHotelId(resolvedHotelId)
            }
        } else if (securityManager.isLoggedIn() && !savedHotelId.isNullOrBlank()) {
            com.example.staydesk.data.HotelSession.setHotelId(savedHotelId)
        }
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
    var isRegisteringNewPhone by remember { mutableStateOf(false) }
    var googleUid by remember { mutableStateOf("") }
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
        navController.navigate("admin_menu") {
            popUpTo("login") { inclusive = true }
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

                    val targetDestination = when {
                        (isFirebaseLoggedIn || isSecLoggedIn) && securityManager.isLockEnabled() && securityManager.hasPin() -> "unlock"
                        isFirebaseLoggedIn || isSecLoggedIn -> "admin_menu"
                        else -> "login"
                    }

                    navController.navigate(targetDestination) {
                        popUpTo("splash") { inclusive = true }
                    }
                }
            )
        }
        composable("unlock") {
            UnlockScreen(
                userName = loggedName,
                userEmail = maskEmail(loggedId),
                useBiometric = securityManager.useBiometric(),
                verifyPin = { input -> securityManager.verifyPin(input) },
                onUnlockSuccess = {
                    navController.navigate("admin_menu") {
                        popUpTo("unlock") { inclusive = true }
                    }
                },
                onLogout = {
                    com.google.firebase.auth.FirebaseAuth.getInstance().signOut()
                    com.example.staydesk.data.HotelSession.clear()
                    securityManager.logout()
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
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
                onLoginSuccess = { email, name, phone, photo, hotelId, uid ->
                    val resolvedHotelId = com.example.staydesk.data.AuthRepository.resolveOrGenerateHotelId(
                        hotelId,
                        uid,
                        email
                    )
                    loggedId = email.ifBlank { phone }
                    loggedName = name
                    loggedPhoto = photo
                    isGoogleLoginFlow = false
                    securityManager.setLoggedIn(
                        isLoggedIn = true,
                        id = email,
                        name = name,
                        photo = photo,
                        phone = phone,
                        role = "ADMIN",
                        hotelId = resolvedHotelId,
                        uid = uid
                    )
                    com.example.staydesk.data.HotelSession.setHotelId(resolvedHotelId)
                    navigateToNextScreenAfterAuth()
                },
                onSignUpClick = { navController.navigate("signup") }
            )
        }
        composable("mobile_number_input") {
            MobileNumberInputScreen(
                googleName = googleName,
                googleUid = googleUid,
                googleEmail = googleEmail,
                onOtpSentSuccess = { phone, verId, token ->
                    tempPhone = phone
                    tempVerificationId = verId
                    resendingToken = token
                    isRegisteringNewPhone = true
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
                preferLinkExistingUser = isGoogleLoginFlow,
                allowExistingPhoneSignInFallback = isGoogleLoginFlow && !isRegisteringNewPhone,
                onBackClick = { navController.popBackStack() },
                onResendClick = {
                    val activity = context.findActivity() ?: return@OtpVerificationScreen
                    val cleanResendPhone = com.example.staydesk.data.AuthRepository.normalizePhone10(tempPhone).ifEmpty { tempPhone }
                    val builder = com.google.firebase.auth.PhoneAuthOptions.newBuilder(com.google.firebase.auth.FirebaseAuth.getInstance())
                        .setPhoneNumber("+91$cleanResendPhone")
                        .setTimeout(60L, java.util.concurrent.TimeUnit.SECONDS)
                        .setActivity(activity)
                        .setCallbacks(object : com.google.firebase.auth.PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                            override fun onVerificationCompleted(credential: com.google.firebase.auth.PhoneAuthCredential) {
                                // Handled via OTP verification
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
                    resendingToken?.let { builder.setForceResendingToken(it) }
                    com.google.firebase.auth.PhoneAuthProvider.verifyPhoneNumber(builder.build())
                },
                onVerifySuccess = { phone ->
                    val cleanPhone = com.example.staydesk.data.AuthRepository.normalizePhone10(phone).ifEmpty { phone }
                    if (isGoogleLoginFlow) {
                        val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                        val uid = googleUid.ifEmpty { currentUser?.uid ?: "" }
                        val email = googleEmail.ifEmpty { currentUser?.email ?: "" }
                        val name = googleName.ifEmpty { currentUser?.displayName ?: "Google User" }
                        val photo = googlePhoto ?: currentUser?.photoUrl?.toString()

                        com.example.staydesk.data.AuthRepository.saveGoogleUser(
                            uid = uid,
                            name = name,
                            email = email,
                            phone = cleanPhone,
                            photoUrl = photo,
                            onResolvedHotelId = { resolvedHotel ->
                                securityManager.setLoggedIn(true, email, name, photo, cleanPhone, "ADMIN", resolvedHotel, uid)
                                com.example.staydesk.data.HotelSession.setHotelId(resolvedHotel)
                            },
                            onSuccess = {
                                loggedId = email
                                loggedName = name
                                loggedPhoto = photo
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
                                val userUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: data["id"]?.toString()
                                val resolvedHotel = com.example.staydesk.data.AuthRepository.resolveOrGenerateHotelId(
                                    data["hotelId"]?.toString(),
                                    userUid.orEmpty(),
                                    email
                                )
                                loggedId = if (email.isNotEmpty()) email else phone
                                loggedName = name
                                securityManager.setLoggedIn(true, email, name, null, phone, "ADMIN", resolvedHotel, userUid)
                                com.example.staydesk.data.HotelSession.setHotelId(resolvedHotel)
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

                    com.example.staydesk.data.AuthRepository.checkPhoneAvailableForGoogleAccount(
                        phone = phone,
                        currentUid = "",
                        currentEmail = email
                    ) { available, conflictEmail ->
                        if (!available) {
                            android.widget.Toast.makeText(
                                context,
                                "This mobile number is already registered with ${conflictEmail ?: "another account"}.",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                            return@checkPhoneAvailableForGoogleAccount
                        }
                        com.example.staydesk.data.AuthRepository.signUpAdmin(
                            name = name,
                            email = email,
                            phone = phone,
                            pass = pass,
                            onResolvedHotelId = { signedHotel ->
                                val signedUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
                                loggedId = email
                                loggedName = name
                                securityManager.setLoggedIn(true, email, name, null, phone, "ADMIN", signedHotel, signedUid)
                                com.example.staydesk.data.HotelSession.setHotelId(signedHotel)
                            },
                            onSuccess = {
                                android.widget.Toast.makeText(context, "Admin account created!", android.widget.Toast.LENGTH_SHORT).show()
                                navController.navigate("admin_menu") {
                                    popUpTo("login") { inclusive = true }
                                }
                            },
                            onFailure = { error ->
                                android.widget.Toast.makeText(context, "Sign up failed: $error", android.widget.Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                },
                onBackToLogin = { navController.popBackStack() }
            )
        }
        composable("admin_menu") {
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { }
            LaunchedEffect(Unit) {
                NotificationHelper.init(context)
                BookingMonitorService.start(context)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            AdminMenuScreen(
                staffIdLabel = loggedId,
                staffName = loggedName,
                staffPhoto = loggedPhoto,
                requestedTab = requestedTab,
                onRequestedTabConsumed = onOpenTabConsumed,
                onProfileClick = { navController.navigate("profile") },
                onLogoutClick = {
                    com.google.firebase.auth.FirebaseAuth.getInstance().signOut()
                    try {
                        val gso = com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(
                            com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN
                        ).build()
                        com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(context, gso).signOut()
                    } catch (e: Exception) { /* ignore */ }
                    BookingMonitorService.stop(context)
                    com.example.staydesk.data.HotelSession.clear()
                    securityManager.logout()
                    tempPhone = ""
                    tempVerificationId = ""
                    resendingToken = null
                    isGoogleLoginFlow = false
                    isRegisteringNewPhone = false
                    googleUid = ""
                    googleEmail = ""
                    googleName = ""
                    googlePhoto = null
                    loggedId = ""
                    loggedName = ""
                    loggedPhoto = null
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
                    val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                        ?: securityManager.getUserData()["uid"] ?: ""
                    com.example.staydesk.data.AuthRepository.deleteAdminAccount(uid) {
                        com.example.staydesk.data.HotelSession.clear()
                        securityManager.logout()
                        navController.navigate("login") {
                            popUpTo(0) { inclusive = true }
                        }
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


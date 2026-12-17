package com.example.staydesk.ui.auth

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.staydesk.ui.theme.StayDeskTheme
import com.example.staydesk.utils.BiometricHelper

@Composable
fun UnlockScreen(
    userName: String,
    userEmail: String,
    savedPin: String = "",
    useBiometric: Boolean,
    onUnlockSuccess: () -> Unit,
    onLogout: () -> Unit,
    onBack: (() -> Unit)? = null,
    verifyPin: ((String) -> Boolean)? = null
) {
    val context = LocalContext.current
    val securityManager = remember { com.example.staydesk.utils.SecurityManager(context) }
    var currentSavedPin by remember(savedPin) { mutableStateOf(savedPin) }
    var pinInput by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    var showForgotDialog by remember { mutableStateOf(false) }
    var backPressedTime by remember { mutableLongStateOf(0L) }
    val activity = context as? FragmentActivity

    fun isPinValid(input: String): Boolean {
        return when {
            verifyPin != null -> verifyPin(input)
            currentSavedPin.isNotEmpty() -> input == currentSavedPin
            else -> securityManager.verifyPin(input)
        }
    }

    // Handle Back Button (Double press to exit)
    BackHandler {
        if (onBack != null) {
            onBack()
        } else {
            val currentTime = System.currentTimeMillis()
            if (currentTime - backPressedTime < 2000L) {
                activity?.finish()
            } else {
                backPressedTime = currentTime
                Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Auto-trigger biometric if enabled
    LaunchedEffect(Unit) {
        if (useBiometric && activity != null) {
            BiometricHelper.showBiometricPrompt(
                activity = activity,
                onSuccess = {
                    onUnlockSuccess()
                },
                onError = { /* User can still use PIN */ }
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(modifier = Modifier.height(30.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = Color.White.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.75f)),
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        modifier = Modifier.size(72.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "App Lock",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF0F172A)
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = userName.ifEmpty { "Admin User" },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A)
                    )
                    if (userEmail.isNotEmpty()) {
                        Text(
                            text = userEmail,
                            fontSize = 13.sp,
                            color = Color(0xFF334155),
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // MPIN Dots (6 Digits)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(6) { index ->
                            val isFilled = index < pinInput.length
                            val dotScale by animateFloatAsState(
                                targetValue = if (isFilled) 1.25f else 1f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                label = "dot_scale"
                            )

                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer(scaleX = dotScale, scaleY = dotScale)
                                    .clip(CircleShape)
                                    .background(
                                        if (isFilled) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.8f)
                                    )
                            )
                        }
                    }

                    if (isError) {
                        Text(
                            "Incorrect PIN",
                            color = Color.Red,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // Custom Number Pad
                    NumberPad(
                        onNumberClick = { num ->
                            if (pinInput.length < 6) {
                                pinInput += num
                                isError = false
                                if (pinInput.length == 6) {
                                    if (isPinValid(pinInput)) onUnlockSuccess()
                                    else {
                                        isError = true
                                        pinInput = ""
                                    }
                                }
                            }
                        },
                        onDeleteClick = {
                            if (pinInput.isNotEmpty()) pinInput = pinInput.dropLast(1)
                        },
                        onBiometricClick = {
                            activity?.let {
                                BiometricHelper.showBiometricPrompt(
                                    activity = it,
                                    onSuccess = {
                                        onUnlockSuccess()
                                    },
                                    onError = { }
                                )
                            }
                        },
                        showBiometric = useBiometric
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    // Forgot MPIN & Sign In options
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Forgot MPIN?",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { showForgotDialog = true }
                        )
                        Text(
                            text = "•",
                            color = Color.Gray,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Sign In Again",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { onLogout() }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(30.dp))
        }

        if (showForgotDialog) {
            ForgotPinDialog(
                onDismiss = { showForgotDialog = false },
                onPinResetSuccess = { newPin ->
                    currentSavedPin = newPin
                    showForgotDialog = false
                    onUnlockSuccess()
                }
            )
        }
    }
}

@Composable
fun NumberPad(
    onNumberClick: (String) -> Unit,
    onDeleteClick: () -> Unit,
    onBiometricClick: () -> Unit,
    showBiometric: Boolean
) {
    Column(
        modifier = Modifier.width(280.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        for (i in 0 until 3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                for (j in 1..3) {
                    val num = (i * 3 + j).toString()
                    PadButton(text = num, onClick = { onNumberClick(num) }, modifier = Modifier.weight(1f))
                }
            }
        }
        
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                contentAlignment = Alignment.Center
            ) {
                if (showBiometric) {
                    IconButton(onClick = onBiometricClick) {
                        Icon(Icons.Default.Fingerprint, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    }
                }
            }
            
            PadButton(text = "0", onClick = { onNumberClick("0") }, modifier = Modifier.weight(1f))
            
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                contentAlignment = Alignment.Center
            ) {
                IconButton(onClick = onDeleteClick) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, null, tint = Color.Black, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
fun PadButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.9f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                color = Color.Black,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
fun ForgotPinDialog(
    onDismiss: () -> Unit,
    onPinResetSuccess: (newPin: String) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val securityManager = remember { com.example.staydesk.utils.SecurityManager(context) }
    val userData = securityManager.getUserData()
    val registeredPhone = userData["phone"] ?: ""
    val uid = userData["uid"] ?: com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: ""

    val businessDetails by com.example.staydesk.data.BusinessDetailsRepository.details.collectAsState()
    val registeredHotelName = businessDetails.hotelName.ifBlank {
        context.getSharedPreferences("StayDeskBusinessPrefs", android.content.Context.MODE_PRIVATE)
            .getString("hotelName", "") ?: ""
    }

    var step by remember { mutableIntStateOf(1) }
    var hotelNameInput by remember { mutableStateOf("") }
    var hotelNameError by remember { mutableStateOf<String?>(null) }

    var otpInput by remember { mutableStateOf("") }
    var verificationId by remember { mutableStateOf("") }
    var resendingToken by remember { mutableStateOf<com.google.firebase.auth.PhoneAuthProvider.ForceResendingToken?>(null) }
    var isSendingOtp by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var otpTimeLeft by remember { mutableIntStateOf(10) }

    var newPinInput by remember { mutableStateOf("") }

    // Countdown for OTP
    LaunchedEffect(step, otpTimeLeft) {
        if (step == 2 && otpTimeLeft > 0) {
            kotlinx.coroutines.delay(1000)
            otpTimeLeft--
        }
    }

    fun sendOtpToPhone(phone: String) {
        isSendingOtp = true
        if (phone.isNotEmpty() && activity != null) {
            val options = com.google.firebase.auth.PhoneAuthOptions.newBuilder(com.google.firebase.auth.FirebaseAuth.getInstance())
                .setPhoneNumber("+91$phone")
                .setTimeout(60L, java.util.concurrent.TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(object : com.google.firebase.auth.PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                    override fun onVerificationCompleted(credential: com.google.firebase.auth.PhoneAuthCredential) {
                        isSendingOtp = false
                        step = 3
                    }

                    override fun onVerificationFailed(e: com.google.firebase.FirebaseException) {
                        isSendingOtp = false
                        if (com.example.staydesk.BuildConfig.DEBUG) {
                            verificationId = "TEST_VERIFICATION_ID"
                            step = 2
                            otpTimeLeft = 10
                            Toast.makeText(context, "Debug mode: Test OTP active", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Failed to send OTP: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }

                    override fun onCodeSent(id: String, token: com.google.firebase.auth.PhoneAuthProvider.ForceResendingToken) {
                        isSendingOtp = false
                        verificationId = id
                        resendingToken = token
                        step = 2
                        otpTimeLeft = 10
                        Toast.makeText(context, "OTP Sent to +91$phone", Toast.LENGTH_SHORT).show()
                    }
                })
                .build()
            com.google.firebase.auth.PhoneAuthProvider.verifyPhoneNumber(options)
        } else {
            isSendingOtp = false
            if (com.example.staydesk.BuildConfig.DEBUG) {
                verificationId = "TEST_VERIFICATION_ID"
                step = 2
                otpTimeLeft = 10
                Toast.makeText(context, "Debug mode: Test OTP active", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Registered phone unavailable. Please Sign In Again.", Toast.LENGTH_LONG).show()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when (step) {
                    1 -> "Verify Hotel Name"
                    2 -> "Verify Mobile OTP"
                    else -> "Reset New MPIN"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (step) {
                    1 -> {
                        Text("Enter registered Hotel Name to reset your MPIN:", fontSize = 14.sp)
                        OutlinedTextField(
                            value = hotelNameInput,
                            onValueChange = {
                                hotelNameInput = it
                                hotelNameError = null
                            },
                            label = { Text("Enter Hotel Name") },
                            isError = hotelNameError != null,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (hotelNameError != null) {
                            Text(hotelNameError!!, color = Color.Red, fontSize = 12.sp)
                        }
                    }
                    2 -> {
                        Text("Enter 6-digit OTP code sent to registered mobile number:", fontSize = 13.sp)
                        if (registeredPhone.isNotEmpty()) {
                            Text("+91 $registeredPhone", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        OutlinedTextField(
                            value = otpInput,
                            onValueChange = { input ->
                                if (input.length <= 6 && input.all { it.isDigit() }) {
                                    otpInput = input
                                }
                            },
                            label = { Text("6-Digit OTP") },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (otpTimeLeft > 0) {
                            Text(
                                "Auto detecting OTP... 00:${if (otpTimeLeft < 10) "0" else ""}$otpTimeLeft",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    3 -> {
                        Text("Enter a new 6-digit MPIN for your app lock:", fontSize = 14.sp)
                        OutlinedTextField(
                            value = newPinInput,
                            onValueChange = { input ->
                                if (input.length <= 6 && input.all { it.isDigit() }) {
                                    newPinInput = input
                                }
                            },
                            label = { Text("New 6-Digit MPIN") },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (step) {
                        1 -> {
                            val inputClean = hotelNameInput.trim()
                            val targetClean = registeredHotelName.trim()
                            if (targetClean.isEmpty()) {
                                hotelNameError = "Hotel profile not synced yet. Please Sign In Again."
                            } else if (inputClean.isNotEmpty() && inputClean.equals(targetClean, ignoreCase = true)) {
                                sendOtpToPhone(registeredPhone)
                            } else {
                                hotelNameError = "Hotel Name does not match our records."
                            }
                        }
                        2 -> {
                            if (otpInput.length == 6) {
                                if (com.example.staydesk.BuildConfig.DEBUG && verificationId == "TEST_VERIFICATION_ID" && otpInput == "123456") {
                                    step = 3
                                } else if (verificationId.isNotEmpty() && verificationId != "TEST_VERIFICATION_ID") {
                                    val cred = com.google.firebase.auth.PhoneAuthProvider.getCredential(verificationId, otpInput)
                                    isVerifyingOtp = true
                                    com.google.firebase.auth.FirebaseAuth.getInstance().signInWithCredential(cred)
                                        .addOnCompleteListener { task ->
                                            isVerifyingOtp = false
                                            if (task.isSuccessful) {
                                                step = 3
                                            } else {
                                                Toast.makeText(context, "Invalid OTP code", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                } else {
                                    Toast.makeText(context, "Invalid OTP code", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, "Please enter 6-digit OTP", Toast.LENGTH_SHORT).show()
                            }
                        }
                        3 -> {
                            if (newPinInput.length == 6) {
                                securityManager.setAppLock(newPinInput, securityManager.useBiometric())
                                if (uid.isNotEmpty()) {
                                    com.example.staydesk.data.AuthRepository.updateSecuritySettings(uid, true, securityManager.useBiometric())
                                }
                                Toast.makeText(context, "New MPIN set successfully!", Toast.LENGTH_SHORT).show()
                                onPinResetSuccess(newPinInput)
                            } else {
                                Toast.makeText(context, "Please enter full 6-digit MPIN", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                enabled = !isSendingOtp && !isVerifyingOtp
            ) {
                Text(
                    when (step) {
                        1 -> if (isSendingOtp) "SENDING OTP..." else "VERIFY HOTEL NAME"
                        2 -> if (isVerifyingOtp) "VERIFYING..." else "CONFIRM OTP"
                        else -> "SAVE NEW MPIN"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL")
            }
        }
    )
}

@Preview(showBackground = true)
@Composable
fun UnlockScreenPreview() {
    StayDeskTheme {
        UnlockScreen(
            userName = "Rajesh Kumar",
            userEmail = "admin@staydesk.com",
            savedPin = "123456",
            useBiometric = true,
            onUnlockSuccess = { },
            onLogout = { }
        )
    }
}

package com.example.staydesk.ui.auth

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.staydesk.data.AuthRepository
import com.example.staydesk.ui.theme.StayDeskTheme
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileVerificationScreen(
    googleEmail: String,
    googleName: String,
    googlePhoto: String?,
    onVerificationSuccess: (phone: String) -> Unit,
    onBackClick: () -> Unit
) {
    var countryCode by remember { mutableStateOf("+91") }
    var mobileNumber by remember { mutableStateOf("") }

    var isSendingOtp by remember { mutableStateOf(false) }
    var isOtpSent by remember { mutableStateOf(false) }
    var verificationId by remember { mutableStateOf("") }
    var resendingToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }

    var otpValue by remember { mutableStateOf("") }
    var isVerifying by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(45) }

    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val auth = remember { if (isPreview) null else FirebaseAuth.getInstance() }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    // Countdown Timer logic
    LaunchedEffect(isOtpSent, countdown) {
        if (isOtpSent && countdown > 0) {
            delay(1000)
            countdown--
        }
    }

    // Auto focus OTP field when sent
    LaunchedEffect(isOtpSent) {
        if (isOtpSent) {
            delay(300)
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    fun completeUserSave(phone: String) {
        val uid = auth?.currentUser?.uid ?: ""
        AuthRepository.saveGoogleUser(
            uid = uid,
            name = googleName,
            email = googleEmail,
            phone = phone,
            photoUrl = googlePhoto,
            onSuccess = {
                isVerifying = false
                onVerificationSuccess(phone)
            },
            onFailure = { err ->
                isVerifying = false
                Toast.makeText(context, "Database save error: $err", Toast.LENGTH_LONG).show()
                onVerificationSuccess(phone)
            }
        )
    }

    fun verifyCredential(credential: PhoneAuthCredential) {
        isVerifying = true
        if (auth != null && verificationId != "TEST_VERIFICATION_ID") {
            auth.signInWithCredential(credential).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    completeUserSave(mobileNumber)
                } else {
                    isVerifying = false
                    otpValue = ""
                    val msg = task.exception?.localizedMessage ?: "Invalid OTP code"
                    Toast.makeText(context, "Verification Failed: $msg", Toast.LENGTH_LONG).show()
                }
            }
        } else if (com.example.staydesk.BuildConfig.DEBUG && verificationId == "TEST_VERIFICATION_ID") {
            if (otpValue == "123456") {
                completeUserSave(mobileNumber)
            } else {
                isVerifying = false
                Toast.makeText(context, "Incorrect OTP code", Toast.LENGTH_SHORT).show()
            }
        } else if (isPreview) {
            completeUserSave(mobileNumber)
        } else {
            isVerifying = false
            Toast.makeText(context, "Invalid verification session. Please resend OTP.", Toast.LENGTH_SHORT).show()
        }
    }

    fun sendOtp() {
        if (mobileNumber.length != 10) {
            Toast.makeText(context, "Please enter a valid 10-digit mobile number", Toast.LENGTH_SHORT).show()
            return
        }

        isSendingOtp = true
        val fullPhone = "$countryCode$mobileNumber"
        val activity = context.findActivity()

        if (activity != null && auth != null) {
            val optionsBuilder = PhoneAuthOptions.newBuilder(auth)
                .setPhoneNumber(fullPhone)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                    override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                        val code = credential.smsCode
                        if (!code.isNullOrEmpty()) {
                            otpValue = code
                        }
                        verifyCredential(credential)
                    }

                    override fun onVerificationFailed(e: FirebaseException) {
                        isSendingOtp = false
                        val errorMsg = e.message ?: ""
                        if (com.example.staydesk.BuildConfig.DEBUG && (
                                errorMsg.contains("operation is not allowed", ignoreCase = true) ||
                                errorMsg.contains("disabled", ignoreCase = true) ||
                                errorMsg.contains("BILLING_NOT_ENABLED", ignoreCase = true)
                            )
                        ) {
                            Toast.makeText(context, "Debug mode: Test OTP active.", Toast.LENGTH_LONG).show()
                            verificationId = "TEST_VERIFICATION_ID"
                            isOtpSent = true
                            countdown = 45
                        } else {
                            Toast.makeText(context, "OTP Error: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }

                    override fun onCodeSent(id: String, token: PhoneAuthProvider.ForceResendingToken) {
                        verificationId = id
                        resendingToken = token
                        isSendingOtp = false
                        isOtpSent = true
                        countdown = 45
                        Toast.makeText(context, "OTP sent successfully to $fullPhone", Toast.LENGTH_SHORT).show()
                    }
                })

            resendingToken?.let { optionsBuilder.setForceResendingToken(it) }
            PhoneAuthProvider.verifyPhoneNumber(optionsBuilder.build())
        } else {
            isSendingOtp = false
            if (com.example.staydesk.BuildConfig.DEBUG || isPreview) {
                verificationId = "TEST_VERIFICATION_ID"
                isOtpSent = true
                countdown = 45
            } else {
                Toast.makeText(context, "Unable to initiate phone verification.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Same Background Image as LoginScreen
        AsyncImage(
            model = "https://images.unsplash.com/photo-1566073771259-6a8506099945?q=80&w=2070&auto=format&fit=crop",
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(20.dp))

            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .size(40.dp)
                        .background(Color.White.copy(alpha = 0.7f), CircleShape)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.Black
                    )
                }
            }

            Spacer(Modifier.height(30.dp))

            // Central Translucent Card (Pardarshi / Glassmorphic)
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
                    // Header Icon
                    Surface(
                        modifier = Modifier.size(64.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.PhonelinkLock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Text(
                        text = "Mobile Verification",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF0F172A)
                    )

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = "Welcome ${googleName.ifEmpty { "User" }}!\nPlease enter your mobile number for account verification.",
                        fontSize = 13.sp,
                        color = Color(0xFF1E293B),
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )

                    Spacer(Modifier.height(28.dp))

                    // PHONE NUMBER INPUT (2 BOXES: Country Code + Phone Number)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Box 1: Country Code Box
                        OutlinedTextField(
                            value = countryCode,
                            onValueChange = { countryCode = it },
                            modifier = Modifier.width(90.dp),
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 16.sp,
                                textAlign = TextAlign.Center,
                                color = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.85f),
                                focusedContainerColor = Color.White.copy(alpha = 0.85f),
                                unfocusedContainerColor = Color.White.copy(alpha = 0.65f)
                            )
                        )

                        // Box 2: Mobile Phone Number Box
                        OutlinedTextField(
                            value = mobileNumber,
                            onValueChange = { if (it.length <= 10 && it.all { c -> c.isDigit() }) mobileNumber = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Mobile Number", fontSize = 14.sp, color = Color(0xFF475569), fontWeight = FontWeight.Medium) },
                            leadingIcon = {
                                Icon(Icons.Default.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Color.Black
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.85f),
                                focusedContainerColor = Color.White.copy(alpha = 0.85f),
                                unfocusedContainerColor = Color.White.copy(alpha = 0.65f)
                            )
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    // VERIFY Button
                    Button(
                        onClick = { sendOtp() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        enabled = mobileNumber.length == 10 && !isSendingOtp && !isVerifying,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        if (isSendingOtp) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(
                                if (isOtpSent) "RESEND OTP" else "VERIFY",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    // OTP SECTION (Appears after VERIFY is clicked)
                    AnimatedVisibility(
                        visible = isOtpSent,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.6f))

                            Spacer(Modifier.height(20.dp))

                            Text(
                                text = "Enter 6-Digit Verification Code",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF0F172A)
                            )

                            Spacer(Modifier.height(4.dp))

                            Text(
                                text = "Sent to $countryCode $mobileNumber",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(Modifier.height(20.dp))

                            // 6-DIGIT OTP BOXES
                            val digitCount = 6
                            BasicTextField(
                                value = otpValue,
                                onValueChange = { input ->
                                    if (input.length <= digitCount && input.all { c -> c.isDigit() }) {
                                        otpValue = input
                                        if (input.length == digitCount) {
                                            if (verificationId.isNotEmpty() && verificationId != "TEST_VERIFICATION_ID") {
                                                val credential = PhoneAuthProvider.getCredential(verificationId, input)
                                                verifyCredential(credential)
                                            } else if (com.example.staydesk.BuildConfig.DEBUG && verificationId == "TEST_VERIFICATION_ID") {
                                                if (input == "123456") {
                                                    completeUserSave(mobileNumber)
                                                } else {
                                                    Toast.makeText(context, "Incorrect test OTP code", Toast.LENGTH_SHORT).show()
                                                }
                                            } else {
                                                Toast.makeText(context, "Verification session expired. Please resend OTP.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                decorationBox = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                                    ) {
                                        repeat(digitCount) { index ->
                                            val char = otpValue.getOrNull(index)?.toString() ?: ""
                                            val isFocused = index == otpValue.length || (index == digitCount - 1 && otpValue.length == digitCount)

                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(52.dp)
                                                    .border(
                                                        width = if (isFocused) 2.dp else 1.dp,
                                                        color = if (isFocused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.8f),
                                                        shape = RoundedCornerShape(10.dp)
                                                    )
                                                    .background(
                                                        if (isFocused) Color.White.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.65f),
                                                        shape = RoundedCornerShape(10.dp)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = char,
                                                    fontSize = 20.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = Color.Black
                                                )
                                            }
                                        }
                                    }
                                }
                            )

                            Spacer(Modifier.height(20.dp))

                            // Auto Detect & Countdown Timer
                            if (countdown > 0) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.Timer,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Auto detecting OTP... ",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0F172A)
                                    )
                                    Text(
                                        text = String.format("%02d:%02d", countdown / 60, countdown % 60),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else {
                                Text(
                                    text = "Didn't receive OTP? Resend",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        sendOtp()
                                    }
                                )
                            }

                            Spacer(Modifier.height(20.dp))

                            // Submit OTP Button
                            Button(
                                onClick = {
                                    if (otpValue.length == digitCount) {
                                        if (verificationId.isNotEmpty() && verificationId != "TEST_VERIFICATION_ID") {
                                            val credential = PhoneAuthProvider.getCredential(verificationId, otpValue)
                                            verifyCredential(credential)
                                        } else if (com.example.staydesk.BuildConfig.DEBUG && verificationId == "TEST_VERIFICATION_ID") {
                                            if (otpValue == "123456") {
                                                completeUserSave(mobileNumber)
                                            } else {
                                                Toast.makeText(context, "Incorrect test OTP code", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            Toast.makeText(context, "Verification session expired. Please resend OTP.", Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        Toast.makeText(context, "Please enter full 6-digit OTP", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                enabled = otpValue.length == digitCount && !isVerifying,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                if (isVerifying) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("CONFIRM & CONTINUE", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(30.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
fun MobileVerificationPreview() {
    StayDeskTheme {
        MobileVerificationScreen(
            googleEmail = "user@example.com",
            googleName = "Rajesh Kumar",
            googlePhoto = null,
            onVerificationSuccess = { },
            onBackClick = { }
        )
    }
}

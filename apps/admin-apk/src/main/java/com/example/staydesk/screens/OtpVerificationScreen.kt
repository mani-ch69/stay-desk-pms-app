package com.example.staydesk.ui.auth

import android.widget.Toast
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
import com.example.staydesk.ui.theme.StayDeskTheme
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtpVerificationScreen(
    mobileNumber: String,
    verificationId: String,
    initialCountdownSeconds: Int = 10,
    preferLinkExistingUser: Boolean = false,
    allowExistingPhoneSignInFallback: Boolean = false,
    onBackClick: () -> Unit,
    onResendClick: () -> Unit,
    onVerifySuccess: (String) -> Unit
) {
    var otpValue by remember { mutableStateOf("") }
    var isVerifying by remember { mutableStateOf(false) }
    var timeLeft by remember { mutableIntStateOf(initialCountdownSeconds) }
    
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val auth = remember { if (isPreview) null else FirebaseAuth.getInstance() }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    // Timer logic
    LaunchedEffect(timeLeft) {
        if (timeLeft > 0) {
            delay(1000)
            timeLeft--
        }
    }

    // Automatically focus and show keyboard
    LaunchedEffect(Unit) {
        delay(500)
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    fun handleSignInFallback(credential: PhoneAuthCredential) {
        val firebaseAuth = auth ?: return
        firebaseAuth.signInWithCredential(credential).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                onVerifySuccess(mobileNumber)
            } else {
                isVerifying = false
                otpValue = ""
                val msg = task.exception?.localizedMessage ?: "Invalid OTP code"
                Toast.makeText(context, "Verification Failed: $msg", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun verifyCredential(credential: PhoneAuthCredential) {
        isVerifying = true
        if (auth != null && verificationId != "TEST_VERIFICATION_ID") {
            val currentUser = auth.currentUser
            if (preferLinkExistingUser && currentUser != null) {
                currentUser.linkWithCredential(credential).addOnCompleteListener { linkTask ->
                    if (linkTask.isSuccessful) {
                        onVerifySuccess(mobileNumber)
                    } else {
                        val ex = linkTask.exception
                        val msg = ex?.message.orEmpty()
                        val isCollision = ex is com.google.firebase.auth.FirebaseAuthUserCollisionException ||
                            msg.contains("already linked", ignoreCase = true) ||
                            msg.contains("credential is already associated", ignoreCase = true)
                        if (isCollision && allowExistingPhoneSignInFallback) {
                            handleSignInFallback(credential)
                        } else if (isCollision) {
                            isVerifying = false
                            otpValue = ""
                            Toast.makeText(
                                context,
                                "This mobile number is already attached to another account. Please use a different mobile number.",
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            isVerifying = false
                            otpValue = ""
                            Toast.makeText(
                                context,
                                "Verification Failed: ${ex?.localizedMessage ?: "Invalid OTP code"}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            } else {
                handleSignInFallback(credential)
            }
        } else if (com.example.staydesk.BuildConfig.DEBUG && verificationId == "TEST_VERIFICATION_ID") {
            if (otpValue == "123456") {
                onVerifySuccess(mobileNumber)
            } else {
                isVerifying = false
                Toast.makeText(context, "Incorrect OTP code", Toast.LENGTH_SHORT).show()
            }
        } else if (isPreview) {
            onVerifySuccess(mobileNumber)
        } else {
            isVerifying = false
            Toast.makeText(context, "Invalid verification session. Please resend OTP.", Toast.LENGTH_SHORT).show()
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
            Spacer(Modifier.height(20.dp))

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

            Spacer(Modifier.height(40.dp))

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
                        text = "Verify OTP",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF0F172A)
                    )

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = "Enter 6-digit OTP code sent to",
                        fontSize = 13.sp,
                        color = Color(0xFF1E293B),
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "+91 $mobileNumber",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(28.dp))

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
                                            onVerifySuccess(mobileNumber)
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

                    Spacer(Modifier.height(24.dp))

                    if (timeLeft > 0) {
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
                                text = String.format("%02d:%02d", timeLeft / 60, timeLeft % 60),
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
                                timeLeft = initialCountdownSeconds
                                onResendClick()
                            }
                        )
                    }

                    Spacer(Modifier.height(24.dp))

                    Button(
                        onClick = {
                            if (otpValue.length == digitCount) {
                                if (verificationId.isNotEmpty() && verificationId != "TEST_VERIFICATION_ID") {
                                    val credential = PhoneAuthProvider.getCredential(verificationId, otpValue)
                                    verifyCredential(credential)
                                } else if (com.example.staydesk.BuildConfig.DEBUG && verificationId == "TEST_VERIFICATION_ID") {
                                    if (otpValue == "123456") {
                                        onVerifySuccess(mobileNumber)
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
                            .height(52.dp),
                        enabled = !isVerifying,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        if (isVerifying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(
                                "CONFIRM & VERIFY OTP",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                letterSpacing = 1.sp
                            )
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
fun OtpVerificationPreview() {
    StayDeskTheme {
        OtpVerificationScreen(
            mobileNumber = "9876543210",
            verificationId = "test",
            onBackClick = { },
            onResendClick = { },
            onVerifySuccess = { }
        )
    }
}

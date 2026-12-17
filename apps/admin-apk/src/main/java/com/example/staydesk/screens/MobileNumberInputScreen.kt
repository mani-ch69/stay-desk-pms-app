package com.example.staydesk.ui.auth

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.staydesk.ui.theme.StayDeskTheme
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileNumberInputScreen(
    googleName: String,
    googleUid: String = "",
    googleEmail: String = "",
    onOtpSentSuccess: (phone: String, verificationId: String, resendingToken: PhoneAuthProvider.ForceResendingToken?) -> Unit,
    onBackClick: () -> Unit
) {
    var countryCode by remember { mutableStateOf("+91") }
    var mobileNumber by remember { mutableStateOf("") }
    var isSendingOtp by remember { mutableStateOf(false) }
    var duplicateError by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val auth = remember { if (isPreview) null else FirebaseAuth.getInstance() }

    fun proceedWithPhoneAuth() {
        val fullPhone = "$countryCode$mobileNumber"
        val activity = context.findActivity()

        if (activity != null && auth != null) {
            val optionsBuilder = PhoneAuthOptions.newBuilder(auth)
                .setPhoneNumber(fullPhone)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                    override fun onVerificationCompleted(credential: com.google.firebase.auth.PhoneAuthCredential) {
                        // Handled in next OTP step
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
                            onOtpSentSuccess(mobileNumber, "TEST_VERIFICATION_ID", null)
                        } else {
                            Toast.makeText(context, "OTP Error: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }

                    override fun onCodeSent(id: String, token: PhoneAuthProvider.ForceResendingToken) {
                        isSendingOtp = false
                        Toast.makeText(context, "OTP sent to $fullPhone", Toast.LENGTH_SHORT).show()
                        onOtpSentSuccess(mobileNumber, id, token)
                    }
                })

            PhoneAuthProvider.verifyPhoneNumber(optionsBuilder.build())
        } else {
            isSendingOtp = false
            if (com.example.staydesk.BuildConfig.DEBUG) {
                onOtpSentSuccess(mobileNumber, "TEST_VERIFICATION_ID", null)
            } else {
                Toast.makeText(context, "Unable to initiate phone verification.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun sendOtp() {
        if (mobileNumber.length != 10) {
            Toast.makeText(context, "Please enter a valid 10-digit mobile number", Toast.LENGTH_SHORT).show()
            return
        }

        duplicateError = null
        isSendingOtp = true

        val uidToCheck = googleUid.ifEmpty { auth?.currentUser?.uid ?: "" }
        val emailToCheck = googleEmail.ifEmpty { auth?.currentUser?.email ?: "" }
        com.example.staydesk.data.AuthRepository.checkPhoneAvailableForGoogleAccount(
            phone = mobileNumber,
            currentUid = uidToCheck,
            currentEmail = emailToCheck
        ) { isAvailable, conflictEmail ->
            if (!isAvailable) {
                isSendingOtp = false
                val msg = if (!conflictEmail.isNullOrBlank()) {
                    "This mobile number is already attached to $conflictEmail. Please enter a different mobile number."
                } else {
                    "This mobile number is already attached to another account. Please enter a different mobile number."
                }
                duplicateError = msg
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            } else {
                proceedWithPhoneAuth()
            }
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
                        text = "Register Mobile Number",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF0F172A)
                    )

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = "Welcome ${googleName.ifEmpty { "User" }}!\nPlease register your mobile number for OTP verification.",
                        fontSize = 13.sp,
                        color = Color(0xFF1E293B),
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )

                    Spacer(Modifier.height(28.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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

                        OutlinedTextField(
                            value = mobileNumber,
                            onValueChange = {
                                if (it.length <= 10 && it.all { c -> c.isDigit() }) {
                                    mobileNumber = it
                                    duplicateError = null
                                }
                            },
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

                    if (!duplicateError.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = duplicateError!!,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFDC2626),
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(Modifier.height(24.dp))

                    Button(
                        onClick = { sendOtp() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        enabled = !isSendingOtp,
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
                                "VERIFY & SEND OTP",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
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
fun MobileNumberInputPreview() {
    StayDeskTheme {
        MobileNumberInputScreen(
            googleName = "Rajesh Kumar",
            onOtpSentSuccess = { _, _, _ -> },
            onBackClick = { }
        )
    }
}

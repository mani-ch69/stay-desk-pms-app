package com.example.staydesk.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.staydesk.ui.theme.StayDeskTheme

@Composable
fun BiometricSetupScreen(
    onBiometricChoice: (enabled: Boolean) -> Unit
) {
    val context = LocalContext.current

    fun triggerBiometricPrompt() {
        val activity = context.findActivity() as? androidx.fragment.app.FragmentActivity
        if (activity != null && com.example.staydesk.utils.BiometricHelper.isBiometricAvailable(context)) {
            com.example.staydesk.utils.BiometricHelper.showBiometricPrompt(
                activity = activity,
                title = "Setup Biometric Lock",
                subtitle = "Touch the fingerprint sensor to enable biometric unlock",
                onSuccess = {
                    android.widget.Toast.makeText(context, "Fingerprint Verified! Biometric Lock Enabled.", android.widget.Toast.LENGTH_SHORT).show()
                    onBiometricChoice(true)
                },
                onError = { error ->
                    android.widget.Toast.makeText(context, "Biometric error: $error", android.widget.Toast.LENGTH_SHORT).show()
                }
            )
        } else {
            android.widget.Toast.makeText(context, "Biometric hardware is not available or enrolled on this device.", android.widget.Toast.LENGTH_LONG).show()
            onBiometricChoice(false)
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
            Spacer(Modifier.height(50.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = Color.White.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.75f)),
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        modifier = Modifier.size(90.dp),
                        shape = CircleShape,
                        color = Color(0xFFE8F5E9).copy(alpha = 0.85f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Fingerprint,
                                contentDescription = null,
                                modifier = Modifier.size(54.dp),
                                tint = Color(0xFF2E7D32)
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))

                    Text(
                        "Biometric Lock Setup",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF0F172A),
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(10.dp))

                    Text(
                        "Use your fingerprint or face recognition for instant, one-touch access to the app.",
                        fontSize = 13.sp,
                        color = Color(0xFF1E293B),
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp
                    )

                    Spacer(Modifier.height(36.dp))

                    Button(
                        onClick = { triggerBiometricPrompt() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("ENABLE BIOMETRIC", fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
                    }

                    Spacer(Modifier.height(14.dp))

                    OutlinedButton(
                        onClick = { onBiometricChoice(false) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, Color(0xFF475569)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF0F172A))
                    ) {
                        Text("SKIP FOR NOW", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }

            Spacer(Modifier.height(40.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
fun BiometricSetupPreview() {
    StayDeskTheme {
        BiometricSetupScreen(
            onBiometricChoice = { }
        )
    }
}

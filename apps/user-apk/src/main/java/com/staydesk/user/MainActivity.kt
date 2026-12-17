package com.staydesk.user

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.razorpay.Checkout
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import com.staydesk.user.data.repository.FirebaseGuestRepository
import com.staydesk.user.ui.GuestViewModel
import com.staydesk.user.ui.screens.GuestHomeScreen
import com.staydesk.user.ui.theme.StayDeskUserTheme
import org.json.JSONObject

class MainActivity : ComponentActivity(), PaymentResultWithDataListener {

    private var activeGuestViewModel: GuestViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        FirebaseGuestRepository.init(applicationContext)
        Checkout.preload(applicationContext)
        handleIncomingHotelIntent(intent)

        setContent {
            StayDeskUserTheme {
                val guestViewModel: GuestViewModel = viewModel()
                activeGuestViewModel = guestViewModel
                val uiState by guestViewModel.uiState.collectAsState()

                val googleSignInClient = remember {
                    val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(getString(R.string.default_web_client_id))
                        .requestEmail()
                        .build()
                    GoogleSignIn.getClient(this, gso)
                }

                val googleSignInLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                    try {
                        val account = task.getResult(ApiException::class.java)
                        val token = account?.idToken
                        if (!token.isNullOrBlank()) {
                            guestViewModel.signInWithGoogleToken(token)
                        } else {
                            guestViewModel.signInWithGoogleFallback(this@MainActivity)
                        }
                    } catch (e: ApiException) {
                        when (e.statusCode) {
                            CommonStatusCodes.DEVELOPER_ERROR,
                            GoogleSignInStatusCodes.SIGN_IN_FAILED -> {
                                guestViewModel.signInWithGoogleFallback(this@MainActivity)
                            }
                            GoogleSignInStatusCodes.SIGN_IN_CANCELLED,
                            CommonStatusCodes.CANCELED -> {
                                guestViewModel.setAuthError("Google sign-in was cancelled.")
                            }
                            else -> {
                                guestViewModel.setAuthError(
                                    "Google sign-in failed (${e.statusCode}): ${e.localizedMessage ?: "Please try again"}"
                                )
                            }
                        }
                    }
                }

                GuestHomeScreen(
                    state = uiState,
                    viewModel = guestViewModel,
                    onRequestGoogleSignIn = {
                        googleSignInClient.signOut().addOnCompleteListener {
                            googleSignInLauncher.launch(googleSignInClient.signInIntent)
                        }
                    },
                    onOpenRazorpay = { keyId, options ->
                        openRazorpayCheckout(keyId, options)
                    }
                )
            }
        }
    }

    private fun openRazorpayCheckout(keyId: String, options: JSONObject) {
        try {
            val checkout = Checkout()
            checkout.setKeyID(keyId)
            checkout.open(this, options)
        } catch (e: Exception) {
            activeGuestViewModel?.setPaymentError(
                "Unable to open Razorpay checkout: ${e.localizedMessage ?: "Please try again."}"
            )
        }
    }

    override fun onPaymentSuccess(razorpayPaymentId: String?, paymentData: PaymentData?) {
        val vm = activeGuestViewModel ?: return
        val paymentId = razorpayPaymentId?.trim().orEmpty()
            .ifBlank { paymentData?.paymentId?.trim().orEmpty() }
        val orderId = paymentData?.orderId?.trim().orEmpty()
        val signature = paymentData?.signature?.trim().orEmpty()
        vm.onRazorpayPaymentSuccess(
            paymentId = paymentId,
            orderId = orderId,
            signature = signature
        )
    }

    override fun onPaymentError(code: Int, response: String?, paymentData: PaymentData?) {
        activeGuestViewModel?.onRazorpayPaymentError(code, response)
    }

    override fun onDestroy() {
        activeGuestViewModel = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingHotelIntent(intent)
    }

    private fun handleIncomingHotelIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val hotelParam = data.getQueryParameter("hotel")?.trim()
        if (!hotelParam.isNullOrEmpty()) {
            FirebaseGuestRepository.switchHotelId(hotelParam)
        }
    }
}

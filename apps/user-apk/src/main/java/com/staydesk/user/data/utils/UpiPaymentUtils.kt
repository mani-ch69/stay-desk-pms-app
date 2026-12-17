package com.staydesk.user.data.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

data class UpiAppSpec(
    val id: String,
    val displayName: String,
    val packageName: String
)

enum class UpiPaymentStatus {
    SUCCESS,
    SUBMITTED,
    FAILED,
    CANCELLED
}

data class UpiPaymentOutcome(
    val status: UpiPaymentStatus,
    val txnId: String = "",
    val txnRef: String = "",
    val approvalRefNo: String = "",
    val message: String = ""
)

object UpiPaymentUtils {
    // Merchant UPI credentials from Ganga homes-Q664816417.pdf
    const val MERCHANT_UPI_ID = "Q664816417@ybl"
    const val MERCHANT_PAYEE_NAME = "Ganga homes"

    val SUPPORTED_UPI_APPS: List<UpiAppSpec> = listOf(
        UpiAppSpec("phonepe", "PhonePe", "com.phonepe.app"),
        UpiAppSpec("gpay", "Google Pay", "com.google.android.apps.nbu.paisa.user"),
        UpiAppSpec("paytm", "Paytm", "net.one97.paytm"),
        UpiAppSpec("bhim", "BHIM", "in.org.npci.upiapp")
    )

    private fun encodeParam(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun calculatePercentageAmount(totalAmount: Double, percent: Double = 20.0): Double {
        if (totalAmount <= 0.0 || percent <= 0.0) return 0.0
        val raw = (totalAmount * percent / 100.0) + 1e-9
        return (raw * 100.0).roundToInt() / 100.0
    }

    fun buildUpiPaymentUri(
        upiId: String = MERCHANT_UPI_ID,
        payeeName: String = MERCHANT_PAYEE_NAME,
        amount: Double? = null,
        transactionNote: String = "Stay Desk Room Booking",
        transactionRef: String = ""
    ): String {
        val params = mutableListOf(
            "pa=${encodeParam(upiId.trim())}",
            "pn=${encodeParam(payeeName.trim())}",
            "cu=INR"
        )
        if (amount != null && amount > 0.0) {
            params.add("am=${String.format(Locale.US, "%.2f", amount)}")
        }
        if (transactionNote.isNotBlank()) {
            params.add("tn=${encodeParam(transactionNote.trim())}")
        }
        if (transactionRef.isNotBlank()) {
            params.add("tr=${encodeParam(transactionRef.trim())}")
        }
        return "upi://pay?${params.joinToString("&")}"
    }

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun createUpiPaymentIntent(
        upiUri: String,
        targetPackage: String? = null
    ): Intent {
        return Intent(Intent.ACTION_VIEW, Uri.parse(upiUri)).apply {
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
        }
    }

    fun parseUpiResult(resultCode: Int, responseExtra: String?): UpiPaymentOutcome {
        val raw = responseExtra?.trim().orEmpty()
        if (raw.isBlank()) {
            return if (resultCode == Activity.RESULT_CANCELED) {
                UpiPaymentOutcome(
                    status = UpiPaymentStatus.CANCELLED,
                    message = "UPI payment was cancelled."
                )
            } else {
                UpiPaymentOutcome(
                    status = UpiPaymentStatus.FAILED,
                    message = "Payment confirmation was not received from the UPI app. Please retry or choose Pay at Property."
                )
            }
        }

        val fields = raw.split("&").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else part.substring(0, idx).lowercase(Locale.ROOT) to part.substring(idx + 1)
        }.toMap()

        val statusRaw = fields["status"]?.trim()?.uppercase(Locale.ROOT).orEmpty()
        val txnId = fields["txnid"].orEmpty()
        val txnRef = fields["txnref"].orEmpty()
        val approvalRef = fields["approvalrefno"].orEmpty()

        return when (statusRaw) {
            "SUCCESS" -> UpiPaymentOutcome(
                status = UpiPaymentStatus.SUCCESS,
                txnId = txnId,
                txnRef = txnRef,
                approvalRefNo = approvalRef,
                message = "UPI payment successful."
            )
            "SUBMITTED", "PENDING" -> UpiPaymentOutcome(
                status = UpiPaymentStatus.SUBMITTED,
                txnId = txnId,
                txnRef = txnRef,
                approvalRefNo = approvalRef,
                message = "Payment is pending confirmation from your UPI app."
            )
            "FAILURE", "FAILED" -> UpiPaymentOutcome(
                status = UpiPaymentStatus.FAILED,
                txnId = txnId,
                txnRef = txnRef,
                approvalRefNo = approvalRef,
                message = "UPI payment failed. Please retry or choose Pay at Property."
            )
            else -> UpiPaymentOutcome(
                status = UpiPaymentStatus.CANCELLED,
                txnId = txnId,
                txnRef = txnRef,
                approvalRefNo = approvalRef,
                message = "UPI payment was cancelled."
            )
        }
    }
}

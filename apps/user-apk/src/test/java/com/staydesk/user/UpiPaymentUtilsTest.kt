package com.staydesk.user

import android.app.Activity
import com.staydesk.user.data.utils.UpiPaymentStatus
import com.staydesk.user.data.utils.UpiPaymentUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpiPaymentUtilsTest {

    @Test
    fun `buildUpiPaymentUri includes Ganga homes UPI ID and exact amount`() {
        val uri = UpiPaymentUtils.buildUpiPaymentUri(
            amount = 2450.5,
            transactionNote = "Booking Room 101",
            transactionRef = "SD12345678"
        )
        assertTrue(uri.startsWith("upi://pay?"))
        assertTrue(uri.contains("pa=Q664816417%40ybl"))
        assertTrue(uri.contains("pn=Ganga%20homes"))
        assertTrue(uri.contains("am=2450.50"))
        assertTrue(uri.contains("cu=INR"))
        assertTrue(uri.contains("tr=SD12345678"))
    }

    @Test
    fun `parseUpiResult detects SUCCESS and extracts txnId`() {
        val outcome = UpiPaymentUtils.parseUpiResult(
            resultCode = Activity.RESULT_OK,
            responseExtra = "txnId=YBL123456789&responseCode=00&Status=SUCCESS&txnRef=SD12345678"
        )
        assertEquals(UpiPaymentStatus.SUCCESS, outcome.status)
        assertEquals("YBL123456789", outcome.txnId)
        assertEquals("SD12345678", outcome.txnRef)
    }

    @Test
    fun `parseUpiResult handles FAILURE and user cancellation`() {
        val failed = UpiPaymentUtils.parseUpiResult(
            resultCode = Activity.RESULT_OK,
            responseExtra = "Status=FAILURE&txnRef=SD12345678"
        )
        assertEquals(UpiPaymentStatus.FAILED, failed.status)

        val cancelled = UpiPaymentUtils.parseUpiResult(
            resultCode = Activity.RESULT_CANCELED,
            responseExtra = null
        )
        assertEquals(UpiPaymentStatus.CANCELLED, cancelled.status)
    }

    @Test
    fun `calculatePercentageAmount computes exact 20 percent advance`() {
        assertEquals(300.0, UpiPaymentUtils.calculatePercentageAmount(1500.0, 20.0), 0.01)
        assertEquals(315.0, UpiPaymentUtils.calculatePercentageAmount(1575.0, 20.0), 0.01)
        assertEquals(0.0, UpiPaymentUtils.calculatePercentageAmount(0.0, 20.0), 0.01)
    }
}

package com.example.staydesk.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.BusinessDetails
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

object ReceiptHelper {

    fun generatePaymentUpiQrCode(
        upiId: String = "9450872557@kotakbank",
        payeeName: String = "MANISH CHAURASIYA",
        amount: Double? = null,
        size: Int = 180
    ): android.graphics.Bitmap? {
        return try {
            val upiUri = if (amount != null && amount > 0) {
                "upi://pay?pa=${Uri.encode(upiId)}&pn=${Uri.encode(payeeName)}&am=${String.format(Locale.US, "%.2f", amount)}&cu=INR"
            } else {
                "upi://pay?pa=${Uri.encode(upiId)}&pn=${Uri.encode(payeeName)}&cu=INR"
            }

            val writer = com.google.zxing.qrcode.QRCodeWriter()
            val hints = mapOf(
                com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M,
                com.google.zxing.EncodeHintType.MARGIN to 1
            )
            val bitMatrix = writer.encode(upiUri, com.google.zxing.BarcodeFormat.QR_CODE, size, size, hints)
            val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            for (x in 0 until size) {
                for (y in 0 until size) {
                    bmp.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                }
            }
            bmp
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun generateBookingPdfReceipt(
        context: Context,
        booking: Booking,
        businessDetails: BusinessDetails,
        roomType: String
    ): Uri? {
        try {
            val pdfDocument = android.graphics.pdf.PdfDocument()
            // 4-Inch Thermal / A4 Receipt Format: Width = 288pt (4-Inch), Height = 750pt
            val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(288, 750, 1).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas

            val headerPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 14f
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val centerSubPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.DKGRAY
                textSize = 9.5f
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val centerBoldTitlePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 11.5f
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val leftBoldTitlePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 10.5f
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.LEFT
            }
            val centerBoldPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 10.5f
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val centerRegularPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 10f
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val leftPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 10f
            }
            val rightPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 10f
                textAlign = android.graphics.Paint.Align.RIGHT
            }
            val rightBoldPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 11f
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.RIGHT
            }
            val dashedLinePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.DKGRAY
                textSize = 9f
                textAlign = android.graphics.Paint.Align.CENTER
            }

            var y = 52f
            val centerX = 144f
            val leftX = 20f
            val rightX = 268f

            // 1. Hotel Header (4-Inch Center Header)
            val hotelName = businessDetails.hotelName.ifBlank { businessDetails.propertyName.ifEmpty { "STAY DESK HOTEL" } }
            canvas.drawText(hotelName.uppercase(), centerX, y, headerPaint)
            y += 16f

            val fullAddress = listOf(businessDetails.address, businessDetails.city, businessDetails.state, businessDetails.pinCode)
                .filter { it.isNotBlank() }
                .joinToString(", ")

            if (fullAddress.isNotEmpty()) {
                if (fullAddress.length > 42) {
                    val splitIdx = fullAddress.lastIndexOf(' ', 42).let { if (it > 15) it else 42 }
                    val line1 = fullAddress.substring(0, splitIdx).trim()
                    val line2 = fullAddress.substring(splitIdx).trim().let { if (it.length > 42) it.take(42) + "..." else it }
                    canvas.drawText(line1, centerX, y, centerSubPaint)
                    y += 13f
                    canvas.drawText(line2, centerX, y, centerSubPaint)
                    y += 13f
                } else {
                    canvas.drawText(fullAddress, centerX, y, centerSubPaint)
                    y += 13f
                }
            }
            if (businessDetails.phone.isNotEmpty()) {
                canvas.drawText("Ph: ${businessDetails.phone}", centerX, y, centerSubPaint)
                y += 13f
            }
            if (businessDetails.email.isNotEmpty()) {
                canvas.drawText("Email: ${businessDetails.email}", centerX, y, centerSubPaint)
                y += 13f
            }
            if (businessDetails.gstNumber.isNotEmpty()) {
                canvas.drawText("GSTIN: ${businessDetails.gstNumber}", centerX, y, centerSubPaint)
                y += 13f
            }

            canvas.drawText("----------------------------------------------------------", centerX, y, dashedLinePaint)
            y += 16f

            // 2. Receipt Details (Centered Titles & Info)
            val dfDate = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
            val dfTime = SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault())

            canvas.drawText("BOOKING RECEIPT / INVOICE", centerX, y, centerBoldTitlePaint)
            y += 16f

            canvas.drawText("BK #: BK#${booking.bookingNumber.ifBlank { booking.id.take(8) }}  |  Date: ${dfDate.format(Date(booking.timestamp))}", centerX, y, centerBoldPaint)
            y += 15f

            canvas.drawText("Guest Name: ${booking.guestName.ifBlank { "Guest" }}", centerX, y, centerRegularPaint)
            y += 14f

            canvas.drawText("Phone: ${booking.guestPhone.ifBlank { "N/A" }}", centerX, y, centerRegularPaint)
            y += 14f

            val rawRoomNo = booking.roomNumber.trim()
            val cleanRoomNo = rawRoomNo.removePrefix("Room ").trim().ifBlank { "101" }
            val displayRoomStr = when {
                cleanRoomNo.startsWith("Room", ignoreCase = true) -> cleanRoomNo
                else -> "Room $cleanRoomNo"
            }
            val roomQtySuffix = if (booking.roomQuantity > 1) " (${booking.roomQuantity} Rooms)" else ""
            canvas.drawText("$displayRoomStr$roomQtySuffix", centerX, y, centerRegularPaint)
            y += 15f

            val nights = ((booking.checkOutDate - booking.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
            canvas.drawText("Check-In: ${dfTime.format(Date(booking.checkInDate))}", centerX, y, centerRegularPaint)
            y += 14f
            canvas.drawText("Check-Out: ${dfTime.format(Date(booking.checkOutDate))}  ($nights Nights)", centerX, y, centerRegularPaint)
            y += 15f

            canvas.drawText("----------------------------------------------------------", centerX, y, dashedLinePaint)
            y += 16f

            // 3. Financial Breakdown
            val perNightRate = booking.roomRent
            val subtotal = perNightRate * nights * booking.roomQuantity
            val autoGstRate = if (perNightRate <= 1000) 0.0 else if (perNightRate <= 7500) 0.05 else 0.18
            val gstTaxVal = if (subtotal > 0) subtotal * autoGstRate else 0.0
            val totalAmount = if (booking.totalAmount > 0) booking.totalAmount else (subtotal + gstTaxVal - booking.discount)
            val advanceVal = booking.advancePaid
            val remaining = (totalAmount - advanceVal).coerceAtLeast(0.0)

            canvas.drawText("Room Rent ($nights N x ${booking.roomQuantity} R)", leftX, y, leftPaint)
            canvas.drawText("Rs.${subtotal.toInt()}", rightX, y, rightPaint)
            y += 15f

            canvas.drawText("GST Tax (${(autoGstRate * 100).toInt()}%)", leftX, y, leftPaint)
            canvas.drawText("+Rs.${gstTaxVal.toInt()}", rightX, y, rightPaint)
            y += 15f

            if (booking.discount > 0) {
                canvas.drawText("Discount", leftX, y, leftPaint)
                canvas.drawText("-Rs.${booking.discount.toInt()}", rightX, y, rightPaint)
                y += 15f
            }

            canvas.drawText("----------------------------------------------------------", centerX, y, dashedLinePaint)
            y += 16f

            // 4. Totals (Left Aligned Title & Right Aligned Values)
            canvas.drawText("TOTAL AMOUNT:", leftX, y, leftBoldTitlePaint)
            canvas.drawText("Rs.${totalAmount.toInt()}", rightX, y, rightBoldPaint)
            y += 16f

            canvas.drawText("Advance Paid:", leftX, y, leftPaint)
            canvas.drawText("Rs.${advanceVal.toInt()}", rightX, y, rightPaint)
            y += 15f

            canvas.drawText("REMAINING BAL:", leftX, y, leftBoldTitlePaint)
            canvas.drawText("Rs.${remaining.toInt()}", rightX, y, rightBoldPaint)
            y += 20f

            canvas.drawText("----------------------------------------------------------", centerX, y, dashedLinePaint)
            y += 16f

            // 5. Bottom Kotak 811 UPI Payment QR Code (MANISH CHAURASIYA - 9450872557@kotakbank)
            val qrBmp = generatePaymentUpiQrCode(
                upiId = "9450872557@kotakbank",
                payeeName = "MANISH CHAURASIYA",
                amount = if (remaining > 0) remaining else null,
                size = 140
            )
            if (qrBmp != null) {
                canvas.drawBitmap(qrBmp, centerX - 70f, y, null)
                y += 148f
                canvas.drawText("Scan to pay with any UPI app", centerX, y, centerBoldPaint)
                y += 13f
                canvas.drawText("MANISH CHAURASIYA | 9450872557@kotakbank", centerX, y, centerSubPaint)
                y += 16f
            }

            // 6. Footer & Bottom Corner Branding
            canvas.drawText("*** THANK YOU FOR STAYING ***", centerX, y, centerSubPaint)
            y += 18f

            val brandingPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.GRAY
                textSize = 8.5f
                textAlign = android.graphics.Paint.Align.RIGHT
                isFakeBoldText = true
            }
            canvas.drawText("Powered by StayDesk", rightX, y, brandingPaint)

            pdfDocument.finishPage(page)

            // Save 4-Inch POS Thermal Receipt PDF
            val pdfFile = File(context.cacheDir, "Bill_Receipt_${booking.bookingNumber.ifBlank { booking.id }}.pdf")
            val outputStream = FileOutputStream(pdfFile)
            pdfDocument.writeTo(outputStream)
            pdfDocument.close()
            outputStream.close()

            return FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    fun generateGuestLedgerPdf(
        context: Context,
        booking: Booking,
        businessDetails: BusinessDetails,
        roomType: String
    ): Uri? {
        try {
            val pdfDocument = android.graphics.pdf.PdfDocument()
            val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(288, 750, 1).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas

            val headerPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 13f
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val centerSubPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.DKGRAY
                textSize = 9f
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val centerBoldTitlePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 11f
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val leftBoldTitlePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 10f
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.LEFT
            }
            val leftPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 9.5f
            }
            val rightPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 9.5f
                textAlign = android.graphics.Paint.Align.RIGHT
            }
            val rightBoldPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 10.5f
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.RIGHT
            }
            val dashedLinePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.DKGRAY
                textSize = 8.5f
                textAlign = android.graphics.Paint.Align.CENTER
            }

            var y = 52f
            val centerX = 144f
            val leftX = 20f
            val rightX = 268f

            // Hotel Header
            val hotelName = businessDetails.hotelName.ifBlank { businessDetails.propertyName.ifEmpty { "STAY DESK HOTEL" } }
            canvas.drawText(hotelName.uppercase(), centerX, y, headerPaint)
            y += 16f

            val fullAddress = listOf(businessDetails.address, businessDetails.city, businessDetails.state, businessDetails.pinCode)
                .filter { it.isNotBlank() }
                .joinToString(", ")

            if (fullAddress.isNotEmpty()) {
                if (fullAddress.length > 42) {
                    val splitIdx = fullAddress.lastIndexOf(' ', 42).let { if (it > 15) it else 42 }
                    val line1 = fullAddress.substring(0, splitIdx).trim()
                    val line2 = fullAddress.substring(splitIdx).trim().let { if (it.length > 42) it.take(42) + "..." else it }
                    canvas.drawText(line1, centerX, y, centerSubPaint)
                    y += 13f
                    canvas.drawText(line2, centerX, y, centerSubPaint)
                    y += 13f
                } else {
                    canvas.drawText(fullAddress, centerX, y, centerSubPaint)
                    y += 13f
                }
            }
            if (businessDetails.phone.isNotEmpty()) {
                canvas.drawText("Ph: ${businessDetails.phone}", centerX, y, centerSubPaint)
                y += 13f
            }
            if (businessDetails.email.isNotEmpty()) {
                canvas.drawText("Email: ${businessDetails.email}", centerX, y, centerSubPaint)
                y += 13f
            }
            if (businessDetails.gstNumber.isNotEmpty()) {
                canvas.drawText("GSTIN: ${businessDetails.gstNumber}", centerX, y, centerSubPaint)
                y += 13f
            }

            canvas.drawText("----------------------------------------------------------", centerX, y, dashedLinePaint)
            y += 16f

            // Receipt Title & Details
            val dfDate = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
            val dfTime = SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault())

            canvas.drawText("BOOKING RECEIPT / INVOICE", centerX, y, centerBoldTitlePaint)
            y += 16f

            canvas.drawText("BK #: BK#${booking.bookingNumber.ifBlank { booking.id.take(8) }}  |  Date: ${dfDate.format(Date(booking.timestamp))}", centerX, y, centerSubPaint)
            y += 15f

            canvas.drawText("Guest: ${booking.guestName.ifBlank { "Guest" }} (${booking.guestPhone})", centerX, y, centerSubPaint)
            y += 14f

            val cleanRoomNo = booking.roomNumber.removePrefix("Room ").trim().ifBlank { "101" }
            val displayRoomStr = if (cleanRoomNo.startsWith("Room")) cleanRoomNo else "Room $cleanRoomNo"
            val roomQtySuffix = if (booking.roomQuantity > 1) " (${booking.roomQuantity} Rooms)" else ""
            canvas.drawText("$displayRoomStr$roomQtySuffix", centerX, y, centerSubPaint)
            y += 14f

            val nights = ((booking.checkOutDate - booking.checkInDate) / 86400000L).toInt().coerceAtLeast(1)
            canvas.drawText("In: ${dfTime.format(Date(booking.checkInDate))}  |  Out: ${dfTime.format(Date(booking.checkOutDate))}", centerX, y, centerSubPaint)
            y += 16f

            canvas.drawText("----------------------------------------------------------", centerX, y, dashedLinePaint)
            y += 16f

            // Itemized Folio Transactions Table
            canvas.drawText("FOLIO TRANSACTIONS (DEBITS / CREDITS)", leftX, y, leftBoldTitlePaint)
            y += 16f

            val perNight = booking.roomRent
            val subtotal = perNight * nights * booking.roomQuantity
            val extraServicesTotal = booking.extraServices.sumOf { it.amount }
            val totalGuestCharges = subtotal + extraServicesTotal
            val autoGstRate = if (perNight <= 1000) 0.0 else if (perNight <= 7500) 0.05 else 0.18
            val gstVal = if (autoGstRate > 0) totalGuestCharges - (totalGuestCharges / (1.0 + autoGstRate)) else 0.0
            val advanceVal = booking.advancePaid
            val remaining = (totalGuestCharges - advanceVal).coerceAtLeast(0.0)

            // Debit Entry: Accommodation
            canvas.drawText("[+] Room Accommodation ($nights N)", leftX, y, leftPaint)
            canvas.drawText("Rs.${subtotal.toInt()}", rightX, y, rightPaint)
            y += 14f

            // Debit Entries: Itemized Food & Services (Breakfast, Lunch, Dinner, Laundry, etc.)
            booking.extraServices.forEach { service ->
                val desc = if (service.title.length > 25) service.title.take(25) + "..." else service.title
                canvas.drawText("[+] ${service.category}: $desc", leftX, y, leftPaint)
                canvas.drawText("+Rs.${service.amount.toInt()}", rightX, y, rightPaint)
                y += 14f
            }

            // GST Tax Portion Included
            if (autoGstRate > 0) {
                canvas.drawText("  (Incl. GST Tax ${(autoGstRate * 100).toInt()}%)", leftX, y, leftPaint)
                canvas.drawText("Rs.${gstVal.toInt()} (Incl.)", rightX, y, rightPaint)
                y += 14f
            }

            // Credit Entry: Advance Paid
            if (advanceVal > 0) {
                canvas.drawText("[-] Payments Received (${booking.paymentMode})", leftX, y, leftPaint)
                canvas.drawText("-Rs.${advanceVal.toInt()}", rightX, y, rightPaint)
                y += 14f
            }

            canvas.drawText("----------------------------------------------------------", centerX, y, dashedLinePaint)
            y += 16f

            // Folio Summary Totals
            canvas.drawText("TOTAL DEBITS (CHARGES):", leftX, y, leftBoldTitlePaint)
            canvas.drawText("Rs.${totalGuestCharges.toInt()}", rightX, y, rightBoldPaint)
            y += 16f

            canvas.drawText("TOTAL CREDITS (PAID):", leftX, y, leftPaint)
            canvas.drawText("Rs.${advanceVal.toInt()}", rightX, y, rightPaint)
            y += 15f

            val statusText = if (remaining <= 0) "SETTLED (ZERO BAL)" else "OUTSTANDING BAL:"
            canvas.drawText(statusText, leftX, y, leftBoldTitlePaint)
            canvas.drawText("Rs.${remaining.toInt()}", rightX, y, rightBoldPaint)
            y += 20f

            canvas.drawText("----------------------------------------------------------", centerX, y, dashedLinePaint)
            y += 16f

            // Bottom Google Location QR Code with Pin Symbol
            val qrBmp = generatePaymentUpiQrCode("9450872557@kotakbank", "MANISH CHAURASIYA", if (remaining > 0) remaining else null, 140)
            if (qrBmp != null) {
                canvas.drawBitmap(qrBmp, centerX - 70f, y, null)
                y += 148f
                canvas.drawText("Scan to Pay Pending Ledger Balance via UPI", centerX, y, centerSubPaint)
                y += 16f
            }

            // Footer
            canvas.drawText("*** THANK YOU FOR STAYING ***", centerX, y, centerSubPaint)
            y += 18f

            val brandingPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.GRAY
                textSize = 8.5f
                textAlign = android.graphics.Paint.Align.RIGHT
                isFakeBoldText = true
            }
            canvas.drawText("Powered by StayDesk", rightX, y, brandingPaint)

            pdfDocument.finishPage(page)

            // Save PDF
            val pdfFile = File(context.cacheDir, "Guest_Ledger_${booking.bookingNumber.ifBlank { booking.id }}.pdf")
            val outputStream = FileOutputStream(pdfFile)
            pdfDocument.writeTo(outputStream)
            pdfDocument.close()
            outputStream.close()

            return FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    fun printPdfDocument(context: Context, pdfUri: Uri, jobName: String = "StayDesk_Bill_Receipt") {
        try {
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? android.print.PrintManager
            if (printManager != null) {
                val printAdapter = object : android.print.PrintDocumentAdapter() {
                    override fun onLayout(
                        oldAttributes: android.print.PrintAttributes?,
                        newAttributes: android.print.PrintAttributes?,
                        cancellationSignal: android.os.CancellationSignal?,
                        callback: LayoutResultCallback?,
                        extras: android.os.Bundle?
                    ) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback?.onLayoutCancelled()
                            return
                        }
                        val builder = android.print.PrintDocumentInfo.Builder(jobName)
                            .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                            .setPageCount(1)
                        callback?.onLayoutFinished(builder.build(), true)
                    }

                    override fun onWrite(
                        pages: Array<out android.print.PageRange>?,
                        destination: android.os.ParcelFileDescriptor?,
                        cancellationSignal: android.os.CancellationSignal?,
                        callback: WriteResultCallback?
                    ) {
                        try {
                            val inputStream = context.contentResolver.openInputStream(pdfUri)
                            val outputStream = FileOutputStream(destination?.fileDescriptor)
                            inputStream?.copyTo(outputStream)
                            inputStream?.close()
                            outputStream?.close()
                            callback?.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
                        } catch (e: Exception) {
                            callback?.onWriteFailed(e.localizedMessage)
                        }
                    }
                }

                // Default 80mm / 3-Inch POS Thermal Roll (3150 mils = 80mm width = 3.15 inches)
                val thermalMediaSize = android.print.PrintAttributes.MediaSize("MEDIA_SIZE_80MM", "80mm Thermal Roll (3-Inch)", 3150, 8000)
                val printAttributes = android.print.PrintAttributes.Builder()
                    .setMediaSize(thermalMediaSize)
                    .setColorMode(android.print.PrintAttributes.COLOR_MODE_MONOCHROME)
                    .setMinMargins(android.print.PrintAttributes.Margins(0, 0, 0, 0))
                    .build()

                printManager.print(jobName, printAdapter, printAttributes)
            } else {
                openPdfReceipt(context, pdfUri)
            }
        } catch (e: Exception) {
            openPdfReceipt(context, pdfUri)
        }
    }

    fun openPdfReceipt(context: Context, pdfUri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(pdfUri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Open / View PDF Receipt"))
        } catch (e: Exception) {
            Toast.makeText(context, "No PDF viewer app found", Toast.LENGTH_SHORT).show()
        }
    }

    fun sharePdfReceipt(context: Context, pdfUri: Uri) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Share PDF Receipt"))
        } catch (e: Exception) {
            Toast.makeText(context, "Share error", Toast.LENGTH_SHORT).show()
        }
    }

    fun printBookingReceipt(
        context: Context,
        booking: Booking,
        businessDetails: BusinessDetails,
        roomType: String
    ) {
        val receiptText = buildReceiptText(booking, businessDetails, roomType)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Booking Receipt - ${booking.id}")
            putExtra(Intent.EXTRA_TEXT, receiptText)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Print / Share Receipt"))
    }

    fun shareReceiptOnWhatsApp(
        context: Context,
        booking: Booking,
        businessDetails: BusinessDetails,
        roomType: String
    ) {
        val receiptText = buildReceiptText(booking, businessDetails, roomType)
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("https://api.whatsapp.com/send?phone=${booking.guestPhone}&text=${Uri.encode(receiptText)}")
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "WhatsApp is not installed on this device", Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildReceiptText(
        booking: Booking,
        businessDetails: BusinessDetails,
        roomType: String
    ): String {
        val hotelName = businessDetails.hotelName.ifBlank { businessDetails.propertyName.ifEmpty { "STAY DESK HOTEL" } }
        val addressLine = listOf(businessDetails.address, businessDetails.city, businessDetails.state, businessDetails.pinCode)
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .takeIf { it.isNotBlank() }?.let { "\nAddress: $it" } ?: ""
        val phoneLine = businessDetails.phone.takeIf { it.isNotBlank() }?.let { "\nPhone: $it" } ?: ""
        val emailLine = businessDetails.email.takeIf { it.isNotBlank() }?.let { "\nEmail: $it" } ?: ""
        val gstLine = businessDetails.gstNumber.takeIf { it.isNotBlank() }?.let { "\nGSTIN: $it" } ?: ""

        val dfDate = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val dfTime = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val roomQtySuffix = if (booking.roomQuantity > 1) " (${booking.roomQuantity} Rooms)" else ""

        return """
            --- $hotelName ---$addressLine$phoneLine$emailLine$gstLine
            ----------------------------
            Booking ID: BK#${booking.bookingNumber.ifBlank { booking.id.take(8) }}
            Date: ${dfDate.format(Date(booking.timestamp))}
            Guest Name: ${booking.guestName}
            Phone: ${booking.guestPhone}
            Room No: ${booking.roomNumber}$roomQtySuffix ($roomType)
            Check-In: ${dfTime.format(Date(booking.checkInDate))}
            Check-Out: ${dfTime.format(Date(booking.checkOutDate))}
            Total Amount: ₹${booking.totalAmount}
            Advance Paid: ₹${booking.advancePaid}
            Balance: ₹${(booking.totalAmount - booking.advancePaid).coerceAtLeast(0.0)}
            Status: ${booking.status}
            ----------------------------
            Thank you for choosing $hotelName!
        """.trimIndent()
    }
}

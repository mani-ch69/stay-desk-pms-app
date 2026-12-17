package com.example.staydesk.utils

import com.example.staydesk.data.model.Booking
import com.example.staydesk.data.model.GuestIdentity
import com.example.staydesk.data.model.Room
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class ParsedBookingResult(
    val booking: Booking,
    val filledFields: List<String>,
    val rawText: String
)

/**
 * Parses handwritten or printed booking notes/slips recognized by ML Kit OCR
 * into structured [Booking] fields for automatic form population.
 */
object BookingSlipParser {

    private val monthNames = listOf(
        "jan", "january", "feb", "february", "mar", "march", "apr", "april",
        "may", "jun", "june", "jul", "july", "aug", "august",
        "sep", "sept", "september", "oct", "october", "nov", "november", "dec", "december"
    )

    private val nonNameKeywords = setOf(
        "booking", "reservation", "receipt", "hotel", "resort", "staydesk", "room",
        "check", "checkin", "checkout", "arrival", "departure", "rent", "rate",
        "tariff", "advance", "total", "paid", "cash", "upi", "card", "online",
        "phone", "mobile", "mob", "contact", "address", "addr", "aadhaar", "aadhar",
        "guest", "guests", "pax", "night", "nights", "date", "bill", "slip"
    )

    fun parse(
        rawText: String,
        availableRooms: List<Room> = emptyList(),
        baseBooking: Booking = Booking(),
        referenceTimeMs: Long = System.currentTimeMillis()
    ): ParsedBookingResult {
        val cleanedText = rawText.trim()
        if (cleanedText.isBlank()) {
            return ParsedBookingResult(baseBooking, emptyList(), rawText)
        }

        val lines = cleanedText.lines().map { it.trim() }.filter { it.isNotBlank() }
        val filled = mutableListOf<String>()

        // 1. Mobile Number (Indian 10-digit prioritized)
        val phone = extractPhone(cleanedText)
        if (phone.isNotBlank()) filled.add("Mobile")

        // 2. Aadhaar / ID Number
        val idNumber = extractIdNumber(cleanedText, phone)
        if (idNumber.isNotBlank()) filled.add("ID Proof")

        // 3. Room Number, Type, Quantity
        val roomNumber = extractRoomNumber(cleanedText)
        if (roomNumber.isNotBlank()) filled.add("Room $roomNumber")

        val roomQty = extractRoomQuantity(cleanedText) ?: baseBooking.roomQuantity.coerceAtLeast(1)

        var roomType = extractRoomType(cleanedText, availableRooms)
        if (roomType.isBlank() && roomNumber.isNotBlank()) {
            roomType = availableRooms.find {
                it.roomNumber.removePrefix("Room ").trim().equals(roomNumber, ignoreCase = true)
            }?.roomType.orEmpty()
        }
        if (roomType.isNotBlank()) filled.add("Room Type")

        // 4. Guests count
        val guests = extractGuests(cleanedText)
        if (guests != null) filled.add("Guests")

        // 5. Dates (Check-in & Check-out)
        val (parsedCheckIn, parsedCheckOut) = extractDates(cleanedText, referenceTimeMs)
        if (parsedCheckIn != null) filled.add("Check-in")
        if (parsedCheckOut != null) filled.add("Check-out")

        val finalCheckIn = parsedCheckIn ?: toNoonMillis(
            if (baseBooking.checkInDate > 0L) baseBooking.checkInDate else referenceTimeMs
        )
        val nightsCount = extractNights(cleanedText)
        val finalCheckOut = when {
            parsedCheckOut != null && parsedCheckOut > finalCheckIn -> parsedCheckOut
            nightsCount != null && nightsCount > 0 -> finalCheckIn + nightsCount * 86_400_000L
            parsedCheckIn != null -> parsedCheckIn + 86_400_000L
            baseBooking.checkOutDate > finalCheckIn -> baseBooking.checkOutDate
            else -> finalCheckIn + 86_400_000L
        }
        if (parsedCheckOut == null && nightsCount != null) filled.add("Check-out")

        val resolvedNights = ((finalCheckOut - finalCheckIn) / 86_400_000L).toInt().coerceAtLeast(1)

        // 6. Rent, Advance, Payment Mode
        var rent = extractRent(cleanedText)
        val advance = extractAdvance(cleanedText)
        if (rent == null) {
            val total = extractTotalAmount(cleanedText)
            if (total != null && total > 0.0) {
                rent = total / resolvedNights
            }
        }
        if (rent != null && rent > 0.0) filled.add("Rent")
        if (advance != null && advance > 0.0) filled.add("Advance")

        val paymentMode = extractPaymentMode(cleanedText)
        if (paymentMode != null) filled.add("Payment Mode")

        // 7. Address
        val address = extractAddress(lines)
        if (address.isNotBlank()) filled.add("Address")

        // 8. Guest Name
        val guestName = extractGuestName(lines)
        if (guestName.isNotBlank()) filled.add("Guest Name")

        val finalRent = rent ?: baseBooking.roomRent
        val finalTotal = if (finalRent > 0.0) finalRent * resolvedNights * roomQty else baseBooking.totalAmount
        val finalIdentities = if (idNumber.isNotBlank()) {
            listOf(GuestIdentity(idType = "Aadhar Card", idNumber = idNumber))
        } else {
            baseBooking.guestIdentities
        }

        val updatedBooking = baseBooking.copy(
            guestName = guestName.ifBlank { baseBooking.guestName },
            guestPhone = phone.ifBlank { baseBooking.guestPhone },
            guestAddress = address.ifBlank { baseBooking.guestAddress },
            roomNumber = roomNumber.ifBlank { baseBooking.roomNumber },
            roomType = roomType.ifBlank { baseBooking.roomType },
            roomQuantity = roomQty,
            numberOfGuests = guests ?: baseBooking.numberOfGuests.coerceAtLeast(1),
            checkInDate = finalCheckIn,
            checkOutDate = finalCheckOut,
            roomRent = finalRent,
            totalAmount = finalTotal,
            advancePaid = advance ?: baseBooking.advancePaid,
            paymentMode = paymentMode ?: baseBooking.paymentMode,
            guestIdentities = finalIdentities
        )

        return ParsedBookingResult(
            booking = updatedBooking,
            filledFields = filled.distinct(),
            rawText = cleanedText
        )
    }

    private fun extractPhone(text: String): String {
        val labeledRegex = Regex(
            """(?i)(?:mob(?:ile)?|phone|ph|contact|tel|call|whatsapp|wa)\s*[:.\-=]?\s*([+\d][\d\s\-()]{8,16}\d)"""
        )
        val labeledMatch = labeledRegex.find(text)?.groupValues?.getOrNull(1)
        if (!labeledMatch.isNullOrBlank()) {
            val digits = labeledMatch.filter { it.isDigit() }
            if (digits.length >= 10) {
                val ten = digits.takeLast(10)
                return "+91 $ten"
            }
        }

        // General 10-digit Indian mobile pattern (exclude 12-digit Aadhaar matches)
        val mobileRegex = Regex("""(?<!\d)(?:\+?91[\s\-]?|0)?([6-9]\d{4}[\s\-]?\d{5})(?!\d)""")
        val found = mobileRegex.find(text)?.groupValues?.getOrNull(1)?.filter { it.isDigit() }
        return if (!found.isNullOrBlank() && found.length == 10) "+91 $found" else ""
    }

    private fun extractIdNumber(text: String, phone: String): String {
        val phoneDigits = phone.filter { it.isDigit() }.takeLast(10)
        val labeledRegex = Regex("""(?i)(?:aadhaar|aadhar|uid|id\s*no\.?)\s*[:.\-=]?\s*(\d[\d\s\-]{10,16}\d)""")
        val labeled = labeledRegex.find(text)?.groupValues?.getOrNull(1)?.filter { it.isDigit() }
        if (!labeled.isNullOrBlank() && labeled.length >= 12) {
            return labeled.take(12)
        }
        val aadhaarRegex = Regex("""(?<!\d)(\d{4}[\s\-]?\d{4}[\s\-]?\d{4})(?!\d)""")
        for (match in aadhaarRegex.findAll(text)) {
            val digits = match.groupValues[1].filter { it.isDigit() }
            if (digits.length == 12 && !digits.endsWith(phoneDigits)) {
                return digits
            }
        }
        return ""
    }

    private fun extractRoomNumber(text: String): String {
        val labeled = Regex("""(?i)(?:room\s*(?:no\.?|number|#)?|r\.?\s*no\.?|rm\.?)\s*[:.\-=]?\s*#?(\d{1,4})\b""")
            .find(text)?.groupValues?.getOrNull(1)
        if (!labeled.isNullOrBlank()) return labeled

        val hashRoom = Regex("""#(\d{3})\b""").find(text)?.groupValues?.getOrNull(1)
        return hashRoom.orEmpty()
    }

    private fun extractRoomQuantity(text: String): Int? {
        val match = Regex("""(?i)\b(\d{1,2})\s*rooms?\b""").find(text)?.groupValues?.getOrNull(1)
        return match?.toIntOrNull()?.takeIf { it in 1..20 }
    }

    private fun extractRoomType(text: String, availableRooms: List<Room>): String {
        val distinctTypes = availableRooms.map { it.roomType.trim() }.filter { it.isNotBlank() }.distinct()
        val matchedFromRepo = distinctTypes.firstOrNull { type ->
            text.contains(type, ignoreCase = true)
        }
        if (!matchedFromRepo.isNullOrBlank()) return matchedFromRepo

        val commonTypes = listOf("Family Suite", "Super Deluxe", "Deluxe Room", "Deluxe", "Suite", "Standard")
        return commonTypes.firstOrNull { text.contains(it, ignoreCase = true) }.orEmpty()
    }

    private fun extractGuests(text: String): Int? {
        val labeled = Regex("""(?i)(?:guests?|pax|persons?|people|adults?)\s*[:.\-=]?\s*(\d{1,2})\b""")
            .find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (labeled != null && labeled in 1..20) return labeled

        val suffix = Regex("""(?i)\b(\d{1,2})\s*(?:guests?|pax|persons?|adults?)\b""")
            .find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return suffix?.takeIf { it in 1..20 }
    }

    private fun extractNights(text: String): Int? {
        val suffix = Regex("""(?i)\b(\d{1,2})\s*nights?\b""")
            .find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (suffix != null && suffix in 1..60) return suffix

        val labeled = Regex("""(?i)nights?\s*[:.\-=]?\s*(\d{1,2})\b""")
            .find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return labeled?.takeIf { it in 1..60 }
    }

    private fun extractDates(text: String, referenceTimeMs: Long): Pair<Long?, Long?> {
        var checkIn: Long? = null
        var checkOut: Long? = null

        val checkInRegex = Regex("""(?i)(?:check[\s\-]?in|in\s*date|arrival|arr)\s*[:.\-=]?\s*([^\n,;|]+)""")
        checkInRegex.find(text)?.groupValues?.getOrNull(1)?.let { segment ->
            checkIn = parseDateToken(segment, referenceTimeMs)
        }

        val checkOutRegex = Regex("""(?i)(?:check[\s\-]?out|out\s*date|departure|dep|till)\s*[:.\-=]?\s*([^\n,;|]+)""")
        checkOutRegex.find(text)?.groupValues?.getOrNull(1)?.let { segment ->
            checkOut = parseDateToken(segment, referenceTimeMs)
        }

        // Check range pattern e.g. "15 Dec - 17 Dec" or "15/12/2026 to 17/12/2026"
        if (checkIn == null || checkOut == null) {
            val rangeRegex = Regex(
                """(?i)(\d{1,2}[\s/\-.]+(?:[a-z]{3,9}|\d{1,2})(?:[\s/\-.]+\d{2,4})?)\s*(?:-|to|–|->)\s*(\d{1,2}[\s/\-.]+(?:[a-z]{3,9}|\d{1,2})(?:[\s/\-.]+\d{2,4})?)"""
            )
            val rangeMatch = rangeRegex.find(text)
            if (rangeMatch != null) {
                val d1 = parseDateToken(rangeMatch.groupValues[1], referenceTimeMs)
                val d2 = parseDateToken(rangeMatch.groupValues[2], referenceTimeMs)
                if (checkIn == null) checkIn = d1
                if (checkOut == null && d2 != null && (checkIn == null || d2 > checkIn!!)) {
                    checkOut = d2
                }
            }
        }

        // Fallback: collect standalone dates if check-in still null
        if (checkIn == null) {
            val standaloneNumeric = Regex("""\b(\d{1,2}[/\-.]\d{1,2}(?:[/\-.]\d{2,4})?)\b""").findAll(text)
                .mapNotNull { parseDateToken(it.groupValues[1], referenceTimeMs) }
                .toList()
            val standaloneWord = Regex("""(?i)\b(\d{1,2}\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*(?:\s+\d{2,4})?)\b""").findAll(text)
                .mapNotNull { parseDateToken(it.groupValues[1], referenceTimeMs) }
                .toList()
            val allFound = (standaloneNumeric + standaloneWord).distinct().sorted()
            if (allFound.isNotEmpty()) {
                checkIn = allFound.first()
                if (checkOut == null && allFound.size >= 2) {
                    checkOut = allFound[1]
                }
            }
        }

        return Pair(checkIn, checkOut)
    }

    private fun parseDateToken(rawSegment: String, referenceTimeMs: Long): Long? {
        val segment = rawSegment.trim()
        val refCal = Calendar.getInstance().apply { timeInMillis = referenceTimeMs }
        val defaultYear = refCal.get(Calendar.YEAR)

        // Numeric: dd/MM/yyyy or dd-MM-yy or dd/MM
        val numMatch = Regex("""\b(\d{1,2})[/\-.](\d{1,2})(?:[/\-.](\d{2,4}))?\b""").find(segment)
        if (numMatch != null) {
            val day = numMatch.groupValues[1].toIntOrNull() ?: return null
            val month = numMatch.groupValues[2].toIntOrNull() ?: return null
            val yearRaw = numMatch.groupValues[3]
            val year = when {
                yearRaw.isBlank() -> defaultYear
                yearRaw.length == 2 -> 2000 + (yearRaw.toIntOrNull() ?: 26)
                else -> yearRaw.toIntOrNull() ?: defaultYear
            }
            if (day in 1..31 && month in 1..12) {
                return buildNoonDate(year, month - 1, day)
            }
        }

        // Named month: "15 Dec 2026" or "15 Dec"
        val wordMatch = Regex("""(?i)\b(\d{1,2})\s+([a-z]{3,9})(?:[,\s]+(\d{2,4}))?\b""").find(segment)
        if (wordMatch != null) {
            val day = wordMatch.groupValues[1].toIntOrNull() ?: return null
            val monthStr = wordMatch.groupValues[2].lowercase(Locale.ROOT)
            val yearRaw = wordMatch.groupValues[3]
            val monthIdx = parseMonthIndex(monthStr) ?: return null
            val year = when {
                yearRaw.isBlank() -> defaultYear
                yearRaw.length == 2 -> 2000 + (yearRaw.toIntOrNull() ?: 26)
                else -> yearRaw.toIntOrNull() ?: defaultYear
            }
            if (day in 1..31) {
                return buildNoonDate(year, monthIdx, day)
            }
        }

        // Try standard SimpleDateFormat patterns cleanly
        val patterns = listOf("dd MMM yyyy", "dd MMMM yyyy", "dd/MM/yyyy", "dd-MM-yyyy")
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }
                val date = sdf.parse(segment)
                if (date != null) return toNoonMillis(date.time)
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun parseMonthIndex(token: String): Int? {
        return when {
            token.startsWith("jan") -> Calendar.JANUARY
            token.startsWith("feb") -> Calendar.FEBRUARY
            token.startsWith("mar") -> Calendar.MARCH
            token.startsWith("apr") -> Calendar.APRIL
            token == "may" -> Calendar.MAY
            token.startsWith("jun") -> Calendar.JUNE
            token.startsWith("jul") -> Calendar.JULY
            token.startsWith("aug") -> Calendar.AUGUST
            token.startsWith("sep") -> Calendar.SEPTEMBER
            token.startsWith("oct") -> Calendar.OCTOBER
            token.startsWith("nov") -> Calendar.NOVEMBER
            token.startsWith("dec") -> Calendar.DECEMBER
            else -> null
        }
    }

    private fun buildNoonDate(year: Int, zeroBasedMonth: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, zeroBasedMonth)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun toNoonMillis(timestamp: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = timestamp
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun extractRent(text: String): Double? {
        val labeled = Regex("""(?i)(?:rent|rate|tariff|price|room\s*rent|per\s*night)\s*[:.\-=]?\s*(?:rs\.?|inr|₹)?\s*(\d{3,6})(?:\.\d{1,2})?""")
            .find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        if (labeled != null && labeled > 0.0) return labeled

        val perNight = Regex("""(?i)(?:rs\.?|inr|₹)?\s*(\d{3,6})\s*/\s*(?:night|day|n)\b""")
            .find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        return perNight?.takeIf { it > 0.0 }
    }

    private fun extractAdvance(text: String): Double? {
        val match = Regex("""(?i)(?:advance|adv\.?|paid|deposit|booking\s*amt)\s*[:.\-=]?\s*(?:rs\.?|inr|₹)?\s*(\d{2,6})(?:\.\d{1,2})?""")
            .find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        return match?.takeIf { it > 0.0 }
    }

    private fun extractTotalAmount(text: String): Double? {
        val match = Regex("""(?i)(?:total|amount|amt|bill)\s*[:.\-=]?\s*(?:rs\.?|inr|₹)?\s*(\d{3,6})(?:\.\d{1,2})?""")
            .find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        return match?.takeIf { it > 0.0 }
    }

    private fun extractPaymentMode(text: String): String? {
        return when {
            Regex("""(?i)\b(?:upi|gpay|phonepe|paytm|qr)\b""").containsMatchIn(text) -> "UPI"
            Regex("""(?i)\bcard\b""").containsMatchIn(text) -> "Card"
            Regex("""(?i)\bcash\b""").containsMatchIn(text) -> "Cash"
            Regex("""(?i)\bonline\b""").containsMatchIn(text) -> "Online"
            else -> null
        }
    }

    private fun extractAddress(lines: List<String>): String {
        val addressRegex = Regex("""(?i)^(?:address|addr\.?|add\.?|city|place|location)\s*[:.\-=]\s*(.+)$""")
        for (line in lines) {
            val m = addressRegex.find(line)?.groupValues?.getOrNull(1)?.trim()
            if (!m.isNullOrBlank()) return m
        }
        return ""
    }

    private fun extractGuestName(lines: List<String>): String {
        val labeledRegex = Regex(
            """(?i)^(?:guest\s*name|name|guest|cust(?:omer)?)\s*[:.\-=]\s*([A-Za-z][A-Za-z\s.]{1,45})"""
        )
        for (line in lines) {
            val match = labeledRegex.find(line)?.groupValues?.getOrNull(1)?.trim()
            if (!match.isNullOrBlank()) {
                return cleanName(match)
            }
        }

        val honorificRegex = Regex("""(?i)\b(?:mr|mrs|ms|dr|shri|sri)\.?\s+([A-Za-z][A-Za-z\s.]{1,40})""")
        for (line in lines) {
            val match = honorificRegex.find(line)?.groupValues?.getOrNull(1)?.trim()
            if (!match.isNullOrBlank()) {
                return cleanName(match)
            }
        }

        // Fallback: first pure-letter line (1-4 words) not containing keywords/months/digits
        for (line in lines) {
            if (line.any { it.isDigit() } || line.contains(":")) continue
            val words = line.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (words.size in 1..4 && words.all { it.all { ch -> ch.isLetter() || ch == '.' } }) {
                val lowerWords = words.map { it.lowercase(Locale.ROOT).trimEnd('.') }
                val hasKeyword = lowerWords.any { it in nonNameKeywords || it in monthNames }
                if (!hasKeyword && lowerWords.joinToString("").length >= 3) {
                    return cleanName(line)
                }
            }
        }
        return ""
    }

    private fun cleanName(raw: String): String {
        return raw
            .split(Regex("""(?i)\b(?:mob|mobile|ph|phone|room|in|out|rent|adv|pax|guests?)\b"""))[0]
            .trim()
            .trimEnd(',', '-', '.', ':')
    }
}

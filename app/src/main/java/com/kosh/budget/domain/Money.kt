package com.kosh.budget.domain

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/** All money is stored as whole paise (Long) to avoid rounding errors. */
object Money {
    /** When true, amounts always show two decimals (₹1,205.00). Set from the app settings. */
    @Volatile
    var alwaysDecimals: Boolean = false

    /** True for ₹1,23,456 style grouping. Set from the app settings. */
    @Volatile
    var indian: Boolean = false

    /** Amount in the format chosen in Settings. */
    fun fmt(paise: Long): String = format(paise, indian)

    private fun group(n: Long, indian: Boolean): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val last3 = s.substring(s.length - 3)
        var rest = s.substring(0, s.length - 3)
        val size = if (indian) 2 else 3
        val parts = ArrayList<String>()
        while (rest.length > size) {
            parts.add(0, rest.substring(rest.length - size))
            rest = rest.substring(0, rest.length - size)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + last3
    }

    /** ₹1,23,456 (Indian) or ₹123,456 (international). Paise are shown only when not zero. */
    fun format(paise: Long, indian: Boolean): String {
        val negative = paise < 0
        val a = abs(paise)
        val rupees = a / 100
        val p = a % 100
        val decimals = if (p != 0L || alwaysDecimals) "." + p.toString().padStart(2, '0') else ""
        val body = "₹" + group(rupees, indian) + decimals
        return if (negative) "−$body" else body
    }

    /** Plain number for text fields: 123450 → "1234.50", 120000 → "1200". */
    fun plain(paise: Long): String {
        val negative = paise < 0
        val a = abs(paise)
        val r = a / 100
        val p = a % 100
        val body = if (p == 0L) r.toString() else r.toString() + "." + p.toString().padStart(2, '0')
        return if (negative) "-$body" else body
    }

    /** "1,234.50" → 123450 paise. Null for empty, invalid or negative input. */
    fun parse(text: String): Long? {
        val v = parseSigned(text) ?: return null
        return if (v < 0) null else v
    }

    fun parseSigned(text: String): Long? {
        val cleaned = text.replace(",", "").replace("₹", "").replace("−", "-").trim()
        if (cleaned.isEmpty() || cleaned == "-" || cleaned == ".") return null
        return try {
            BigDecimal(cleaned).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (e: Exception) {
            null
        }
    }
}

package com.kosh.budget.domain

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

object Money {
    @Volatile
    var alwaysDecimals: Boolean = false

    @Volatile
    var indian: Boolean = false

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

    fun format(paise: Long, indian: Boolean): String {
        val negative = paise < 0
        val a = abs(paise)
        val rupees = a / 100
        val p = a % 100
        val decimals = if (p != 0L || alwaysDecimals) "." + p.toString().padStart(2, '0') else ""
        val body = "₹" + group(rupees, indian) + decimals
        return if (negative) "−$body" else body
    }

    fun plain(paise: Long): String {
        val negative = paise < 0
        val a = abs(paise)
        val r = a / 100
        val p = a % 100
        val body = if (p == 0L) r.toString() else r.toString() + "." + p.toString().padStart(2, '0')
        return if (negative) "-$body" else body
    }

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

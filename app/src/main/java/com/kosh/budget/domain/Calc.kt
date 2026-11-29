package com.kosh.budget.domain

import java.math.BigDecimal
import java.math.RoundingMode

/** Lets the amount field take sums like 120+45 or 3*250. */
object Calc {
    fun isExpression(text: String): Boolean {
        val t = text.trim().removePrefix("-")
        return t.any { it == '+' || it == '-' || it == '*' || it == '/' || it == '×' || it == '÷' || it == '(' }
    }

    /** The value in paise, or null when the text is empty, invalid, zero or negative. */
    fun evalPaise(text: String): Long? {
        val s = text.replace("×", "*").replace("÷", "/").replace("−", "-").replace(",", "").replace(" ", "")
        if (s.isEmpty()) return null
        return try {
            val p = Parser(s)
            val v = p.parse()
            val paise = v.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
            if (paise > 0L) paise else null
        } catch (e: Exception) {
            null
        }
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun parse(): BigDecimal {
            val v = expr()
            if (i != s.length) throw IllegalArgumentException("extra input")
            return v
        }

        private fun expr(): BigDecimal {
            var v = term()
            while (i < s.length && (s[i] == '+' || s[i] == '-')) {
                val op = s[i++]
                val r = term()
                v = if (op == '+') v.add(r) else v.subtract(r)
            }
            return v
        }

        private fun term(): BigDecimal {
            var v = factor()
            while (i < s.length && (s[i] == '*' || s[i] == '/')) {
                val op = s[i++]
                val r = factor()
                v = if (op == '*') v.multiply(r) else v.divide(r, 6, RoundingMode.HALF_UP)
            }
            return v
        }

        private fun factor(): BigDecimal {
            if (i >= s.length) throw IllegalArgumentException("unexpected end")
            if (s[i] == '-') {
                i++
                return factor().negate()
            }
            if (s[i] == '(') {
                i++
                val v = expr()
                if (i >= s.length || s[i] != ')') throw IllegalArgumentException("missing )")
                i++
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (start == i) throw IllegalArgumentException("number expected")
            return BigDecimal(s.substring(start, i))
        }
    }
}

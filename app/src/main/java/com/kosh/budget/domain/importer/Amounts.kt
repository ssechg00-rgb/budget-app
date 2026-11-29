package com.kosh.budget.domain.importer

import com.kosh.budget.domain.Money

/** An amount found in text. [value] is signed paise; [debit] is set when a Dr/Cr marker followed it. */
data class AmountTok(val value: Long, val start: Int, val end: Int, val debit: Boolean?)

object Amounts {
    private val token = Regex("""(?<![\d])\(?-?\d[\d,]*\.\d{2}\)?(?!\d)""")
    private val suffix2 = Regex("""^\s?(Dr|Cr|DR|CR)\.?(?![A-Za-z])""")
    private val suffix1 = Regex("""^\s?([DCdc])\.?\s*$""")

    fun find(text: String): List<AmountTok> {
        val out = ArrayList<AmountTok>()
        for (m in token.findAll(text)) {
            var raw = m.value
            var neg = false
            if (raw.startsWith("(") && raw.endsWith(")")) {
                neg = true
                raw = raw.substring(1, raw.length - 1)
            } else {
                raw = raw.trimStart('(').trimEnd(')')
            }
            if (raw.startsWith("-")) {
                neg = true
                raw = raw.substring(1)
            }
            val v = Money.parseSigned(raw) ?: continue
            var end = m.range.last + 1
            var debit: Boolean? = null
            val tail = text.substring(end)
            val s2 = suffix2.find(tail)
            if (s2 != null) {
                debit = s2.groupValues[1].equals("dr", ignoreCase = true)
                end += s2.value.length
            } else {
                val s1 = suffix1.find(tail)
                if (s1 != null) {
                    debit = s1.groupValues[1].equals("d", ignoreCase = true)
                    end += s1.value.length
                }
            }
            out.add(AmountTok(if (neg) -v else v, m.range.first, end, debit))
        }
        return out
    }

    /** Removes the given amount tokens from the text. */
    fun strip(text: String, toks: List<AmountTok>): String {
        if (toks.isEmpty()) return text
        val sb = StringBuilder()
        var pos = 0
        for (t in toks.sortedBy { it.start }) {
            if (t.start >= pos) {
                sb.append(text, pos, t.start)
                sb.append(' ')
                pos = t.end
            }
        }
        sb.append(text, pos, text.length)
        return sb.toString()
    }

    /** One table cell as an amount: handles commas, ₹, Rs, brackets, minus and Dr/Cr. Null when empty. */
    fun parseCell(cell: String): AmountTok? {
        var s = cell.trim()
        if (s.isEmpty() || s == "-" || s == "--") return null
        s = s.replace("₹", "").replace("Rs.", "").replace("Rs", "").replace("INR", "").trim()
        var debit: Boolean? = null
        val m = Regex("""(?i)\s*(dr|cr)\.?$""").find(s)
        if (m != null) {
            debit = m.groupValues[1].equals("dr", ignoreCase = true)
            s = s.substring(0, m.range.first).trim()
        }
        var neg = false
        if (s.startsWith("(") && s.endsWith(")")) {
            neg = true
            s = s.substring(1, s.length - 1)
        }
        if (s.startsWith("-")) {
            neg = true
            s = s.substring(1)
        }
        val v = Money.parseSigned(s.trim()) ?: return null
        return AmountTok(if (neg) -v else v, 0, cell.length, debit)
    }
}

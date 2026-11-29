package com.kosh.budget.domain.importer

import java.time.LocalDate
import kotlin.math.abs

/** Reads transactions out of statement text lines (from a PDF, or a CSV/Excel file without a clear header). */
object TextParser {
    private val timeTok = Regex("""\b\d{1,2}:\d{2}(:\d{2})?(\s?[AaPp][Mm])?\b""")
    private val openingLine = Regex("""(?i)(opening balance|balance brought forward|brought forward|\bb/f\b)""")
    private val footer = Regex("""(?i)\b(page\s+\d+|statement of|opening balance|closing balance|total|carried forward|computer generated|generated on|this is a|registered office|customer care)\b""")
    private val headerLine = Regex("""(?i)\bdate\b.*\b(balance|debit|credit|amount|withdrawal|deposit)\b""")

    private fun clean(s: String): String =
        s.replace(timeTok, " ").replace(Regex("""\s+"""), " ").trim().trim('-', '/', '|', ',').trim()

    private fun build(date: LocalDate, rest: String, card: Boolean): RawTxn? {
        val amts = Amounts.find(rest)
        if (amts.isEmpty()) return null
        val text = clean(Amounts.strip(rest, amts))
        val n = amts.size
        val amount: Long
        var balance: Long? = null
        var debit: Boolean? = null
        when {
            n == 1 -> {
                val a = amts[0]
                amount = abs(a.value)
                // Bank: -500 is a debit. Card: -500 is a credit (payment or refund).
                debit = a.debit ?: if (a.value < 0) !card else null
            }
            n == 2 -> {
                val a = amts[0]
                amount = abs(a.value)
                balance = amts[1].value
                debit = a.debit ?: if (a.value < 0) !card else null
            }
            else -> {
                balance = amts[n - 1].value
                val x = amts[n - 3]
                val y = amts[n - 2]
                val xv = abs(x.value)
                val yv = abs(y.value)
                when {
                    xv == 0L && yv == 0L -> return null
                    xv == 0L -> {
                        amount = yv
                        debit = false
                    }
                    yv == 0L -> {
                        amount = xv
                        debit = true
                    }
                    else -> {
                        amount = yv
                        debit = y.debit
                    }
                }
            }
        }
        if (amount == 0L) return null
        // Card statements list purchases as plain positive amounts; payments and refunds carry Cr or a minus.
        if (debit == null && card && balance == null) debit = true
        return RawTxn(date, amount, debit, text, balance)
    }

    private val terminator = Regex("""(?i)^chq(ue)?\.?\s*(no\.?)?\s*:""")
    private val stampDate = Regex("""\b\d{1,2}[/-]\d{1,2}[/-]\d{2,4}\b""")

    /**
     * Passbooks such as Canara's print the date in the middle of an entry's text, so some of the description sits
     * above the date line and some below. Every entry ends with a "Chq:" line, which tells us where one entry stops.
     */
    private fun parseTerminated(lines: List<String>, accountIsCard: Boolean): ParseResult {
        val raws = ArrayList<RawTxn>()
        var opening: Long? = null
        val before = ArrayList<String>()
        val after = ArrayList<String>()
        var date: LocalDate? = null
        var rest = ""

        fun finish() {
            val d = date ?: return
            val r = build(d, rest, accountIsCard)
            if (r != null) {
                val text = (before + Amounts.strip(rest, Amounts.find(rest)) + after).joinToString(" ")
                raws.add(r.copy(description = clean(text.replace(stampDate, " "))))
            }
            before.clear()
            after.clear()
            date = null
        }

        for (line in lines) {
            val ln = line.replace(' ', ' ').replace(Regex("""\s+"""), " ").trim()
            if (ln.isEmpty()) continue
            if (terminator.containsMatchIn(ln)) {
                finish()
                before.clear()
                continue
            }
            if (opening == null && openingLine.containsMatchIn(ln)) {
                val a = Amounts.find(ln)
                if (a.isNotEmpty()) opening = a.last().value
                continue
            }
            if (headerLine.containsMatchIn(ln)) {
                if (raws.isEmpty() && date == null) before.clear()
                continue
            }
            if (footer.containsMatchIn(ln)) continue
            val lead = DateParse.findLeading(ln)
            if (lead != null && Amounts.find(ln.substring(lead.second)).isNotEmpty()) {
                if (date != null) finish()
                date = lead.first
                var r = ln.substring(lead.second).trim()
                val second = DateParse.findLeading(r)
                if (second != null) r = r.substring(second.second).trim()
                rest = r
            } else if (date == null) {
                before.add(ln)
            } else {
                after.add(ln)
            }
        }
        finish()
        return Resolve.finish(raws, opening)
    }

    fun parse(lines: List<String>, accountIsCard: Boolean): ParseResult {
        if (lines.count { terminator.containsMatchIn(it.trim()) } >= 3) return parseTerminated(lines, accountIsCard)
        val raws = ArrayList<RawTxn>()
        var opening: Long? = null
        var pendingDate: LocalDate? = null
        var pendingText = ""
        var pendingLines = 0

        for (line in lines) {
            val ln = line.replace(' ', ' ').replace(Regex("""\s+"""), " ").trim()
            if (ln.isEmpty()) continue

            if (opening == null && openingLine.containsMatchIn(ln)) {
                val a = Amounts.find(ln)
                if (a.isNotEmpty()) opening = a.last().value
                continue
            }

            val lead = DateParse.findLeading(ln)
            if (lead != null) {
                pendingDate = null
                var rest = ln.substring(lead.second).trim()
                val second = DateParse.findLeading(rest)
                if (second != null) rest = rest.substring(second.second).trim()
                val r = build(lead.first, rest, accountIsCard)
                if (r != null) {
                    raws.add(r)
                } else if (Amounts.find(rest).isEmpty()) {
                    pendingDate = lead.first
                    pendingText = rest
                    pendingLines = 0
                }
                continue
            }

            if (pendingDate != null) {
                pendingText = "$pendingText $ln"
                pendingLines++
                val r = build(pendingDate, pendingText, accountIsCard)
                if (r != null) {
                    raws.add(r)
                    pendingDate = null
                } else if (pendingLines > 3) {
                    pendingDate = null
                }
                continue
            }

            // A line with no date and no amount right after a transaction usually continues its description.
            if (raws.isNotEmpty() && Amounts.find(ln).isEmpty() && !footer.containsMatchIn(ln) &&
                !headerLine.containsMatchIn(ln) && !ln.contains(':') && ln.length < 120
            ) {
                val last = raws.removeAt(raws.size - 1)
                raws.add(last.copy(description = clean(last.description + " " + ln)))
            }
        }
        return Resolve.finish(raws, opening)
    }
}

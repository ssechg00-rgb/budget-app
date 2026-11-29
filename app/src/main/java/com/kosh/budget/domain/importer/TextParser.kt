package com.kosh.budget.domain.importer

import java.time.LocalDate
import kotlin.math.abs

/** Reads transactions out of statement text lines (from a PDF, or a CSV/Excel file without a clear header). */
object TextParser {
    private val timeTok = Regex("""\b\d{1,2}:\d{2}(:\d{2})?(\s?[AaPp][Mm])?\b""")
    private val openingLine = Regex("""(?i)(opening balance|balance brought forward|brought forward|\bb/f\b|balance as on|balance as of)""")
    private val footer = Regex("""(?i)\b(page\s*(?:no\.?)?\s*\d+|statement of|opening balance|closing balance|total|carried forward|computer generated|generated on|this is a|registered office|customer care)\b""")
    private val headerLine = Regex("""(?i)\bdate\b.*\b(balance|debit|credit|amount|withdrawal|deposit)\b""")

    private fun clean(s: String): String =
        s.replace(timeTok, " ").replace(Regex("""\s+"""), " ").trim().trim('-', '/', '|', ',').trim()

    private fun build(date: LocalDate, rest: String, card: Boolean): RawTxn? {
        val amts = Amounts.find(rest)
        if (amts.isEmpty()) return null
        val text = clean(Amounts.strip(rest, amts).replace(standaloneDash, " "))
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
                debit = a.debit ?: if (a.value < 0) !card else dashDirection(rest, amts)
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

    /**
     * Statements with separate Debit and Credit columns print "-" in the empty one:
     * "... - 25.00 - 39,550.10" is money out, "... - - 657.00 39,575.10" is money in.
     */
    private fun dashDirection(rest: String, amts: List<AmountTok>): Boolean? {
        if (amts.size != 2) return null
        val between = standaloneDash.findAll(rest.substring(amts[0].end, amts[1].start)).count()
        var before = 0
        for (tok in rest.substring(0, amts[0].start).trim().split(' ').asReversed()) {
            if (tok == "-") before++ else break
        }
        return when {
            between >= 1 -> true
            before >= 1 -> false
            else -> null
        }
    }

    /** "Opening balance", "Brought forward"... and not the "Closing balance" printed before it on the same line. */
    private fun isOpeningLine(ln: String): Boolean {
        val m = openingLine.find(ln) ?: return false
        val c = ln.indexOf("closing", ignoreCase = true)
        return c < 0 || c > m.range.first
    }

    /** A short line holding only a transaction-type label, printed above the entry's date line (SBI: "DEP TFR"). */
    private val labelLine = Regex("""(?i)^(wdl\s+tfr|dep\s+tfr|cemtex\s+dep|debit|credit|to\s+transfer|by\s+transfer|atm\s+wdl|csh\s+dep|cash\s+(withdrawal|deposit)|chq\s+dep|clearing|int\.?\s*pd|interest|charges|reversal|ach\s*cr|ach\s*dr|achcr|achdr|nach|neft|imps|rtgs|upi|tfr|wdl|dep)(\s+(ach\s*cr|ach\s*dr|achcr|achdr|tfr|dep|wdl|credit|debit|nach|cr|dr))*$""")
    // A single word on its own line is usually a wrapped column heading ("Debit", "Credit"), so only these count alone.
    private val soloLabels = setOf("achcr", "achdr", "clearing")
    private val summaryLine = Regex("""(?i)^(statement summary|summary of|account summary\s*:)""")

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
            if (opening == null && isOpeningLine(ln)) {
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


    // ---- Statements that centre each entry's text around its date line (SBI e-statement) ----

    /** Header cells that wrap onto their own lines, e.g. "Ref No/ Cheque No". */
    private val wrapNoise = Regex("""(?i)^(ref\.?\s*no\.?/?|cheque|chq\.?|no\.?|cheque\s*no\.?|ref\s*no\.?/?\s*cheque\s*no\.?|\(?\u20B9\)?\s*(debit|credit))$""")

    /** Labels banks print on the first line of an entry. */
    private val entryStart = Regex("""(?i)^(wdl\s+tfr|dep\s+tfr|cemtex\s+dep|debit\b|credit\b|to\s+transfer|by\s+transfer|atm\s+wdl|cash\s+(withdrawal|deposit)|clearing)""")

    private val standaloneDash = Regex("""(?<!\S)-(?!\S)""")

    private fun norm(lines: List<String>): List<String> =
        lines.map { it.replace('\u00A0', ' ').replace(Regex("""\s+"""), " ").trim() }.filter { it.isNotEmpty() }

    private fun isDateRow(ln: String): Boolean {
        val lead = DateParse.findLeading(ln) ?: return false
        return Amounts.find(ln.substring(lead.second)).isNotEmpty()
    }

    /** True when text lines sit above the first date line of the table, i.e. the entry text is centred on its date. */
    private fun looksCentered(lines: List<String>): Boolean {
        var head = 0
        var sawHeader = false
        var rows = 0
        for (ln in norm(lines)) {
            if (wrapNoise.matches(ln)) continue
            if (headerLine.containsMatchIn(ln)) {
                if (rows == 0) {
                    sawHeader = true
                    head = 0
                }
                continue
            }
            if (openingLine.containsMatchIn(ln) || footer.containsMatchIn(ln)) continue
            if (isDateRow(ln)) {
                rows++
                continue
            }
            if (rows == 0 && sawHeader) head++
        }
        return sawHeader && head >= 1 && rows >= 3
    }

    /**
     * The lines between two date lines belong partly to the entry above (its lower half) and partly to the one
     * below (its upper half). An entry's text is centred, so both halves are about as long; a label such as
     * "WDL TFR" or "DEP TFR" marks exactly where the next entry begins. The empty "-" cells of the Debit and
     * Credit columns also tell money in from money out, even for the first row, which has no balance to compare with.
     */
    private fun parseCentered(lines: List<String>, accountIsCard: Boolean): ParseResult {
        var opening: Long? = null
        val dates = ArrayList<LocalDate>()
        val rests = ArrayList<String>()
        val gaps = ArrayList<MutableList<String>>()
        gaps.add(ArrayList())
        for (ln in norm(lines)) {
            if (wrapNoise.matches(ln)) continue
            if (opening == null && isOpeningLine(ln)) {
                val a = Amounts.find(ln)
                if (a.isNotEmpty()) opening = a.last().value
                continue
            }
            if (headerLine.containsMatchIn(ln)) {
                if (dates.isEmpty()) gaps[0].clear()
                continue
            }
            if (footer.containsMatchIn(ln)) continue
            if (isDateRow(ln)) {
                val lead = DateParse.findLeading(ln)!!
                var r = ln.substring(lead.second).trim()
                val second = DateParse.findLeading(r)
                if (second != null) r = r.substring(second.second).trim()
                dates.add(lead.first)
                rests.add(r)
                gaps.add(ArrayList())
            } else {
                gaps.last().add(ln)
            }
        }
        val n = dates.size
        if (n == 0) return ParseResult.EMPTY

        val heads = IntArray(n)
        val tails = IntArray(n)
        heads[0] = gaps[0].size
        for (i in 0 until n) {
            val g = gaps[i + 1]
            if (i == n - 1) {
                tails[i] = minOf(g.size, heads[i])
                break
            }
            val k = g.indexOfFirst { entryStart.containsMatchIn(it) }
            val t = if (k >= 0) k else minOf(heads[i], g.size)
            tails[i] = t
            heads[i + 1] = g.size - t
        }

        val raws = ArrayList<RawTxn>()
        for (i in 0 until n) {
            val rest = rests[i]
            val b = build(dates[i], rest, accountIsCard) ?: continue
            val amts = Amounts.find(rest)
            val dashDir = dashDirection(rest, amts)
            val mid = Amounts.strip(rest, amts).replace(standaloneDash, " ")
            val head = gaps[i].takeLast(heads[i])
            val tail = gaps[i + 1].take(tails[i])
            val text = (head + mid + tail).joinToString(" ").replace(stampDate, " ")
            raws.add(b.copy(debit = b.debit ?: dashDir, description = clean(text)))
        }
        return Resolve.finish(raws, opening)
    }

    fun parse(lines: List<String>, accountIsCard: Boolean): ParseResult {
        if (lines.count { terminator.containsMatchIn(it.trim()) } >= 3) return parseTerminated(lines, accountIsCard)
        if (looksCentered(lines)) return parseCentered(lines, accountIsCard)
        val raws = ArrayList<RawTxn>()
        var opening: Long? = null
        var openingNext = false
        var ended = false
        var label = ""
        var pendingDate: LocalDate? = null
        var pendingText = ""
        var pendingLines = 0

        for (line in lines) {
            val ln = line.replace(' ', ' ').replace(Regex("""\s+"""), " ").trim()
            if (ln.isEmpty()) continue

            if (openingNext) {
                openingNext = false
                val a = Amounts.find(ln)
                if (opening == null && a.isNotEmpty()) opening = a.first().value
                continue
            }
            if (opening == null && isOpeningLine(ln)) {
                val a = Amounts.find(ln)
                if (a.isNotEmpty()) opening = a.last().value else openingNext = true
                continue
            }
            if (raws.isNotEmpty() && summaryLine.containsMatchIn(ln)) ended = true
            if (ended) continue
            if (wrapNoise.matches(ln) || ln.equals("balance", ignoreCase = true)) continue
            if (labelLine.matches(ln) && (ln.contains(' ') || ln.lowercase() in soloLabels)) {
                label = if (label.isEmpty()) ln else "$label $ln"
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
                    raws.add(if (label.isEmpty()) r else r.copy(description = clean(label + " " + r.description)))
                    label = ""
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

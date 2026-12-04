package com.kosh.budget.domain.importer

import java.time.LocalDate
import java.time.Month
import java.time.YearMonth

/**
 * Reads the "iSaveMoney Monthly Budget" report PDF.
 *
 * Income part: "... on 1st" lines are account balances at the start of the month; other lines are money received,
 * under the iSaveMoney category printed above them. Expense part: each category (Daily Living, Home, ...) is printed
 * with its budget, followed by its entries. Every entry has a date (MM-dd-yyyy), a time on the next line,
 * a description, the amount and the account, and the description and account wrap onto the following lines.
 */
object IsmReport {
    fun looks(lines: List<String>): Boolean {
        val head = lines.take(40).joinToString(" ")
        return head.contains("iSaveMoney", ignoreCase = true) &&
            lines.any { it.contains("Your Incomes", ignoreCase = true) || it.contains("Your Expenses", ignoreCase = true) }
    }

    private val monthRe = Regex("""(?i)\b(january|february|march|april|may|june|july|august|september|october|november|december)\s*'\s*(\d{2})\b""")
    private val dateRe = Regex("""^(\d{2})-(\d{2})-(\d{4})(?:\s+(\d{1,2}:\d{2}))?\s*(.*)$""")
    private val timeRe = Regex("""^\d{1,2}:\d{2}\s*""")
    private val onFirstRe = Regex("""(?i)\bon\s*(the\s*)?1st\b|\bbalance\s+on\b|\bopening\s+balance\b""")
    // The diagonal "iSaveMoney" watermark comes out as single letters on their own or stuck to a number ("e20.00").
    private val strayLetter = Regex("""(?<![A-Za-z0-9])[iSavMoney](?![A-Za-z0-9/])""")
    private val letterOnNumber = Regex("""(?<![A-Za-z])[A-Za-z](?=\d[\d,]*\.\d{2}\b)""")
    private val skip = Regex(
        """(?i)^(generated from isavemoney app|isavemoney monthly budget|isavemoney|date\b.*|income|budget spent|from \d{2}-\d{2}-\d{4}|expected saving.*|page \d+.*)$"""
    )
    private val accountWords = setOf("Savings", "account", "Account")

    private class Row(val date: LocalDate, val income: Boolean, val group: String?) {
        val desc = StringBuilder()
        val acc = StringBuilder()
        var amount: Long = 0
        fun addDesc(s: String) { if (s.isNotBlank()) { if (desc.isNotEmpty()) desc.append(' '); desc.append(s.trim()) } }
        fun addAcc(s: String) { if (s.isNotBlank()) { if (acc.isNotEmpty()) acc.append(' '); acc.append(s.trim()) } }
    }

    private class Header(val name: StringBuilder)

    fun month(lines: List<String>): YearMonth? {
        for (l in lines.take(30)) {
            val m = monthRe.find(l) ?: continue
            val mon = Month.valueOf(m.groupValues[1].uppercase())
            return YearMonth.of(2000 + m.groupValues[2].toInt(), mon)
        }
        return null
    }

    fun parse(lines: List<String>): ParseResult {
        val ym = month(lines)
        val rows = ArrayList<Row>()
        var income = true
        var ended = false
        var group: String? = null
        var current: Any? = null
        var header: Header? = null

        fun closeHeader() {
            val h = header ?: return
            group = h.name.toString().replace(Regex("""\s*/\s*"""), "/").replace(Regex("""\s+"""), " ").trim()
            header = null
        }

        for (raw in lines) {
            var ln = raw.replace(' ', ' ')
            ln = letterOnNumber.replace(ln, "")
            ln = strayLetter.replace(ln, " ").replace(Regex("""\s+"""), " ").trim()
            if (ln.isEmpty() || ended) continue
            if (ln.contains("Your Incomes", ignoreCase = true)) { closeHeader(); income = true; group = null; current = null; continue }
            if (ln.contains("Your Expenses", ignoreCase = true)) { closeHeader(); income = false; group = null; current = null; continue }
            if (skip.matches(ln) || monthRe.matches(ln)) continue

            val d = dateRe.find(ln)
            if (d != null) {
                closeHeader()
                val date = try {
                    LocalDate.of(d.groupValues[3].toInt(), d.groupValues[1].toInt(), d.groupValues[2].toInt())
                } catch (e: Exception) {
                    null
                }
                if (date == null) continue
                val rest = d.groupValues[5]
                val amts = Amounts.find(rest)
                val row = Row(date, income, group)
                if (amts.isEmpty()) {
                    row.addDesc(rest)
                } else {
                    row.amount = kotlin.math.abs(amts[0].value)
                    row.addDesc(rest.substring(0, amts[0].start))
                    row.addAcc(rest.substring(amts.last().end).replace(Regex("""^[\s0-9.,+\-]+"""), ""))
                }
                rows.add(row)
                current = row
                continue
            }

            val amts = Amounts.find(ln)
            val open = current as? Row
            if (open != null && open.amount == 0L && amts.isNotEmpty()) {
                // The date sat on a line of its own; this line carries the entry's text, amount and account.
                open.amount = kotlin.math.abs(amts[0].value)
                open.addDesc(timeRe.replace(ln.substring(0, amts[0].start), ""))
                open.addAcc(ln.substring(amts.last().end).replace(Regex("""^[\s0-9.,+\-]+"""), ""))
                continue
            }
            if (amts.size >= 2 || (amts.isNotEmpty() && ln.substring(0, amts[0].start).any(Char::isLetter))) {
                // A category line: name, then budget / spent / remaining. Totals end the useful part.
                closeHeader()
                val name = ln.substring(0, amts[0].start).trim()
                if (name.startsWith("Total", ignoreCase = true) || name.startsWith("Net Saving", ignoreCase = true)) {
                    if (!income) ended = true
                    current = null
                    continue
                }
                if (name.startsWith("Net Disposable", ignoreCase = true)) {
                    current = "skip"
                    continue
                }
                header = Header(StringBuilder(name))
                current = header
                continue
            }
            if (amts.isNotEmpty()) {
                // A line with only an amount belongs to the row above when it has none yet.
                val r = current as? Row
                if (r != null && r.amount == 0L) r.amount = kotlin.math.abs(amts[0].value)
                continue
            }

            when (val c = current) {
                is Header -> { c.name.append(' ').append(ln) }
                is Row -> {
                    val text = timeRe.replace(ln, "")
                    val words = text.split(' ').filter { it.isNotEmpty() }.toMutableList()
                    val accTail = ArrayList<String>()
                    while (words.isNotEmpty() && words.last() in accountWords) accTail.add(0, words.removeAt(words.lastIndex))
                    c.addDesc(words.joinToString(" "))
                    c.addAcc(accTail.joinToString(" "))
                }
                else -> {}
            }
        }
        closeHeader()

        val start = ym?.atDay(1)
        val txns = rows.filter { it.amount > 0L }.map { r ->
            val desc = r.desc.toString().replace(Regex("""\s+"""), " ").trim()
            val balance = r.income && onFirstRe.containsMatchIn(desc)
            ParsedTxn(
                date = if (balance && start != null) start else r.date,
                amount = r.amount,
                isDebit = !r.income,
                description = desc,
                accountHint = r.acc.toString().trim().ifEmpty { null },
                groupHint = r.group,
                isBalance = balance
            )
        }
        val warnings = ArrayList<String>()
        if (txns.isEmpty()) warnings.add("No entries found in this iSaveMoney report.")
        return ParseResult(txns, report = true, warnings = warnings, reportMonth = start)
    }
}

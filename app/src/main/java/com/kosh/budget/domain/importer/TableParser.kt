package com.kosh.budget.domain.importer

import java.time.LocalDate
import kotlin.math.abs

/** Reads transactions from a table that has a header row (CSV, Excel, HTML). */
object TableParser {
    private fun norm(s: String) = s.lowercase().replace(Regex("""[^a-z0-9/ ]"""), " ").replace(Regex("""\s+"""), " ").trim()

    private class Cols(
        val date: Int,
        val desc: Int,
        val debit: Int,
        val credit: Int,
        val amount: Int,
        val type: Int,
        val balance: Int
    )

    private fun findHeader(rows: List<List<String>>): Pair<Int, Cols>? {
        for (r in 0 until minOf(rows.size, 60)) {
            val h = rows[r].map { norm(it) }
            if (h.size < 3) continue
            var date = -1
            var dateScore = -1
            h.forEachIndexed { i, c ->
                if (c.contains("date")) {
                    val score = when {
                        c.contains("txn") || c.contains("transaction") || c.contains("posting") || c.contains("tran") -> 3
                        c.contains("value") -> 1
                        else -> 2
                    }
                    if (score > dateScore) {
                        dateScore = score
                        date = i
                    }
                }
            }
            if (date < 0) continue
            var type = -1
            var debit = -1
            var credit = -1
            var amount = -1
            var balance = -1
            var desc = -1
            h.forEachIndexed { i, c ->
                when {
                    i == date -> Unit
                    c.contains("balance") -> if (balance < 0) balance = i
                    (c.contains("debit") && c.contains("credit")) || c == "dr/cr" || c == "cr/dr" ||
                        c == "dr cr" || c == "type" || c == "transaction type" || c == "txn type" -> if (type < 0) type = i
                    c.contains("debit") || c.contains("withdrawal") || c == "dr" || c.contains("paid out") ->
                        if (debit < 0) debit = i
                    c.contains("credit") || c.contains("deposit") || c == "cr" || c.contains("paid in") ->
                        if (credit < 0) credit = i
                    c.contains("amount") || c == "amt" -> if (amount < 0) amount = i
                    c.contains("narration") || c.contains("description") || c.contains("particulars") ||
                        c.contains("details") || c.contains("remarks") || c.contains("merchant") -> if (desc < 0) desc = i
                }
            }
            val hasAmounts = (debit >= 0 || credit >= 0) || amount >= 0
            if (!hasAmounts) continue
            return r to Cols(date, desc, debit, credit, amount, type, balance)
        }
        return null
    }

    /** Returns null when the rows have no recognisable header. */
    fun parse(rows: List<List<String>>, accountIsCard: Boolean): ParseResult? {
        val (headerRow, c) = findHeader(rows) ?: return null
        val raws = ArrayList<RawTxn>()
        fun cell(row: List<String>, i: Int): String = if (i >= 0 && i < row.size) row[i] else ""
        for (r in headerRow + 1 until rows.size) {
            val row = rows[r]
            val date: LocalDate = DateParse.tryParse(cell(row, c.date), allowSerial = true) ?: continue
            val desc = cell(row, c.desc).replace(Regex("""\s+"""), " ").trim().ifEmpty {
                row.filterIndexed { i, _ -> i != c.date && i != c.balance && i != c.debit && i != c.credit && i != c.amount }
                    .joinToString(" ").replace(Regex("""\s+"""), " ").trim()
            }
            val balance = if (c.balance >= 0) Amounts.parseCell(cell(row, c.balance))?.value else null

            var amount: Long? = null
            var debit: Boolean? = null
            if (c.debit >= 0 || c.credit >= 0) {
                val d = Amounts.parseCell(cell(row, c.debit))?.value?.let { abs(it) } ?: 0L
                val cr = Amounts.parseCell(cell(row, c.credit))?.value?.let { abs(it) } ?: 0L
                when {
                    d > 0L && cr == 0L -> {
                        amount = d
                        debit = true
                    }
                    cr > 0L && d == 0L -> {
                        amount = cr
                        debit = false
                    }
                    d > 0L && cr > 0L -> amount = maxOf(d, cr)
                }
            } else if (c.amount >= 0) {
                val tok = Amounts.parseCell(cell(row, c.amount)) ?: continue
                amount = abs(tok.value)
                debit = tok.debit
                if (debit == null && c.type >= 0) {
                    val t = norm(cell(row, c.type))
                    debit = when {
                        t.startsWith("d") || t.startsWith("w") -> true
                        t.startsWith("c") -> false
                        else -> null
                    }
                }
                if (debit == null && tok.value < 0) debit = !accountIsCard
            }
            if (amount == null || amount == 0L) continue
            raws.add(RawTxn(date, amount, debit, desc, balance))
        }
        if (raws.isEmpty()) return null
        return Resolve.finish(raws, null)
    }
}

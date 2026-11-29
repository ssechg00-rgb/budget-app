package com.kosh.budget.domain.importer

import java.time.LocalDate

/** Reads bank and UPI SMS text (pasted or shared) into transactions. */
object SmsParser {
    private val debitWords = Regex("""(?i)\b(debited|spent|withdrawn|paid|purchase|sent|deducted|debit)\b""")
    private val creditWords = Regex("""(?i)\b(credited|received|deposited|refund(ed)?|credit)\b""")
    private val amountRe = Regex("""(?i)(?:rs\.?|inr|₹)\s*([\d,]+(?:\.\d{1,2})?)""")
    private val dateRe = Regex("""\d{1,2}[-/.\s]?(?:\d{1,2}|[A-Za-z]{3,9})[-/.\s]?\d{2,4}""")

    private fun split(text: String): List<String> {
        val blocks = text.split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.isNotEmpty() }
        if (blocks.size == 1) {
            val hits = Regex("""(?i)(debited|credited)""").findAll(blocks[0]).count()
            if (hits > 1) return blocks[0].lines().map { it.trim() }.filter { it.isNotEmpty() }
        }
        return blocks
    }

    fun parse(text: String, today: LocalDate): ParseResult {
        val txns = ArrayList<ParsedTxn>()
        for (msg in split(text)) {
            val flat = msg.replace(Regex("""\s+"""), " ")
            val d = debitWords.find(flat)?.range?.first ?: Int.MAX_VALUE
            val c = creditWords.find(flat)?.range?.first ?: Int.MAX_VALUE
            if (d == Int.MAX_VALUE && c == Int.MAX_VALUE) continue
            val isDebit = d < c
            var amount: Long? = null
            for (m in amountRe.findAll(flat)) {
                val before = flat.substring(maxOf(0, m.range.first - 25), m.range.first).lowercase()
                if (before.contains("bal") || before.contains("avl") || before.contains("available") || before.contains("limit")) continue
                amount = com.kosh.budget.domain.Money.parse(m.groupValues[1])
                if (amount != null) break
            }
            if (amount == null || amount <= 0L) continue
            var date = today
            for (m in dateRe.findAll(flat)) {
                val lead = DateParse.findLeading(m.value)
                if (lead != null) {
                    date = lead.first
                    break
                }
            }
            txns.add(ParsedTxn(date, amount, isDebit, flat.take(200)))
        }
        return ParseResult(txns)
    }
}

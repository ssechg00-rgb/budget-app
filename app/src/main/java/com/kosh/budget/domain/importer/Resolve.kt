package com.kosh.budget.domain.importer

import kotlin.math.abs

internal object Resolve {
    private val creditHints = listOf(
        "/CR/", " CR ", "BY TRANSFER", "BY CLEARING", "DEPOSIT", "CREDIT INTEREST", "INT.PD", "INT PD",
        "INTEREST PAID", "SALARY", "REFUND", "REVERSAL", "CASHBACK", "DIVIDEND", "NEFT CR", "IMPS CR",
        "PAYMENT RECEIVED", "RECEIVED FROM", "BY CASH", "DEP TFR", "CEMTEX DEP", "ACHCR"
    )
    private val debitHints = listOf(
        "/DR/", " DR ", "TO TRANSFER", "ATM WDL", "ATM WD", "NWD", "CASH WDL", "WITHDRAWAL", "PURCHASE",
        "POS ", "ACH D", " EMI", "DEBIT", "CHARGES", "SENT TO", "PAID TO", "WDL TFR", "ACHDR"
    )

    fun hint(description: String): Boolean? {
        val u = " " + description.uppercase() + " "
        var creditAt = Int.MAX_VALUE
        var debitAt = Int.MAX_VALUE
        for (h in creditHints) {
            val i = u.indexOf(h)
            if (i >= 0 && i < creditAt) creditAt = i
        }
        for (h in debitHints) {
            val i = u.indexOf(h)
            if (i >= 0 && i < debitAt) debitAt = i
        }
        if (creditAt == Int.MAX_VALUE && debitAt == Int.MAX_VALUE) return null
        return debitAt < creditAt
    }

    fun finish(raws: List<RawTxn>, openingBalance: Long?): ParseResult {
        if (raws.isEmpty()) return ParseResult.EMPTY
        val n = raws.size

        var asc = 0
        var desc = 0
        for (i in 0 until n - 1) {
            val a = raws[i]
            val b = raws[i + 1]
            val ba = a.balance
            val bb = b.balance
            if (ba != null && bb != null) {
                if (abs(bb - ba) == b.amount) asc++
                if (abs(ba - bb) == a.amount) desc++
            }
        }
        val ascending = asc >= desc

        var checked = 0
        var ok = 0
        val dirs = arrayOfNulls<Boolean>(n)
        val uncertain = BooleanArray(n)
        val proven = BooleanArray(n)
        for (i in 0 until n) {
            val r = raws[i]
            val bal = r.balance
            var chain: Boolean? = null
            if (bal != null) {
                val pred: Long? = if (ascending) {
                    if (i > 0) raws[i - 1].balance else openingBalance
                } else {
                    if (i + 1 < n) raws[i + 1].balance else null
                }
                if (pred != null) {
                    checked++
                    val diff = bal - pred
                    if (abs(diff) == r.amount && diff != 0L) {
                        chain = diff < 0
                        proven[i] = true
                        ok++
                    }
                }
            }
            dirs[i] = chain ?: r.debit
            if (chain == null && r.debit != null) {
                val h = hint(r.description)
                if (h != null && h != r.debit) {
                    dirs[i] = h
                    uncertain[i] = true
                }
            }
            if (dirs[i] == null) {
                val h = hint(r.description)
                if (h != null) {
                    dirs[i] = h
                } else {
                    dirs[i] = true
                    uncertain[i] = true
                }
            }
        }

        val reliable = checked >= 2 && ok * 10 >= checked * 9
        var closingBalance: Long? = null
        var closingDate: java.time.LocalDate? = null
        val order = if (ascending) (n - 1 downTo 0) else (0 until n)
        for (i in order) {
            val b = raws[i].balance
            if (b != null) {
                closingBalance = b
                closingDate = raws[i].date
                break
            }
        }

        // The balance on the 1st of the statement's last month: the running balance at the end of the last
        // entry before the 1st, or worked back from the first entry when the statement starts on the 1st.
        var monthStart: java.time.LocalDate? = null
        var monthStartBalance: Long? = null
        val cd = closingDate
        if (cd != null) {
            val first = cd.withDayOfMonth(1)
            val chrono = if (ascending) (0 until n) else (n - 1 downTo 0)
            var before: Long? = null
            var firstAfter: Int? = null
            for (i in chrono) {
                val b = raws[i].balance ?: continue
                if (raws[i].date.isBefore(first)) before = b else if (firstAfter == null) firstAfter = i
            }
            val fa = firstAfter
            val startBal = when {
                before != null -> before
                fa != null && raws[fa].date == first -> {
                    val b = raws[fa].balance!!
                    if (dirs[fa] == true) b + raws[fa].amount else b - raws[fa].amount
                }
                else -> null
            }
            if (startBal != null) {
                monthStart = first
                monthStartBalance = startBal
            }
        }

        val txns = raws.mapIndexed { i, r ->
            ParsedTxn(r.date, r.amount, dirs[i] ?: true, r.description, r.balance, uncertain[i], proven[i])
        }
        val warnings = ArrayList<String>()
        val guessed = uncertain.count { it }
        if (guessed > 0) warnings.add("$guessed rows have a guessed direction (money in or out). Please check them.")
        return ParseResult(txns, closingBalance, closingDate, reliable, warnings, monthStart, monthStartBalance)
    }
}

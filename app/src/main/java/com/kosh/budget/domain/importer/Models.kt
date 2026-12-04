package com.kosh.budget.domain.importer

import java.time.LocalDate

data class ParsedTxn(
    val date: LocalDate,
    val amount: Long,
    val isDebit: Boolean,
    val description: String,
    val balance: Long? = null,
    val uncertain: Boolean = false,
    val byBalance: Boolean = false,
    /** From an iSaveMoney report: the account named on the line, the category it was filed under, an on-1st balance. */
    val accountHint: String? = null,
    val groupHint: String? = null,
    val isBalance: Boolean = false
)

data class ParseResult(
    val txns: List<ParsedTxn>,
    val closingBalance: Long? = null,
    val closingDate: LocalDate? = null,
    val balanceReliable: Boolean = false,
    val warnings: List<String> = emptyList(),
    /** The 1st of the statement's last month, and the balance at the start of that day (end of the day before). */
    val monthStart: LocalDate? = null,
    val monthStartBalance: Long? = null,
    /** True for an iSaveMoney report: rows carry their own accounts and categories. */
    val report: Boolean = false,
    val reportMonth: LocalDate? = null
) {
    companion object {
        val EMPTY = ParseResult(emptyList())
    }
}

sealed class Extracted {
    class Rows(val rows: List<List<String>>) : Extracted()
    class Lines(val lines: List<String>) : Extracted()
}

internal data class RawTxn(
    val date: LocalDate,
    val amount: Long,
    val debit: Boolean?,
    val description: String,
    val balance: Long?
)

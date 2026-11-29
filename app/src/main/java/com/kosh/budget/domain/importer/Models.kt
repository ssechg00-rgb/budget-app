package com.kosh.budget.domain.importer

import java.time.LocalDate

/** One transaction read from a statement, SMS or file. Amount is always positive paise. */
data class ParsedTxn(
    val date: LocalDate,
    val amount: Long,
    /** True when money went out of the account. */
    val isDebit: Boolean,
    val description: String,
    /** Running balance after this transaction, when the statement has one. */
    val balance: Long? = null,
    /** True when the direction (money in / out) was a guess the user should check. */
    val uncertain: Boolean = false,
    /** True when the running balance proved the direction, so nothing should override it. */
    val byBalance: Boolean = false
)

data class ParseResult(
    val txns: List<ParsedTxn>,
    /** Balance after the chronologically last transaction, when the statement shows balances. */
    val closingBalance: Long? = null,
    val closingDate: LocalDate? = null,
    /** True when the balance column agrees with the amounts, so the closing balance can be trusted. */
    val balanceReliable: Boolean = false,
    val warnings: List<String> = emptyList()
) {
    companion object {
        val EMPTY = ParseResult(emptyList())
    }
}

/** What was read out of a file, before it is interpreted for a particular account. */
sealed class Extracted {
    /** A spreadsheet-like table (CSV, XLSX, HTML table). */
    class Rows(val rows: List<List<String>>) : Extracted()

    /** Text lines from a PDF. */
    class Lines(val lines: List<String>) : Extracted()

    /** Pasted or shared SMS text. */
    class Sms(val text: String) : Extracted()
}

/** A transaction before its direction has been settled. */
internal data class RawTxn(
    val date: LocalDate,
    val amount: Long,
    /** True = debit, false = credit, null = unknown. */
    val debit: Boolean?,
    val description: String,
    val balance: Long?
)

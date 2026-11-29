package com.kosh.budget.domain

import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** One month measured against that month's income. */
data class MonthStats(
    val monthKey: Int,
    val income: Long,
    val spent: Long,
    /** Money moved into investment accounts (PPF, RD, SIP...). */
    val invested: Long,
    /** Spending per day of the month, index 0 = 1st. */
    val dailySpend: List<Long>,
    val spentByCategory: Map<Long, Long>,
    val incomeByCategory: Map<Long, Long>
) {
    /** What is left of this month's income after spending and investing. */
    val saved: Long get() = income - spent - invested

    /** Invested + saved in bank. */
    val kept: Long get() = income - spent

    val keptPercent: Int? get() = if (income > 0L) ((kept * 100.0) / income).roundToInt() else null
}

object Stats {
    private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    private val shortFormat = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

    fun monthKey(date: LocalDate): Int = date.year * 100 + date.monthValue

    fun monthOf(key: Int): YearMonth = YearMonth.of(key / 100, key % 100)

    fun shift(key: Int, delta: Int): Int {
        val ym = monthOf(key).plusMonths(delta.toLong())
        return ym.year * 100 + ym.monthValue
    }

    private val titleFormat = DateTimeFormatter.ofPattern("MMMM ''yy", Locale.ENGLISH)

    fun label(key: Int): String = monthOf(key).format(monthFormat)

    /** October '26 */
    fun titleLabel(key: Int): String = monthOf(key).format(titleFormat)

    fun shortLabel(key: Int): String = monthOf(key).format(shortFormat)

    /** Salary received in the last week of a month is counted as the next month's income. */
    const val SALARY_WINDOW_DAYS = 7

    /** Salary received in the last week of a month counts for the next month (when the setting is on). */
    fun defaultMonthKey(type: String, categoryName: String?, date: LocalDate, salaryRule: Boolean): Int {
        val key = monthKey(date)
        if (salaryRule && type == EntryType.INCOME && categoryName != null &&
            categoryName.contains("salary", ignoreCase = true) &&
            date.dayOfMonth > date.lengthOfMonth() - SALARY_WINDOW_DAYS
        ) {
            return shift(key, 1)
        }
        return key
    }

    fun compute(key: Int, entries: List<Entry>, accounts: Map<Long, Account>): MonthStats {
        val ym = monthOf(key)
        val daily = LongArray(ym.lengthOfMonth())
        var income = 0L
        var spent = 0L
        var invested = 0L
        val spentByCategory = HashMap<Long, Long>()
        val incomeByCategory = HashMap<Long, Long>()
        for (e in entries) {
            if (e.monthKey != key) continue
            when (e.type) {
                EntryType.INCOME -> {
                    income += e.amount
                    val c = e.categoryId
                    if (c != null) incomeByCategory[c] = (incomeByCategory[c] ?: 0L) + e.amount
                }
                EntryType.EXPENSE -> {
                    spent += e.amount
                    val c = e.categoryId
                    if (c != null) spentByCategory[c] = (spentByCategory[c] ?: 0L) + e.amount
                    val d = LocalDate.ofEpochDay(e.date)
                    if (d.year == ym.year && d.monthValue == ym.monthValue) {
                        daily[d.dayOfMonth - 1] += e.amount
                    }
                }
                EntryType.TRANSFER -> {
                    val to = e.toAccountId?.let { accounts[it] }
                    val from = accounts[e.accountId]
                    if (to != null && to.type == AccountType.INVEST && from?.type != AccountType.INVEST) {
                        invested += e.amount
                    }
                }
            }
        }
        return MonthStats(key, income, spent, invested, daily.toList(), spentByCategory, incomeByCategory)
    }

    /**
     * Balance of each account: opening balance plus every entry on or after its opening date
     * (and on or before [upToDay]). Credit card balances are negative when money is owed.
     */
    fun balances(accounts: List<Account>, entries: List<Entry>, upToDay: Long = Long.MAX_VALUE): Map<Long, Long> {
        val byId = accounts.associateBy { it.id }
        val result = HashMap<Long, Long>()
        for (a in accounts) result[a.id] = a.openingBalance
        for (e in entries) {
            if (e.date > upToDay) continue
            val from = byId[e.accountId]
            if (from != null && e.date >= from.openingDate) {
                val delta = if (e.type == EntryType.INCOME) e.amount else -e.amount
                result[from.id] = (result[from.id] ?: 0L) + delta
            }
            if (e.type == EntryType.TRANSFER) {
                val to = e.toAccountId?.let { byId[it] }
                if (to != null && e.date >= to.openingDate) {
                    result[to.id] = (result[to.id] ?: 0L) + e.amount
                }
            }
        }
        return result
    }

    /** Total of all bank accounts at the end of each day of the current month, up to today. */
    fun bankTrend(accounts: List<Account>, entries: List<Entry>, today: LocalDate): List<Long> {
        val banks = accounts.filter { it.type == AccountType.BANK && !it.archived }
        if (banks.isEmpty()) return emptyList()
        val first = today.withDayOfMonth(1)
        return (0 until today.dayOfMonth).map { i ->
            val day = first.plusDays(i.toLong()).toEpochDay()
            val b = balances(banks, entries, day)
            banks.sumOf { b[it.id] ?: 0L }
        }
    }

    /** What an entry does to one account's balance. */
    private fun flow(e: Entry, id: Long): Long {
        var d = 0L
        if (e.accountId == id) d += if (e.type == EntryType.INCOME) e.amount else -e.amount
        if (e.type == EntryType.TRANSFER && e.toAccountId == id) d += e.amount
        return d
    }

    /**
     * Balance of one account at the end of [day]. The opening balance is the balance at the start of the
     * opening date; for earlier days it is worked back from there, so the balance on the 1st of a past month
     * is right even when the opening balance was set later from a statement.
     */
    fun balanceAt(account: Account, entries: List<Entry>, day: Long): Long {
        var bal = account.openingBalance
        val start = account.openingDate
        if (day >= start - 1) {
            for (e in entries) if (e.date >= start && e.date <= day) bal += flow(e, account.id)
        } else {
            for (e in entries) if (e.date > day && e.date < start) bal -= flow(e, account.id)
        }
        return bal
    }

    /** Accounts whose money is spendable: bank accounts, cash and wallets. */
    fun isPool(a: Account?): Boolean =
        a != null && (a.type == AccountType.BANK || a.type == AccountType.CASH || a.type == AccountType.WALLET)

    /** Transfers received by [toId] in month [key] from the user's other bank, cash or wallet accounts. */
    fun ownTransfersIn(key: Int, entries: List<Entry>, accounts: Map<Long, Account>, toId: Long): List<Entry> =
        entries.filter { e ->
            e.type == EntryType.TRANSFER && e.monthKey == key && e.toAccountId == toId && e.accountId != toId &&
                isPool(accounts[e.accountId]) && isPool(accounts[toId])
        }
}

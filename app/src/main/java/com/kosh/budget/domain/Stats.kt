package com.kosh.budget.domain

import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.Category
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType
import com.kosh.budget.data.Seed
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

data class MonthStats(
    val monthKey: Int,
    val income: Long,
    val spent: Long,
    val invested: Long,
    val dailySpend: List<Long>,
    val spentByCategory: Map<Long, Long>,
    val incomeByCategory: Map<Long, Long>,
    val otherReceived: Long = 0L,
    val earned: Long = income,
    val cardBorrowed: Long = 0L,
    val cardRepaid: Long = 0L,
    val insured: Long = 0L,
    val insuredByCategory: Map<Long, Long> = emptyMap()
) {
    val putAside: Long get() = invested + insured
    val saved: Long get() = income - spent - invested - insured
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

    fun titleLabel(key: Int): String = monthOf(key).format(titleFormat)

    fun shortLabel(key: Int): String = monthOf(key).format(shortFormat)

    const val SALARY_WINDOW_DAYS = 7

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

    /**
     * iSaveMoney's Provisional balance: Net Disposable Income − Total budgeted; once spending goes over the budget,
     * Net Disposable Income − Total expenditure, unless [fixed] ("don't change the formula") is on.
     */
    fun provisional(ndi: Long, expenditure: Long, budgeted: Long, fixed: Boolean): Long =
        if (!fixed && expenditure > budgeted) ndi - expenditure else ndi - budgeted

    fun isGroupBudget(c: Category): Boolean = c.name.startsWith(Seed.GROUP_BUDGET_PREFIX)

    /**
     * A group's budget: the amount set for the whole group (like iSaveMoney), or, when none is set,
     * the sum of the amounts set for its categories.
     */
    fun groupPlanned(group: String, categories: List<Category>, planned: Map<Long, Long>): Long {
        val inGroup = categories.filter { it.kind == CategoryKind.EXPENSE && it.groupName == group }
        val whole = inGroup.filter { isGroupBudget(it) }.sumOf { planned[it.id] ?: 0L }
        return if (whole > 0L) whole else inGroup.filter { !isGroupBudget(it) }.sumOf { planned[it.id] ?: 0L }
    }

    fun outsideIds(categories: List<Category>): Set<Long> =
        categories.filter {
            it.name.equals(Seed.RECEIVED_FOR_EXPENDITURE, ignoreCase = true) ||
                it.name.equals(Seed.SPENT_FROM_RECEIVED, ignoreCase = true)
        }.map { it.id }.toSet()

    fun setAsideIds(categories: List<Category>): Set<Long> =
        categories.filter { it.kind == CategoryKind.EXPENSE && it.groupName == Seed.SET_ASIDE_GROUP }.map { it.id }.toSet()

    fun notCountedIds(categories: List<Category>): Set<Long> =
        categories.filter { it.kind == CategoryKind.INCOME && it.groupName != Seed.INCOME_GROUP }.map { it.id }.toSet()

    fun compute(key: Int, entries: List<Entry>, accounts: Map<Long, Account>, categories: List<Category> = emptyList()): MonthStats {
        val outside = outsideIds(categories)
        val notCounted = notCountedIds(categories)
        val setAside = setAsideIds(categories)
        var insured = 0L
        val insuredByCategory = HashMap<Long, Long>()
        var other = 0L
        var cardSpent = 0L
        var cardPaid = 0L
        val ym = monthOf(key)
        val daily = LongArray(ym.lengthOfMonth())
        var income = 0L
        var spent = 0L
        var invested = 0L
        val spentByCategory = HashMap<Long, Long>()
        val incomeByCategory = HashMap<Long, Long>()
        for (e in entries) {
            if (e.monthKey != key) continue
            val cid = e.categoryId
            if (cid != null && cid in outside && e.type != EntryType.TRANSFER) continue
            // Income or spending booked inside an investment account is its return (interest, value change), not income.
            if (e.type != EntryType.TRANSFER && accounts[e.accountId]?.type == AccountType.INVEST) continue
            when (e.type) {
                EntryType.INCOME -> {
                    val c = e.categoryId
                    if (c != null) incomeByCategory[c] = (incomeByCategory[c] ?: 0L) + e.amount
                    if (c != null && c in notCounted) other += e.amount else income += e.amount
                }
                EntryType.EXPENSE -> {
                    if (accounts[e.accountId]?.type == AccountType.CARD) cardSpent += e.amount
                    val c = e.categoryId
                    if (c != null && c in setAside) {
                        insured += e.amount
                        insuredByCategory[c] = (insuredByCategory[c] ?: 0L) + e.amount
                    } else {
                        spent += e.amount
                        if (c != null) spentByCategory[c] = (spentByCategory[c] ?: 0L) + e.amount
                        val d = LocalDate.ofEpochDay(e.date)
                        if (d.year == ym.year && d.monthValue == ym.monthValue) {
                            daily[d.dayOfMonth - 1] += e.amount
                        }
                    }
                }
                EntryType.TRANSFER -> {
                    val to = e.toAccountId?.let { accounts[it] }
                    val from = accounts[e.accountId]
                    if (to != null && to.type == AccountType.INVEST && from?.type != AccountType.INVEST) {
                        invested += e.amount
                    }
                    if (to != null && to.type == AccountType.CARD && isPool(from)) cardPaid += e.amount
                }
            }
        }
        return MonthStats(
            key, income + cardSpent - cardPaid, spent, invested, daily.toList(), spentByCategory, incomeByCategory,
            other, income, cardSpent, cardPaid, insured, insuredByCategory
        )
    }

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

    /** Net money into account [id] from entries dated [fromDay]..[toDay]. */
    fun flowSince(entries: List<Entry>, id: Long, fromDay: Long, toDay: Long = Long.MAX_VALUE): Long {
        var sum = 0L
        for (e in entries) if (e.date in fromDay..toDay) sum += flow(e, id)
        return sum
    }

    private fun flow(e: Entry, id: Long): Long {
        var d = 0L
        if (e.accountId == id) d += if (e.type == EntryType.INCOME) e.amount else -e.amount
        if (e.type == EntryType.TRANSFER && e.toAccountId == id) d += e.amount
        return d
    }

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

    fun isPool(a: Account?): Boolean =
        a != null && (a.type == AccountType.BANK || a.type == AccountType.CASH || a.type == AccountType.WALLET)

    fun ownTransfersIn(key: Int, entries: List<Entry>, accounts: Map<Long, Account>, toId: Long): List<Entry> =
        entries.filter { e ->
            e.type == EntryType.TRANSFER && e.monthKey == key && e.toAccountId == toId && e.accountId != toId &&
                isPool(accounts[e.accountId]) && isPool(accounts[toId])
        }
}

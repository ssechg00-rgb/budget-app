package com.kosh.budget.domain

import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.Budget
import com.kosh.budget.data.Category
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType
import com.kosh.budget.data.Seed
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The Reports section: a monthly report laid out like iSaveMoney's "Monthly Budget" PDF (with Kosh's own
 * Net Disposable Income), and a yearly view of money put into investments, their returns and net worth over time.
 * Both are plain HTML so the same page shows on screen and saves as a PDF.
 */
object Reports {
    // ---------------------------------------------------------------- figures

    class Line(val date: LocalDate, val text: String, val amount: Long, val account: String)
    class Group(val name: String, val budget: Long, val spent: Long, val lines: List<Line>)
    class BalanceRow(val account: Account, val onFirst: Long?, val atEnd: Long?)

    class Monthly(
        val monthKey: Int,
        val stats: MonthStats,
        val incomeGroups: List<Group>,
        val otherReceived: List<Group>,
        val expenseGroups: List<Group>,
        val savingsGroup: Group,
        val totalSpent: Long,
        val totalBudget: Long,
        val balances: List<BalanceRow>,
        val endLabel: String,
        val provisionalFixed: Boolean = false
    ) {
        val ndi: Long get() = stats.income
        val expectedSaving: Long get() = ndi - totalSpent
        /** iSaveMoney's Actual Saving is the Provisional balance: NDI − budget, or NDI − spending once over budget. */
        val actualSaving: Long get() = Stats.provisional(ndi, totalSpent, totalBudget, provisionalFixed)
    }

    /** A bank account whose balance was never set; its figures would be made up. */
    fun unset(a: Account): Boolean = a.type == AccountType.BANK && a.openingBalance == 0L

    fun monthly(
        monthKey: Int,
        entries: List<Entry>,
        accounts: List<Account>,
        categories: List<Category>,
        budgets: List<Budget>,
        today: LocalDate,
        provisionalFixed: Boolean = false
    ): Monthly {
        val accMap = accounts.associateBy { it.id }
        val catMap = categories.associateBy { it.id }
        val stats = Stats.compute(monthKey, entries, accMap, categories)
        val outside = Stats.outsideIds(categories)
        val notCounted = Stats.notCountedIds(categories)
        val setAside = Stats.setAsideIds(categories)
        val planned = budgets.filter { it.monthKey == monthKey }.associate { it.categoryId to it.amount }
        val month = entries.filter { it.monthKey == monthKey }.sortedWith(compareBy({ it.date }, { it.createdAt }))
        fun accName(id: Long?) = id?.let { accMap[it]?.name } ?: ""
        fun line(e: Entry) = Line(
            LocalDate.ofEpochDay(e.date), e.note.ifBlank { e.categoryId?.let { catMap[it]?.name } ?: "Entry" }, e.amount, accName(e.accountId)
        )
        fun isInvest(id: Long?) = id?.let { accMap[it]?.type } == AccountType.INVEST

        // Incomes, Kosh's way: salary, dividends, cashback; everything else received is listed apart.
        val incomeEntries = month.filter { it.type == EntryType.INCOME && it.categoryId !in outside && !isInvest(it.accountId) }
        fun groupsOf(list: List<Entry>): List<Group> =
            list.groupBy { it.categoryId }.map { (cid, es) ->
                Group(cid?.let { catMap[it]?.name } ?: "Other", 0L, es.sumOf { it.amount }, es.map(::line))
            }.sortedByDescending { it.spent }
        val counted = groupsOf(incomeEntries.filter { it.categoryId !in notCounted })
        val other = groupsOf(incomeEntries.filter { it.categoryId in notCounted })

        // Expenses by group, with the budget of each group.
        val spending = month.filter {
            it.type == EntryType.EXPENSE && it.categoryId !in outside && it.categoryId !in setAside && !isInvest(it.accountId)
        }
        val expenseCats = categories.filter { it.kind == CategoryKind.EXPENSE && it.id !in outside && it.id !in setAside }
        val groupNames = (expenseCats.filter { !it.archived || Stats.isGroupBudget(it) }.map { it.groupName } +
            spending.mapNotNull { e -> e.categoryId?.let { catMap[it]?.groupName } }).distinct()
        val expenseGroups = groupNames.map { g ->
            val ids = expenseCats.filter { it.groupName == g }.map { it.id }.toSet()
            val es = spending.filter { it.categoryId in ids }
            Group(g, Stats.groupPlanned(g, categories, planned), es.sumOf { it.amount }, es.map(::line))
        }.filter { it.budget > 0L || it.spent > 0L }

        // Financial savings: money moved into RD, FD, PPF, NPS, demat..., and insurance premiums.
        val saved = month.filter { e ->
            (e.type == EntryType.TRANSFER && isInvest(e.toAccountId) && !isInvest(e.accountId)) ||
                (e.type == EntryType.EXPENSE && e.categoryId in setAside && !isInvest(e.accountId))
        }
        val savingsLines = saved.map { e ->
            if (e.type == EntryType.TRANSFER) {
                Line(LocalDate.ofEpochDay(e.date), e.note.ifBlank { "Into " + accName(e.toAccountId) } + " → " + accName(e.toAccountId), e.amount, accName(e.accountId))
            } else {
                line(e)
            }
        }
        val savingsGroup = Group("Financial savings", Stats.groupPlanned(Seed.SET_ASIDE_GROUP, categories, planned), saved.sumOf { it.amount }, savingsLines)

        val totalSpent = expenseGroups.sumOf { it.spent } + savingsGroup.spent
        val totalBudget = expenseGroups.sumOf { it.budget } + savingsGroup.budget

        // Balances on the 1st and at the end of the month (or today, for the running month).
        val ym = Stats.monthOf(monthKey)
        val first = ym.atDay(1).toEpochDay()
        val endDay = minOf(ym.atEndOfMonth(), today)
        val end = endDay.toEpochDay()
        val balances = accounts.filter { !it.archived }
            .sortedWith(compareBy({ typeOrder(it.type) }, { it.sortOrder }))
            .map { a ->
                if (unset(a)) BalanceRow(a, null, null)
                else BalanceRow(a, Stats.balanceAt(a, entries, first - 1), Stats.balanceAt(a, entries, end))
            }
            .filter { r -> r.account.type == AccountType.BANK || (r.onFirst ?: 0L) != 0L || (r.atEnd ?: 0L) != 0L }
        val endLabel = if (endDay == ym.atEndOfMonth()) "End of month" else "Today"
        return Monthly(monthKey, stats, counted, other, expenseGroups, savingsGroup, totalSpent, totalBudget, balances, endLabel, provisionalFixed)
    }

    private fun typeOrder(t: String) = when (t) {
        AccountType.BANK -> 0
        AccountType.CASH -> 1
        AccountType.WALLET -> 2
        AccountType.INVEST -> 3
        else -> 4
    }

    class InvestLine(val account: Account, val putIn: Long, val takenOut: Long, val returns: Long, val valueAtEnd: Long)
    class Year(val startYear: Int, val lines: List<InvestLine>) {
        val label: String get() = "FY $startYear-" + ((startYear + 1) % 100).toString().padStart(2, '0')
        val putIn: Long get() = lines.sumOf { it.putIn }
        val takenOut: Long get() = lines.sumOf { it.takenOut }
        val returns: Long get() = lines.sumOf { it.returns }
        val valueAtEnd: Long get() = lines.sumOf { it.valueAtEnd }
    }

    /** Indian financial year (April to March) that a day falls in, by its starting year. */
    fun fyOf(d: LocalDate): Int = if (d.monthValue >= 4) d.year else d.year - 1

    /**
     * For every financial year with investment activity: money put into each investment account, money taken out,
     * returns (value updates and interest booked to the account), and the value at the end of the year (or today).
     */
    fun yearly(entries: List<Entry>, accounts: List<Account>, today: LocalDate): List<Year> {
        val invest = accounts.filter { it.type == AccountType.INVEST }
        if (invest.isEmpty()) return emptyList()
        val ids = invest.map { it.id }.toSet()
        val touching = entries.filter { it.accountId in ids || it.toAccountId in ids }
        val years = (touching.map { fyOf(LocalDate.ofEpochDay(it.date)) } + fyOf(today)).toSortedSet()
        return years.map { fy ->
            val from = LocalDate.of(fy, 4, 1).toEpochDay()
            val to = minOf(LocalDate.of(fy + 1, 3, 31), today).toEpochDay()
            val lines = invest.map { a ->
                var putIn = 0L
                var out = 0L
                var ret = 0L
                for (e in touching) {
                    if (e.date < from || e.date > to) continue
                    when (e.type) {
                        EntryType.TRANSFER -> {
                            if (e.toAccountId == a.id && e.accountId != a.id) putIn += e.amount
                            if (e.accountId == a.id && e.toAccountId != a.id) out += e.amount
                        }
                        EntryType.INCOME -> if (e.accountId == a.id) ret += e.amount
                        EntryType.EXPENSE -> if (e.accountId == a.id) ret -= e.amount
                    }
                }
                InvestLine(a, putIn, out, ret, Stats.balanceAt(a, entries, to))
            }.filter { it.putIn != 0L || it.takenOut != 0L || it.returns != 0L || it.valueAtEnd != 0L }
            Year(fy, lines)
        }.filter { it.lines.isNotEmpty() }.reversed()
    }

    class Worth(val monthKey: Int, val bankAndCash: Long, val investments: Long, val cardsOwed: Long) {
        val total: Long get() = bankAndCash + investments - cardsOwed
    }

    /** Net worth at the end of each month, from the first month with entries (at most [maxMonths]) to now. */
    fun netWorth(entries: List<Entry>, accounts: List<Account>, today: LocalDate, maxMonths: Int = 36): List<Worth> {
        val nowKey = Stats.monthKey(today)
        // Start where every bank account has entries, so earlier months are not built from half the picture.
        val banks = accounts.filter { it.type == AccountType.BANK && !it.archived && !unset(it) }
        val firstDay = banks.mapNotNull { b -> entries.filter { it.accountId == b.id || it.toAccountId == b.id }.minOfOrNull { it.date } }
            .maxOrNull() ?: (entries.minOfOrNull { it.date } ?: today.toEpochDay())
        var key = Stats.monthKey(LocalDate.ofEpochDay(firstDay))
        val earliest = Stats.shift(nowKey, -(maxMonths - 1))
        if (key < earliest) key = earliest
        val used = accounts.filter { !unset(it) }
        val out = ArrayList<Worth>()
        while (key <= nowKey) {
            val end = minOf(Stats.monthOf(key).atEndOfMonth(), today).toEpochDay()
            var bank = 0L
            var inv = 0L
            var owed = 0L
            for (a in used) {
                val b = Stats.balanceAt(a, entries, end)
                when (a.type) {
                    AccountType.INVEST -> inv += b
                    AccountType.CARD -> owed += -b
                    else -> bank += b
                }
            }
            out.add(Worth(key, bank, inv, owed))
            key = Stats.shift(key, 1)
        }
        return out
    }

    // ---------------------------------------------------------------- pages

    private val dayFmt = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ENGLISH)
    private val shortDay = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private const val CSS = """
        body{font-family:Roboto,Arial,sans-serif;color:#222;margin:0;padding:16px;background:#fff;font-size:13px}
        .head{background:#6f5bd3;color:#fff;padding:14px 16px;border-radius:6px}
        .head h1{margin:0;font-size:20px}.head .m{font-size:15px;opacity:.9}
        h2{font-size:16px;margin:20px 0 6px;color:#4b3aa8}
        table{width:100%;border-collapse:collapse;margin-bottom:6px}
        th{background:#ece9fb;text-align:left;padding:6px;font-size:12px;color:#444}
        td{padding:5px 6px;border-bottom:1px solid #eee;vertical-align:top}
        td.n,th.n{text-align:right;white-space:nowrap}td.d{white-space:nowrap;color:#555}
        tr.g td{background:#f6f5fd;font-weight:bold}
        tr.t td{font-weight:bold;border-top:2px solid #6f5bd3;background:#faf9ff}
        .neg{color:#c62828}.pos{color:#2e7d32}.muted{color:#777;font-size:11px}
        .acc{color:#555;font-size:12px}
        .note{color:#666;font-size:11px;margin:4px 0 10px}
        .foot{color:#999;font-size:11px;text-align:center;margin-top:18px}
    """

    private fun page(title: String, sub: String, body: String) =
        "<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>" +
            "<style>$CSS</style><title>${esc(title)}</title></head><body>" +
            "<div class='head'><h1>${esc(title)}</h1><div class='m'>${esc(sub)}</div></div>" + body +
            "<div class='foot'>Generated from Kosh on ${LocalDate.now().format(dayFmt)}</div></body></html>"

    private fun cls(v: Long) = if (v < 0L) "n neg" else "n"

    fun monthlyHtml(r: Monthly, fmt: (Long) -> String): String {
        val sb = StringBuilder()
        fun lines(g: Group) {
            for (l in g.lines) {
                sb.append("<tr><td class='d'>${l.date.format(shortDay)}</td><td>${esc(l.text)}</td><td class='n'>${fmt(l.amount)}</td><td></td><td></td><td class='acc'>${esc(l.account)}</td></tr>")
            }
        }

        // Your Incomes
        sb.append("<h2>Your Incomes</h2><table><tr><th>Date</th><th>Income</th><th class='n'>Actual</th><th></th><th></th><th>Account</th></tr>")
        for (g in r.incomeGroups) {
            sb.append("<tr class='g'><td colspan='2'>${esc(g.name)}</td><td class='n'>${fmt(g.spent)}</td><td></td><td></td><td></td></tr>")
            lines(g)
        }
        val s = r.stats
        if (s.cardBorrowed > 0L || s.cardRepaid > 0L) {
            sb.append("<tr class='g'><td colspan='2'>Credit cards</td><td class='n'>${fmt(s.cardBorrowed - s.cardRepaid)}</td><td></td><td></td><td></td></tr>")
            if (s.cardBorrowed > 0L) sb.append("<tr><td></td><td>Spent on cards (borrowed from next month)</td><td class='n'>+${fmt(s.cardBorrowed)}</td><td></td><td></td><td></td></tr>")
            if (s.cardRepaid > 0L) sb.append("<tr><td></td><td>Card bills paid (last month's borrowing)</td><td class='n neg'>−${fmt(s.cardRepaid)}</td><td></td><td></td><td></td></tr>")
        }
        if (r.incomeGroups.isEmpty() && s.cardBorrowed == 0L && s.cardRepaid == 0L) {
            sb.append("<tr><td colspan='6' class='muted'>No salary, dividend, interest or cashback in this month yet.</td></tr>")
        }
        sb.append("<tr class='t'><td colspan='2'>Net Disposable Income</td><td class='${cls(r.ndi)}'>${fmt(r.ndi)}</td><td></td><td></td><td></td></tr></table>")
        sb.append("<div class='note'>Salary, dividends, interest and cashback, plus credit card spending (borrowed from next month) less the card bills paid.</div>")
        if (r.otherReceived.isNotEmpty()) {
            sb.append("<table><tr><th>Date</th><th>Other money received (not in Net Disposable Income)</th><th class='n'>Actual</th><th></th><th></th><th>Account</th></tr>")
            for (g in r.otherReceived) {
                sb.append("<tr class='g'><td colspan='2'>${esc(g.name)}</td><td class='n'>${fmt(g.spent)}</td><td></td><td></td><td></td></tr>")
                lines(g)
            }
            sb.append("</table>")
        }

        // Your Expenses
        sb.append("<h2>Your Expenses</h2><table><tr><th>Date</th><th>Expense</th><th class='n'>Actual</th><th class='n'>Budget</th><th class='n'>Remaining</th><th>Account</th></tr>")
        for (g in r.expenseGroups + listOf(r.savingsGroup).filter { it.spent > 0L || it.budget > 0L }) {
            val rem = g.budget - g.spent
            sb.append("<tr class='g'><td colspan='2'>${esc(g.name)}</td><td class='n'>${fmt(g.spent)}</td><td class='n'>${fmt(g.budget)}</td><td class='${cls(rem)}'>${fmt(rem)}</td><td></td></tr>")
            lines(g)
        }
        val rem = r.totalBudget - r.totalSpent
        sb.append("<tr class='t'><td colspan='2'>Total Expenditure</td><td class='n'>${fmt(r.totalSpent)}</td><td class='n'>${fmt(r.totalBudget)}</td><td class='${cls(rem)}'>${fmt(rem)}</td><td></td></tr></table>")

        // Net Saving, as in iSaveMoney
        val offset = r.actualSaving - r.expectedSaving
        sb.append("<h2>Net Saving</h2><table><tr><th></th><th class='n'>Expected Saving</th><th class='n'>Actual Saving</th><th class='n'>Offset</th></tr>")
        sb.append("<tr class='t'><td>Net Saving</td><td class='${cls(r.expectedSaving)}'>${fmt(r.expectedSaving)}</td><td class='${cls(r.actualSaving)}'>${fmt(r.actualSaving)}</td><td class='${cls(offset)}'>${fmt(offset)}</td></tr></table>")
        sb.append("<div class='note'>Expected Saving = Net Disposable Income − what was spent and saved (this is what stays in the bank). " +
            "Actual Saving (Provisional balance) = Net Disposable Income − Total budgeted, or − Total expenditure once spending goes over the budget. " +
            "Offset = Actual − Expected.</div>")

        // Balances
        sb.append("<h2>Bank balances and savings</h2><table><tr><th>Account</th><th></th><th class='n'>On 1st</th><th class='n'>${r.endLabel}</th><th class='n'>Change</th><th></th></tr>")
        var firstPool = 0L; var endPool = 0L; var firstInv = 0L; var endInv = 0L; var firstOwed = 0L; var endOwed = 0L
        for (b in r.balances) {
            val a = b.account
            if (b.onFirst == null || b.atEnd == null) {
                sb.append("<tr><td>${esc(a.name)}</td><td class='muted'>balance not set</td><td class='n'>—</td><td class='n'>—</td><td class='n'>—</td><td></td></tr>")
                continue
            }
            val card = a.type == AccountType.CARD
            val f = if (card) -b.onFirst else b.onFirst
            val e = if (card) -b.atEnd else b.atEnd
            val ch = e - f
            sb.append("<tr><td>${esc(a.name)}</td><td class='muted'>${if (card) "owed" else AccountType.label(a.type)}</td><td class='n'>${fmt(f)}</td><td class='n'>${fmt(e)}</td><td class='${cls(if (card) -ch else ch)}'>${if (ch > 0) "+" else ""}${fmt(ch)}</td><td></td></tr>")
            when (a.type) {
                AccountType.INVEST -> { firstInv += f; endInv += e }
                AccountType.CARD -> { firstOwed += f; endOwed += e }
                else -> { firstPool += f; endPool += e }
            }
        }
        fun total(label: String, f: Long, e: Long) {
            val ch = e - f
            sb.append("<tr class='t'><td colspan='2'>$label</td><td class='n'>${fmt(f)}</td><td class='n'>${fmt(e)}</td><td class='${cls(ch)}'>${if (ch > 0) "+" else ""}${fmt(ch)}</td><td></td></tr>")
        }
        total("Bank &amp; cash", firstPool, endPool)
        total("RD, FD, PPF, NPS, demat…", firstInv, endInv)
        total("Net worth", firstPool + firstInv - firstOwed, endPool + endInv - endOwed)
        sb.append("</table>")
        sb.append("<div class='note'>Saved in bank this month (Expected Saving): ${fmt(r.expectedSaving)}. " +
            "Put into investments and insurance: ${fmt(r.savingsGroup.spent)}.</div>")

        return page("Kosh Monthly Budget", Stats.titleLabel(r.monthKey), sb.toString())
    }

    fun yearlyHtml(years: List<Year>, worth: List<Worth>, money: (Long) -> String): String {
        // Whole rupees keep the year tables narrow enough for a phone.
        val fmt: (Long) -> String = { v -> money(Math.round(v / 100.0) * 100).substringBefore('.') }
        val sb = StringBuilder()
        sb.append("<h2>Net worth</h2>")
        sb.append(chart(worth, fmt))
        if (worth.isNotEmpty()) {
            val a = worth.first()
            val b = worth.last()
            val ch = b.total - a.total
            sb.append("<div class='note'>${Stats.titleLabel(a.monthKey)}: ${fmt(a.total)} → ${Stats.titleLabel(b.monthKey)}: ${fmt(b.total)} " +
                "(${if (ch >= 0) "+" else ""}${fmt(ch)}). Bank and cash, plus investments, less credit card dues; accounts without a balance are left out.</div>")
        }
        sb.append("<h2>Investments by financial year</h2>")
        if (years.isEmpty()) sb.append("<div class='note'>Nothing has gone into RD, FD, PPF, NPS, demat or bonds yet.</div>")
        for (y in years) {
            sb.append("<table><tr><th>${y.label}</th><th class='n'>Put in</th><th class='n'>Taken out</th><th class='n'>Returns</th><th class='n'>Value</th><th class='n'>Return %</th></tr>")
            for (l in y.lines) {
                sb.append("<tr><td>${esc(l.account.name)}</td><td class='n'>${fmt(l.putIn)}</td><td class='n'>${fmt(l.takenOut)}</td><td class='${cls(l.returns)}'>${fmt(l.returns)}</td><td class='n'>${fmt(l.valueAtEnd)}</td><td class='n'>${pct(l.returns, l.valueAtEnd - l.returns)}</td></tr>")
            }
            sb.append("<tr class='t'><td>Total</td><td class='n'>${fmt(y.putIn)}</td><td class='n'>${fmt(y.takenOut)}</td><td class='${cls(y.returns)}'>${fmt(y.returns)}</td><td class='n'>${fmt(y.valueAtEnd)}</td><td class='n'>${pct(y.returns, y.valueAtEnd - y.returns)}</td></tr></table>")
        }
        sb.append("<div class='note'>Put in = money moved from your bank or cash into the account. Returns = interest, dividends kept in the account and " +
            "value updates (on the Accounts screen, tap an investment and type its value today). Value is at the end of the year, or today.</div>")
        return page("Kosh Yearly Report", "Investments, returns and net worth", sb.toString())
    }

    private fun pct(gain: Long, base: Long): String =
        if (base <= 0L || gain == 0L) "—" else String.format(Locale.ENGLISH, "%.1f%%", gain * 100.0 / base)

    /** A simple line chart (SVG) of month-end net worth and investments. */
    private fun chart(worth: List<Worth>, fmt: (Long) -> String): String {
        if (worth.size < 2) return "<div class='note'>The chart appears once Kosh has two months of balances.</div>"
        val w = 680.0
        val h = 240.0
        val left = 70.0
        val bottom = 28.0
        val top = 12.0
        val values = worth.flatMap { listOf(it.total, it.investments) }
        val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L).toDouble()
        val min = (values.minOrNull() ?: 0L).coerceAtMost(0L).toDouble()
        fun x(i: Int) = left + i * (w - left - 10) / (worth.size - 1)
        fun y(v: Long) = top + (h - top - bottom) * (1 - (v - min) / (max - min))
        fun path(sel: (Worth) -> Long) = worth.indices.joinToString(" ") { i -> (if (i == 0) "M" else "L") + "%.1f,%.1f".format(Locale.ENGLISH, x(i), y(sel(worth[i]))) }
        val sb = StringBuilder("<svg viewBox='0 0 $w $h' width='100%' xmlns='http://www.w3.org/2000/svg' style='font-size:10px'>")
        for (k in 0..4) {
            val v = (min + (max - min) * k / 4).toLong()
            val yy = y(v)
            sb.append("<line x1='$left' x2='${w - 10}' y1='$yy' y2='$yy' stroke='#eee'/>")
            sb.append("<text x='${left - 6}' y='${yy + 3}' text-anchor='end' fill='#888'>${esc(fmt(v))}</text>")
        }
        val step = ((worth.size + 5) / 6).coerceAtLeast(1)
        for (i in worth.indices step step) {
            val k = worth[i].monthKey
            sb.append("<text x='${x(i)}' y='${h - 8}' text-anchor='middle' fill='#888'>${Stats.shortLabel(k)} '${(k / 100) % 100}</text>")
        }
        sb.append("<path d='${path { it.investments }}' fill='none' stroke='#2e9e7a' stroke-width='2' stroke-dasharray='5 3'/>")
        sb.append("<path d='${path { it.total }}' fill='none' stroke='#6f5bd3' stroke-width='2.5'/>")
        val last = worth.lastIndex
        sb.append("<circle cx='${x(last)}' cy='${y(worth[last].total)}' r='3.5' fill='#6f5bd3'/>")
        sb.append("</svg><div class='muted'><span style='color:#6f5bd3'>━</span> Net worth &nbsp; <span style='color:#2e9e7a'>╍</span> Investments (RD, FD, PPF, NPS, demat…)</div>")
        return sb.toString()
    }
}

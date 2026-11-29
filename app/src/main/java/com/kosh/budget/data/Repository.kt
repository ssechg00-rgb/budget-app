package com.kosh.budget.data

import androidx.room.withTransaction
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.Stats
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

class Repository(private val db: AppDatabase) {
    val accounts: Flow<List<Account>> = db.accountDao().observeAll()
    val categories: Flow<List<Category>> = db.categoryDao().observeAll()
    val entries: Flow<List<Entry>> = db.entryDao().observeAll()
    val budgets: Flow<List<Budget>> = db.budgetDao().observeAll()

    suspend fun seedIfEmpty() {
        if (db.accountDao().count() > 0) return
        db.withTransaction {
            db.accountDao().insertAll(Seed.accounts(LocalDate.now()))
            db.categoryDao().insertAll(Seed.categories())
        }
    }

    /** Adds or renames categories introduced after the first install. Safe to run on every start. */
    suspend fun ensureDefaults() {
        val cats = db.categoryDao().getAll()
        if (cats.isEmpty()) return
        fun has(name: String): Boolean = cats.any { it.name.equals(name, ignoreCase = true) }
        if (!has(Seed.RECEIVED_FROM_OTHERS)) {
            val old = cats.firstOrNull { it.name.equals(Seed.OLD_RECEIVED_FROM_OTHERS, ignoreCase = true) }
            if (old != null) {
                db.categoryDao().update(old.copy(name = Seed.RECEIVED_FROM_OTHERS))
            } else {
                val order = db.categoryDao().maxSortOrder() + 1
                db.categoryDao().insert(
                    Category(name = Seed.RECEIVED_FROM_OTHERS, kind = CategoryKind.INCOME, groupName = Seed.OTHER_RECEIVED_GROUP, sortOrder = order)
                )
            }
        }
        if (!has(Seed.RECEIVED_FOR_EXPENDITURE)) {
            val order = db.categoryDao().maxSortOrder() + 1
            db.categoryDao().insert(
                Category(name = Seed.RECEIVED_FOR_EXPENDITURE, kind = CategoryKind.INCOME, groupName = Seed.OTHER_RECEIVED_GROUP, sortOrder = order)
            )
        }
        if (!has(Seed.SPENT_FROM_RECEIVED)) {
            val order = db.categoryDao().maxSortOrder() + 1
            db.categoryDao().insert(
                Category(name = Seed.SPENT_FROM_RECEIVED, kind = CategoryKind.EXPENSE, groupName = "Miscellaneous", sortOrder = order)
            )
        }
    }

    /**
     * Net Disposable Income is salary, dividends and cashback only, so every other income source moves into the
     * "Other money received" group; insurance premiums move into "Investments & insurance", apart from spending.
     * Run once; after that the user decides, per category, on the Categories screen.
     */
    suspend fun arrangeGroups() {
        db.withTransaction {
            for (c in db.categoryDao().getAll()) {
                if (c.kind == CategoryKind.INCOME) {
                    val counts = c.name.lowercase() in Seed.COUNTED_INCOME || c.name.contains("salary", ignoreCase = true)
                    val want = if (counts) Seed.INCOME_GROUP else Seed.OTHER_RECEIVED_GROUP
                    if (c.groupName != want) db.categoryDao().update(c.copy(groupName = want))
                } else if (c.name.equals("Insurance premium", ignoreCase = true) && c.groupName != Seed.SET_ASIDE_GROUP) {
                    db.categoryDao().update(c.copy(groupName = Seed.SET_ASIDE_GROUP))
                }
            }
        }
    }

    /**
     * Salary received in the last week of a month now counts for the next month (it used to be the last 4 days).
     * Moves salary entries that still sit where the old rule put them; an entry the user moved by hand is left alone.
     */
    suspend fun widenSalaryWindow() {
        val salaryIds = db.categoryDao().getAll().filter { it.name.contains("salary", ignoreCase = true) }.map { it.id }.toSet()
        if (salaryIds.isEmpty()) return
        db.withTransaction {
            for (e in db.entryDao().getAll()) {
                if (e.type != EntryType.INCOME || e.categoryId !in salaryIds) continue
                val d = LocalDate.ofEpochDay(e.date)
                val base = Stats.monthKey(d)
                val old = if (d.dayOfMonth > d.lengthOfMonth() - 4) Stats.shift(base, 1) else base
                val now = Stats.defaultMonthKey(EntryType.INCOME, "salary", d, true)
                if (e.monthKey == old && now != old) db.entryDao().update(e.copy(monthKey = now))
            }
        }
    }

    suspend fun getEntry(id: Long): Entry? = db.entryDao().get(id)

    suspend fun accountsSnapshot(): List<Account> = db.accountDao().getAll()

    suspend fun categoriesSnapshot(): List<Category> = db.categoryDao().getAll()

    suspend fun entriesSnapshot(): List<Entry> = db.entryDao().getAll()

    /** Adds imported entries, removes the ones they replace, and optionally corrects an account's balance. One step. */
    suspend fun importBatch(deleteIds: List<Long>, entries: List<Entry>, accountUpdate: Account?) {
        db.withTransaction {
            for (id in deleteIds) db.entryDao().delete(id)
            db.entryDao().insertAll(entries)
            if (accountUpdate != null) db.accountDao().update(accountUpdate)
        }
    }

    /** Puts back an entry that was just deleted (the Undo button). */
    suspend fun restoreEntry(entry: Entry) {
        db.entryDao().insert(entry)
    }

    /** Deletes everything and starts again with the default accounts and categories. */
    suspend fun resetAll() {
        db.withTransaction {
            db.budgetDao().deleteAll()
            db.entryDao().deleteAll()
            db.categoryDao().deleteAll()
            db.accountDao().deleteAll()
            db.accountDao().insertAll(Seed.accounts(LocalDate.now()))
            db.categoryDao().insertAll(Seed.categories())
        }
    }

    suspend fun saveEntry(entry: Entry) {
        if (entry.id == 0L) db.entryDao().insert(entry) else db.entryDao().update(entry)
    }

    suspend fun deleteEntry(id: Long) {
        db.entryDao().delete(id)
    }

    suspend fun saveAccount(account: Account) {
        if (account.id == 0L) db.accountDao().insert(account) else db.accountDao().update(account)
    }

    /** Deletes the account only if no entry uses it. Returns true when deleted. */
    suspend fun deleteAccountIfUnused(id: Long): Boolean {
        if (db.entryDao().countForAccount(id) > 0) return false
        db.accountDao().delete(id)
        return true
    }

    suspend fun saveCategory(category: Category) {
        if (category.id == 0L) {
            val order = db.categoryDao().maxSortOrder() + 1
            db.categoryDao().insert(category.copy(sortOrder = order))
        } else {
            db.categoryDao().update(category)
        }
    }

    /** Deletes the category only if no entry uses it. Returns true when deleted. */
    suspend fun deleteCategoryIfUnused(id: Long): Boolean {
        if (db.entryDao().countForCategory(id) > 0) return false
        db.withTransaction {
            db.budgetDao().deleteForCategory(id)
            db.categoryDao().delete(id)
        }
        return true
    }

    suspend fun budgetsFor(monthKey: Int): List<Budget> = db.budgetDao().forMonth(monthKey)

    suspend fun saveBudgets(monthKey: Int, amounts: Map<Long, Long>) {
        db.withTransaction {
            db.budgetDao().deleteMonth(monthKey)
            db.budgetDao().insertAll(amounts.filter { it.value > 0L }.map { Budget(monthKey, it.key, it.value) })
        }
    }

    suspend fun exportJson(settings: AppSettings): String = Backup.toJson(
        db.accountDao().getAll(),
        db.categoryDao().getAll(),
        db.entryDao().getAll(),
        db.budgetDao().getAll(),
        settings
    )

    /** Replaces everything with the backup's contents. Throws if the file is not a valid backup. */
    suspend fun importJson(text: String): Backup.Data {
        val data = Backup.fromJson(text)
        db.withTransaction {
            db.budgetDao().deleteAll()
            db.entryDao().deleteAll()
            db.categoryDao().deleteAll()
            db.accountDao().deleteAll()
            db.accountDao().insertAll(data.accounts)
            db.categoryDao().insertAll(data.categories)
            db.entryDao().insertAll(data.entries)
            db.budgetDao().insertAll(data.budgets)
        }
        return data
    }

    suspend fun exportCsv(): String {
        val accounts = db.accountDao().getAll().associateBy { it.id }
        val categories = db.categoryDao().getAll().associateBy { it.id }
        val sb = StringBuilder("Date,Type,Amount,Category,Group,Account,To account,Counts for month,Note\n")
        for (e in db.entryDao().getAll().sortedBy { it.date }) {
            val cat = e.categoryId?.let { categories[it] }
            sb.append(LocalDate.ofEpochDay(e.date)).append(',')
                .append(e.type.lowercase()).append(',')
                .append(Money.plain(e.amount)).append(',')
                .append(csv(cat?.name ?: "")).append(',')
                .append(csv(cat?.groupName ?: "")).append(',')
                .append(csv(accounts[e.accountId]?.name ?: "")).append(',')
                .append(csv(e.toAccountId?.let { accounts[it]?.name } ?: "")).append(',')
                .append(Stats.label(e.monthKey)).append(',')
                .append(csv(e.note)).append('\n')
        }
        return sb.toString()
    }

    private fun csv(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n')) "\"" + s.replace("\"", "\"\"") + "\"" else s
}

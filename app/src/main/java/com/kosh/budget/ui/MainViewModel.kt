package com.kosh.budget.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kosh.budget.KoshApp
import com.kosh.budget.data.Account
import com.kosh.budget.data.AppSettings
import com.kosh.budget.data.Budget
import com.kosh.budget.data.Category
import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType
import com.kosh.budget.data.Seed
import com.kosh.budget.domain.Stats
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class PickedFile(val name: String, val bytes: ByteArray, val text: String? = null)

class MainViewModel(private val app: KoshApp) : ViewModel() {
    private val repo = app.repository

    val settings: StateFlow<AppSettings> = app.settings.state
    val accounts: StateFlow<List<Account>> = repo.accounts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories: StateFlow<List<Category>> = repo.categories.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val entries: StateFlow<List<Entry>> = repo.entries.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val budgets: StateFlow<List<Budget>> = repo.budgets.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _month = MutableStateFlow(Stats.monthKey(LocalDate.now()))
    val month: StateFlow<Int> = _month.asStateFlow()

    private val _pending = MutableStateFlow<PickedFile?>(null)
    val pendingFile: StateFlow<PickedFile?> = _pending.asStateFlow()

    private val _deleted = MutableSharedFlow<Entry>(extraBufferCapacity = 4)
    val deleted: SharedFlow<Entry> = _deleted

    init {
        viewModelScope.launch {
            repo.seedIfEmpty()
            repo.ensureDefaults()
            val prefs = app.getSharedPreferences("kosh_migrations", android.content.Context.MODE_PRIVATE)
            if (!prefs.getBoolean("dedupV2", false)) {
                // One payment saved twice (bank statement, and iSaveMoney with a hand-typed date): keep the one you
                // filed yourself (not under a catch-all "Other ..." category), else the earlier one.
                val cats = repo.categoriesSnapshot().associate { it.id to it.name }
                fun catchAll(e: Entry) = e.categoryId?.let { cats[it] }?.startsWith("Other", ignoreCase = true) ?: false
                // Only bank accounts get the same payment from two sources; cash and wallet lines come from you alone.
                val banks = repo.accountsSnapshot().filter { it.type == com.kosh.budget.data.AccountType.BANK }.map { it.id }.toSet()
                val pairs = com.kosh.budget.domain.importer.Dedupe.duplicatesIn(
                    repo.entriesSnapshot().filter { it.accountId in banks || it.toAccountId in banks },
                    differentNotes = true, separateImports = true
                )
                for ((a, b) in pairs) repo.deleteEntry(if (catchAll(a) && !catchAll(b)) a.id else b.id)
                prefs.edit().putBoolean("dedupV2", true).apply()
            }
            if (!prefs.getBoolean("interestV1", false)) {
                // Interest counts in Net Disposable Income, like salary, dividends and cashback.
                for (c in repo.categoriesSnapshot()) {
                    if (c.kind == com.kosh.budget.data.CategoryKind.INCOME && c.name.equals("Interest", ignoreCase = true) && c.groupName != Seed.INCOME_GROUP) {
                        repo.saveCategory(c.copy(groupName = Seed.INCOME_GROUP))
                    }
                }
                prefs.edit().putBoolean("interestV1", true).apply()
            }
            if (!prefs.getBoolean("finSavV1", false)) {
                // "Investments & insurance" is now "Financial savings", as in iSaveMoney.
                for (c in repo.categoriesSnapshot()) {
                    if (c.groupName == Seed.OLD_SET_ASIDE_GROUP) {
                        val name = if (c.name == Seed.GROUP_BUDGET_PREFIX + Seed.OLD_SET_ASIDE_GROUP) Seed.GROUP_BUDGET_PREFIX + Seed.SET_ASIDE_GROUP else c.name
                        repo.saveCategory(c.copy(groupName = Seed.SET_ASIDE_GROUP, name = name))
                    }
                }
                prefs.edit().putBoolean("finSavV1", true).apply()
            }
            if (!prefs.getBoolean("groupsV1", false)) {
                repo.arrangeGroups()
                prefs.edit().putBoolean("groupsV1", true).apply()
            }
            if (!prefs.getBoolean("salaryWeek", false)) {
                if (app.settings.state.value.salaryNextMonth) repo.widenSalaryWindow()
                prefs.edit().putBoolean("salaryWeek", true).apply()
            }
        }
    }

    fun offerFile(file: PickedFile) {
        _pending.value = file
    }

    fun clearPending() {
        _pending.value = null
    }

    fun setMonth(key: Int) {
        _month.value = key
    }

    fun cloneBudget(from: Int, done: (Int) -> Unit) {
        viewModelScope.launch {
            val source = repo.budgetsFor(from)
            repo.saveBudgets(Stats.shift(from, 1), source.associate { it.categoryId to it.amount })
            done(source.size)
        }
    }

    fun deleteBudget(monthKey: Int) {
        viewModelScope.launch { repo.saveBudgets(monthKey, emptyMap()) }
    }

    fun restoreEntry(entry: Entry) {
        viewModelScope.launch { repo.restoreEntry(entry) }
    }

    fun resetAll(done: () -> Unit) {
        viewModelScope.launch {
            repo.resetAll()
            app.rules.clear()
            done()
        }
    }

    fun shiftMonth(delta: Int) {
        _month.value = Stats.shift(_month.value, delta)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        app.settings.update(transform)
    }

    suspend fun getEntry(id: Long): Entry? = repo.getEntry(id)

    suspend fun budgetsFor(monthKey: Int): List<Budget> = repo.budgetsFor(monthKey)

    fun saveEntry(entry: Entry, done: () -> Unit) {
        viewModelScope.launch {
            repo.saveEntry(entry)
            done()
        }
    }

    fun deleteEntry(id: Long, done: () -> Unit) {
        viewModelScope.launch {
            val old = repo.getEntry(id)
            repo.deleteEntry(id)
            if (old != null) _deleted.tryEmit(old)
            done()
        }
    }

    fun saveAccount(account: Account) {
        viewModelScope.launch { repo.saveAccount(account) }
    }

    /** Records an investment's value today: the change since its last value is booked as returns (or a loss) inside it. */
    fun setInvestmentValue(account: Account, value: Long) {
        viewModelScope.launch {
            val today = java.time.LocalDate.now()
            val entries = repo.entriesSnapshot()
            val current = com.kosh.budget.domain.Stats.balanceAt(account, entries, today.toEpochDay())
            val diff = value - current
            if (diff == 0L) return@launch
            val cats = repo.categoriesSnapshot()
            val name = if (diff > 0L) Seed.INVEST_RETURNS else Seed.INVEST_LOSS
            val cat = cats.firstOrNull { it.name.equals(name, ignoreCase = true) }
            repo.saveEntry(
                Entry(
                    type = if (diff > 0L) EntryType.INCOME else EntryType.EXPENSE,
                    amount = kotlin.math.abs(diff),
                    date = today.toEpochDay(),
                    monthKey = com.kosh.budget.domain.Stats.monthKey(today),
                    accountId = account.id,
                    categoryId = cat?.id,
                    note = "Value update"
                )
            )
        }
    }

    fun deleteAccount(id: Long, result: (Boolean) -> Unit) {
        viewModelScope.launch { result(repo.deleteAccountIfUnused(id)) }
    }

    fun saveCategory(category: Category) {
        viewModelScope.launch { repo.saveCategory(category) }
    }

    fun deleteCategory(id: Long, result: (Boolean) -> Unit) {
        viewModelScope.launch { result(repo.deleteCategoryIfUnused(id)) }
    }

    /** Saves a month's budgets: one amount per group (kept on a hidden holder category) plus any category amounts. */
    fun saveGroupBudgets(monthKey: Int, groups: Map<String, Long>, categoryAmounts: Map<Long, Long>, done: () -> Unit) {
        viewModelScope.launch {
            var cats = repo.categoriesSnapshot()
            val all = HashMap(categoryAmounts)
            for ((group, amount) in groups) {
                val name = Seed.GROUP_BUDGET_PREFIX + group
                var holder = cats.firstOrNull { it.name == name }
                if (holder == null && amount > 0L) {
                    repo.saveCategory(
                        Category(name = name, kind = com.kosh.budget.data.CategoryKind.EXPENSE, groupName = group, archived = true, sortOrder = 9999)
                    )
                    cats = repo.categoriesSnapshot()
                    holder = cats.firstOrNull { it.name == name }
                }
                if (holder != null) all[holder.id] = amount
            }
            repo.saveBudgets(monthKey, all)
            done()
        }
    }

    fun saveBudgets(monthKey: Int, amounts: Map<Long, Long>, done: () -> Unit) {
        viewModelScope.launch {
            repo.saveBudgets(monthKey, amounts)
            done()
        }
    }

    suspend fun exportJson(): String = repo.exportJson(settings.value)

    suspend fun exportCsv(): String = repo.exportCsv()

    suspend fun importJson(text: String) {
        val data = repo.importJson(text)
        repo.ensureDefaults()
        if (data.categories.none { it.groupName == Seed.OTHER_RECEIVED_GROUP || it.groupName == Seed.SET_ASIDE_GROUP }) {
            repo.arrangeGroups()
        }
        val restored = data.settings
        if (restored != null) {
            app.settings.update { cur ->
                restored.copy(
                    fingerprintLock = cur.fingerprintLock,
                    pinLock = cur.pinLock,
                    lockTimeoutSec = cur.lockTimeoutSec,
                    blockScreenshots = cur.blockScreenshots
                )
            }
        }
    }

    companion object {
        fun factory(app: KoshApp): ViewModelProvider.Factory = viewModelFactory {
            initializer { MainViewModel(app) }
        }
    }
}

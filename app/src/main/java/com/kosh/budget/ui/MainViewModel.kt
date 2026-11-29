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

/** A statement or SMS text waiting to be imported. [text] is set for pasted or shared messages. */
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

    /** A file shared into Kosh (or picked) that the import screen should open. */
    val pendingFile: StateFlow<PickedFile?> = _pending.asStateFlow()

    private val _deleted = MutableSharedFlow<Entry>(extraBufferCapacity = 4)

    /** Emits each entry right after it is deleted, so the screen can offer Undo. */
    val deleted: SharedFlow<Entry> = _deleted

    init {
        viewModelScope.launch {
            repo.seedIfEmpty()
            repo.ensureDefaults()
            val prefs = app.getSharedPreferences("kosh_migrations", android.content.Context.MODE_PRIVATE)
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

    /** Copies the budget of [from] into the next month. [done] gets the number of categories copied. */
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

    fun deleteAccount(id: Long, result: (Boolean) -> Unit) {
        viewModelScope.launch { result(repo.deleteAccountIfUnused(id)) }
    }

    fun saveCategory(category: Category) {
        viewModelScope.launch { repo.saveCategory(category) }
    }

    fun deleteCategory(id: Long, result: (Boolean) -> Unit) {
        viewModelScope.launch { result(repo.deleteCategoryIfUnused(id)) }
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
        // A backup made before the income and insurance groups existed gets them now; a newer one keeps its own choices.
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

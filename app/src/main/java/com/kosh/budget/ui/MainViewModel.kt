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
import com.kosh.budget.domain.Stats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainViewModel(private val app: KoshApp) : ViewModel() {
    private val repo = app.repository

    val settings: StateFlow<AppSettings> = app.settings.state
    val accounts: StateFlow<List<Account>> = repo.accounts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories: StateFlow<List<Category>> = repo.categories.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val entries: StateFlow<List<Entry>> = repo.entries.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val budgets: StateFlow<List<Budget>> = repo.budgets.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _month = MutableStateFlow(Stats.monthKey(LocalDate.now()))
    val month: StateFlow<Int> = _month.asStateFlow()

    init {
        viewModelScope.launch { repo.seedIfEmpty() }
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
            repo.deleteEntry(id)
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
        val restored = data.settings
        if (restored != null) app.settings.update { restored }
    }

    companion object {
        fun factory(app: KoshApp): ViewModelProvider.Factory = viewModelFactory {
            initializer { MainViewModel(app) }
        }
    }
}

package com.kosh.budget.ui.importer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kosh.budget.KoshApp
import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.Category
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType
import com.kosh.budget.domain.Stats
import com.kosh.budget.domain.importer.AccountGuess
import com.kosh.budget.domain.importer.HolderName
import com.kosh.budget.domain.importer.Categoriser
import com.kosh.budget.domain.importer.Dedupe
import com.kosh.budget.domain.importer.Extracted
import com.kosh.budget.domain.importer.Importer
import com.kosh.budget.domain.importer.ParseResult
import com.kosh.budget.domain.importer.ParsedTxn
import com.kosh.budget.ui.PickedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** One statement row as shown on the review screen. */
data class ImportRow(
    val id: Int,
    val txn: ParsedTxn,
    val title: String,
    val include: Boolean,
    val kind: String,
    val categoryId: Long?,
    /** For a transfer: the other account. */
    val counterAccountId: Long?,
    /** Id of the entry already in Kosh that this row matches, if any. */
    val duplicateOf: Long?,
    /** For a duplicate: replace the existing entry with this one instead of skipping it. */
    val replace: Boolean,
    val reason: String,
    val uncertain: Boolean,
    val edited: Boolean,
    val remember: Boolean
)

data class BalanceOffer(val account: Account, val amount: Long, val date: LocalDate)

class ImportViewModel(private val app: KoshApp, val file: PickedFile) : ViewModel() {
    sealed class Stage {
        object Reading : Stage()
        data class NeedPassword(val wrong: Boolean) : Stage()
        data class Failed(val message: String) : Stage()
        object Ready : Stage()
    }

    private val repo = app.repository
    private val _stage = MutableStateFlow<Stage>(Stage.Reading)
    val stage: StateFlow<Stage> = _stage.asStateFlow()
    private val _target = MutableStateFlow<Long?>(null)
    val targetId: StateFlow<Long?> = _target.asStateFlow()
    private val _rows = MutableStateFlow<List<ImportRow>>(emptyList())
    val rows: StateFlow<List<ImportRow>> = _rows.asStateFlow()
    private val _result = MutableStateFlow<ParseResult?>(null)
    val result: StateFlow<ParseResult?> = _result.asStateFlow()
    private val _setBalance = MutableStateFlow(false)
    val setBalance: StateFlow<Boolean> = _setBalance.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    var accountList: List<Account> = emptyList()
        private set
    var categoryList: List<Category> = emptyList()
        private set
    var plainText: String = ""
        private set
    private var extracted: Extracted? = null
    private var existing: List<Entry> = emptyList()
    private var rules: Map<String, String> = emptyMap()
    private var passwordAccount: Long? = null

    init {
        viewModelScope.launch { start() }
    }

    private suspend fun start() {
        accountList = repo.accountsSnapshot()
        categoryList = repo.categoriesSnapshot()
        existing = repo.entriesSnapshot()
        rules = app.rules.all()
        val text = file.text
        when {
            text != null -> afterExtract(Extracted.Sms(text))
            PdfText.isPdf(file.bytes) -> openPdf()
            else -> {
                val x = withContext(Dispatchers.Default) {
                    try {
                        Importer.extractTable(file.bytes)
                    } catch (e: Exception) {
                        null
                    }
                }
                if (x == null) {
                    _stage.value = Stage.Failed("This file could not be read. Kosh reads PDF, CSV and Excel (.xlsx) statements.")
                } else {
                    afterExtract(x)
                }
            }
        }
    }

    private suspend fun openPdf() {
        var r = withContext(Dispatchers.Default) { PdfText.extract(app, file.bytes, "") }
        if (r is PdfText.Result.Locked) {
            val saved = app.secrets.allPdfPasswords()
            // Try the password of the account named in the file name first, then every remembered one.
            val hint = AccountGuess.guess(file.name, accountList)?.id
            val order = saved.entries.sortedByDescending { it.key == hint }
            for ((id, pw) in order) {
                r = withContext(Dispatchers.Default) { PdfText.extract(app, file.bytes, pw) }
                if (r !is PdfText.Result.Locked) {
                    passwordAccount = id
                    break
                }
            }
            if (r is PdfText.Result.Locked) {
                _stage.value = Stage.NeedPassword(wrong = saved.isNotEmpty())
                return
            }
        }
        handlePdf(r)
    }

    /** The user typed a password. [accountId] is the account to remember it for (null = do not remember). */
    fun submitPassword(password: String, accountId: Long?) {
        viewModelScope.launch {
            _busy.value = true
            val r = withContext(Dispatchers.Default) { PdfText.extract(app, file.bytes, password) }
            _busy.value = false
            if (r is PdfText.Result.Locked) {
                _stage.value = Stage.NeedPassword(wrong = true)
                return@launch
            }
            if (r is PdfText.Result.Ok && accountId != null) {
                app.secrets.setPdfPassword(accountId, password)
                passwordAccount = accountId
            }
            handlePdf(r)
        }
    }

    private fun handlePdf(r: PdfText.Result) {
        when (r) {
            is PdfText.Result.Ok -> afterExtract(Importer.extractLines(r.text))
            is PdfText.Result.Failed -> _stage.value = Stage.Failed(r.message)
            PdfText.Result.Locked -> _stage.value = Stage.NeedPassword(wrong = true)
        }
    }

    private fun afterExtract(x: Extracted) {
        extracted = x
        plainText = Importer.plainText(x)
        val fromPassword = passwordAccount?.let { id -> accountList.firstOrNull { it.id == id } }
        val guess = fromPassword
            ?: AccountGuess.guess(plainText + " " + file.name, accountList)
            ?: accountList.firstOrNull { it.type == AccountType.BANK && !it.archived }
            ?: accountList.firstOrNull { !it.archived }
        _target.value = guess?.id
        reparse()
        _stage.value = Stage.Ready
    }

    fun setTarget(id: Long) {
        _target.value = id
        reparse()
    }

    private fun targetAccount(): Account? = accountList.firstOrNull { it.id == _target.value }

    private fun makeRow(i: Int, t: ParsedTxn, target: Account, dup: Long?): ImportRow {
        val s = Categoriser.suggest(t, target, accountList, categoryList, rules, HolderName.find(plainText))
        return ImportRow(
            id = i,
            txn = t,
            title = Categoriser.title(t.description).ifEmpty { t.description.take(40) },
            include = s.include && dup == null,
            kind = s.kind,
            categoryId = s.categoryId,
            counterAccountId = s.counterAccountId,
            duplicateOf = dup,
            replace = false,
            reason = s.reason,
            uncertain = s.uncertain || t.uncertain,
            edited = false,
            remember = true
        )
    }

    private fun reparse() {
        val x = extracted ?: return
        val target = targetAccount() ?: return
        val raw = Importer.interpret(x, target.type == AccountType.CARD)
        val res = raw.copy(txns = raw.txns.map { t ->
            if (t.byBalance) return@map t
            val want = Categoriser.ruleDirection(t, rules, categoryList)
            if (want != null && want != t.isDebit) t.copy(isDebit = want, uncertain = false) else t
        })
        val dup = Dedupe.match(existing, target.id, res.txns)
        _rows.value = res.txns.mapIndexed { i, t -> makeRow(i, t, target, dup[i]) }
        _result.value = res
        _setBalance.value = balanceOffer() != null && res.balanceReliable
    }

    /** The statement's closing balance, when it can be used to correct the account's balance. */
    fun balanceOffer(): BalanceOffer? {
        val res = _result.value ?: return null
        val target = targetAccount() ?: return null
        val bal = res.closingBalance ?: return null
        val date = res.closingDate ?: return null
        if (target.type == AccountType.CARD) return null
        if (date.toEpochDay() < target.openingDate - 1) return null
        return BalanceOffer(target, bal, date)
    }

    fun setSetBalance(on: Boolean) {
        _setBalance.value = on
    }

    private fun update(id: Int, f: (ImportRow) -> ImportRow) {
        _rows.value = _rows.value.map { if (it.id == id) f(it) else it }
    }

    fun toggleInclude(id: Int) = update(id) { it.copy(include = !it.include) }

    fun setReplace(id: Int, on: Boolean) = update(id) { it.copy(replace = on, include = on) }

    fun setRemember(id: Int, on: Boolean) = update(id) { it.copy(remember = on) }

    fun setCategory(id: Int, categoryId: Long) = update(id) { it.copy(categoryId = categoryId, edited = true) }

    fun setCounter(id: Int, accountId: Long) = update(id) { it.copy(counterAccountId = accountId, edited = true) }

    fun setKind(id: Int, kind: String) = update(id) { row ->
        if (row.kind == kind) return@update row
        val target = targetAccount()
        when (kind) {
            EntryType.TRANSFER -> {
                val counter = row.counterAccountId
                    ?: accountList.firstOrNull { it.id != target?.id && !it.archived }?.id
                row.copy(kind = kind, categoryId = null, counterAccountId = counter, edited = true)
            }
            else -> {
                val catKind = if (kind == EntryType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                val other = categoryList.firstOrNull {
                    !it.archived && it.kind == catKind &&
                        it.name.equals(if (kind == EntryType.INCOME) "Other income" else "Other expenses", ignoreCase = true)
                }
                // Income is money in and an expense is money out, so the row's direction follows the choice.
                val wantDebit = kind == EntryType.EXPENSE
                val t = if (row.txn.isDebit != wantDebit) row.txn.copy(isDebit = wantDebit, uncertain = false) else row.txn
                row.copy(txn = t, kind = kind, categoryId = other?.id, counterAccountId = null, edited = true)
            }
        }
    }

    /** The statement had this row the wrong way round (money in vs out). */
    fun flip(id: Int) {
        val target = targetAccount() ?: return
        _rows.value = _rows.value.map { row ->
            if (row.id != id) return@map row
            val t = row.txn.copy(isDebit = !row.txn.isDebit, uncertain = false)
            makeRow(row.id, t, target, row.duplicateOf).copy(include = row.include, edited = true)
        }
    }

    fun selectAll(on: Boolean) {
        _rows.value = _rows.value.map { r ->
            if (r.duplicateOf != null && !r.replace) r.copy(include = false) else r.copy(include = on)
        }
    }

    /**
     * Rows already in Kosh whose entry is still under a catch-all category ("Other income", "Other expenses"),
     * or was saved the wrong way round (money in as money out), are replaced by this statement's row. Entries you categorised yourself stay as they are.
     * Returns how many rows were switched to replace.
     */
    fun replaceCatchAll(): Int {
        val byId = existing.associateBy { it.id }
        val names = categoryList.associate { it.id to it.name }
        fun generic(categoryId: Long?): Boolean {
            val n = if (categoryId == null) null else names[categoryId]
            return n == "Other income" || n == "Other expenses"
        }
        val targetId = _target.value
        fun wasOut(e: Entry): Boolean = when (e.type) {
            EntryType.INCOME -> false
            EntryType.EXPENSE -> true
            else -> e.accountId == targetId
        }
        var count = 0
        _rows.value = _rows.value.map { r ->
            val dup = r.duplicateOf
            val old = if (dup == null) null else byId[dup]
            val turned = old != null && wasOut(old) != r.txn.isDebit
            if (old != null && !r.replace && (turned || (generic(old.categoryId) && !generic(r.categoryId)))) {
                count++
                r.copy(replace = true, include = true)
            } else {
                r
            }
        }
        return count
    }

    fun includedCount(): Int = _rows.value.count { it.include }

    /** Saves the ticked rows. [done] gets the number of entries added. */
    fun importNow(done: (Int) -> Unit, failed: (String) -> Unit) {
        val target = targetAccount() ?: return failed("Choose the account first.")
        viewModelScope.launch {
            _busy.value = true
            try {
                val salaryRule = app.settings.state.value.salaryNextMonth
                val entries = ArrayList<Entry>()
                val deleteIds = ArrayList<Long>()
                val learned = LinkedHashMap<String, String>()
                for (r in _rows.value) {
                    if (!r.include) continue
                    val t = r.txn
                    val dayEpoch = t.date.toEpochDay()
                    val entry: Entry = when (r.kind) {
                        EntryType.TRANSFER -> {
                            val other = r.counterAccountId
                                ?: throw IllegalStateException("Choose the other account for \"${r.title}\".")
                            Entry(
                                type = EntryType.TRANSFER, amount = t.amount, date = dayEpoch,
                                monthKey = Stats.monthKey(t.date),
                                accountId = if (t.isDebit) target.id else other,
                                toAccountId = if (t.isDebit) other else target.id,
                                note = r.title
                            )
                        }
                        EntryType.INCOME -> {
                            val catName = categoryList.firstOrNull { it.id == r.categoryId }?.name
                            Entry(
                                type = EntryType.INCOME, amount = t.amount, date = dayEpoch,
                                monthKey = Stats.defaultMonthKey(EntryType.INCOME, catName, t.date, salaryRule),
                                accountId = target.id, categoryId = r.categoryId, note = r.title
                            )
                        }
                        else -> Entry(
                            type = EntryType.EXPENSE, amount = t.amount, date = dayEpoch,
                            monthKey = Stats.monthKey(t.date),
                            accountId = target.id, categoryId = r.categoryId, note = r.title
                        )
                    }
                    entries.add(entry.copy(createdAt = System.currentTimeMillis() + entries.size))
                    if (r.duplicateOf != null && r.replace) deleteIds.add(r.duplicateOf)
                    if (r.edited && r.remember) {
                        val key = Categoriser.merchantKey(t.description)
                        if (key.isNotEmpty()) {
                            if (r.kind == EntryType.TRANSFER && r.counterAccountId != null) {
                                learned[key] = "x:" + r.counterAccountId
                            } else if (r.categoryId != null) {
                                learned[key] = "c:" + r.categoryId
                            }
                        }
                    }
                }
                val offer = balanceOffer()
                val update = if (_setBalance.value && offer != null) {
                    offer.account.copy(openingBalance = offer.amount, openingDate = offer.date.toEpochDay() + 1)
                } else {
                    null
                }
                repo.importBatch(deleteIds, entries, update)
                app.rules.putAll(learned)
                _busy.value = false
                done(entries.size)
            } catch (e: Exception) {
                _busy.value = false
                failed(e.message ?: "Could not save the entries.")
            }
        }
    }

    companion object {
        fun factory(app: KoshApp, file: PickedFile): ViewModelProvider.Factory = viewModelFactory {
            initializer { ImportViewModel(app, file) }
        }
    }
}

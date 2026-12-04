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
import com.kosh.budget.domain.importer.ReportMapper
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
    val counterAccountId: Long?,
    val duplicateOf: Long?,
    val replace: Boolean,
    val reason: String,
    val uncertain: Boolean,
    val edited: Boolean,
    val remember: Boolean,
    /** The account this row is booked to. Statements: the chosen account. iSaveMoney reports: the account on the line. */
    val accountId: Long = 0L
)

/** [amount] is the account's balance at the start of [start]; [onFirst] when that is the 1st of a month. */
data class BalanceOffer(val account: Account, val amount: Long, val start: LocalDate, val onFirst: Boolean)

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
        when {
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
        if (_result.value?.report == true || t.groupHint != null || t.isBalance) return makeReportRow(i, t, target, dup)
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
            remember = true,
            accountId = target.id
        )
    }

    private fun makeReportRow(i: Int, t: ParsedTxn, target: Account, dup: Long?): ImportRow {
        val (acc, s) = ReportMapper.suggest(t, target, accountList, categoryList, rules, HolderName.find(plainText))
        val account = acc ?: target
        val balance = s.kind == ReportMapper.BALANCE
        return ImportRow(
            id = i,
            txn = t,
            title = if (balance) "Balance on " + t.date.dayOfMonth + " " + t.date.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)
                else t.description.replaceFirstChar { it.uppercase() }.take(60),
            // An iSaveMoney line is your own record, so it replaces a bank-statement entry for the same payment.
            include = s.include,
            kind = s.kind,
            categoryId = s.categoryId,
            counterAccountId = s.counterAccountId,
            duplicateOf = dup,
            replace = dup != null,
            reason = s.reason,
            uncertain = s.uncertain || acc == null,
            edited = false,
            remember = false,
            accountId = account.id
        )
    }

    /** Creates the "Other <group>" categories a report needs, so its grouping matches iSaveMoney. */
    private suspend fun ensureReportCategories(res: ParseResult, target: Account) {
        val needed = LinkedHashMap<String, String>()
        for (t in res.txns) {
            val (_, s) = ReportMapper.suggest(t, target, accountList, categoryList, rules, null)
            if (s.categoryId == null && s.reason.startsWith(ReportMapper.NEW)) {
                val (group, name) = s.reason.removePrefix(ReportMapper.NEW).split("|", limit = 2)
                needed[name] = group
            }
        }
        if (needed.isEmpty()) return
        var order = (categoryList.maxOfOrNull { it.sortOrder } ?: 0) + 1
        for ((name, group) in needed) {
            repo.saveCategory(Category(name = name, kind = CategoryKind.EXPENSE, groupName = group, sortOrder = order++))
        }
        categoryList = repo.categoriesSnapshot()
    }

    private fun reparse() {
        val x = extracted ?: return
        val target = targetAccount() ?: return
        val raw = Importer.interpret(x, target.type == AccountType.CARD)
        if (raw.report) {
            _result.value = raw
            _setBalance.value = false
            viewModelScope.launch {
                ensureReportCategories(raw, target)
                val rows = raw.txns.mapIndexed { i, t -> makeReportRow(i, t, target, null) }
                // Look for each line among the entries already in its own account.
                val dups = arrayOfNulls<Long>(rows.size)
                for ((accId, list) in rows.filter { it.kind != ReportMapper.BALANCE }.groupBy { it.accountId }) {
                    val m = Dedupe.match(existing, accId, list.map { it.txn })
                    list.forEachIndexed { k, r -> dups[r.id] = m[k] }
                }
                _rows.value = rows.map { r -> if (dups[r.id] != null) r.copy(duplicateOf = dups[r.id], replace = true) else r }
            }
            return
        }
        val res = raw.copy(txns = raw.txns.map { t ->
            if (t.byBalance) return@map t
            val want = Categoriser.ruleDirection(t, rules, categoryList)
            if (want != null && want != t.isDebit) t.copy(isDebit = want, uncertain = false) else t
        })
        val dup = Dedupe.match(existing, target.id, res.txns)
        _rows.value = res.txns.mapIndexed { i, t -> makeRow(i, t, target, dup[i]) }
        _result.value = res
        _setBalance.value = balanceOffer() != null && (res.balanceReliable || target.openingBalance == 0L)
    }

    fun balanceOffer(): BalanceOffer? {
        val res = _result.value ?: return null
        if (res.report) return null
        val target = targetAccount() ?: return null
        if (target.type == AccountType.CARD) return null
        val closingDate = res.closingDate ?: return null
        // A statement that ends before a balance you already set must not move it back; one that has never been set takes it.
        if (closingDate.toEpochDay() < target.openingDate - 1 && target.openingBalance != 0L) return null
        val ms = res.monthStart
        val msBal = res.monthStartBalance
        if (ms != null && msBal != null) return BalanceOffer(target, msBal, ms, true)
        val bal = res.closingBalance ?: return null
        return BalanceOffer(target, bal, closingDate.plusDays(1), false)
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
    fun setAccount(id: Int, accountId: Long) = update(id) { it.copy(accountId = accountId, uncertain = false, edited = true) }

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
                val wantDebit = kind == EntryType.EXPENSE
                val t = if (row.txn.isDebit != wantDebit) row.txn.copy(isDebit = wantDebit, uncertain = false) else row.txn
                row.copy(txn = t, kind = kind, categoryId = other?.id, counterAccountId = null, edited = true)
            }
        }
    }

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

    fun importNow(done: (Int) -> Unit, failed: (String) -> Unit) {
        val target = targetAccount() ?: return failed("Choose the account first.")
        viewModelScope.launch {
            _busy.value = true
            try {
                val salaryRule = app.settings.state.value.salaryNextMonth
                val entries = ArrayList<Entry>()
                val deleteIds = ArrayList<Long>()
                val learned = LinkedHashMap<String, String>()
                val balances = LinkedHashMap<Long, Account>()
                for (r in _rows.value) {
                    if (!r.include) continue
                    val t = r.txn
                    val dayEpoch = t.date.toEpochDay()
                    if (r.kind == ReportMapper.BALANCE) {
                        // iSaveMoney's "on 1st" line: the account's balance at the start of that day.
                        val acc = accountList.firstOrNull { it.id == r.accountId } ?: continue
                        val signed = if (acc.type == AccountType.CARD) -t.amount else t.amount
                        balances[acc.id] = acc.copy(openingBalance = signed, openingDate = dayEpoch)
                        continue
                    }
                    val own = if (r.accountId != 0L) r.accountId else target.id
                    val entry: Entry = when (r.kind) {
                        EntryType.TRANSFER -> {
                            val other = r.counterAccountId
                                ?: throw IllegalStateException("Choose the other account for \"${r.title}\".")
                            Entry(
                                type = EntryType.TRANSFER, amount = t.amount, date = dayEpoch,
                                monthKey = Stats.monthKey(t.date),
                                accountId = if (t.isDebit) own else other,
                                toAccountId = if (t.isDebit) other else own,
                                note = r.title
                            )
                        }
                        EntryType.INCOME -> {
                            val catName = categoryList.firstOrNull { it.id == r.categoryId }?.name
                            Entry(
                                type = EntryType.INCOME, amount = t.amount, date = dayEpoch,
                                monthKey = Stats.defaultMonthKey(EntryType.INCOME, catName, t.date, salaryRule),
                                accountId = own, categoryId = r.categoryId, note = r.title
                            )
                        }
                        else -> Entry(
                            type = EntryType.EXPENSE, amount = t.amount, date = dayEpoch,
                            monthKey = Stats.monthKey(t.date),
                            accountId = own, categoryId = r.categoryId, note = r.title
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
                if (_setBalance.value && offer != null) {
                    balances[offer.account.id] = offer.account.copy(openingBalance = offer.amount, openingDate = offer.start.toEpochDay())
                }
                repo.importBatch(deleteIds, entries, balances.values.toList())
                app.rules.putAll(learned)
                _busy.value = false
                done(entries.size + balances.size)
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

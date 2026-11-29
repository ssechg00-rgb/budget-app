package com.kosh.budget.domain.importer

import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType

/** Finds statement rows that are already in Kosh (typed by hand, or imported before). */
object Dedupe {
    /**
     * For each incoming row (same order as [txns]) returns the id of the existing entry it matches,
     * or null when the row is new. Matching uses account, date, amount and direction; when two
     * identical rows come in and only one exists, only the first is treated as already present.
     */
    fun match(existing: List<Entry>, accountId: Long, txns: List<ParsedTxn>): List<Long?> {
        val pool = HashMap<String, ArrayDeque<Long>>()
        fun add(key: String, id: Long) = pool.getOrPut(key) { ArrayDeque() }.addLast(id)
        for (e in existing) {
            when (e.type) {
                EntryType.EXPENSE -> if (e.accountId == accountId) add("${e.date}|${e.amount}|out", e.id)
                EntryType.INCOME -> if (e.accountId == accountId) add("${e.date}|${e.amount}|in", e.id)
                EntryType.TRANSFER -> {
                    if (e.accountId == accountId) add("${e.date}|${e.amount}|out", e.id)
                    if (e.toAccountId == accountId) add("${e.date}|${e.amount}|in", e.id)
                }
            }
        }
        val first = txns.map { t ->
            val key = "${t.date.toEpochDay()}|${t.amount}|${if (t.isDebit) "out" else "in"}"
            pool[key]?.removeFirstOrNull()
        }
        // An entry saved earlier the wrong way round (money in read as money out) is still the same transaction.
        return txns.mapIndexed { i, t ->
            first[i] ?: pool["${t.date.toEpochDay()}|${t.amount}|${if (t.isDebit) "in" else "out"}"]?.removeFirstOrNull()
        }
    }
}

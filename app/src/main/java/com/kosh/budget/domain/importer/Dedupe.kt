package com.kosh.budget.domain.importer

import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType

object Dedupe {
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
        return txns.mapIndexed { i, t ->
            first[i] ?: pool["${t.date.toEpochDay()}|${t.amount}|${if (t.isDebit) "in" else "out"}"]?.removeFirstOrNull()
        }
    }
}

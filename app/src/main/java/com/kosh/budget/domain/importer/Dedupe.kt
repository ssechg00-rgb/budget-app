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
        val second = txns.mapIndexed { i, t ->
            first[i] ?: pool["${t.date.toEpochDay()}|${t.amount}|${if (t.isDebit) "in" else "out"}"]?.removeFirstOrNull()
        }
        // The same payment written down on another day: iSaveMoney dates are typed by hand and are often a few
        // days off the bank's. Same account, amount and direction within a week; the closest day wins. Only entries
        // dated inside the period being imported take part, so older ones are never matched by accident.
        if (txns.isEmpty()) return second
        val from = txns.minOf { it.date.toEpochDay() } - 2
        val to = txns.maxOf { it.date.toEpochDay() } + 2
        val left = HashMap<Long, Pair<Long, String>>() // id -> (day, "amount|dir")
        for ((key, ids) in pool) {
            val parts = key.split("|")
            val day = parts[0].toLong()
            if (day < from || day > to) continue
            for (id in ids) left[id] = day to (parts[1] + "|" + parts[2])
        }
        val order = txns.indices.filter { second[it] == null }
        val result = second.toMutableList()
        // Match the closest pairs first, so one payment does not take another's partner.
        val candidates = ArrayList<Triple<Int, Long, Long>>() // txn index, entry id, distance
        for (i in order) {
            val t = txns[i]
            val want = "${t.amount}|${if (t.isDebit) "out" else "in"}"
            val day = t.date.toEpochDay()
            for ((id, v) in left) {
                val dist = kotlin.math.abs(v.first - day)
                if (v.second == want && dist <= NEARBY_DAYS) candidates.add(Triple(i, id, dist))
            }
        }
        val taken = HashSet<Long>()
        for ((i, id, _) in candidates.sortedBy { it.third }) {
            if (result[i] != null || id in taken) continue
            result[i] = id
            taken.add(id)
        }
        return result
    }

    const val NEARBY_DAYS = 7

    /**
     * Pairs of entries already in Kosh that look like one payment saved twice: same kind, same account(s),
     * same amount, at most [NEARBY_DAYS] apart.
     */
    fun duplicatesIn(entries: List<Entry>, differentNotes: Boolean = false, separateImports: Boolean = false): List<Pair<Entry, Entry>> {
        val out = ArrayList<Pair<Entry, Entry>>()
        val used = HashSet<Long>()
        val sorted = entries.sortedWith(compareBy({ it.date }, { it.id }))
        for (i in sorted.indices) {
            val a = sorted[i]
            if (a.id in used) continue
            for (j in i + 1 until sorted.size) {
                val b = sorted[j]
                if (b.date - a.date > NEARBY_DAYS) break
                if (b.id in used) continue
                if (a.type == b.type && a.amount == b.amount && a.accountId == b.accountId && a.toAccountId == b.toAccountId &&
                    // Two teas with the same note are two teas; a bank line and your own line read differently.
                    (!differentNotes || !a.note.trim().equals(b.note.trim(), ignoreCase = true)) &&
                    // Lines of one statement are saved together; a double comes from two different imports.
                    (!separateImports || kotlin.math.abs(a.createdAt - b.createdAt) > 60_000L)
                ) {
                    out.add(a to b)
                    used.add(a.id); used.add(b.id)
                    break
                }
            }
        }
        return out
    }
}

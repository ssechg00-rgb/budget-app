package com.kosh.budget.domain.importer

/** Small, forgiving CSV reader: quotes, embedded commas and new lines, and a guessed delimiter. */
object Csv {
    fun parse(input: String): List<List<String>> {
        val text = input.removePrefix("﻿")
        val delim = guessDelimiter(text)
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(c)
                }
            } else {
                when {
                    c == '"' && cell.isEmpty() -> inQuotes = true
                    c == delim -> {
                        row.add(cell.toString().trim())
                        cell.setLength(0)
                    }
                    c == '\n' || c == '\r' -> {
                        if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                        row.add(cell.toString().trim())
                        cell.setLength(0)
                        if (row.any { it.isNotEmpty() }) rows.add(row)
                        row = ArrayList()
                    }
                    else -> cell.append(c)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString().trim())
            if (row.any { it.isNotEmpty() }) rows.add(row)
        }
        return rows
    }

    private fun guessDelimiter(text: String): Char {
        val sample = text.lineSequence().filter { it.isNotBlank() }.take(15).toList()
        var best = ','
        var bestScore = -1
        for (d in listOf(',', '\t', ';', '|')) {
            val counts = sample.map { line -> line.count { it == d } }
            val min = counts.minOrNull() ?: 0
            val score = if (min > 0) min * 100 + counts.count { it == min } else counts.sum()
            if (score > bestScore) {
                bestScore = score
                best = d
            }
        }
        return best
    }
}

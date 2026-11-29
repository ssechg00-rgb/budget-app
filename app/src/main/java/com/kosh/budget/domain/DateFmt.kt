package com.kosh.budget.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Date text in the format chosen in Settings. */
object DateFmt {
    val patterns = listOf("dd/MM/yyyy", "MM/dd/yyyy", "yyyy-MM-dd", "d MMM yyyy")

    fun format(date: LocalDate, pattern: String): String =
        date.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
}

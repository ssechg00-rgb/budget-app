package com.kosh.budget.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateFmt {
    val patterns = listOf("dd/MM/yyyy", "MM/dd/yyyy", "yyyy-MM-dd", "d MMM yyyy")

    fun format(date: LocalDate, pattern: String): String =
        date.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
}

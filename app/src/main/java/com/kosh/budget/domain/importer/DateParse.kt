package com.kosh.budget.domain.importer

import java.time.DateTimeException
import java.time.LocalDate

object DateParse {
    private val months = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12
    )
    private val iso = Regex("""^(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})""")
    private val numeric = Regex("""^(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{4}|\d{2})(?!\d)""")
    private val named = Regex("""^(\d{1,2})[ \-/.]?([A-Za-z]{3,9})[ \-/.,]*(\d{4}|\d{2})(?!\d)""")
    private val timeOnly = Regex("""^[\sT,]*\d{1,2}:\d{2}.*$""")
    private val serial = Regex("""^\d{5}(\.\d+)?$""")

    private fun make(y: Int, m: Int, d: Int): LocalDate? = try {
        val year = if (y < 100) 2000 + y else y
        if (year < 2000 || year > 2100) null else LocalDate.of(year, m, d)
    } catch (e: DateTimeException) {
        null
    }

    /** Reads a date at the very start of [s]. Returns the date and the index just after it. */
    fun findLeading(s: String): Pair<LocalDate, Int>? {
        val t = s
        iso.find(t)?.let { m ->
            val d = make(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            if (d != null) return d to m.range.last + 1
        }
        numeric.find(t)?.let { m ->
            val d = make(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())
            if (d != null) return d to m.range.last + 1
        }
        named.find(t)?.let { m ->
            val mon = months[m.groupValues[2].take(3).lowercase()]
            if (mon != null) {
                val d = make(m.groupValues[3].toInt(), mon, m.groupValues[1].toInt())
                if (d != null) return d to m.range.last + 1
            }
        }
        return null
    }

    fun fromExcelSerial(v: Double): LocalDate? {
        if (v < 36526 || v > 73050) return null
        return LocalDate.of(1899, 12, 30).plusDays(v.toLong())
    }

    /** A whole table cell as a date, allowing a trailing time. Excel serial numbers only when [allowSerial]. */
    fun tryParse(cell: String, allowSerial: Boolean): LocalDate? {
        val s = cell.trim()
        if (s.isEmpty()) return null
        val lead = findLeading(s)
        if (lead != null) {
            val rest = s.substring(lead.second)
            if (rest.isBlank() || timeOnly.matches(rest)) return lead.first
            return null
        }
        if (allowSerial && serial.matches(s)) return fromExcelSerial(s.toDouble())
        return null
    }
}

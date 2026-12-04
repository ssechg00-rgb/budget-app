package com.kosh.budget.domain.importer

import java.time.LocalDate

object Importer {
    fun extractTable(bytes: ByteArray): Extracted? {
        if (Xlsx.isXlsx(bytes)) {
            val sheets = try {
                Xlsx.readSheets(bytes)
            } catch (e: Exception) {
                return null
            }
            val best = sheets.maxByOrNull { rows ->
                TableParser.parse(rows, false)?.txns?.size ?: TextParser.parse(rows.map { it.joinToString("  ") }, false).txns.size
            } ?: return null
            return Extracted.Rows(best)
        }
        val text = decode(bytes)
        if (HtmlTables.looksLikeHtml(text)) return Extracted.Rows(HtmlTables.readRows(text))
        return Extracted.Rows(Csv.parse(text))
    }

    private fun decode(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        return if (utf8.contains('�')) String(bytes, Charsets.ISO_8859_1) else utf8
    }

    fun extractLines(text: String): Extracted = Extracted.Lines(text.lines())

    fun interpret(x: Extracted, accountIsCard: Boolean, today: LocalDate = LocalDate.now()): ParseResult = when (x) {
        is Extracted.Rows -> TableParser.parse(x.rows, accountIsCard)
            ?: TextParser.parse(x.rows.map { it.joinToString("  ") }, accountIsCard)
        is Extracted.Lines -> TextParser.parse(x.lines, accountIsCard)
        is Extracted.Sms -> SmsParser.parse(x.text, today)
    }

    fun plainText(x: Extracted): String = when (x) {
        is Extracted.Rows -> x.rows.joinToString("\n") { it.joinToString("  ") }
        is Extracted.Lines -> x.lines.joinToString("\n")
        is Extracted.Sms -> x.text
    }
}

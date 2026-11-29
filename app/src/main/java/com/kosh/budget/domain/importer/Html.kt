package com.kosh.budget.domain.importer

/** Some banks save an HTML table with an .xls name. This reads such tables into rows. */
object HtmlTables {
    private val rowRe = Regex("""<tr[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val cellRe = Regex("""<t[dh][^>]*>(.*?)</t[dh]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val tagRe = Regex("""<[^>]*>""")

    fun looksLikeHtml(text: String): Boolean {
        val head = text.take(2000).lowercase()
        return head.contains("<table") || head.contains("<html")
    }

    private fun decode(s: String): String = s
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&#8377;", "₹")

    fun readRows(html: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        for (r in rowRe.findAll(html)) {
            val cells = cellRe.findAll(r.groupValues[1]).map { c ->
                decode(tagRe.replace(c.groupValues[1], " ")).replace(Regex("""\s+"""), " ").trim()
            }.toList()
            if (cells.any { it.isNotEmpty() }) rows.add(cells)
        }
        return rows
    }
}

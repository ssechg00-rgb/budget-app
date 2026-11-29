package com.kosh.budget.domain.importer

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Reads the cells of .xlsx workbooks (no formulas or styles needed) into plain text rows. */
object Xlsx {
    fun isXlsx(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = false
        return f.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun textOf(e: Element): String {
        val sb = StringBuilder()
        val ts = e.getElementsByTagName("t")
        for (i in 0 until ts.length) sb.append(ts.item(i).textContent)
        return sb.toString()
    }

    private fun colIndex(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') n = n * 26 + (ch - 'A' + 1) else break
        }
        return n - 1
    }

    /** One list of rows per worksheet, in file order. */
    fun readSheets(bytes: ByteArray): List<List<List<String>>> {
        val files = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name == "xl/sharedStrings.xml" || name.startsWith("xl/worksheets/sheet")) {
                    files[name] = zip.readBytes()
                }
                entry = zip.nextEntry
            }
        }
        val shared = ArrayList<String>()
        files["xl/sharedStrings.xml"]?.let { b ->
            val doc = parseXml(b)
            val sis = doc.getElementsByTagName("si")
            for (i in 0 until sis.length) shared.add(textOf(sis.item(i) as Element))
        }
        val sheets = ArrayList<List<List<String>>>()
        val names = files.keys.filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sortedBy { it.removePrefix("xl/worksheets/sheet").removeSuffix(".xml").toIntOrNull() ?: 0 }
        for (name in names) {
            val doc = parseXml(files.getValue(name))
            val rowNodes = doc.getElementsByTagName("row")
            val rows = ArrayList<List<String>>()
            for (r in 0 until rowNodes.length) {
                val rowEl = rowNodes.item(r) as Element
                val cells = ArrayList<String>()
                var child: Node? = rowEl.firstChild
                var next = 0
                while (child != null) {
                    if (child is Element && child.tagName == "c") {
                        val ref = child.getAttribute("r")
                        val idx = if (ref.isNotEmpty()) colIndex(ref) else next
                        while (cells.size < idx) cells.add("")
                        val t = child.getAttribute("t")
                        var value = ""
                        val vs = child.getElementsByTagName("v")
                        if (t == "inlineStr") {
                            value = textOf(child)
                        } else if (vs.length > 0) {
                            val raw = vs.item(0).textContent
                            value = if (t == "s") shared.getOrElse(raw.toIntOrNull() ?: -1) { "" } else raw
                        }
                        cells.add(value.trim())
                        next = cells.size
                    }
                    child = child.nextSibling
                }
                if (cells.any { it.isNotEmpty() }) rows.add(cells)
            }
            sheets.add(rows)
        }
        return sheets
    }
}

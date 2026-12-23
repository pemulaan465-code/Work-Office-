package com.officepro.android.document

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class Pos(val row: Int, val col: Int) {
    val name: String get() = XlsxEngine.column(col) + (row + 1)
}

/** format: indeks gaya 0=umum, 1=0.00, 2=ribuan, 3=persen */
data class Cell(val input: String, val format: Int = 0, val cached: String = "", val text: Boolean = false)

data class Sheet(val cells: Map<Pos, Cell>, val widths: Map<Int, Int>)

object XlsxEngine {
    private val number = Regex("-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?")
    private val indonesian = Regex("-?([1-9]\\d{0,2}(\\.\\d{3})+(,\\d+)?|\\d+,\\d+)")

    fun column(index: Int): String =
        if (index < 26) "${'A' + index}" else column(index / 26 - 1) + ('A' + index % 26)

    fun position(ref: String): Pos? {
        val match = Regex("\\$?([A-Z]{1,3})\\$?(\\d{1,7})").matchEntire(ref) ?: return null
        val col = match.groupValues[1].fold(0) { a, c -> a * 26 + (c - 'A' + 1) } - 1
        val row = match.groupValues[2].toInt() - 1
        return if (row >= 0) Pos(row, col) else null
    }

    fun typed(input: String, format: Int): Cell {
        if (input.startsWith("=")) return Cell(input, format)
        val value = if (indonesian.matches(input)) input.replace(".", "").replace(",", ".") else input
        val digits = value.removePrefix("-")
        val leadingZero = digits.length > 1 && digits[0] == '0' && digits[1] != '.'
        return if (number.matches(value) && !leadingZero) Cell(value, format) else Cell(input, format, text = true)
    }

    fun show(cells: Map<Pos, Cell>, pos: Pos): String {
        val cell = cells[pos] ?: return ""
        if (cell.text) return cell.input
        val value = try {
            Formula(cells).value(pos)
        } catch (e: Throwable) {
            return cell.cached.ifEmpty { "#ERR" }
        }
        val local = Locale("id", "ID")
        return when (cell.format) {
            1 -> String.format(local, "%.2f", value)
            2 -> String.format(local, "%,.0f", value)
            3 -> String.format(local, "%.0f%%", value * 100)
            else -> if (value % 1.0 == 0.0 && Math.abs(value) < 1e15) value.toLong().toString() else value.toString().replace('.', ',')
        }
    }

    private class Formula(val cells: Map<Pos, Cell>) {
        private val memo = HashMap<Pos, Double>()
        private val active = HashSet<Pos>()

        fun value(pos: Pos): Double {
            memo[pos]?.let { return it }
            val cell = cells[pos] ?: return 0.0
            require(!cell.text && active.add(pos))
            val result = if (cell.input.startsWith("=")) Parser(cell.input.drop(1).uppercase().replace(" ", "")).parse()
                else cell.input.toDouble()
            active.remove(pos)
            memo[pos] = result
            return result
        }

        private inner class Parser(val s: String) {
            var i = 0
            fun parse(): Double = expression().also { require(i == s.length && !it.isNaN() && !it.isInfinite()) }
            private fun eat(c: Char) = (s.getOrNull(i) == c).also { if (it) i++ }
            private fun expression(): Double {
                var v = term()
                while (true) v = if (eat('+')) v + term() else if (eat('-')) v - term() else return v
            }
            private fun term(): Double {
                var v = factor()
                while (true) v = if (eat('*')) v * factor() else if (eat('/')) v / factor() else return v
            }
            private fun token(): String {
                val start = i
                while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '.' || s[i] == '$')) i++
                return s.substring(start, i)
            }
            private fun factor(): Double {
                if (eat('-')) return -factor()
                if (eat('(')) return expression().also { require(eat(')')) }
                val word = token()
                if (eat('(')) return call(word)
                return position(word)?.let { value(it) } ?: word.toDouble()
            }
            private fun call(name: String): Double {
                val values = mutableListOf<Double>()
                do {
                    val start = i
                    val first = position(token())
                    if (first != null && eat(':')) {
                        val last = requireNotNull(position(token()))
                        cells.filter { (p, c) -> p.row in first.row..last.row && p.col in first.col..last.col && !c.text }
                            .keys.forEach { values.add(value(it)) }
                    } else {
                        i = start
                        if (first != null) {
                            val single = expression()
                            if (cells[first]?.text != true) values.add(single)
                        } else values.add(expression())
                    }
                } while (eat(',') || eat(';'))
                require(eat(')'))
                return when (name) {
                    "SUM" -> values.sum()
                    "AVERAGE" -> values.average()
                    "MIN" -> values.minOrNull() ?: 0.0
                    "MAX" -> values.maxOrNull() ?: 0.0
                    "COUNT" -> values.size.toDouble()
                    else -> error("Rumus belum didukung")
                }
            }
        }
    }

    private fun parse(zip: ZipFile, name: String, handle: (XmlPullParser) -> Unit) {
        val entry = zip.getEntry(name) ?: return
        zip.getInputStream(entry).use {
            val xml = Xml.newPullParser()
            xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            xml.setInput(it, null)
            while (xml.next() != XmlPullParser.END_DOCUMENT) handle(xml)
        }
    }

    fun load(file: File): Sheet = ZipFile(file).use { zip ->
        val strings = mutableListOf<String>()
        val buffer = StringBuilder()
        var collect = false
        var phonetic = false
        parse(zip, "xl/sharedStrings.xml") { x ->
            when (x.eventType) {
                XmlPullParser.START_TAG -> when (x.name) {
                    "si" -> buffer.clear()
                    "rPh" -> phonetic = true
                    "t" -> collect = !phonetic
                }
                XmlPullParser.TEXT -> if (collect) buffer.append(x.text)
                XmlPullParser.END_TAG -> when (x.name) {
                    "t" -> collect = false
                    "rPh" -> phonetic = false
                    "si" -> strings.add(buffer.toString())
                }
            }
            Unit
        }
        val formats = mutableListOf<Int>()
        var inFormats = false
        parse(zip, "xl/styles.xml") { x ->
            if (x.eventType == XmlPullParser.START_TAG) {
                if (x.name == "cellXfs") inFormats = true
                else if (inFormats && x.name == "xf") formats.add(when (x.getAttributeValue(null, "numFmtId")) {
                    "2" -> 1; "3", "4" -> 2; "9", "10" -> 3; else -> 0 })
            } else if (x.eventType == XmlPullParser.END_TAG && x.name == "cellXfs") inFormats = false
            Unit
        }
        val sheet = zip.getEntry("xl/worksheets/sheet1.xml")?.name
            ?: zip.entries().asSequence().first { it.name.startsWith("xl/worksheets/") && it.name.endsWith(".xml") }.name
        val cells = HashMap<Pos, Cell>()
        val widths = HashMap<Int, Int>()
        var pos: Pos? = null
        var type = ""
        var style = 0
        var tag = ""
        val value = StringBuilder()
        val formula = StringBuilder()
        parse(zip, sheet) { x ->
            when (x.eventType) {
                XmlPullParser.START_TAG -> {
                    tag = x.name
                    if (tag == "c") {
                        pos = position(x.getAttributeValue(null, "r") ?: error("Sel tanpa alamat"))
                        type = x.getAttributeValue(null, "t") ?: ""
                        style = formats.getOrElse(x.getAttributeValue(null, "s")?.toIntOrNull() ?: 0) { 0 }
                        value.clear()
                        formula.clear()
                    } else if (tag == "col") {
                        val from = x.getAttributeValue(null, "min").toInt() - 1
                        val to = x.getAttributeValue(null, "max").toInt() - 1
                        val width = x.getAttributeValue(null, "width")?.toDouble()?.toInt() ?: 12
                        for (c in from..minOf(to, 99)) widths[c] = width.coerceIn(5, 40)
                    }
                }
                XmlPullParser.TEXT -> if (tag == "v" || tag == "t") value.append(x.text) else if (tag == "f") formula.append(x.text)
                XmlPullParser.END_TAG -> {
                    tag = ""
                    val at = pos
                    if (x.name == "c" && at != null && (value.isNotEmpty() || formula.isNotEmpty())) {
                        require(at.row < 5000 && at.col < 100) { "Terlalu besar" }
                        val raw = value.toString()
                        cells[at] = if (formula.isNotEmpty()) Cell("=$formula", style, raw)
                            else if (type == "s") Cell(strings[raw.toInt()], style, text = true)
                            else if (type == "" || type == "n") Cell(raw, style)
                            else Cell(raw, style, text = true)
                    }
                }
            }
            Unit
        }
        Sheet(cells, widths)
    }

    private fun escape(s: String) = s.filter { it >= ' ' || it == '\n' || it == '\t' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun save(file: File, sheet: Sheet) {
        val rows = sheet.cells.entries.groupBy { it.key.row }.toSortedMap().entries.joinToString("") { (row, list) ->
            "<row r=\"${row + 1}\">" + list.sortedBy { it.key.col }.joinToString("") { (p, c) ->
                val open = "<c r=\"${p.name}\" s=\"${c.format}\""
                if (c.text) "$open t=\"inlineStr\"><is><t xml:space=\"preserve\">${escape(c.input)}</t></is></c>"
                else if (c.input.startsWith("=")) "$open><f>${escape(c.input.drop(1).replace(';', ','))}</f></c>"
                else "$open><v>${c.input}</v></c>"
            } + "</row>"
        }
        val cols = if (sheet.widths.isEmpty()) "" else sheet.widths.toSortedMap().entries.joinToString("", "<cols>", "</cols>") {
            "<col min=\"${it.key + 1}\" max=\"${it.key + 1}\" width=\"${it.value}\" customWidth=\"1\"/>"
        }
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        val ns = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006"
        val kind = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        val xfs = listOf(0, 2, 3, 9).joinToString("") { "<xf numFmtId=\"$it\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" }
        val parts = mapOf(
            "[Content_Types].xml" to "$head<Types xmlns=\"$pkg/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$kind.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$kind.worksheet+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"$kind.styles+xml\"/></Types>",
            "_rels/.rels" to "$head<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
            "xl/workbook.xml" to "$head<workbook $ns xmlns:r=\"$rel\"><sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "$head<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>",
            "xl/styles.xml" to "$head<styleSheet $ns><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills><borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"4\">$xfs</cellXfs></styleSheet>",
            "xl/worksheets/sheet1.xml" to "$head<worksheet $ns>$cols<sheetData>$rows</sheetData></worksheet>"
        )
        val temp = File(file.parentFile, ".lembar-sementara")
        try {
            ZipOutputStream(temp.outputStream()).use { zip ->
                parts.forEach { (name, content) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content.toByteArray())
                    zip.closeEntry()
                }
            }
            check(temp.renameTo(file))
        } finally {
            temp.delete()
        }
    }
}

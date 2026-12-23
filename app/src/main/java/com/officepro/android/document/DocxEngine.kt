package com.officepro.android.document

import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** align: left, center, right, both */
data class Para(val text: String = "", val bold: Boolean = false, val italic: Boolean = false,
    val underline: Boolean = false, val size: Int = 12, val align: String = "left")

object DocxEngine {
    fun load(file: File): List<Para> = ZipFile(file).use { zip ->
        val entry = zip.getEntry("word/document.xml") ?: error("Bukan DOCX")
        zip.getInputStream(entry).use { input ->
            val xml = Xml.newPullParser()
            xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            xml.setInput(input, null)
            val result = mutableListOf<Para>()
            var para = Para()
            val text = StringBuilder()
            var inRun = false
            var inText = false
            var bold = false
            var italic = false
            var underline = false
            var size = 12
            var styled = false
            var skip = 0
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                val tag = xml.name
                if (xml.eventType == XmlPullParser.START_TAG) {
                    if (tag == "w:txbxContent" || tag == "mc:Fallback") skip++
                    if (skip > 0) continue
                    val value = xml.getAttributeValue(null, "w:val")
                    val on = value != "0" && value != "false" && value != "none"
                    when (tag) {
                        "w:p" -> { para = Para(); text.clear(); styled = false }
                        "w:r" -> { inRun = true; bold = false; italic = false; underline = false; size = 12 }
                        "w:b" -> if (inRun) bold = on
                        "w:i" -> if (inRun) italic = on
                        "w:u" -> if (inRun) underline = on
                        "w:sz" -> if (inRun) size = (value?.toIntOrNull() ?: 24) / 2
                        "w:jc" -> para = para.copy(align = when (value) {
                            "center" -> "center"; "right", "end" -> "right"; "both" -> "both"; else -> "left" })
                        "w:t" -> {
                            inText = true
                            if (!styled) { para = para.copy(bold = bold, italic = italic, underline = underline, size = size); styled = true }
                        }
                        "w:tab" -> if (inRun) text.append('\t')
                        "w:br" -> if (inRun) text.append('\n')
                    }
                } else if (xml.eventType == XmlPullParser.TEXT) {
                    if (inText && skip == 0) text.append(xml.text)
                } else if (xml.eventType == XmlPullParser.END_TAG) {
                    if (tag == "w:txbxContent" || tag == "mc:Fallback") skip--
                    else if (skip == 0) when (tag) {
                        "w:t" -> inText = false
                        "w:r" -> inRun = false
                        "w:p" -> result.add(para.copy(text = text.toString()))
                    }
                }
            }
            result
        }
    }

    private fun escape(s: String) = s.filter { it >= ' ' || it == '\n' || it == '\t' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun save(file: File, paras: List<Para>) {
        val body = paras.joinToString("") { p ->
            val style = (if (p.bold) "<w:b/>" else "") + (if (p.italic) "<w:i/>" else "") +
                (if (p.underline) "<w:u w:val=\"single\"/>" else "") + "<w:sz w:val=\"${p.size * 2}\"/>"
            val content = escape(p.text)
                .replace("\n", "</w:t><w:br/><w:t xml:space=\"preserve\">")
                .replace("\t", "</w:t><w:tab/><w:t xml:space=\"preserve\">")
            "<w:p><w:pPr><w:jc w:val=\"${p.align}\"/></w:pPr><w:r><w:rPr>$style</w:rPr><w:t xml:space=\"preserve\">$content</w:t></w:r></w:p>"
        }
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        val parts = mapOf(
            "[Content_Types].xml" to "$head<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>",
            "_rels/.rels" to "$head<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>",
            "word/document.xml" to "$head<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>$body<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\"/></w:sectPr></w:body></w:document>"
        )
        write(file) { temp ->
            ZipOutputStream(temp.outputStream()).use { zip ->
                parts.forEach { (name, value) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(value.toByteArray())
                    zip.closeEntry()
                }
            }
        }
    }

    fun exportPdf(file: File, paras: List<Para>) {
        val pdf = PdfDocument()
        try {
            var number = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
            var y = 56
            paras.forEach { p ->
                val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                    textSize = p.size.toFloat()
                    isUnderlineText = p.underline
                    typeface = Typeface.create(Typeface.DEFAULT,
                        if (p.bold && p.italic) Typeface.BOLD_ITALIC else if (p.bold) Typeface.BOLD
                        else if (p.italic) Typeface.ITALIC else Typeface.NORMAL)
                }
                val layout = StaticLayout.Builder.obtain(p.text, 0, p.text.length, paint, 483)
                    .setAlignment(when (p.align) {
                        "center" -> Layout.Alignment.ALIGN_CENTER
                        "right" -> Layout.Alignment.ALIGN_OPPOSITE
                        else -> Layout.Alignment.ALIGN_NORMAL
                    })
                    .setJustificationMode(if (p.align == "both") Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE)
                    .build()
                for (i in 0 until layout.lineCount) {
                    val top = layout.getLineTop(i)
                    val height = layout.getLineBottom(i) - top
                    if (y + height > 786) {
                        pdf.finishPage(page)
                        page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
                        y = 56
                    }
                    page.canvas.save()
                    page.canvas.translate(56f, (y - top).toFloat())
                    page.canvas.clipRect(0, top, 483, top + height)
                    layout.draw(page.canvas)
                    page.canvas.restore()
                    y += height
                }
                y += 6
            }
            pdf.finishPage(page)
            write(file) { temp -> temp.outputStream().use { pdf.writeTo(it) } }
        } finally {
            pdf.close()
        }
    }

    private fun write(target: File, block: (File) -> Unit) {
        val temp = File(target.parentFile, ".dokumen-sementara")
        try {
            block(temp)
            check(temp.renameTo(target)) { "Gagal menyimpan" }
        } finally {
            temp.delete()
        }
    }
}

package com.officepro.android.document

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class Slide(val title: String = "", val body: String = "", val center: Boolean = false)

object PptxEngine {
    private fun parse(zip: ZipFile, name: String, handle: (XmlPullParser) -> Unit) {
        val entry = zip.getEntry(name) ?: error("Bagian PPTX hilang")
        zip.getInputStream(entry).use {
            val xml = Xml.newPullParser()
            xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            xml.setInput(it, null)
            while (xml.next() != XmlPullParser.END_DOCUMENT) handle(xml)
        }
    }

    fun load(file: File): List<Slide> = ZipFile(file).use { zip ->
        val targets = HashMap<String, String>()
        parse(zip, "ppt/_rels/presentation.xml.rels") { x ->
            if (x.eventType == XmlPullParser.START_TAG && x.name == "Relationship")
                targets[x.getAttributeValue(null, "Id")] = x.getAttributeValue(null, "Target")
            Unit
        }
        val order = mutableListOf<String>()
        parse(zip, "ppt/presentation.xml") { x ->
            if (x.eventType == XmlPullParser.START_TAG && x.name == "p:sldId") {
                val target = targets.getValue(x.getAttributeValue(null, "r:id"))
                order.add(if (target.startsWith("/")) target.drop(1) else "ppt/$target")
            }
            Unit
        }
        order.map { path ->
            val shapes = mutableListOf<Pair<Boolean, String>>()
            val text = StringBuilder()
            var title = false
            var center = false
            var collect = false
            parse(zip, path) { x ->
                if (x.eventType == XmlPullParser.START_TAG) {
                    when (x.name) {
                        "p:sp" -> { text.clear(); title = false }
                        "p:cNvPr" -> if (x.getAttributeValue(null, "name") == "Judul Tengah") center = true
                        "p:ph" -> {
                            val type = x.getAttributeValue(null, "type")
                            if (type == "title" || type == "ctrTitle") title = true
                            if (type == "ctrTitle") center = true
                        }
                        "a:t" -> collect = true
                        "a:br" -> text.append('\n')
                    }
                } else if (x.eventType == XmlPullParser.TEXT) {
                    if (collect) text.append(x.text)
                } else if (x.eventType == XmlPullParser.END_TAG) {
                    when (x.name) {
                        "a:t" -> collect = false
                        "a:p" -> text.append('\n')
                        "p:sp" -> if (text.isNotBlank()) shapes.add(title to text.toString().trim('\n'))
                    }
                }
                Unit
            }
            val heading = shapes.indexOfFirst { it.first }.let { if (it < 0) 0 else it }
            Slide(shapes.getOrNull(heading)?.second ?: "",
                shapes.filterIndexed { i, _ -> i != heading }.joinToString("\n") { it.second }, center)
        }
    }

    private fun escape(s: String) = s.filter { it >= ' ' || it == '\t' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private const val HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
    private const val NS = "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\""
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val GROUP = "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>"

    private fun rels(vararg items: Pair<String, String>) =
        "$HEAD<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            items.mapIndexed { i, (type, target) -> "<Relationship Id=\"rId${i + 1}\" Type=\"$REL/$type\" Target=\"$target\"/>" }.joinToString("") +
            "</Relationships>"

    private fun box(id: Int, name: String, y: Int, height: Int, size: Int, text: String, center: Boolean): String {
        val align = if (center) "ctr" else "l"
        val paragraphs = text.split("\n").joinToString("") {
            "<a:p><a:pPr algn=\"$align\"/><a:r><a:rPr lang=\"id-ID\" sz=\"$size\"/><a:t>${escape(it)}</a:t></a:r></a:p>"
        }
        return "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"$name\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x=\"838200\" y=\"$y\"/><a:ext cx=\"10515600\" cy=\"$height\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr><p:txBody><a:bodyPr wrap=\"square\"><a:normAutofit/></a:bodyPr><a:lstStyle/>$paragraphs</p:txBody></p:sp>"
    }

    private fun theme(): String {
        val colors = listOf("dk1" to "000000", "lt1" to "FFFFFF", "dk2" to "0B2545", "lt2" to "EEEEEE",
            "accent1" to "1F5AA6", "accent2" to "B6532B", "accent3" to "1D7A4A", "accent4" to "5B4B9A",
            "accent5" to "146C78", "accent6" to "AE2E3B", "hlink" to "0563C1", "folHlink" to "954F72")
            .joinToString("") { "<a:${it.first}><a:srgbClr val=\"${it.second}\"/></a:${it.first}>" }
        val font = "<a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/>"
        val fill = "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
        val line = "<a:ln w=\"9525\">$fill</a:ln>"
        val effect = "<a:effectStyle><a:effectLst/></a:effectStyle>"
        return "$HEAD<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"Office Pro\"><a:themeElements><a:clrScheme name=\"OfficePro\">$colors</a:clrScheme><a:fontScheme name=\"OfficePro\"><a:majorFont>$font</a:majorFont><a:minorFont>$font</a:minorFont></a:fontScheme><a:fmtScheme name=\"OfficePro\"><a:fillStyleLst>${fill.repeat(3)}</a:fillStyleLst><a:lnStyleLst>${line.repeat(3)}</a:lnStyleLst><a:effectStyleLst>${effect.repeat(3)}</a:effectStyleLst><a:bgFillStyleLst>${fill.repeat(3)}</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"
    }

    fun save(file: File, slides: List<Slide>) {
        val kind = "application/vnd.openxmlformats-officedocument"
        fun override(part: String, type: String) = "<Override PartName=\"/ppt/$part\" ContentType=\"$kind.$type+xml\"/>"
        val parts = LinkedHashMap<String, String>()
        parts["[Content_Types].xml"] = "$HEAD<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            override("presentation.xml", "presentationml.presentation.main") +
            override("slideMasters/slideMaster1.xml", "presentationml.slideMaster") +
            override("slideLayouts/slideLayout1.xml", "presentationml.slideLayout") +
            override("theme/theme1.xml", "theme") +
            slides.indices.joinToString("") { override("slides/slide${it + 1}.xml", "presentationml.slide") } + "</Types>"
        parts["_rels/.rels"] = rels("officeDocument" to "ppt/presentation.xml")
        val ids = slides.indices.joinToString("") { "<p:sldId id=\"${256 + it}\" r:id=\"rId${it + 3}\"/>" }
        parts["ppt/presentation.xml"] = "$HEAD<p:presentation $NS><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>$ids</p:sldIdLst><p:sldSz cx=\"12192000\" cy=\"6858000\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>"
        parts["ppt/_rels/presentation.xml.rels"] = rels("slideMaster" to "slideMasters/slideMaster1.xml", "theme" to "theme/theme1.xml",
            *slides.indices.map { "slide" to "slides/slide${it + 1}.xml" }.toTypedArray())
        parts["ppt/slideMasters/slideMaster1.xml"] = "$HEAD<p:sldMaster $NS><p:cSld><p:spTree>$GROUP</p:spTree></p:cSld><p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/><p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst></p:sldMaster>"
        parts["ppt/slideMasters/_rels/slideMaster1.xml.rels"] = rels("slideLayout" to "../slideLayouts/slideLayout1.xml", "theme" to "../theme/theme1.xml")
        parts["ppt/slideLayouts/slideLayout1.xml"] = "$HEAD<p:sldLayout $NS type=\"blank\"><p:cSld name=\"Kosong\"><p:spTree>$GROUP</p:spTree></p:cSld></p:sldLayout>"
        parts["ppt/slideLayouts/_rels/slideLayout1.xml.rels"] = rels("slideMaster" to "../slideMasters/slideMaster1.xml")
        parts["ppt/theme/theme1.xml"] = theme()
        slides.forEachIndexed { i, s ->
            val title = box(2, if (s.center) "Judul Tengah" else "Judul", if (s.center) 2000000 else 457200, 1200000, 4000, s.title, s.center)
            val body = box(3, "Isi", if (s.center) 3500000 else 1900000, if (s.center) 1800000 else 4400000, 2400, s.body, s.center)
            parts["ppt/slides/slide${i + 1}.xml"] = "$HEAD<p:sld $NS><p:cSld><p:spTree>$GROUP$title$body</p:spTree></p:cSld></p:sld>"
            parts["ppt/slides/_rels/slide${i + 1}.xml.rels"] = rels("slideLayout" to "../slideLayouts/slideLayout1.xml")
        }
        val temp = File(file.parentFile, ".slide-sementara")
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

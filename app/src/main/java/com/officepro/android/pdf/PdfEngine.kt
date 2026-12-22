package com.officepro.android.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.geometry.Offset
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

enum class Tool(val label: String, val width: Float) {
    PEN("Coret", 0.006f), HIGHLIGHT("Highlight", 0.035f), SIGN("Tanda tangan", 0.004f)
}

/** Titik disimpan 0..1 relatif terhadap halaman yang tampil. */
data class Stroke(val page: Int, val tool: Tool, val points: List<Offset>)

object PdfEngine {
    fun render(file: File, index: Int): Pair<Bitmap, Int> =
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            val count = pdf.pageCount
            pdf.openPage(index.coerceIn(0, count - 1)).use { page ->
                val width = 1600
                val height = (width.toFloat() * page.height / page.width).toInt().coerceIn(1, 4000)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap to count
            }
        }

    fun search(file: File, query: String): List<Int> = PDDocument.load(file).use { doc ->
        val stripper = PDFTextStripper()
        (1..doc.numberOfPages).filter {
            stripper.setStartPage(it)
            stripper.setEndPage(it)
            stripper.getText(doc).contains(query, ignoreCase = true)
        }.map { it - 1 }
    }

    private fun draw(doc: PDDocument, page: PDPage, stroke: Stroke) {
        val box = page.cropBox
        val rotation = ((page.rotation % 360) + 360) % 360
        fun map(p: Offset): Pair<Float, Float> {
            val (u, v) = when (rotation) {
                90 -> p.y to p.x
                180 -> (1 - p.x) to p.y
                270 -> (1 - p.y) to (1 - p.x)
                else -> p.x to (1 - p.y)
            }
            return (box.lowerLeftX + u * box.width) to (box.lowerLeftY + v * box.height)
        }
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { out ->
            when (stroke.tool) {
                Tool.PEN -> out.setStrokingColor(200, 30, 40)
                Tool.SIGN -> out.setStrokingColor(11, 37, 69)
                Tool.HIGHLIGHT -> {
                    val state = PDExtendedGraphicsState()
                    state.setStrokingAlphaConstant(0.4f)
                    out.setGraphicsStateParameters(state)
                    out.setStrokingColor(255, 220, 0)
                }
            }
            out.setLineWidth(stroke.tool.width * if (rotation % 180 == 0) box.width else box.height)
            out.setLineCapStyle(1)
            out.setLineJoinStyle(1)
            val (x, y) = map(stroke.points.first())
            out.moveTo(x, y)
            stroke.points.drop(1).forEach { val (a, b) = map(it); out.lineTo(a, b) }
            out.stroke()
        }
    }

    private fun target(source: File, label: String): File {
        var i = 1
        var file = File(source.parentFile, "${source.nameWithoutExtension} ($label).pdf")
        while (file.exists()) file = File(source.parentFile, "${source.nameWithoutExtension} ($label ${++i}).pdf")
        return file
    }

    private fun write(target: File, block: (File) -> Unit): File {
        val temp = File(target.parentFile, ".pdf-sementara")
        try {
            block(temp)
            check(temp.renameTo(target)) { "Gagal menyimpan" }
        } finally {
            temp.delete()
        }
        return target
    }

    /** Selalu membuat file baru, file sumber tidak diubah. */
    fun edit(source: File, strokes: List<Stroke>, label: String, change: (PDDocument) -> Unit = {}): File =
        write(target(source, label)) { temp ->
            PDDocument.load(source).use { doc ->
                strokes.forEach { draw(doc, doc.getPage(it.page), it) }
                change(doc)
                doc.save(temp)
            }
        }

    fun extract(source: File, strokes: List<Stroke>, from: Int, to: Int): File =
        write(target(source, "halaman $from-$to")) { temp ->
            PDDocument.load(source).use { doc ->
                require(from in 1..to && to <= doc.numberOfPages)
                strokes.forEach { draw(doc, doc.getPage(it.page), it) }
                PDDocument().use { result ->
                    for (i in from..to) result.importPage(doc.getPage(i - 1))
                    result.save(temp)
                }
            }
        }

    fun merge(first: File, second: File): File = write(target(first, "gabungan")) { temp ->
        val merger = PDFMergerUtility()
        merger.addSource(first)
        merger.addSource(second)
        merger.setDestinationFileName(temp.absolutePath)
        merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
    }
}

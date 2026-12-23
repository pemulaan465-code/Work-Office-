package com.officepro.android.converter

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Converter(private val context: Context) {
    private val dir = File(context.filesDir, "docs").apply { mkdirs() }
    private fun stamp() = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())

    private fun load(uri: Uri): Bitmap {
        fun stream() = context.contentResolver.openInputStream(uri) ?: error("Tidak terbaca")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        stream().use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2400) sample *= 2
        val raw = stream().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: error("Bukan gambar")
        val orientation = runCatching {
            stream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        }.getOrDefault(1)
        val degrees = when (orientation) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        val turned = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees) }, true)
        val flat = Bitmap.createBitmap(turned.width, turned.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(turned, 0f, 0f, null) }
        return flat
    }

    fun imagesToPdf(images: List<Uri>, progress: (Int) -> Unit): List<File> {
        val temp = File(dir, ".konversi")
        val target = File(dir, "Gambar ${stamp()}.pdf")
        try {
            PDDocument().use { doc ->
                images.forEachIndexed { i, uri ->
                    progress(i + 1)
                    val bitmap = load(uri)
                    val landscape = bitmap.width > bitmap.height
                    val a4 = PDRectangle.A4
                    val size = if (landscape) PDRectangle(a4.height, a4.width) else a4
                    val page = PDPage(size)
                    doc.addPage(page)
                    val image = JPEGFactory.createFromImage(doc, bitmap, 0.85f)
                    val scale = minOf(size.width / bitmap.width, size.height / bitmap.height)
                    val w = bitmap.width * scale
                    val h = bitmap.height * scale
                    PDPageContentStream(doc, page).use { it.drawImage(image, (size.width - w) / 2, (size.height - h) / 2, w, h) }
                    bitmap.recycle()
                }
                doc.save(temp)
            }
            check(temp.renameTo(target))
        } finally {
            temp.delete()
        }
        return listOf(target)
    }

    fun pdfToImages(uri: Uri, png: Boolean, progress: (Int) -> Unit): List<File> {
        val made = mutableListOf<File>()
        val name = "Halaman ${stamp()}"
        try {
            val source: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Tidak terbaca")
            source.use { fd ->
                PdfRenderer(fd).use { pdf ->
                    for (i in 0 until pdf.pageCount) {
                        progress(i + 1)
                        pdf.openPage(i).use { page ->
                            val height = (1600f * page.height / page.width).toInt().coerceIn(1, 4000)
                            val bitmap = Bitmap.createBitmap(1600, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            val file = File(dir, "$name hal ${i + 1}.${if (png) "png" else "jpg"}")
                            made.add(file)
                            file.outputStream().use {
                                check(bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it))
                            }
                            bitmap.recycle()
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            made.forEach { it.delete() }
            throw e
        }
        return made
    }
}

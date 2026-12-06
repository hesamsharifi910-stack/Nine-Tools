package com.nine.tools.feature.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.exifinterface.media.ExifInterface
import com.nine.tools.core.common.RamBudget
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SavedOutput
import com.nine.tools.core.storage.StorageCategory
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

data class PdfDocInfo(
    val pageCount: Int,
    val title: String,
    val author: String,
    val subject: String,
    val keywords: String,
    val creator: String,
    val isEncrypted: Boolean,
    val fileSizeBytes: Long
)

enum class PdfShapeKind { RECT, CIRCLE, LINE }

sealed class PdfAnnotationItem {
    abstract val pageIndex: Int

    data class TextAnnotation(
        override val pageIndex: Int,
        val normX: Float,
        val normY: Float,
        val text: String,
        val fontSizeSp: Float = 18f,
        val colorInt: Int = android.graphics.Color.BLACK
    ) : PdfAnnotationItem()

    data class HighlightBox(
        override val pageIndex: Int,
        val normLeft: Float,
        val normTop: Float,
        val normRight: Float,
        val normBottom: Float,
        val colorInt: Int = android.graphics.Color.YELLOW
    ) : PdfAnnotationItem()

    data class InkStroke(
        override val pageIndex: Int,
        val points: List<Pair<Float, Float>>,
        val strokeWidthNorm: Float = 0.004f,
        val colorInt: Int = android.graphics.Color.RED
    ) : PdfAnnotationItem()

    data class ShapeAnnotation(
        override val pageIndex: Int,
        val kind: PdfShapeKind,
        val normLeft: Float,
        val normTop: Float,
        val normRight: Float,
        val normBottom: Float,
        val colorInt: Int = android.graphics.Color.BLUE,
        val strokeWidthNorm: Float = 0.004f
    ) : PdfAnnotationItem()

    data class StickyNote(
        override val pageIndex: Int,
        val normX: Float,
        val normY: Float,
        val note: String
    ) : PdfAnnotationItem()

    data class ImageOverlay(
        override val pageIndex: Int,
        val pngOrJpegBytes: ByteArray,
        val normLeft: Float,
        val normTop: Float,
        val normRight: Float,
        val normBottom: Float,
        val label: String = "Image"
    ) : PdfAnnotationItem()
}

data class PdfEditSpec(
    val pageOrder: List<Int>,
    val extraRotations: Map<Int, Int> = emptyMap(),
    val annotations: List<PdfAnnotationItem> = emptyList(),
    val watermarkText: String = "",
    val addPageNumbers: Boolean = false
)

enum class PdfPageSizeOption(val labelEn: String, val labelFa: String, val rect: PDRectangle?) {
    A4("A4", "A4", PDRectangle.A4),
    LETTER("Letter", "Letter", PDRectangle.LETTER),
    FIT_IMAGE("Fit Image", "اندازه تصویر", null)
}

enum class PdfOrientation { PORTRAIT, LANDSCAPE }

class PdfEngine(
    private val context: Context,
    private val storage: NineToolsStorage
) {
    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    suspend fun inspectPdf(file: File, password: String? = null): PdfDocInfo = withContext(Dispatchers.IO) {
        PDDocument.load(file, password ?: "", ramCachePolicy()).use { doc ->
            val info = doc.documentInformation
            PdfDocInfo(
                pageCount = doc.numberOfPages,
                title = info?.title.orEmpty(),
                author = info?.author.orEmpty(),
                subject = info?.subject.orEmpty(),
                keywords = info?.keywords.orEmpty(),
                creator = info?.creator.orEmpty(),
                isEncrypted = doc.isEncrypted,
                fileSizeBytes = file.length()
            )
        }
    }

    suspend fun renderPageBitmap(file: File, pageIndex: Int, maxWidthPx: Int = 1200): Bitmap? =
        withContext(Dispatchers.IO) {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withContext null
                renderer.openPage(pageIndex).use { page ->
                    val scale = maxWidthPx.toFloat() / page.width.coerceAtLeast(1)
                    val targetW = (page.width * scale).toInt().coerceIn(64, 2400)
                    val targetH = (page.height * scale).toInt().coerceIn(64, 3400)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
        }

    private fun ramCachePolicy(): MemoryUsageSetting =
        MemoryUsageSetting.setupMixed(
            RamBudget.adaptiveHeapBudgetBytes(
                fraction = RamBudget.DEFAULT_HEAP_FRACTION,
                minBytes = 16L * 1024 * 1024,
                maxBytes = 128L * 1024 * 1024
            )
        )

    suspend fun applyEditsAndSave(
        sourceFile: File,
        baseName: String,
        spec: PdfEditSpec,
        onProgress: (Float) -> Unit = {}
    ): SavedOutput = withContext(Dispatchers.IO) {
        val outTemp = storage.createTempWorkFile("pdf_edit_", "pdf")
        try {
            PDDocument.load(sourceFile, ramCachePolicy()).use { srcDoc ->
                PDDocument(ramCachePolicy()).use { dstDoc ->
                    val total = spec.pageOrder.size.coerceAtLeast(1)
                    spec.pageOrder.forEachIndexed { newIdx, originalIdx ->
                        coroutineContext.ensureActive()
                        if (originalIdx !in 0 until srcDoc.numberOfPages) return@forEachIndexed
                        val imported = dstDoc.importPage(srcDoc.getPage(originalIdx))
                        val extraRot = spec.extraRotations[originalIdx] ?: 0
                        if (extraRot != 0) {
                            imported.rotation = (imported.rotation + extraRot) % 360
                        }

                        val box = imported.cropBox ?: imported.mediaBox ?: PDRectangle.A4
                        val pageW = box.width
                        val pageH = box.height

                        val pageAnns = spec.annotations.filter { it.pageIndex == originalIdx }
                        if (pageAnns.isNotEmpty() || spec.watermarkText.isNotBlank() || spec.addPageNumbers) {
                            PDPageContentStream(
                                dstDoc,
                                imported,
                                PDPageContentStream.AppendMode.APPEND,
                                true,
                                true
                            ).use { cs ->
                                if (spec.watermarkText.isNotBlank()) {
                                    val wmBmp = renderTextBitmap(
                                        text = spec.watermarkText,
                                        textSizePx = 72f,
                                        colorInt = android.graphics.Color.argb(65, 100, 116, 139),
                                        maxWidthPx = 900,
                                        rotateDeg = -32f
                                    )
                                    val pdImg = LosslessFactory.createFromImage(dstDoc, wmBmp)
                                    val wmW = pageW * 0.72f
                                    val wmH = wmW * (wmBmp.height.toFloat() / wmBmp.width.coerceAtLeast(1))
                                    cs.drawImage(pdImg, (pageW - wmW) / 2f, (pageH - wmH) / 2f, wmW, wmH)
                                    wmBmp.recycle()
                                }

                                pageAnns.forEach { ann ->
                                    drawAnnotationOnPdfPage(dstDoc, cs, box, ann)
                                }

                                if (spec.addPageNumbers) {
                                    cs.beginText()
                                    cs.setFont(PDType1Font.HELVETICA_BOLD, 10f)
                                    cs.setNonStrokingColor(60, 70, 90)
                                    val label = "${newIdx + 1} / $total"
                                    cs.newLineAtOffset(box.lowerLeftX + pageW / 2f - 14f, box.lowerLeftY + 18f)
                                    cs.showText(label)
                                    cs.endText()
                                }
                            }
                        }
                        onProgress((newIdx + 1).toFloat() / total)
                    }
                    dstDoc.save(outTemp)
                }
            }
            storage.saveFileToNineTools(
                sourceFile = outTemp,
                category = StorageCategory.PDF,
                subfolder = "edited",
                baseName = "${baseName}_edited",
                extension = "pdf",
                mimeType = "application/pdf"
            )
        } finally {
            outTemp.delete()
        }
    }

    private fun drawAnnotationOnPdfPage(
        doc: PDDocument,
        cs: PDPageContentStream,
        box: PDRectangle,
        ann: PdfAnnotationItem
    ) {
        val x0 = box.lowerLeftX
        val y0 = box.lowerLeftY
        val w = box.width
        val h = box.height

        when (ann) {
            is PdfAnnotationItem.HighlightBox -> {
                val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.38f }
                cs.saveGraphicsState()
                cs.setGraphicsStateParameters(gs)
                val r = android.graphics.Color.red(ann.colorInt)
                val g = android.graphics.Color.green(ann.colorInt)
                val b = android.graphics.Color.blue(ann.colorInt)
                cs.setNonStrokingColor(r, g, b)
                val left = x0 + min(ann.normLeft, ann.normRight) * w
                val right = x0 + max(ann.normLeft, ann.normRight) * w
                val topY = y0 + (1f - min(ann.normTop, ann.normBottom)) * h
                val bottomY = y0 + (1f - max(ann.normTop, ann.normBottom)) * h
                cs.addRect(left, bottomY, (right - left).coerceAtLeast(4f), (topY - bottomY).coerceAtLeast(4f))
                cs.fill()
                cs.restoreGraphicsState()
            }

            is PdfAnnotationItem.InkStroke -> {
                if (ann.points.size < 2) return
                cs.saveGraphicsState()
                val r = android.graphics.Color.red(ann.colorInt)
                val g = android.graphics.Color.green(ann.colorInt)
                val b = android.graphics.Color.blue(ann.colorInt)
                cs.setStrokingColor(r, g, b)
                cs.setLineWidth((ann.strokeWidthNorm * w).coerceIn(1f, 12f))
                cs.setLineCapStyle(1)
                cs.setLineJoinStyle(1)
                val first = ann.points.first()
                cs.moveTo(x0 + first.first * w, y0 + (1f - first.second) * h)
                for (i in 1 until ann.points.size) {
                    val p = ann.points[i]
                    cs.lineTo(x0 + p.first * w, y0 + (1f - p.second) * h)
                }
                cs.stroke()
                cs.restoreGraphicsState()
            }

            is PdfAnnotationItem.ShapeAnnotation -> {
                cs.saveGraphicsState()
                val r = android.graphics.Color.red(ann.colorInt)
                val g = android.graphics.Color.green(ann.colorInt)
                val b = android.graphics.Color.blue(ann.colorInt)
                cs.setStrokingColor(r, g, b)
                cs.setLineWidth((ann.strokeWidthNorm * w).coerceIn(1.2f, 10f))
                val lx = x0 + min(ann.normLeft, ann.normRight) * w
                val rx = x0 + max(ann.normLeft, ann.normRight) * w
                val ty = y0 + (1f - min(ann.normTop, ann.normBottom)) * h
                val by = y0 + (1f - max(ann.normTop, ann.normBottom)) * h
                when (ann.kind) {
                    PdfShapeKind.RECT -> {
                        cs.addRect(lx, by, (rx - lx).coerceAtLeast(4f), (ty - by).coerceAtLeast(4f))
                        cs.stroke()
                    }
                    PdfShapeKind.LINE -> {
                        cs.moveTo(x0 + ann.normLeft * w, y0 + (1f - ann.normTop) * h)
                        cs.lineTo(x0 + ann.normRight * w, y0 + (1f - ann.normBottom) * h)
                        cs.stroke()
                    }
                    PdfShapeKind.CIRCLE -> {
                        val cx = (lx + rx) / 2f
                        val cy = (by + ty) / 2f
                        val radX = ((rx - lx) / 2f).coerceAtLeast(4f)
                        val radY = ((ty - by) / 2f).coerceAtLeast(4f)
                        val k = 0.5522847f
                        cs.moveTo(cx + radX, cy)
                        cs.curveTo(cx + radX, cy + radY * k, cx + radX * k, cy + radY, cx, cy + radY)
                        cs.curveTo(cx - radX * k, cy + radY, cx - radX, cy + radY * k, cx - radX, cy)
                        cs.curveTo(cx - radX, cy - radY * k, cx - radX * k, cy - radY, cx, cy - radY)
                        cs.curveTo(cx + radX * k, cy - radY, cx + radX, cy - radY * k, cx + radX, cy)
                        cs.stroke()
                    }
                }
                cs.restoreGraphicsState()
            }

            is PdfAnnotationItem.TextAnnotation -> {
                val bmp = renderTextBitmap(
                    text = ann.text,
                    textSizePx = ann.fontSizeSp * 2.2f,
                    colorInt = ann.colorInt,
                    maxWidthPx = 800
                )
                val pdImg = LosslessFactory.createFromImage(doc, bmp)
                val drawW = (bmp.width / 2.2f).coerceAtMost(w * 0.85f)
                val drawH = drawW * (bmp.height.toFloat() / bmp.width.coerceAtLeast(1))
                val px = (x0 + ann.normX * w).coerceIn(x0, x0 + w - drawW)
                val py = (y0 + (1f - ann.normY) * h - drawH).coerceIn(y0, y0 + h - drawH)
                cs.drawImage(pdImg, px, py, drawW, drawH)
                bmp.recycle()
            }

            is PdfAnnotationItem.StickyNote -> {
                val bmp = renderStickyNoteBitmap(ann.note)
                val pdImg = LosslessFactory.createFromImage(doc, bmp)
                val drawW = (w * 0.34f).coerceIn(90f, 180f)
                val drawH = drawW * (bmp.height.toFloat() / bmp.width.coerceAtLeast(1))
                val px = (x0 + ann.normX * w).coerceIn(x0, x0 + w - drawW)
                val py = (y0 + (1f - ann.normY) * h - drawH).coerceIn(y0, y0 + h - drawH)
                cs.drawImage(pdImg, px, py, drawW, drawH)
                bmp.recycle()
            }

            is PdfAnnotationItem.ImageOverlay -> {
                val bmp = BitmapFactory.decodeByteArray(ann.pngOrJpegBytes, 0, ann.pngOrJpegBytes.size)
                    ?: return
                val pdImg = LosslessFactory.createFromImage(doc, bmp)
                val left = x0 + min(ann.normLeft, ann.normRight) * w
                val right = x0 + max(ann.normLeft, ann.normRight) * w
                val topY = y0 + (1f - min(ann.normTop, ann.normBottom)) * h
                val bottomY = y0 + (1f - max(ann.normTop, ann.normBottom)) * h
                cs.drawImage(pdImg, left, bottomY, (right - left).coerceAtLeast(16f), (topY - bottomY).coerceAtLeast(16f))
                bmp.recycle()
            }
        }
    }

    private fun renderTextBitmap(
        text: String,
        textSizePx: Float,
        colorInt: Int,
        maxWidthPx: Int,
        rotateDeg: Float = 0f
    ): Bitmap {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            textSize = textSizePx
            typeface = Typeface.DEFAULT_BOLD
        }
        val contentWidth = maxWidthPx.coerceAtLeast(120)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(true)
            .build()
        var actualMaxLineW = 0f
        for (i in 0 until layout.lineCount) {
            actualMaxLineW = max(actualMaxLineW, layout.getLineWidth(i))
        }
        val w = (actualMaxLineW + 24f).toInt().coerceIn(32, contentWidth + 24)
        val h = (layout.height + 16).coerceAtLeast(32)
        val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(base)
        c.translate(12f, 8f)
        layout.draw(c)
        if (rotateDeg == 0f) return base
        val m = Matrix().apply { postRotate(rotateDeg) }
        val rotated = Bitmap.createBitmap(base, 0, 0, base.width, base.height, m, true)
        base.recycle()
        return rotated
    }

    private fun renderStickyNoteBitmap(noteText: String): Bitmap {
        val w = 360
        val pad = 20
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(30, 41, 59)
            textSize = 24f
        }
        val layout = StaticLayout.Builder.obtain(noteText, 0, noteText.length, paint, w - pad * 2).build()
        val h = (layout.height + pad * 2 + 24).coerceIn(140, 420)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(254, 240, 138)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(202, 138, 4)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        c.drawRoundRect(RectF(2f, 2f, w - 2f, h - 2f), 20f, 20f, bgPaint)
        c.drawRoundRect(RectF(2f, 2f, w - 2f, h - 2f), 20f, 20f, borderPaint)
        c.translate(pad.toFloat(), pad.toFloat())
        layout.draw(c)
        return bmp
    }

    private sealed interface DocxPageContent {
        data class TextLines(val lines: List<String>) : DocxPageContent
        data class PageImage(val jpegBytes: ByteArray, val widthPx: Int, val heightPx: Int) : DocxPageContent
    }

    suspend fun exportPdfToDocx(
        sourceFile: File,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): SavedOutput = withContext(Dispatchers.IO) {
        val pages = mutableListOf<DocxPageContent>()

        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = runCatching { ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull()
            renderer = pfd?.let { runCatching { PdfRenderer(it) }.getOrNull() }

            PDDocument.load(sourceFile, ramCachePolicy()).use { doc ->
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                val total = doc.numberOfPages.coerceAtLeast(1)

                for (p in 1..total) {
                    coroutineContext.ensureActive()
                    val rawText = runCatching {
                        stripper.startPage = p
                        stripper.endPage = p
                        stripper.getText(doc)
                    }.getOrNull().orEmpty()

                    val cleanedLines = rawText
                        .replace("\r\n", "\n")
                        .replace('\r', '\n')
                        .lines()
                        .map { line -> sanitizeXmlText(line).trimEnd() }
                        .dropWhile { it.isBlank() }
                        .dropLastWhile { it.isBlank() }

                    val hasMeaningfulText = cleanedLines.any { line ->
                        line.any { !it.isWhitespace() }
                    }

                    if (hasMeaningfulText) {
                        pages.add(DocxPageContent.TextLines(cleanedLines))
                    } else if (renderer != null && (p - 1) < renderer.pageCount) {
                        val imgContent = renderPdfPageToJpeg(renderer, p - 1)
                        if (imgContent != null) {
                            pages.add(imgContent)
                        }
                    }
                    onProgress((p.toFloat() / total) * 0.85f)
                }
            }
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }

        if (pages.isEmpty()) {
            throw IllegalStateException("PDF contains no exportable text or pages")
        }

        val docxTemp = storage.createTempWorkFile("pdf2word_", "docx")
        try {
            writeCompliantDocx(docxTemp, pages)
            onProgress(0.95f)
            storage.saveFileToNineTools(
                sourceFile = docxTemp,
                category = StorageCategory.PDF,
                subfolder = "word",
                baseName = baseName,
                extension = "docx",
                mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            )
        } finally {
            docxTemp.delete()
        }
    }

    private fun renderPdfPageToJpeg(renderer: PdfRenderer, pageIndex: Int): DocxPageContent.PageImage? {
        return runCatching {
            renderer.openPage(pageIndex).use { page ->
                val maxEdge = 1650f
                val srcW = page.width.coerceAtLeast(1)
                val srcH = page.height.coerceAtLeast(1)
                val scale = min(maxEdge / max(srcW, srcH), 2.2f).coerceAtLeast(1f)
                val bmpW = (srcW * scale).toInt().coerceIn(100, 1800)
                val bmpH = (srcH * scale).toInt().coerceIn(100, 2400)
                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                try {
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val bytes = ByteArrayOutputStream().use { bos ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 88, bos)
                        bos.toByteArray()
                    }
                    DocxPageContent.PageImage(bytes, bmpW, bmpH)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }.getOrNull()
    }

    private fun writeCompliantDocx(target: File, pages: List<DocxPageContent>) {
        val imageEntries = mutableListOf<Triple<String, String, ByteArray>>() // rId, mediaPath, bytes
        var nextImgNum = 1

        val bodyXml = buildString {
            pages.forEachIndexed { pageIdx, pageContent ->
                if (pageIdx > 0) {
                    append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                }
                when (pageContent) {
                    is DocxPageContent.TextLines -> {
                        val lines = pageContent.lines
                        var i = 0
                        while (i < lines.size) {
                            val line = lines[i]
                            val isTableLike = line.contains("|") && line.count { it == '|' } >= 2
                            if (isTableLike) {
                                val rawRows = mutableListOf<List<String>>()
                                while (i < lines.size && lines[i].contains("|")) {
                                    val cells = lines[i].trim().trim('|').split('|').map { it.trim() }
                                    rawRows.add(cells)
                                    i++
                                }
                                val colCount = rawRows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                                val totalTableDxa = 9360 // 6.5 inches usable width in twips
                                val colWidthDxa = (totalTableDxa / colCount).coerceAtLeast(400)

                                append("<w:tbl>")
                                append("<w:tblPr>")
                                append("<w:tblW w:w=\"$totalTableDxa\" w:type=\"dxa\"/>")
                                append("<w:tblBorders>")
                                append("<w:top w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"94A3B8\"/>")
                                append("<w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"94A3B8\"/>")
                                append("<w:left w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"94A3B8\"/>")
                                append("<w:right w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"94A3B8\"/>")
                                append("<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"CBD5E1\"/>")
                                append("<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"CBD5E1\"/>")
                                append("</w:tblBorders>")
                                append("</w:tblPr>")
                                append("<w:tblGrid>")
                                repeat(colCount) { append("<w:gridCol w:w=\"$colWidthDxa\"/>") }
                                append("</w:tblGrid>")

                                rawRows.forEach { rowCells ->
                                    append("<w:tr>")
                                    for (cIdx in 0 until colCount) {
                                        val cell = rowCells.getOrNull(cIdx).orEmpty()
                                        val hasRtl = cell.any { it in '\u0600'..'\u06FF' }
                                        append("<w:tc><w:tcPr><w:tcW w:w=\"$colWidthDxa\" w:type=\"dxa\"/></w:tcPr>")
                                        append("<w:p>")
                                        if (hasRtl) append("<w:pPr><w:bidi/></w:pPr>")
                                        append("<w:r><w:t xml:space=\"preserve\">${escapeXml(cell)}</w:t></w:r></w:p></w:tc>")
                                    }
                                    append("</w:tr>")
                                }
                                append("</w:tbl>")
                            } else {
                                if (line.isBlank()) {
                                    append("<w:p/>")
                                } else {
                                    val hasRtl = line.any { it in '\u0600'..'\u06FF' }
                                    append("<w:p>")
                                    if (hasRtl) append("<w:pPr><w:bidi/></w:pPr>")
                                    append("<w:r><w:t xml:space=\"preserve\">${escapeXml(line)}</w:t></w:r></w:p>")
                                }
                                i++
                            }
                        }
                    }

                    is DocxPageContent.PageImage -> {
                        val imgIndex = nextImgNum++
                        val relId = "rImg$imgIndex"
                        val mediaFileName = "page_$imgIndex.jpg"
                        imageEntries.add(Triple(relId, "word/media/$mediaFileName", pageContent.jpegBytes))

                        // Fit cleanly within US Letter/A4 printable area (6.3 in wide x 9.0 in tall in EMUs)
                        val maxW = 5760000L
                        val maxH = 8230000L
                        val ratio = pageContent.heightPx.toDouble() / pageContent.widthPx.coerceAtLeast(1).toDouble()
                        var cx = maxW
                        var cy = (cx * ratio).toLong().coerceAtLeast(100000L)
                        if (cy > maxH) {
                            cy = maxH
                            cx = (cy / ratio).toLong().coerceAtLeast(100000L)
                        }

                        append("<w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr><w:r><w:drawing>")
                        append("<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
                        append("<wp:extent cx=\"$cx\" cy=\"$cy\"/>")
                        append("<wp:docPr id=\"$imgIndex\" name=\"Page $imgIndex\"/>")
                        append("<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
                        append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                        append("<pic:pic>")
                        append("<pic:nvPicPr><pic:cNvPr id=\"$imgIndex\" name=\"$mediaFileName\"/><pic:cNvPicPr/></pic:nvPicPr>")
                        append("<pic:blipFill><a:blip r:embed=\"$relId\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                        append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm>")
                        append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>")
                        append("</pic:pic></a:graphicData></a:graphic>")
                        append("</wp:inline></w:drawing></w:r></w:p>")
                    }
                }
            }
        }

        val contentTypes = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
            append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
            append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
            if (imageEntries.isNotEmpty()) {
                append("<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>")
            }
            append("<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>")
            append("<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>")
            append("</Types>")
        }

        val rootRels = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            append("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>")
            append("</Relationships>")
        }

        val docRels = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            append("<Relationship Id=\"rStyles1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
            imageEntries.forEach { (relId, mediaPath, _) ->
                val relTarget = mediaPath.removePrefix("word/")
                append("<Relationship Id=\"$relId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"$relTarget\"/>")
            }
            append("</Relationships>")
        }

        val stylesXml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">")
            append("<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\">")
            append("<w:name w:val=\"Normal\"/>")
            append("<w:rPr><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/></w:rPr>")
            append("</w:style>")
            append("</w:styles>")
        }

        val docXml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<w:document ")
            append("xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" ")
            append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" ")
            append("xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" ")
            append("xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" ")
            append("xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
            append("<w:body>")
            append(bodyXml)
            append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\"/></w:sectPr>")
            append("</w:body></w:document>")
        }

        ZipOutputStream(BufferedOutputStream(FileOutputStream(target), 256 * 1024)).use { zos ->
            zos.setLevel(1)
            fun putText(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            putText("[Content_Types].xml", contentTypes)
            putText("_rels/.rels", rootRels)
            putText("word/_rels/document.xml.rels", docRels)
            putText("word/styles.xml", stylesXml)
            putText("word/document.xml", docXml)
            imageEntries.forEach { (_, mediaPath, bytes) ->
                zos.putNextEntry(ZipEntry(mediaPath))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    private fun sanitizeXmlText(input: String): String {
        val sb = StringBuilder(input.length)
        var idx = 0
        while (idx < input.length) {
            val ch = input[idx]
            if (Character.isHighSurrogate(ch)) {
                if (idx + 1 < input.length && Character.isLowSurrogate(input[idx + 1])) {
                    sb.append(ch)
                    sb.append(input[idx + 1])
                    idx += 2
                    continue
                }
                idx++
                continue
            }
            if (Character.isLowSurrogate(ch)) {
                idx++
                continue
            }
            val code = ch.code
            if (code == 0x09 || code == 0x0A || code == 0x0D || code in 0x20..0xD7FF || code in 0xE000..0xFFFD) {
                sb.append(ch)
            } else if (code == 0x0B || code == 0x0C) {
                sb.append(' ')
            }
            idx++
        }
        return sb.toString()
    }

    private fun escapeXml(input: String): String {
        val clean = sanitizeXmlText(input)
        val sb = StringBuilder(clean.length)
        for (ch in clean) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    suspend fun imagesToPdf(
        imageUris: List<Uri>,
        pageSize: PdfPageSizeOption,
        orientation: PdfOrientation,
        marginDp: Float,
        fitFill: Boolean,
        jpegQuality: Int,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): SavedOutput = withContext(Dispatchers.IO) {
        val tempOut = storage.createTempWorkFile("img2pdf_", "pdf")
        try {
            PDDocument(ramCachePolicy()).use { doc ->
                val total = imageUris.size.coerceAtLeast(1)
                imageUris.forEachIndexed { idx, uri ->
                    coroutineContext.ensureActive()
                    val bmp = decodeOrientedBitmap(uri, 2400) ?: return@forEachIndexed
                    val jpgBytes = ByteArrayOutputStream(RamBudget.DEFAULT_IO_BUFFER_BYTES).use { bos ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(30, 100), bos)
                        bos.toByteArray()
                    }
                    val imgW = bmp.width.toFloat()
                    val imgH = bmp.height.toFloat()
                    bmp.recycle()

                    val pdRect = when {
                        pageSize.rect == null -> PDRectangle(imgW, imgH)
                        orientation == PdfOrientation.LANDSCAPE ->
                            PDRectangle(pageSize.rect.height, pageSize.rect.width)
                        else -> pageSize.rect
                    }
                    val page = PDPage(pdRect)
                    doc.addPage(page)

                    val pdImage = JPEGFactory.createFromByteArray(doc, jpgBytes)
                    val marginPt = marginDp * 1.0f
                    val availW = (pdRect.width - marginPt * 2f).coerceAtLeast(20f)
                    val availH = (pdRect.height - marginPt * 2f).coerceAtLeast(20f)
                    val scale = if (fitFill) {
                        max(availW / imgW, availH / imgH)
                    } else {
                        min(availW / imgW, availH / imgH)
                    }
                    val drawW = imgW * scale
                    val drawH = imgH * scale
                    val dx = (pdRect.width - drawW) / 2f
                    val dy = (pdRect.height - drawH) / 2f

                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImage, dx, dy, drawW, drawH)
                    }
                    onProgress((idx + 1).toFloat() / total)
                }
                doc.save(tempOut)
            }
            storage.saveFileToNineTools(
                sourceFile = tempOut,
                category = StorageCategory.PDF,
                subfolder = "images_to_pdf",
                baseName = baseName,
                extension = "pdf",
                mimeType = "application/pdf"
            )
        } finally {
            tempOut.delete()
        }
    }

    suspend fun mergePdfs(
        pdfFiles: List<File>,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): SavedOutput = withContext(Dispatchers.IO) {
        val tempOut = storage.createTempWorkFile("pdf_merge_", "pdf")
        try {
            val merger = PDFMergerUtility()
            merger.destinationFileName = tempOut.absolutePath
            pdfFiles.forEachIndexed { i, f ->
                coroutineContext.ensureActive()
                merger.addSource(f)
                onProgress((i + 1).toFloat() / (pdfFiles.size + 1))
            }
            merger.mergeDocuments(ramCachePolicy())
            onProgress(1f)
            storage.saveFileToNineTools(
                sourceFile = tempOut,
                category = StorageCategory.PDF,
                subfolder = "merged",
                baseName = baseName,
                extension = "pdf",
                mimeType = "application/pdf"
            )
        } finally {
            tempOut.delete()
        }
    }

    suspend fun splitPdf(
        sourceFile: File,
        pageIndicesZeroBased: List<Int>,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): SavedOutput = withContext(Dispatchers.IO) {
        val tempOut = storage.createTempWorkFile("pdf_split_", "pdf")
        try {
            PDDocument.load(sourceFile, ramCachePolicy()).use { src ->
                PDDocument(ramCachePolicy()).use { dst ->
                    val total = pageIndicesZeroBased.size.coerceAtLeast(1)
                    pageIndicesZeroBased.forEachIndexed { idx, pIdx ->
                        coroutineContext.ensureActive()
                        if (pIdx in 0 until src.numberOfPages) {
                            dst.importPage(src.getPage(pIdx))
                        }
                        onProgress((idx + 1).toFloat() / total)
                    }
                    dst.save(tempOut)
                }
            }
            storage.saveFileToNineTools(
                sourceFile = tempOut,
                category = StorageCategory.PDF,
                subfolder = "split",
                baseName = baseName,
                extension = "pdf",
                mimeType = "application/pdf"
            )
        } finally {
            tempOut.delete()
        }
    }

    suspend fun compressPdf(
        sourceFile: File,
        qualityPercent: Int,
        rasterizeAllPages: Boolean,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): SavedOutput = withContext(Dispatchers.IO) {
        val tempOut = storage.createTempWorkFile("pdf_comp_", "pdf")
        try {
            if (rasterizeAllPages) {
                PDDocument.load(sourceFile, ramCachePolicy()).use { src ->
                    PDDocument(ramCachePolicy()).use { dst ->
                        val count = src.numberOfPages.coerceAtLeast(1)
                        val targetWidth = when {
                            qualityPercent >= 80 -> 1600
                            qualityPercent >= 55 -> 1200
                            else -> 900
                        }
                        for (i in 0 until count) {
                            coroutineContext.ensureActive()
                            val mediaBox = src.getPage(i).mediaBox ?: PDRectangle.A4
                            val bmp = renderPageBitmap(sourceFile, i, targetWidth)
                            val page = PDPage(mediaBox)
                            dst.addPage(page)
                            if (bmp != null) {
                                val jpg = ByteArrayOutputStream(RamBudget.DEFAULT_IO_BUFFER_BYTES).use {
                                    bmp.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(25, 95), it)
                                    it.toByteArray()
                                }
                                bmp.recycle()
                                val pdImg = JPEGFactory.createFromByteArray(dst, jpg)
                                PDPageContentStream(dst, page).use { cs ->
                                    cs.drawImage(pdImg, 0f, 0f, mediaBox.width, mediaBox.height)
                                }
                            }
                            onProgress((i + 1).toFloat() / count)
                        }
                        dst.save(tempOut)
                    }
                }
            } else {
                PDDocument.load(sourceFile, ramCachePolicy()).use { doc ->
                    val count = doc.numberOfPages.coerceAtLeast(1)
                    for (i in 0 until count) {
                        coroutineContext.ensureActive()
                        val res = doc.getPage(i).resources ?: continue
                        for (name in res.xObjectNames) {
                            val obj = runCatching { res.getXObject(name) }.getOrNull()
                            if (obj is PDImageXObject) {
                                val bmp = runCatching { obj.image }.getOrNull() ?: continue
                                val maxSide = if (qualityPercent >= 75) 1600 else 1080
                                val scaled = scaleBitmapIfNeeded(bmp, maxSide)
                                val jpgBytes = ByteArrayOutputStream(RamBudget.DEFAULT_IO_BUFFER_BYTES).use {
                                    scaled.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(30, 92), it)
                                    it.toByteArray()
                                }
                                if (scaled !== bmp) scaled.recycle()
                                bmp.recycle()
                                val replacement = JPEGFactory.createFromByteArray(doc, jpgBytes)
                                res.put(name, replacement)
                            }
                        }
                        onProgress((i + 1).toFloat() / count)
                    }
                    doc.save(tempOut)
                }
            }
            storage.saveFileToNineTools(
                sourceFile = tempOut,
                category = StorageCategory.PDF,
                subfolder = "compressed",
                baseName = "${baseName}_compressed",
                extension = "pdf",
                mimeType = "application/pdf"
            )
        } finally {
            tempOut.delete()
        }
    }

    suspend fun lockPdfWithPassword(
        sourceFile: File,
        userPassword: String,
        ownerPassword: String,
        baseName: String
    ): SavedOutput = withContext(Dispatchers.IO) {
        val tempOut = storage.createTempWorkFile("pdf_lock_", "pdf")
        try {
            PDDocument.load(sourceFile, ramCachePolicy()).use { doc ->
                val ap = AccessPermission()
                val spp = StandardProtectionPolicy(ownerPassword.ifBlank { userPassword }, userPassword, ap).apply {
                    encryptionKeyLength = 128
                    permissions = ap
                }
                doc.protect(spp)
                doc.save(tempOut)
            }
            storage.saveFileToNineTools(
                sourceFile = tempOut,
                category = StorageCategory.PDF,
                subfolder = "edited",
                baseName = "${baseName}_locked",
                extension = "pdf",
                mimeType = "application/pdf"
            )
        } finally {
            tempOut.delete()
        }
    }

    suspend fun unlockPdfWithPassword(
        sourceFile: File,
        password: String,
        baseName: String
    ): SavedOutput = withContext(Dispatchers.IO) {
        val tempOut = storage.createTempWorkFile("pdf_unlock_", "pdf")
        try {
            PDDocument.load(sourceFile, password, ramCachePolicy()).use { doc ->
                doc.isAllSecurityToBeRemoved = true
                doc.save(tempOut)
            }
            storage.saveFileToNineTools(
                sourceFile = tempOut,
                category = StorageCategory.PDF,
                subfolder = "edited",
                baseName = "${baseName}_unlocked",
                extension = "pdf",
                mimeType = "application/pdf"
            )
        } finally {
            tempOut.delete()
        }
    }

    suspend fun updatePdfMetadata(
        sourceFile: File,
        title: String,
        author: String,
        subject: String,
        keywords: String,
        creator: String,
        baseName: String
    ): SavedOutput = withContext(Dispatchers.IO) {
        val tempOut = storage.createTempWorkFile("pdf_meta_", "pdf")
        try {
            PDDocument.load(sourceFile, ramCachePolicy()).use { doc ->
                val info = doc.documentInformation ?: PDDocumentInformation()
                info.title = title
                info.author = author
                info.subject = subject
                info.keywords = keywords
                info.creator = creator
                doc.documentInformation = info
                doc.save(tempOut)
            }
            storage.saveFileToNineTools(
                sourceFile = tempOut,
                category = StorageCategory.PDF,
                subfolder = "edited",
                baseName = "${baseName}_meta",
                extension = "pdf",
                mimeType = "application/pdf"
            )
        } finally {
            tempOut.delete()
        }
    }

    suspend fun extractEmbeddedImages(
        sourceFile: File,
        asPng: Boolean,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): List<SavedOutput> = withContext(Dispatchers.IO) {
        val outputs = mutableListOf<SavedOutput>()
        val ext = if (asPng) "png" else "jpg"
        val mime = if (asPng) "image/png" else "image/jpeg"
        val format = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        PDDocument.load(sourceFile, ramCachePolicy()).use { doc ->
            val pages = doc.numberOfPages.coerceAtLeast(1)
            var imgIndex = 1
            for (i in 0 until pages) {
                coroutineContext.ensureActive()
                val res = doc.getPage(i).resources ?: continue
                for (name in res.xObjectNames) {
                    val xObj = runCatching { res.getXObject(name) }.getOrNull()
                    if (xObj is PDImageXObject) {
                        val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                        val bytes = ByteArrayOutputStream(RamBudget.DEFAULT_IO_BUFFER_BYTES).use {
                            bmp.compress(format, 92, it)
                            it.toByteArray()
                        }
                        bmp.recycle()
                        outputs.add(
                            storage.saveBytesToNineTools(
                                bytes = bytes,
                                category = StorageCategory.PDF,
                                subfolder = "images_extracted",
                                baseName = "${baseName}_img_${imgIndex++}",
                                extension = ext,
                                mimeType = mime
                            )
                        )
                    }
                }
                onProgress((i + 1).toFloat() / pages)
            }
        }
        outputs
    }

    suspend fun renderPdfPagesToImages(
        sourceFile: File,
        asPng: Boolean,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): List<SavedOutput> = withContext(Dispatchers.IO) {
        val outputs = mutableListOf<SavedOutput>()
        val ext = if (asPng) "png" else "jpg"
        val mime = if (asPng) "image/png" else "image/jpeg"
        val format = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG

        ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val total = renderer.pageCount.coerceAtLeast(1)
                for (i in 0 until total) {
                    coroutineContext.ensureActive()
                    renderer.openPage(i).use { page ->
                        val scale = 1600f / page.width.coerceAtLeast(1)
                        val w = (page.width * scale).toInt().coerceIn(100, 2400)
                        val h = (page.height * scale).toInt().coerceIn(100, 3400)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val bytes = ByteArrayOutputStream().use {
                            bmp.compress(format, 92, it)
                            it.toByteArray()
                        }
                        bmp.recycle()
                        outputs.add(
                            storage.saveBytesToNineTools(
                                bytes = bytes,
                                category = StorageCategory.PDF,
                                subfolder = "images_extracted",
                                baseName = "${baseName}_page_${i + 1}",
                                extension = ext,
                                mimeType = mime
                            )
                        )
                    }
                    onProgress((i + 1).toFloat() / total)
                }
            }
        }
        outputs
    }

    private fun decodeOrientedBitmap(uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        storage.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxDim * 2 || boundsOpts.outHeight / sampleSize > maxDim * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val raw = storage.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null

        val orientation = storage.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        }
        val rotated = if (!matrix.isIdentity) {
            val res = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            raw.recycle()
            res
        } else raw
        val finalBmp = scaleBitmapIfNeeded(rotated, maxDim)
        if (finalBmp !== rotated) rotated.recycle()
        return finalBmp
    }

    private fun scaleBitmapIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val m = max(src.width, src.height)
        if (m <= maxDim) return src
        val ratio = maxDim.toFloat() / m
        return Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).toInt().coerceAtLeast(1),
            (src.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}

package com.nine.tools.feature.images

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.exifinterface.media.ExifInterface
import com.nine.tools.core.common.RamBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

enum class ImageOutputFormat(val ext: String, val mime: String, val label: String) {
    JPEG("jpg", "image/jpeg", "JPG / JPEG"),
    PNG("png", "image/png", "PNG"),
    WEBP("webp", "image/webp", "WEBP")
}

enum class FilterPreset(val labelFa: String, val labelEn: String) {
    NONE("اصلی", "Original"),
    BW("سیاه‌وسفید", "B&W"),
    VINTAGE("وینتیج", "Vintage"),
    RETRO("رترو", "Retro"),
    CINEMATIC("سینمایی", "Cinematic"),
    WARM("گرم", "Warm"),
    COOL("سرد", "Cool"),
    HDR("HDR", "HDR Style"),
    FADE("محو", "Fade"),
    SEPIA("سپیا", "Sepia"),
    GRAYSCALE("خاکستری", "Grayscale")
}

data class FilterAdjustments(
    val preset: FilterPreset = FilterPreset.NONE,
    val presetIntensity: Float = 1f,
    val brightness: Float = 0f,     // -100..100
    val contrast: Float = 0f,       // -100..100
    val saturation: Float = 0f,     // -100..100
    val exposure: Float = 0f,       // -100..100
    val temperature: Float = 0f,    // -100..100
    val tint: Float = 0f,           // -100..100
    val highlights: Float = 0f,     // -100..100
    val shadows: Float = 0f,        // -100..100
    val sharpness: Float = 0f,      // 0..100
    val blur: Float = 0f,           // 0..25
    val vignette: Float = 0f,       // 0..100
    val grain: Float = 0f           // 0..100
)

enum class CollageShape(val labelFa: String, val labelEn: String) {
    RECT("مستطیل", "Rectangle"),
    ROUNDED("گوشه گرد", "Rounded"),
    CIRCLE("دایره‌ای", "Circle"),
    DIAMOND("لوزی", "Diamond"),
    HEXAGON("شش‌ضلعی", "Hexagon")
}

enum class CollageLayoutMode(val labelFa: String, val labelEn: String) {
    GRID_2_H("۲ افقی", "2 Horizontal"),
    GRID_2_V("۲ عمودی", "2 Vertical"),
    GRID_3_MIX("۳ نامتقارن", "3 Asymmetric"),
    GRID_4("شبکه ۴", "4 Grid"),
    GRID_6("شبکه ۶", "6 Grid"),
    GRID_8("شبکه ۸", "8 Grid"),
    FREE_DIAGONAL("آزاد پلکانی", "Free Cascade")
}

data class CollageSlotConfig(
    val uri: Uri,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f
)

data class TextOverlayLayer(
    val id: Long,
    val text: String,
    val fontIndex: Int = 0, // 0=Sans, 1=Serif, 2=Mono
    val customFontPath: String? = null,
    val colorInt: Int = Color.WHITE,
    val gradientColorInt: Int? = null,
    val sizeSp: Float = 32f,
    val bold: Boolean = true,
    val italic: Boolean = false,
    val letterSpacing: Float = 0f,
    val lineSpacingMult: Float = 1.15f,
    val xRatio: Float = 0.5f,
    val yRatio: Float = 0.5f,
    val rotationDeg: Float = 0f,
    val alpha: Float = 1f,
    val hasShadow: Boolean = true,
    val strokeWidth: Float = 0f,
    val strokeColorInt: Int = Color.BLACK,
    val bgColorInt: Int? = null
)

data class ExifMetadataInfo(
    val width: Int,
    val height: Int,
    val dateTime: String,
    val make: String,
    val model: String,
    val exposureTime: String,
    val fNumber: String,
    val iso: String,
    val focalLength: String,
    val gpsLatLon: String,
    val artist: String,
    val copyright: String,
    val description: String,
    val userComment: String,
    val orientation: Int
)

class ImageProcessingEngine(private val context: Context) {

    suspend fun decodeSampledBitmap(uri: Uri, maxEdge: Int = 2048): Bitmap = withContext(Dispatchers.IO) {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val w = boundsOpts.outWidth
        val h = boundsOpts.outHeight
        if (w <= 0 || h <= 0) {
            throw IllegalArgumentException("Invalid or unreadable image file")
        }
        var sampleSize = 1
        while (w / sampleSize > maxEdge || h / sampleSize > maxEdge) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: throw IllegalStateException("Failed to decode bitmap")

        // Apply EXIF orientation automatically
        val orientation = readExifOrientation(uri)
        applyExifRotation(raw, orientation)
    }

    fun readImageBounds(uri: Uri): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
        return opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
    }

    suspend fun encodeBitmapToBytes(
        bitmap: Bitmap,
        format: ImageOutputFormat,
        quality: Int = 92,
        jpegBackgroundColor: Int = Color.WHITE
    ): ByteArray = withContext(Dispatchers.Default) {
        val targetBitmap = if (format == ImageOutputFormat.JPEG && bitmap.hasAlpha()) {
            val flattened = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(flattened)
            canvas.drawColor(jpegBackgroundColor)
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            flattened
        } else {
            bitmap
        }

        val compressFmt = when (format) {
            ImageOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
            ImageOutputFormat.PNG -> Bitmap.CompressFormat.PNG
            ImageOutputFormat.WEBP -> if (quality >= 100) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
        }

        val baos = ByteArrayOutputStream(256 * 1024)
        targetBitmap.compress(compressFmt, quality.coerceIn(1, 100), baos)
        if (targetBitmap !== bitmap) targetBitmap.recycle()
        baos.toByteArray()
    }

    suspend fun cropAndRotate(
        source: Bitmap,
        normLeft: Float,
        normTop: Float,
        normRight: Float,
        normBottom: Float,
        rotationDegrees: Float
    ): Bitmap = withContext(Dispatchers.Default) {
        val rotated = if (rotationDegrees % 360f != 0f) {
            val m = Matrix().apply { postRotate(rotationDegrees) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
        } else {
            source
        }
        val x = (normLeft.coerceIn(0f, 0.95f) * rotated.width).roundToInt()
        val y = (normTop.coerceIn(0f, 0.95f) * rotated.height).roundToInt()
        val r = (normRight.coerceIn(normLeft + 0.05f, 1f) * rotated.width).roundToInt()
        val b = (normBottom.coerceIn(normTop + 0.05f, 1f) * rotated.height).roundToInt()
        val cropW = (r - x).coerceIn(1, rotated.width - x)
        val cropH = (b - y).coerceIn(1, rotated.height - y)
        val out = Bitmap.createBitmap(rotated, x, y, cropW, cropH)
        if (rotated !== source) rotated.recycle()
        out
    }

    suspend fun resizeStretch(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = targetWidth.coerceIn(16, 8192)
        val h = targetHeight.coerceIn(16, 8192)
        Bitmap.createScaledBitmap(source, w, h, true)
    }

    suspend fun renderCollage(
        slots: List<CollageSlotConfig>,
        layoutMode: CollageLayoutMode,
        shape: CollageShape,
        canvasWidth: Int,
        canvasHeight: Int,
        spacingPx: Float,
        borderPx: Float,
        borderColor: Int,
        backgroundColor: Int,
        cornerRadiusPx: Float,
        overlayText: String
    ): Bitmap = withContext(Dispatchers.IO) {
        val output = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(backgroundColor)

        val rects = computeCollageRects(layoutMode, slots.size, canvasWidth.toFloat(), canvasHeight.toFloat(), spacingPx)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = borderPx
            color = borderColor
        }

        rects.forEachIndexed { idx, rect ->
            if (idx >= slots.size) return@forEachIndexed
            val slot = slots[idx]
            val bmp = decodeSampledBitmap(slot.uri, maxEdge = 1280)
            val path = buildShapePath(rect, shape, cornerRadiusPx)

            canvas.save()
            canvas.clipPath(path)

            // Center-crop fill into rect + user zoom & pan
            val scaleBase = max(rect.width() / bmp.width, rect.height() / bmp.height)
            val scale = scaleBase * slot.zoom.coerceIn(0.6f, 4f)
            val drawW = bmp.width * scale
            val drawH = bmp.height * scale
            val left = rect.centerX() - drawW / 2f + slot.panX * rect.width() * 0.4f
            val top = rect.centerY() - drawH / 2f + slot.panY * rect.height() * 0.4f
            val dest = RectF(left, top, left + drawW, top + drawH)
            canvas.drawBitmap(bmp, null, dest, paint)
            canvas.restore()

            if (borderPx > 0.5f) {
                canvas.drawPath(path, borderPaint)
            }
            bmp.recycle()
        }

        if (overlayText.isNotBlank()) {
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = canvasWidth * 0.055f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setShadowLayer(8f, 0f, 3f, Color.argb(180, 0, 0, 0))
            }
            val layout = StaticLayout.Builder.obtain(
                overlayText, 0, overlayText.length, textPaint, (canvasWidth * 0.85f).toInt()
            ).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            canvas.save()
            canvas.translate(canvasWidth * 0.075f, canvasHeight - layout.height - spacingPx - 28f)
            layout.draw(canvas)
            canvas.restore()
        }

        output
    }

    private fun computeCollageRects(
        mode: CollageLayoutMode,
        count: Int,
        w: Float,
        h: Float,
        gap: Float
    ): List<RectF> {
        val list = mutableListOf<RectF>()
        when (mode) {
            CollageLayoutMode.GRID_2_H -> {
                val cw = (w - gap * 3) / 2f
                list.add(RectF(gap, gap, gap + cw, h - gap))
                list.add(RectF(gap * 2 + cw, gap, w - gap, h - gap))
            }
            CollageLayoutMode.GRID_2_V -> {
                val ch = (h - gap * 3) / 2f
                list.add(RectF(gap, gap, w - gap, gap + ch))
                list.add(RectF(gap, gap * 2 + ch, w - gap, h - gap))
            }
            CollageLayoutMode.GRID_3_MIX -> {
                val leftW = (w - gap * 3) * 0.56f
                val rightW = w - gap * 3 - leftW
                val halfH = (h - gap * 3) / 2f
                list.add(RectF(gap, gap, gap + leftW, h - gap))
                list.add(RectF(gap * 2 + leftW, gap, gap * 2 + leftW + rightW, gap + halfH))
                list.add(RectF(gap * 2 + leftW, gap * 2 + halfH, gap * 2 + leftW + rightW, h - gap))
            }
            CollageLayoutMode.GRID_4 -> {
                val cw = (w - gap * 3) / 2f
                val ch = (h - gap * 3) / 2f
                for (r in 0..1) for (c in 0..1) {
                    val l = gap + c * (cw + gap)
                    val t = gap + r * (ch + gap)
                    list.add(RectF(l, t, l + cw, t + ch))
                }
            }
            CollageLayoutMode.GRID_6 -> {
                val cw = (w - gap * 3) / 2f
                val ch = (h - gap * 4) / 3f
                for (r in 0..2) for (c in 0..1) {
                    val l = gap + c * (cw + gap)
                    val t = gap + r * (ch + gap)
                    list.add(RectF(l, t, l + cw, t + ch))
                }
            }
            CollageLayoutMode.GRID_8 -> {
                val cw = (w - gap * 3) / 2f
                val ch = (h - gap * 5) / 4f
                for (r in 0..3) for (c in 0..1) {
                    val l = gap + c * (cw + gap)
                    val t = gap + r * (ch + gap)
                    list.add(RectF(l, t, l + cw, t + ch))
                }
            }
            CollageLayoutMode.FREE_DIAGONAL -> {
                val n = count.coerceIn(1, 9)
                val cardW = w * 0.56f
                val cardH = h * 0.44f
                for (i in 0 until n) {
                    val frac = if (n <= 1) 0.5f else i.toFloat() / (n - 1)
                    val l = gap + frac * (w - cardW - gap * 2)
                    val t = gap + frac * (h - cardH - gap * 2)
                    list.add(RectF(l, t, l + cardW, t + cardH))
                }
            }
        }
        return list
    }

    private fun buildShapePath(rect: RectF, shape: CollageShape, cornerPx: Float): Path {
        val path = Path()
        when (shape) {
            CollageShape.RECT -> path.addRect(rect, Path.Direction.CW)
            CollageShape.ROUNDED -> path.addRoundRect(rect, cornerPx, cornerPx, Path.Direction.CW)
            CollageShape.CIRCLE -> {
                val radius = min(rect.width(), rect.height()) / 2f
                path.addCircle(rect.centerX(), rect.centerY(), radius, Path.Direction.CW)
            }
            CollageShape.DIAMOND -> {
                path.moveTo(rect.centerX(), rect.top)
                path.lineTo(rect.right, rect.centerY())
                path.lineTo(rect.centerX(), rect.bottom)
                path.lineTo(rect.left, rect.centerY())
                path.close()
            }
            CollageShape.HEXAGON -> {
                val cx = rect.centerX()
                val cy = rect.centerY()
                val rx = rect.width() / 2f
                val ry = rect.height() / 2f
                for (i in 0 until 6) {
                    val angle = PI / 3.0 * i - PI / 6.0
                    val px = cx + (rx * cos(angle)).toFloat()
                    val py = cy + (ry * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
        }
        return path
    }

    suspend fun applyFilters(source: Bitmap, adj: FilterAdjustments): Bitmap = withContext(Dispatchers.Default) {
        val safeSource = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
        var working = Bitmap.createBitmap(safeSource.width.coerceAtLeast(1), safeSource.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(working)
        val matrix = buildFilterColorMatrix(adj)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(safeSource, 0f, 0f, paint)
        if (safeSource !== source && !safeSource.isRecycled) {
            safeSource.recycle()
        }

        // Highlights & Shadows tone curve pass when adjusted
        if (adj.highlights != 0f || adj.shadows != 0f || adj.preset == FilterPreset.HDR || adj.preset == FilterPreset.FADE) {
            applyToneAdjustmentsInPlace(working, adj)
        }

        // Fast box blur (ensure result is distinct and mutable ARGB_8888)
        if (adj.blur > 0.5f) {
            val blurred = fastBoxBlur(working, adj.blur.roundToInt().coerceIn(1, 18))
            if (blurred !== working && !working.isRecycled) {
                working.recycle()
            }
            working = ensureMutableArgb8888(blurred)
        }

        // Unsharp mask sharpening (row-buffer convolution into working bitmap)
        if (adj.sharpness > 1f) {
            val sharpened = applySharpen(working, adj.sharpness / 100f)
            if (sharpened !== working && !working.isRecycled) {
                working.recycle()
            }
            working = ensureMutableArgb8888(sharpened)
        }

        // Vignette overlay
        if (adj.vignette > 0.5f) {
            working = ensureMutableArgb8888(working)
            val vCanvas = Canvas(working)
            val rad = max(working.width, working.height) * 0.75f
            val strength = (adj.vignette / 100f * 210f).roundToInt().coerceIn(0, 220)
            val grad = RadialGradient(
                working.width / 2f, working.height / 2f, rad,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(strength, 0, 0, 0)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            val vPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad }
            vCanvas.drawRect(0f, 0f, working.width.toFloat(), working.height.toFloat(), vPaint)
        }

        // Film grain
        if (adj.grain > 1f) {
            working = ensureMutableArgb8888(working)
            applyFilmGrainInPlace(working, (adj.grain / 100f * 36f).roundToInt().coerceAtLeast(1))
        }

        working
    }

    private fun ensureMutableArgb8888(bmp: Bitmap): Bitmap {
        if (bmp.isMutable && bmp.config == Bitmap.Config.ARGB_8888) return bmp
        val copy = bmp.copy(Bitmap.Config.ARGB_8888, true)
        if (copy !== bmp && !bmp.isRecycled) {
            bmp.recycle()
        }
        return copy
    }

    private fun buildFilterColorMatrix(adj: FilterAdjustments): ColorMatrix {
        val cm = ColorMatrix()
        val intensity = adj.presetIntensity.coerceIn(0f, 1f)

        val presetMatrix = ColorMatrix().apply {
            when (adj.preset) {
                FilterPreset.NONE -> Unit
                FilterPreset.BW -> {
                    setSaturation(0f)
                    postConcat(contrastMatrix(1.25f))
                }
                FilterPreset.GRAYSCALE -> setSaturation(0f)
                FilterPreset.SEPIA -> {
                    set(floatArrayOf(
                        0.393f, 0.769f, 0.189f, 0f, 0f,
                        0.349f, 0.686f, 0.168f, 0f, 0f,
                        0.272f, 0.534f, 0.131f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    ))
                }
                FilterPreset.VINTAGE -> {
                    setSaturation(0.65f)
                    postConcat(ColorMatrix(floatArrayOf(
                        1.08f, 0f, 0f, 0f, 12f,
                        0f, 0.98f, 0f, 0f, 6f,
                        0f, 0f, 0.82f, 0f, -6f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                }
                FilterPreset.RETRO -> {
                    setSaturation(0.85f)
                    postConcat(ColorMatrix(floatArrayOf(
                        1.14f, 0.04f, 0f, 0f, -8f,
                        0f, 1.05f, 0.04f, 0f, 4f,
                        0f, 0f, 0.88f, 0f, 14f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                }
                FilterPreset.CINEMATIC -> {
                    setSaturation(0.9f)
                    postConcat(contrastMatrix(1.18f))
                    postConcat(ColorMatrix(floatArrayOf(
                        0.96f, 0f, 0.05f, 0f, 0f,
                        0f, 1.02f, 0.02f, 0f, 0f,
                        0.05f, 0.04f, 1.08f, 0f, -4f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                }
                FilterPreset.WARM -> {
                    postConcat(ColorMatrix(floatArrayOf(
                        1.12f, 0f, 0f, 0f, 10f,
                        0f, 1.02f, 0f, 0f, 4f,
                        0f, 0f, 0.86f, 0f, -8f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                }
                FilterPreset.COOL -> {
                    postConcat(ColorMatrix(floatArrayOf(
                        0.88f, 0f, 0f, 0f, -6f,
                        0f, 1.0f, 0f, 0f, 2f,
                        0f, 0f, 1.16f, 0f, 12f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                }
                FilterPreset.HDR -> {
                    setSaturation(1.32f)
                    postConcat(contrastMatrix(1.24f))
                }
                FilterPreset.FADE -> {
                    setSaturation(0.78f)
                    postConcat(contrastMatrix(0.86f))
                    postConcat(ColorMatrix(floatArrayOf(
                        1f, 0f, 0f, 0f, 18f,
                        0f, 1f, 0f, 0f, 18f,
                        0f, 0f, 1f, 0f, 22f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                }
            }
        }
        val blendedPreset = lerpColorMatrix(ColorMatrix(), presetMatrix, intensity)
        cm.postConcat(blendedPreset)

        // Manual Brightness + Exposure
        val brightShift = adj.brightness * 1.4f + adj.exposure * 1.1f
        if (brightShift != 0f) {
            cm.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, brightShift,
                0f, 1f, 0f, 0f, brightShift,
                0f, 0f, 1f, 0f, brightShift,
                0f, 0f, 0f, 1f, 0f
            )))
        }
        // Contrast
        if (adj.contrast != 0f) {
            val scale = (1f + adj.contrast / 100f).coerceIn(0.2f, 2.2f)
            cm.postConcat(contrastMatrix(scale))
        }
        // Saturation
        if (adj.saturation != 0f) {
            val sat = (1f + adj.saturation / 100f).coerceIn(0f, 2.5f)
            cm.postConcat(ColorMatrix().apply { setSaturation(sat) })
        }
        // Temperature (warm/cool) + Tint (green/magenta)
        if (adj.temperature != 0f || adj.tint != 0f) {
            val tShift = adj.temperature * 0.55f
            val gShift = -adj.tint * 0.45f
            cm.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, tShift,
                0f, 1f, 0f, 0f, gShift,
                0f, 0f, 1f, 0f, -tShift,
                0f, 0f, 0f, 1f, 0f
            )))
        }
        return cm
    }

    private fun contrastMatrix(scale: Float): ColorMatrix {
        val translate = (-0.5f * scale + 0.5f) * 255f
        return ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        ))
    }

    private fun lerpColorMatrix(a: ColorMatrix, b: ColorMatrix, t: Float): ColorMatrix {
        val aa = a.array
        val bb = b.array
        val out = FloatArray(20)
        for (i in 0 until 20) {
            out[i] = aa[i] + (bb[i] - aa[i]) * t
        }
        return ColorMatrix(out)
    }

    private suspend fun applyToneAdjustmentsInPlace(bitmap: Bitmap, adj: FilterAdjustments) = coroutineScope {
        val w = bitmap.width
        val h = bitmap.height
        val totalPixels = w.toLong() * h.toLong()
        val shadowAdj = adj.shadows / 100f * 55f
        val highAdj = adj.highlights / 100f * 55f + (if (adj.preset == FilterPreset.HDR) -15f else 0f)
        if (totalPixels > 0L && RamBudget.fitsInRamBudget(totalPixels * 4L, maxBytes = 128L * 1024 * 1024)) {
            val pixels = IntArray(totalPixels.toInt())
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 6).coerceAtMost(h.coerceAtLeast(1))
            val rowsPerWorker = (h + workers - 1) / workers
            (0 until workers).map { workerIdx ->
                val startY = workerIdx * rowsPerWorker
                val endY = minOf(h, startY + rowsPerWorker)
                async(Dispatchers.Default) {
                    val startIdx = startY * w
                    val endIdx = endY * w
                    for (idx in startIdx until endIdx) {
                        val c = pixels[idx]
                        val a = c ushr 24
                        var r = (c ushr 16) and 0xFF
                        var g = (c ushr 8) and 0xFF
                        var b = c and 0xFF
                        val lum = (0.299f * r + 0.587f * g + 0.114f * b) * (1f / 255f)
                        val inv = 1f - lum
                        val delta = shadowAdj * inv * inv + highAdj * lum * lum
                        r = (r + delta).roundToInt().coerceIn(0, 255)
                        g = (g + delta).roundToInt().coerceIn(0, 255)
                        b = (b + delta).roundToInt().coerceIn(0, 255)
                        pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }.awaitAll()
            bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
            return@coroutineScope
        }
        val row = IntArray(w)
        for (y in 0 until h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val c = row[x]
                val a = c ushr 24
                var r = (c ushr 16) and 0xFF
                var g = (c ushr 8) and 0xFF
                var b = c and 0xFF
                val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val delta = shadowAdj * (1f - lum) * (1f - lum) + highAdj * lum * lum
                r = (r + delta).roundToInt().coerceIn(0, 255)
                g = (g + delta).roundToInt().coerceIn(0, 255)
                b = (b + delta).roundToInt().coerceIn(0, 255)
                row[x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            bitmap.setPixels(row, 0, w, 0, y, w, 1)
        }
    }

    private suspend fun applyFilmGrainInPlace(bitmap: Bitmap, amount: Int) = coroutineScope {
        if (amount <= 0) return@coroutineScope
        val w = bitmap.width
        val h = bitmap.height
        val totalPixels = w.toLong() * h.toLong()
        if (totalPixels > 0L && RamBudget.fitsInRamBudget(totalPixels * 4L, maxBytes = 128L * 1024 * 1024)) {
            val pixels = IntArray(totalPixels.toInt())
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 6).coerceAtMost(h.coerceAtLeast(1))
            val rowsPerWorker = (h + workers - 1) / workers
            (0 until workers).map { workerIdx ->
                val startY = workerIdx * rowsPerWorker
                val endY = minOf(h, startY + rowsPerWorker)
                async(Dispatchers.Default) {
                    val rng = Random(42L + workerIdx * 997L)
                    val startIdx = startY * w
                    val endIdx = endY * w
                    for (idx in startIdx until endIdx) {
                        val c = pixels[idx]
                        val a = c ushr 24
                        val noise = rng.nextInt(-amount, amount + 1)
                        val r = (((c ushr 16) and 0xFF) + noise).coerceIn(0, 255)
                        val g = (((c ushr 8) and 0xFF) + noise).coerceIn(0, 255)
                        val b = ((c and 0xFF) + noise).coerceIn(0, 255)
                        pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }.awaitAll()
            bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
            return@coroutineScope
        }
        val row = IntArray(w)
        val rng = Random(42)
        for (y in 0 until h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val c = row[x]
                val a = c ushr 24
                val noise = rng.nextInt(-amount, amount + 1)
                val r = (((c ushr 16) and 0xFF) + noise).coerceIn(0, 255)
                val g = (((c ushr 8) and 0xFF) + noise).coerceIn(0, 255)
                val b = ((c and 0xFF) + noise).coerceIn(0, 255)
                row[x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            bitmap.setPixels(row, 0, w, 0, y, w, 1)
        }
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        val scale = (1f / (1f + radius * 0.25f)).coerceIn(0.15f, 0.92f)
        val smallW = (src.width * scale).roundToInt().coerceAtLeast(1)
        val smallH = (src.height * scale).roundToInt().coerceAtLeast(1)
        if (smallW >= src.width && smallH >= src.height) {
            return src.copy(Bitmap.Config.ARGB_8888, true)
        }
        val down = Bitmap.createScaledBitmap(src, smallW, smallH, true)
        val up = Bitmap.createScaledBitmap(down, src.width, src.height, true)
        if (down !== src && down !== up && !down.isRecycled) {
            down.recycle()
        }
        return if (up === src) up.copy(Bitmap.Config.ARGB_8888, true) else up
    }

    private suspend fun applySharpen(src: Bitmap, strength: Float): Bitmap = coroutineScope {
        val w = src.width
        val h = src.height
        if (w < 3 || h < 3) return@coroutineScope src
        val k = strength.coerceIn(0f, 1.5f)
        val totalPixels = w.toLong() * h.toLong()
        if (totalPixels > 0L && RamBudget.fitsInRamBudget(totalPixels * 8L, maxBytes = 128L * 1024 * 1024)) {
            val size = totalPixels.toInt()
            val srcPixels = IntArray(size)
            val dstPixels = IntArray(size)
            src.getPixels(srcPixels, 0, w, 0, 0, w, h)
            System.arraycopy(srcPixels, 0, dstPixels, 0, w)
            System.arraycopy(srcPixels, (h - 1) * w, dstPixels, (h - 1) * w, w)
            val interiorRows = (h - 2).coerceAtLeast(1)
            val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 6).coerceAtMost(interiorRows)
            val rowsPerWorker = (interiorRows + workers - 1) / workers
            (0 until workers).map { workerIdx ->
                val startY = 1 + workerIdx * rowsPerWorker
                val endY = minOf(h - 1, startY + rowsPerWorker)
                async(Dispatchers.Default) {
                    for (y in startY until endY) {
                        val rowOff = y * w
                        dstPixels[rowOff] = srcPixels[rowOff]
                        dstPixels[rowOff + w - 1] = srcPixels[rowOff + w - 1]
                        for (x in 1 until w - 1) {
                            val idx = rowOff + x
                            val c = srcPixels[idx]
                            val up = srcPixels[idx - w]
                            val dn = srcPixels[idx + w]
                            val lt = srcPixels[idx - 1]
                            val rt = srcPixels[idx + 1]
                            val a = c ushr 24
                            val r = sharpenChannel((c ushr 16) and 0xFF, (up ushr 16) and 0xFF, (dn ushr 16) and 0xFF, (lt ushr 16) and 0xFF, (rt ushr 16) and 0xFF, k)
                            val g = sharpenChannel((c ushr 8) and 0xFF, (up ushr 8) and 0xFF, (dn ushr 8) and 0xFF, (lt ushr 8) and 0xFF, (rt ushr 8) and 0xFF, k)
                            val b = sharpenChannel(c and 0xFF, up and 0xFF, dn and 0xFF, lt and 0xFF, rt and 0xFF, k)
                            dstPixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }
                }
            }.awaitAll()
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(dstPixels, 0, w, 0, 0, w, h)
            return@coroutineScope out
        }

        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        var prev = IntArray(w)
        var curr = IntArray(w)
        var next = IntArray(w)
        val outRow = IntArray(w)

        src.getPixels(prev, 0, w, 0, 0, w, 1)
        src.getPixels(curr, 0, w, 0, 1, w, 1)

        for (y in 1 until h - 1) {
            src.getPixels(next, 0, w, 0, y + 1, w, 1)
            outRow[0] = curr[0]
            outRow[w - 1] = curr[w - 1]
            for (x in 1 until w - 1) {
                val c = curr[x]
                val up = prev[x]
                val dn = next[x]
                val lt = curr[x - 1]
                val rt = curr[x + 1]
                val a = c ushr 24
                val r = sharpenChannel((c ushr 16) and 0xFF, (up ushr 16) and 0xFF, (dn ushr 16) and 0xFF, (lt ushr 16) and 0xFF, (rt ushr 16) and 0xFF, k)
                val g = sharpenChannel((c ushr 8) and 0xFF, (up ushr 8) and 0xFF, (dn ushr 8) and 0xFF, (lt ushr 8) and 0xFF, (rt ushr 8) and 0xFF, k)
                val b = sharpenChannel(c and 0xFF, up and 0xFF, dn and 0xFF, lt and 0xFF, rt and 0xFF, k)
                outRow[x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            out.setPixels(outRow, 0, w, 0, y, w, 1)
            val tmp = prev
            prev = curr
            curr = next
            next = tmp
        }
        out
    }

    private fun sharpenChannel(c: Int, u: Int, d: Int, l: Int, r: Int, k: Float): Int {
        val avg = (u + d + l + r) * 0.25f
        return (c + (c - avg) * k).roundToInt().coerceIn(0, 255)
    }

    suspend fun renderTextLayers(source: Bitmap, layers: List<TextOverlayLayer>): Bitmap = withContext(Dispatchers.Default) {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val scaleFactor = max(out.width, out.height) / 1080f

        for (layer in layers) {
            if (layer.text.isBlank()) continue
            val style = when {
                layer.bold && layer.italic -> Typeface.BOLD_ITALIC
                layer.bold -> Typeface.BOLD
                layer.italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            val baseFamily = layer.customFontPath
                ?.takeIf { it.isNotBlank() && File(it).exists() }
                ?.let { path -> runCatching { Typeface.createFromFile(path) }.getOrNull() }
                ?: when (layer.fontIndex) {
                    1 -> Typeface.SERIF
                    2 -> Typeface.MONOSPACE
                    else -> Typeface.SANS_SERIF
                }
            val tf = Typeface.create(baseFamily, style)
            val textSizePx = (layer.sizeSp * 2.2f * scaleFactor).coerceAtLeast(16f)

            val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf
                textSize = textSizePx
                letterSpacing = layer.letterSpacing
                alpha = (layer.alpha * 255).roundToInt().coerceIn(0, 255)
                color = layer.colorInt
                if (layer.hasShadow) {
                    setShadowLayer(8f * scaleFactor, 3f * scaleFactor, 3f * scaleFactor, Color.argb(190, 0, 0, 0))
                }
            }

            val maxTextW = (out.width * 0.85f).roundToInt().coerceAtLeast(120)
            val layout = StaticLayout.Builder.obtain(layer.text, 0, layer.text.length, fillPaint, maxTextW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, layer.lineSpacingMult)
                .build()

            val cx = out.width * layer.xRatio
            val cy = out.height * layer.yRatio
            val contentW = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) } ?: maxTextW.toFloat()

            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(layer.rotationDeg)
            canvas.translate(-maxTextW / 2f, -layout.height / 2f)

            if (layer.bgColorInt != null) {
                val padX = 24f * scaleFactor
                val padY = 14f * scaleFactor
                val left = (maxTextW - contentW) / 2f - padX
                val right = (maxTextW + contentW) / 2f + padX
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = layer.bgColorInt
                    alpha = (Color.alpha(layer.bgColorInt) * layer.alpha).roundToInt().coerceIn(0, 255)
                }
                canvas.drawRoundRect(RectF(left, -padY, right, layout.height + padY), 18f * scaleFactor, 18f * scaleFactor, bgPaint)
            }

            if (layer.gradientColorInt != null) {
                fillPaint.shader = LinearGradient(
                    0f, 0f, maxTextW.toFloat(), layout.height.toFloat(),
                    layer.colorInt, layer.gradientColorInt, Shader.TileMode.CLAMP
                )
            }

            if (layer.strokeWidth > 0.5f) {
                val strokePaint = TextPaint(fillPaint).apply {
                    shader = null
                    this.style = Paint.Style.STROKE
                    strokeWidth = layer.strokeWidth * scaleFactor * 2f
                    color = layer.strokeColorInt
                    strokeJoin = Paint.Join.ROUND
                }
                val strokeLayout = StaticLayout.Builder.obtain(layer.text, 0, layer.text.length, strokePaint, maxTextW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(0f, layer.lineSpacingMult)
                    .build()
                strokeLayout.draw(canvas)
            }

            layout.draw(canvas)
            canvas.restore()
        }
        out
    }

    suspend fun copyExifSafe(sourceUri: Uri, destFile: File) = withContext(Dispatchers.IO) {
        val srcExif = context.contentResolver.openInputStream(sourceUri)?.use { ExifInterface(it) } ?: return@withContext
        val dstExif = ExifInterface(destFile.absolutePath)
        val tags = listOf(
            ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
            ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT
        )
        for (tag in tags) {
            srcExif.getAttribute(tag)?.let { dstExif.setAttribute(tag, it) }
        }
        dstExif.saveAttributes()
    }

    suspend fun readExifMetadata(uri: Uri): ExifMetadataInfo = withContext(Dispatchers.IO) {
        val (w, h) = readImageBounds(uri)
        val exif = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
        val latLon = exif?.latLong
        val gpsText = if (latLon != null) String.format("%.5f, %.5f", latLon[0], latLon[1]) else ""
        ExifMetadataInfo(
            width = w,
            height = h,
            dateTime = exif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif?.getAttribute(ExifInterface.TAG_DATETIME).orEmpty(),
            make = exif?.getAttribute(ExifInterface.TAG_MAKE).orEmpty(),
            model = exif?.getAttribute(ExifInterface.TAG_MODEL).orEmpty(),
            exposureTime = exif?.getAttribute(ExifInterface.TAG_EXPOSURE_TIME).orEmpty(),
            fNumber = exif?.getAttribute(ExifInterface.TAG_F_NUMBER).orEmpty(),
            iso = exif?.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY).orEmpty(),
            focalLength = exif?.getAttribute(ExifInterface.TAG_FOCAL_LENGTH).orEmpty(),
            gpsLatLon = gpsText,
            artist = exif?.getAttribute(ExifInterface.TAG_ARTIST).orEmpty(),
            copyright = exif?.getAttribute(ExifInterface.TAG_COPYRIGHT).orEmpty(),
            description = exif?.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION).orEmpty(),
            userComment = exif?.getAttribute(ExifInterface.TAG_USER_COMMENT).orEmpty(),
            orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                ?: ExifInterface.ORIENTATION_NORMAL
        )
    }

    suspend fun writeEditedExif(
        sourceUri: Uri,
        destTempFile: File,
        updated: ExifMetadataInfo,
        stripGps: Boolean,
        stripAllNonEssential: Boolean
    ) = withContext(Dispatchers.IO) {
        val ioBuf = RamBudget.DEFAULT_IO_BUFFER_BYTES
        context.contentResolver.openInputStream(sourceUri)?.use { rawIn ->
            BufferedInputStream(rawIn, ioBuf).use { input ->
                BufferedOutputStream(FileOutputStream(destTempFile), ioBuf).use { output ->
                    input.copyTo(output, ioBuf)
                }
            }
        } ?: throw IllegalStateException("Cannot read image")

        val exif = ExifInterface(destTempFile.absolutePath)
        if (stripAllNonEssential) {
            val tagsToClear = listOf(
                ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LONGITUDE,
                ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_TIMESTAMP,
                ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
                ExifInterface.TAG_SOFTWARE, ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT,
                ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_USER_COMMENT,
                ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL
            )
            tagsToClear.forEach { exif.setAttribute(it, null) }
        } else {
            if (stripGps) {
                listOf(
                    ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LONGITUDE,
                    ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE_REF,
                    ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_TIMESTAMP,
                    ExifInterface.TAG_GPS_DATESTAMP
                ).forEach { exif.setAttribute(it, null) }
            }
            exif.setAttribute(ExifInterface.TAG_ARTIST, updated.artist.ifBlank { null })
            exif.setAttribute(ExifInterface.TAG_COPYRIGHT, updated.copyright.ifBlank { null })
            exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, updated.description.ifBlank { null })
            exif.setAttribute(ExifInterface.TAG_USER_COMMENT, updated.userComment.ifBlank { null })
            if (updated.dateTime.isNotBlank()) {
                exif.setAttribute(ExifInterface.TAG_DATETIME, updated.dateTime)
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, updated.dateTime)
            }
        }
        exif.saveAttributes()
    }

    private fun readExifOrientation(uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
    }

    private fun applyExifRotation(bitmap: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}

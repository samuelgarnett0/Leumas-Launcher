package com.leumas.launcher.data.art

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import com.caverock.androidsvg.SVG
import com.caverock.androidsvg.SVGParseException
import com.leumas.launcher.data.db.ArtSlot
import kotlin.math.hypot

/** Reads pictures of any kind, SVG included, and draws posters, banners and logos in an app's own colours. */
object ArtMaker {
    private val paint get() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun isSvg(bytes: ByteArray) = bytes.isNotEmpty() && String(bytes, 0, minOf(bytes.size, 2_000)).let { it.trimStart('\uFEFF', ' ', '\n', '\r').startsWith("<") && "<svg" in it }

    /** Any picture as a bitmap whose longest side is about [size]; null when it isn't one. */
    fun read(bytes: ByteArray, size: Int = 1200, color: Int? = null): Bitmap? {
        if (isSvg(bytes)) return svg(bytes.decodeToString(), size, color)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.let { if (color != null) tint(it, color) else it }
    }

    private fun svg(text: String, size: Int, color: Int?): Bitmap? = try {
        val svg = SVG.getFromString(text.replace("currentColor", "#FFFFFF"))
        val box = svg.documentViewBox ?: RectF(0f, 0f, svg.documentWidth, svg.documentHeight).also { svg.setDocumentViewBox(0f, 0f, it.right, it.bottom) }
        if (box.width() <= 0 || box.height() <= 0) null else {
            val scale = size / maxOf(box.width(), box.height())
            val out = createBitmap((box.width() * scale).toInt().coerceAtLeast(1), (box.height() * scale).toInt().coerceAtLeast(1))
            svg.setDocumentWidth("100%")
            svg.setDocumentHeight("100%")
            svg.renderToCanvas(Canvas(out), RectF(0f, 0f, out.width.toFloat(), out.height.toFloat()))
            if (color != null) tint(out, color) else out
        }
    } catch (_: SVGParseException) { null } catch (_: IllegalArgumentException) { null }

    fun tint(from: Bitmap, color: Int): Bitmap = createBitmap(from.width, from.height).also {
        Canvas(it).drawBitmap(from, 0f, 0f, paint.apply { colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) })
    }

    private fun inky(c: Int) = maxOf(Color.red(c), Color.green(c), Color.blue(c)) < 70

    /** The same logo with its black lettering in white and its colours untouched, for dark cards. */
    fun lift(from: Bitmap): Bitmap {
        val pixels = IntArray(from.width * from.height)
        from.getPixels(pixels, 0, from.width, 0, 0, from.width, from.height)
        for (i in pixels.indices) if (inky(pixels[i])) pixels[i] = ColorUtils.setAlphaComponent(Color.WHITE, Color.alpha(pixels[i]))
        return Bitmap.createBitmap(pixels, from.width, from.height, Bitmap.Config.ARGB_8888)
    }

    /** How a logo looks: whether it's see-through, all of one colour, how light it is (0 to 1), and how much of it is black. */
    class Look(val clear: Boolean, val single: Boolean, val light: Double, val ink: Double)

    fun look(b: Bitmap): Look {
        val n = 48
        var clear = 0
        val seen = ArrayList<Int>()
        for (y in 0 until n) for (x in 0 until n) {
            val c = b.getPixel(x * (b.width - 1) / (n - 1), y * (b.height - 1) / (n - 1))
            if (Color.alpha(c) < 40) clear++ else if (Color.alpha(c) > 200) seen += c
        }
        if (seen.isEmpty()) return Look(clear > 0, true, 1.0, 0.0)
        fun mean(part: (Int) -> Int) = seen.sumOf(part) / seen.size
        val r = mean(Color::red); val g = mean(Color::green); val bl = mean(Color::blue)
        val same = seen.count { hypot(hypot((Color.red(it) - r).toDouble(), (Color.green(it) - g).toDouble()), (Color.blue(it) - bl).toDouble()) < 40 }
        return Look(clear > n * n / 10, same > seen.size * 0.94, seen.sumOf { ColorUtils.calculateLuminance(it) } / seen.size, seen.count(::inky).toDouble() / seen.size)
    }

    /** What a design is made from. [symbol] is white and see-through; [icon] is used when the brand has no symbol. */
    class Brand(val symbol: Bitmap?, val icon: Bitmap?, val color: Int)

    enum class Style { GLOW, BOLD, PATTERN, LIGHT, NIGHT }

    enum class Plain { FLAT, SHADED, GLOW, DEEP, NIGHT }

    /** A banner or poster of nothing but the brand's colour, for the logo to sit on. */
    fun plain(color: Int, style: Plain, slot: ArtSlot = ArtSlot.HERO): Bitmap {
        val (w, h) = if (slot == ArtSlot.HERO) 1920f to 1080f else 1000f to 1500f
        val out = createBitmap(w.toInt(), h.toInt())
        val c = Canvas(out)
        val base = lively(color)
        val deep = ColorUtils.blendARGB(base, Color.BLACK, 0.72f)
        fun fill(shader: Shader) = c.drawRect(0f, 0f, w, h, paint.apply { this.shader = shader })
        fun light(x: Float, y: Float, r: Float, color: Int, alpha: Int) = fill(RadialGradient(x, y, r, ColorUtils.setAlphaComponent(color, alpha), ColorUtils.setAlphaComponent(color, 0), Shader.TileMode.CLAMP))
        when (style) {
            Plain.FLAT -> c.drawColor(base)
            Plain.SHADED -> fill(LinearGradient(0f, 0f, w, h, ColorUtils.blendARGB(base, Color.WHITE, 0.1f), ColorUtils.blendARGB(base, Color.BLACK, 0.4f), Shader.TileMode.CLAMP))
            Plain.GLOW -> { c.drawColor(deep); light(w / 2, h / 2, w * 0.6f, base, 235) }
            Plain.DEEP -> fill(LinearGradient(0f, 0f, 0f, h, ColorUtils.blendARGB(base, Color.BLACK, 0.45f), ColorUtils.blendARGB(base, Color.BLACK, 0.85f), Shader.TileMode.CLAMP))
            Plain.NIGHT -> { c.drawColor(Color.rgb(8, 8, 12)); light(w * 0.1f, h, w * 0.8f, base, 170); light(w, 0f, w * 0.7f, shift(base, -45f), 130) }
        }
        return out
    }

    fun draw(brand: Brand, slot: ArtSlot, style: Style): Bitmap {
        val (w, h) = if (slot == ArtSlot.HERO) 1920f to 1080f else 1000f to 1500f
        val out = createBitmap(w.toInt(), h.toInt())
        val c = Canvas(out)
        val base = lively(brand.color)
        val deep = ColorUtils.blendARGB(base, Color.BLACK, 0.78f)
        val black = Color.rgb(8, 8, 12)
        // The symbol sits a little above the middle, clear of the title the launcher writes at the bottom.
        val x = w / 2
        val y = h * if (slot == ArtSlot.HERO) 0.42f else 0.43f
        val side = if (slot == ArtSlot.HERO) h * 0.4f else w * 0.5f
        fun fill(shader: Shader) = c.drawRect(0f, 0f, w, h, paint.apply { this.shader = shader })
        fun light(cx: Float, cy: Float, r: Float, color: Int, alpha: Int) = fill(RadialGradient(cx, cy, r, ColorUtils.setAlphaComponent(color, alpha), ColorUtils.setAlphaComponent(color, 0), Shader.TileMode.CLAMP))
        when (style) {
            Style.GLOW -> {
                fill(LinearGradient(0f, 0f, 0f, h, deep, black, Shader.TileMode.CLAMP))
                light(x, y, side * 1.5f, base, 210)
                mark(c, brand, x, y, side, Color.WHITE)
            }
            Style.BOLD -> {
                fill(LinearGradient(0f, 0f, w, h, ColorUtils.blendARGB(base, Color.WHITE, 0.12f), ColorUtils.blendARGB(base, Color.BLACK, 0.45f), Shader.TileMode.CLAMP))
                mark(c, brand, w * 0.86f, h * 0.3f, side * 2.6f, Color.WHITE, 34)
                mark(c, brand, x, y, side, Color.WHITE)
            }
            Style.PATTERN -> {
                fill(LinearGradient(0f, 0f, w, h, ColorUtils.blendARGB(base, Color.BLACK, 0.35f), deep, Shader.TileMode.CLAMP))
                c.save()
                c.rotate(-18f, x, h / 2)
                val step = side * 0.62f
                var row = 0
                var py = -h * 0.4f
                while (py < h * 1.4f) {
                    var px = -w * 0.4f + if (row % 2 == 0) 0f else step / 2
                    while (px < w * 1.4f) { mark(c, brand, px, py, step * 0.42f, Color.WHITE, 40); px += step }
                    py += step * 0.8f
                    row++
                }
                c.restore()
                light(x, y, side * 1.2f, ColorUtils.blendARGB(base, Color.BLACK, 0.5f), 235)
                mark(c, brand, x, y, side * 0.9f, Color.WHITE)
            }
            Style.LIGHT -> {
                fill(LinearGradient(0f, 0f, 0f, h, ColorUtils.blendARGB(base, Color.WHITE, 0.9f), ColorUtils.blendARGB(base, Color.WHITE, 0.62f), Shader.TileMode.CLAMP))
                mark(c, brand, x, y, side, if (ColorUtils.calculateLuminance(base) > 0.6) ColorUtils.blendARGB(base, Color.BLACK, 0.5f) else base)
            }
            Style.NIGHT -> {
                c.drawColor(black)
                light(w * 0.1f, h, w * 0.8f, base, 150)
                light(w, 0f, w * 0.7f, shift(base, -45f), 120)
                mark(c, brand, x, y, side, base)
            }
        }
        return out
    }

    /** The name spelled out, with or without the symbol beside it. */
    fun nameLogo(brand: Brand, name: String, face: Typeface?, withMark: Boolean, color: Int = Color.WHITE): Bitmap {
        val p = paint.apply { typeface = face ?: Typeface.DEFAULT_BOLD; textSize = 220f; this.color = color; letterSpacing = -0.02f; fontVariationSettings = "'wght' 700" }
        val gap = if (withMark) 290f else 0f
        val shown = if (name.length > 22) name.take(21).trim() + "…" else name
        val out = createBitmap((p.measureText(shown) + gap + 40).toInt(), 300)
        val c = Canvas(out)
        if (withMark) mark(c, brand, 135f, 150f, 230f, color)
        c.drawText(shown, gap + 20, 150f - (p.ascent() + p.descent()) / 2, p)
        return out
    }

    private fun mark(c: Canvas, brand: Brand, x: Float, y: Float, side: Float, color: Int, alpha: Int = 255) {
        val picture = brand.symbol ?: brand.icon ?: return
        val scale = side / maxOf(picture.width, picture.height)
        val w = picture.width * scale / 2
        val h = picture.height * scale / 2
        c.drawBitmap(picture, null, RectF(x - w, y - h, x + w, y + h), paint.apply {
            this.alpha = alpha
            if (brand.symbol != null) colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        })
    }

    /** Black and near-black brands would make a black card, and white ones a glaring one. */
    private fun lively(color: Int): Int {
        val hsl = FloatArray(3).also { ColorUtils.colorToHSL(color, it) }
        hsl[2] = hsl[2].coerceIn(0.3f, 0.62f)
        return ColorUtils.HSLToColor(hsl)
    }

    private fun shift(color: Int, by: Float): Int {
        val hsl = FloatArray(3).also { ColorUtils.colorToHSL(color, it) }
        hsl[0] = (hsl[0] + by + 360) % 360
        return ColorUtils.HSLToColor(hsl)
    }
}

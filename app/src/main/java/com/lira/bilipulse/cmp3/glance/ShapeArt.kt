package com.lira.bilipulse.cmp3.glance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.graphics.shapes.RoundedPolygon
import androidx.glance.ImageProvider

/**
 * 把 M3 Expressive 的 RoundedPolygon 真正画出来。
 *
 * Glance 的 modifier 只有 cornerRadius，圆角/太阳/cookie 这些形态无法用背景色表达，
 * 所以这里用官方 androidx.graphics.shapes 的立方贝塞尔数据生成 Path，落到 Bitmap，
 * 再交给 Image(ImageProvider(Bitmap))，着色走 ColorFilter.tint 或直接烘焙进像素。
 */
object ShapeArt {

    private val cache = HashMap<String, Bitmap>()
    private val lock = Any()

    private fun pathOf(poly: RoundedPolygon, size: Float, dx: Float, dy: Float): Path {
        val path = Path()
        val cubics = poly.cubics
        if (cubics.isEmpty()) return path
        val first = cubics[0]
        path.moveTo(first.anchor0X * size + dx, first.anchor0Y * size + dy)
        for (c in cubics) {
            path.cubicTo(
                c.control0X * size + dx, c.control0Y * size + dy,
                c.control1X * size + dx, c.control1Y * size + dy,
                c.anchor1X * size + dx, c.anchor1Y * size + dy,
            )
        }
        path.close()
        return path
    }

    /** 纯形状色块。 */
    fun blob(context: Context, poly: RoundedPolygon, key: String, color: Int, sizeDp: Float): Bitmap {
        val px = (sizeDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(8)
        val k = "blob|$key|$color|$px"
        synchronized(lock) { cache[k]?.let { return it } }
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        canvas.drawPath(pathOf(poly, px.toFloat(), 0f, 0f), paint)
        synchronized(lock) { cache[k] = bmp }
        return bmp
    }

    /** 形状色块 + 文字，一次烘进像素，避免 Glance 里 Box 叠两个子节点的不确定性。 */
    fun tile(
        context: Context,
        poly: RoundedPolygon,
        key: String,
        bg: Int,
        fg: Int,
        label: String,
        sizeDp: Float,
        textSp: Float,
    ): Bitmap {
        val px = (sizeDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(8)
        val k = "tile|$key|$bg|$fg|$label|$textSp|$px"
        synchronized(lock) { cache[k]?.let { return it } }
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawPath(
            pathOf(poly, px.toFloat(), 0f, 0f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = bg
                style = Paint.Style.FILL
            },
        )
        // 文字：限制在形状内接圆 74% 宽度内，放不下就逐级缩小
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            textSize = textSp * context.resources.displayMetrics.scaledDensity
        }
        val maxW = px * 0.82f
        var guard = 0
        while (text.measureText(label) > maxW && guard < 8) {
            text.textSize = text.textSize * 0.9f
            guard++
        }
        val baseline = px / 2f - (text.descent() + text.ascent()) / 2f
        canvas.drawText(label, px / 2f, baseline, text)
        synchronized(lock) { cache[k] = bmp }
        return bmp
    }

    /** 把封面裁成指定形状（Google 照片类 widget 的做法：BitmapShader 只往形状里画）。 */
    fun maskCover(context: Context, src: Bitmap, poly: RoundedPolygon, px: Int): Bitmap {
        val k = "mask|${poly.hashCode()}|${src.width}x${src.height}|$px"
        synchronized(lock) { cache[k]?.let { return it } }
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val shader = android.graphics.BitmapShader(src, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        val scale = maxOf(px.toFloat() / src.width, px.toFloat() / src.height)
        val m = android.graphics.Matrix().apply {
            setScale(scale, scale)
            postTranslate((px - src.width * scale) / 2f, (px - src.height * scale) / 2f)
        }
        shader.setLocalMatrix(m)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        canvas.drawPath(pathOf(poly, px.toFloat(), 0f, 0f), paint)
        synchronized(lock) { cache[k] = out }
        return out
    }

    fun provider(bmp: Bitmap): ImageProvider = ImageProvider(bmp)
}

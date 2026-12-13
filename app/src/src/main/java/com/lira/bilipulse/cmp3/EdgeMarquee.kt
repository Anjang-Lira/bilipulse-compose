package com.lira.bilipulse.cmp3

import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/**
 * 全屏跑马灯（Lumen）。
 *
 * 不画圆角框、不铺色块：四条边各自一条"沿边方向"的线性渐变光带，
 * 相位按整圈周长归一化，所以光带绕过四个直角时是连续流动的，
 * 而且长边短边亮度一致（sweepGradient 在长边上会被拉淡，这里不用它）。
 *
 * 每帧实时计算 36 个采样点的高斯亮度，三层叠加：外晕 / 主带 / 亮芯。
 */
@Composable
internal fun EdgeMarquee(
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
    fixedPhase: Float? = null,
) {
    val cs = MaterialTheme.colorScheme
    val p = cs.primary
    val t = cs.tertiary
    val s = cs.secondary

    val phase: Float
    val breath: Float
    if (fixedPhase != null) {
        phase = fixedPhase
        breath = 0.9f
    } else {
        val tr = rememberInfiniteTransition(label = "lumen")
        val ph by tr.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
            label = "ph",
        )
        val br by tr.animateFloat(
            0.62f, 1f,
            infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Reverse),
            label = "br",
        )
        phase = ph
        breath = br
    }

    Canvas(modifier.fillMaxSize()) {
        val mul = (intensity * breath).coerceIn(0f, 1f)
        if (mul <= 0f) return@Canvas

        val w = size.width
        val h = size.height
        val perim = 2f * (w + h)

        data class Seg(
            val x1: Float, val y1: Float, val x2: Float, val y2: Float,
            val from: Float, val len: Float,
        )

        val segs = listOf(
            Seg(0f, 0f, w, 0f, 0f, w),
            Seg(w, 0f, w, h, w, h),
            Seg(w, h, 0f, h, w + h, w),
            Seg(0f, h, 0f, 0f, 2f * w + h, h),
        )

        val palette = arrayOf(p, t, s)
        fun tintOf(g: Float): Color {
            val x = (g * 3f) % 3f
            val i = x.toInt().coerceIn(0, 2)
            return lerp(palette[i], palette[(i + 1) % 3], x - i)
        }

        val n = 36
        fun shaderFor(seg: Seg, sigma: Float, peak: Float): Shader {
            val cols = IntArray(n + 1)
            val stops = FloatArray(n + 1)
            for (i in 0..n) {
                val f = i / n.toFloat()
                val g = ((seg.from + f * seg.len) / perim)
                var a = 0f
                for (k in 0 until 3) {
                    val spot = ((phase + k / 3f) % 1f + 1f) % 1f
                    var d = abs(g - spot)
                    if (d > 0.5f) d = 1f - d
                    a += exp(-(d * d) / (2f * sigma * sigma)).toFloat()
                }
                a = min(1f, a)
                val c = tintOf(g)
                cols[i] = c.copy(alpha = a * peak * mul).toArgb()
                stops[i] = f
            }
            return LinearGradient(seg.x1, seg.y1, seg.x2, seg.y2, cols, stops, Shader.TileMode.CLAMP)
        }

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas

            segs.forEach { seg ->
                // ① 外晕：很宽、很糊，把自己糊到屏幕边缘外再去掉一半
                val halo = Paint().apply {
                    isAntiAlias = true
                    style = Paint.Style.STROKE
                    strokeWidth = 36.dp.toPx()
                    maskFilter = BlurMaskFilter(44.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                    shader = shaderFor(seg, 0.14f, 0.85f)
                }
                nc.drawLine(seg.x1, seg.y1, seg.x2, seg.y2, halo)

                // ② 主带
                val main = Paint().apply {
                    isAntiAlias = true
                    style = Paint.Style.STROKE
                    strokeWidth = 7.dp.toPx()
                    maskFilter = BlurMaskFilter(15.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                    shader = shaderFor(seg, 0.085f, 1f)
                }
                nc.drawLine(seg.x1, seg.y1, seg.x2, seg.y2, main)

                // ③ 亮芯：硬边，让光带有形状
                val core = Paint().apply {
                    isAntiAlias = true
                    style = Paint.Style.STROKE
                    strokeWidth = 2.2.dp.toPx()
                    shader = shaderFor(seg, 0.055f, 0.9f)
                }
                nc.drawLine(seg.x1, seg.y1, seg.x2, seg.y2, core)
            }
        }
    }
}

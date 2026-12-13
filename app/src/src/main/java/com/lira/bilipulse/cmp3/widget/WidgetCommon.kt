package com.lira.bilipulse.cmp3.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.widget.RemoteViews
import com.lira.bilipulse.cmp3.AssistantActivity
import com.lira.bilipulse.cmp3.MainActivity
import kotlin.math.roundToInt

/** 小组件共用的绘制、配色、跳转。 */
internal object W {

    const val ACTION_REFRESH = "com.lira.bilipulse.widget.REFRESH"

    data class Skin(
        val card: Int,
        val surface: Int,
        val onSurface: Int,
        val variant: Int,
        val accent: Int,
        val outline: Int,
    )

    fun dark(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun sysColor(ctx: Context, name: String, fallback: Int): Int = try {
        val id = ctx.resources.getIdentifier(name, "color", "android")
        if (id != 0) ctx.getColor(id) else fallback
    } catch (_: Throwable) {
        fallback
    }

    fun skin(ctx: Context): Skin {
        val d = dark(ctx)
        return if (d) {
            Skin(
                card = 0xFF1F2226.toInt(),
                surface = 0xFF2B2930.toInt(),
                onSurface = 0xFFE6E1E5.toInt(),
                variant = 0xFFCAC4D0.toInt(),
                accent = sysColor(ctx, "system_accent1_200", 0xFFD0BCFF.toInt()),
                outline = 0x00000000,
            )
        } else {
            Skin(
                card = 0xFFFFFFFF.toInt(),
                surface = 0xFFF3EDF7.toInt(),
                onSurface = 0xFF1C1B1F.toInt(),
                variant = 0xFF49454F.toInt(),
                accent = sysColor(ctx, "system_accent1_600", 0xFF6750A4.toInt()),
                outline = 0x00000000,
            )
        }
    }

    /** MD3 卡片底：28dp 圆角 + 1dp 描边，运行时画成 bitmap 给 ImageView 铺满。 */
    fun cardBitmap(w: Int, h: Int, radiusDp: Float, fill: Int, stroke: Int, ctx: Context): Bitmap {
        val bmp = Bitmap.createBitmap(
            w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888,
        )
        val c = Canvas(bmp)
        val r = dp(ctx, radiusDp)
        val sw = dp(ctx, 1f)
        val inset = sw / 2f
        val rect = RectF(inset, inset, w - inset, h - inset)
        val rr = RectF(0f, 0f, w.toFloat(), h.toFloat())
        c.drawRoundRect(rr, r, r, Paint().apply {
            isAntiAlias = true
            color = fill
        })
        if (stroke != 0) {
            c.drawRoundRect(rect, r, r, Paint().apply {
                isAntiAlias = true
                style = Paint.Style.STROKE
                strokeWidth = sw
                color = stroke
            })
        }
        return bmp
    }

    fun dp(ctx: Context, v: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics,
    )

    fun sizeDp(ctx: Context, id: Int, defW: Int, defH: Int): Pair<Int, Int> {
        val mgr = AppWidgetManager.getInstance(ctx)
        val o = mgr.getAppWidgetOptions(id)
        val wDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, defW)
        val hDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, defH)
        return Pair(
            (wDp * ctx.resources.displayMetrics.density).roundToInt(),
            (hDp * ctx.resources.displayMetrics.density).roundToInt(),
        )
    }

    fun fmt(n: Long): String = when {
        n >= 100_000_000 -> trim(n / 10_000_000.0 / 10.0) + "亿"
        n >= 10_000 -> trim(n / 10_000.0) + "万"
        else -> n.toString()
    }

    private fun trim(v: Double): String {
        val s = String.format("%.1f", v)
        return if (s.endsWith(".0")) s.dropLast(2) else s
    }

    fun openIntent(ctx: Context, req: Int, bvid: String? = null, page: String? = null): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (bvid != null) putExtra("open_bvid", bvid)
            if (page != null) putExtra("open_page", page)
        }
        return PendingIntent.getActivity(
            ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun assistantIntent(ctx: Context, req: Int): PendingIntent {
        val i = Intent(ctx, AssistantActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun refreshIntent(ctx: Context, cls: Class<*>): PendingIntent {
        val i = Intent(ctx, cls).apply { action = ACTION_REFRESH }
        return PendingIntent.getBroadcast(
            ctx, 77, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun bold(tf: Typeface?) = tf ?: Typeface.DEFAULT_BOLD

    /** 统一给每张卡片套底色。 */
    fun paintCard(rv: RemoteViews, ctx: Context, id: Int, wDp: Int, hDp: Int, radius: Float = 28f) {
        val s = skin(ctx)
        val px = dp(ctx, wDp.toFloat()).roundToInt()
        val py = dp(ctx, hDp.toFloat()).roundToInt()
        rv.setImageViewBitmap(id, cardBitmap(px + 2, py + 2, radius, s.card, s.outline, ctx))
    }

    fun allIds(ctx: Context, cls: Class<*>): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, cls))
}

package com.lira.bilipulse.cmp3.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import com.lira.bilipulse.R
import com.lira.bilipulse.cmp3.AssistantData
import kotlinx.coroutines.runBlocking
import java.net.HttpURLConnection
import java.net.URL

private const val P = "widget"

internal fun cache(ctx: Context) = ctx.getSharedPreferences(P, 0)

/** 下载封面，失败返回 null。 */
internal fun cover(url: String?, maxPx: Int): Bitmap? {
    if (url.isNullOrBlank()) return null
    return runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000
        c.readTimeout = 6000
        c.setRequestProperty("User-Agent", "Mozilla/5.0")
        c.setRequestProperty("Referer", "https://www.bilibili.com/")
        val src = c.inputStream.use { BitmapFactory.decodeStream(it) } ?: return null
        if (src.width <= maxPx) src
        else {
            val nh = (src.height.toFloat() * maxPx / src.width).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(src, maxPx, nh, true)
        }
    }.getOrNull()
}

/* ① 数据速览 --------------------------------------------------------- */

class StatsWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { draw(ctx, mgr, it) }
        refreshAsync(ctx, ids) { draw(ctx, mgr, it) }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == W.ACTION_REFRESH) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = W.allIds(ctx, StatsWidget::class.java)
            ids.forEach { draw(ctx, mgr, it) }
            refreshAsync(ctx, ids) { draw(ctx, mgr, it) }
        }
    }

    private fun refreshAsync(ctx: Context, ids: IntArray, after: (Int) -> Unit) {
        val pending = goAsync()
        Thread {
            try {
                runBlocking {
                    val b = runCatching { AssistantData.biliTotals(ctx) }.getOrNull()
                    val f = runCatching { AssistantData.fsTotals(ctx) }.getOrNull()
                    cache(ctx).edit().apply {
                        if (b != null) {
                            putLong("b_fans", b.follower)
                            putLong("b_views", b.views)
                            putLong("b_likes", b.likes)
                        }
                        if (f != null) putLong("f_fans", f.follower)
                        putLong("t_stamp", System.currentTimeMillis())
                    }.apply()
                }
            } catch (_: Throwable) {
            } finally {
                ids.forEach { runCatching { after(it) } }
                runCatching { pending.finish() }
            }
        }.start()
    }

    companion object {
        fun draw(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val s = W.skin(ctx)
            val (wDp, hDp) = W.sizeDp(ctx, id, 250, 110)
            val rv = RemoteViews(ctx.packageName, R.layout.widget_stats)
            W.paintCard(rv, ctx, R.id.bg, wDp, hDp)

            val p = cache(ctx)
            rv.setTextViewText(R.id.t_v1, W.fmt(p.getLong("b_fans", 0L)))
            rv.setTextViewText(R.id.t_v2, W.fmt(p.getLong("b_views", 0L)))
            rv.setTextViewText(R.id.t_v3, W.fmt(p.getLong("b_likes", 0L)))
            rv.setTextViewText(
                R.id.t_sub,
                "兽频道 · 关注 " + W.fmt(p.getLong("f_fans", 0L)),
            )
            rv.setTextColor(R.id.t_title, s.onSurface)
            rv.setTextColor(R.id.t_sub, s.variant)
            listOf(R.id.t_v1, R.id.t_v2, R.id.t_v3).forEach { rv.setTextColor(it, s.onSurface) }
            listOf(R.id.t_l1, R.id.t_l2, R.id.t_l3).forEach { rv.setTextColor(it, s.variant) }
            rv.setTextColor(R.id.t_refresh, s.accent)

            rv.setOnClickPendingIntent(R.id.root, W.openIntent(ctx, 1, page = "total"))
            rv.setOnClickPendingIntent(R.id.t_refresh, W.refreshIntent(ctx, StatsWidget::class.java))
            mgr.updateAppWidget(id, rv)
        }
    }
}

/* ② 最新稿件 --------------------------------------------------------- */

class LatestWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { draw(ctx, mgr, it) }
        refreshAsync(ctx, ids) { draw(ctx, mgr, it) }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == W.ACTION_REFRESH) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = W.allIds(ctx, LatestWidget::class.java)
            ids.forEach { draw(ctx, mgr, it) }
            refreshAsync(ctx, ids) { draw(ctx, mgr, it) }
        }
    }

    private fun refreshAsync(ctx: Context, ids: IntArray, after: (Int) -> Unit) {
        val pending = goAsync()
        Thread {
            try {
                val card = runBlocking { runCatching { AssistantData.latestVideo(ctx) }.getOrNull() }
                if (card != null) {
                    cache(ctx).edit()
                        .putString("l_bvid", card.bvid)
                        .putString("l_title", card.title)
                        .putLong("l_play", card.play)
                        .putLong("l_dm", card.danmaku)
                        .putString("l_pic", card.pic)
                        .apply()
                }
            } catch (_: Throwable) {
            } finally {
                ids.forEach { runCatching { after(it) } }
                runCatching { pending.finish() }
            }
        }.start()
    }

    companion object {
        fun draw(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val s = W.skin(ctx)
            val (wDp, hDp) = W.sizeDp(ctx, id, 250, 110)
            val rv = RemoteViews(ctx.packageName, R.layout.widget_latest)
            W.paintCard(rv, ctx, R.id.bg, wDp, hDp)

            val p = cache(ctx)
            val title = p.getString("l_title", null)
            rv.setTextViewText(R.id.t_title, title?.takeIf { it.isNotBlank() } ?: "还没抓到稿件 · 点刷新")
            rv.setTextViewText(
                R.id.t_meta,
                "播放 " + W.fmt(p.getLong("l_play", 0L)) + " · 弹幕 " + W.fmt(p.getLong("l_dm", 0L)),
            )
            rv.setTextColor(R.id.t_kicker, s.variant)
            rv.setTextColor(R.id.t_title, s.onSurface)
            rv.setTextColor(R.id.t_meta, s.variant)
            rv.setTextColor(R.id.t_refresh, s.accent)

            val coverPx = (56 * ctx.resources.displayMetrics.density).toInt()
            val bmp = cover(p.getString("l_pic", null), coverPx)
            if (bmp != null) rv.setImageViewBitmap(R.id.img_cover, bmp)
            else rv.setImageViewResource(R.id.img_cover, R.mipmap.ic_launcher)

            rv.setOnClickPendingIntent(
                R.id.root,
                W.openIntent(ctx, 2, bvid = p.getString("l_bvid", null)),
            )
            rv.setOnClickPendingIntent(R.id.t_refresh, W.refreshIntent(ctx, LatestWidget::class.java))
            mgr.updateAppWidget(id, rv)
        }
    }
}

/* ③ 兽频道今天 ------------------------------------------------------- */

class FsWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { draw(ctx, mgr, it) }
        refreshAsync(ctx, ids) { draw(ctx, mgr, it) }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == W.ACTION_REFRESH) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = W.allIds(ctx, FsWidget::class.java)
            ids.forEach { draw(ctx, mgr, it) }
            refreshAsync(ctx, ids) { draw(ctx, mgr, it) }
        }
    }

    private fun refreshAsync(ctx: Context, ids: IntArray, after: (Int) -> Unit) {
        val pending = goAsync()
        Thread {
            try {
                val card = runBlocking { runCatching { AssistantData.today(ctx) }.getOrNull() }
                if (card != null) {
                    cache(ctx).edit()
                        .putLong("f_today", card.todayCount.toLong())
                        .putLong("f_views", card.todayViews.toLong())
                        .putLong("f_paws", card.todayPaws.toLong())
                        .apply()
                }
            } catch (_: Throwable) {
            } finally {
                ids.forEach { runCatching { after(it) } }
                runCatching { pending.finish() }
            }
        }.start()
    }

    companion object {
        fun draw(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val s = W.skin(ctx)
            val (wDp, hDp) = W.sizeDp(ctx, id, 110, 110)
            val rv = RemoteViews(ctx.packageName, R.layout.widget_fs)
            W.paintCard(rv, ctx, R.id.bg, wDp, hDp)

            val p = cache(ctx)
            rv.setTextViewText(R.id.t_big, p.getLong("f_today", 0L).toString())
            rv.setTextViewText(R.id.t_m1, W.fmt(p.getLong("f_views", 0L)))
            rv.setTextViewText(R.id.t_m2, W.fmt(p.getLong("f_paws", 0L)))
            rv.setTextColor(R.id.t_title, s.accent)
            rv.setTextColor(R.id.t_big, s.onSurface)
            rv.setTextColor(R.id.t_l1, s.variant)
            rv.setTextColor(R.id.t_l2, s.variant)
            rv.setTextColor(R.id.t_m1, s.onSurface)
            rv.setTextColor(R.id.t_m2, s.onSurface)
            rv.setTextColor(R.id.t_refresh, s.accent)

            rv.setOnClickPendingIntent(R.id.root, W.openIntent(ctx, 3, page = "fs"))
            rv.setOnClickPendingIntent(R.id.t_refresh, W.refreshIntent(ctx, FsWidget::class.java))
            mgr.updateAppWidget(id, rv)
        }
    }
}

/* ④ 数字助理 --------------------------------------------------------- */

class AssistantWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { draw(ctx, mgr, it) }
    }

    companion object {
        fun draw(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val s = W.skin(ctx)
            val (wDp, hDp) = W.sizeDp(ctx, id, 180, 62)
            val rv = RemoteViews(ctx.packageName, R.layout.widget_assistant)
            W.paintCard(rv, ctx, R.id.bg, wDp, hDp, radius = 24f)

            rv.setTextColor(R.id.t_title, s.onSurface)
            rv.setTextColor(R.id.t_sub, s.variant)
            rv.setTextColor(R.id.t_go, s.accent)

            rv.setOnClickPendingIntent(R.id.root, W.assistantIntent(ctx, 4))
            mgr.updateAppWidget(id, rv)
        }
    }
}

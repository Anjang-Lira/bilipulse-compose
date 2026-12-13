package com.lira.bilipulse.cmp3.glance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.unit.dp
import com.lira.bilipulse.cmp3.AssistantData
import com.lira.bilipulse.cmp3.widget.W
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

internal data class StatsData(val fans: String, val views: String, val likes: String, val sub: String, val subNarrow: String)
internal data class LatestData(val title: String, val meta: String, val cover: Bitmap?, val bvid: String?)
internal data class FsData(val count: String, val views: String, val paws: String, val stale: Boolean = false, val staleAt: Long = 0L)
internal data class HotEntry(val bvid: String, val title: String, val play: Long)

internal object GData {

    private const val TTL = 3 * 60_000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget", 0)

    private fun fresh(ctx: Context, kind: String): Boolean =
        System.currentTimeMillis() - prefs(ctx).getLong("at_$kind", 0L) < TTL

    fun invalidate(ctx: Context, kind: String) {
        prefs(ctx).edit().putLong("at_$kind", 0L).apply()
    }

    private fun stamp(ctx: Context, kind: String) {
        prefs(ctx).edit().putLong("at_$kind", System.currentTimeMillis()).apply()
    }

    suspend fun stats(ctx: Context): StatsData {
        if (!fresh(ctx, "stats")) {
            withTimeoutOrNull(8_000) {
                val b = runCatching { AssistantData.biliTotals(ctx) }.getOrNull()
                val f = runCatching { AssistantData.fsTotals(ctx) }.getOrNull()
                prefs(ctx).edit().apply {
                    if (b != null) {
                        putLong("b_fans", b.follower)
                        putLong("b_views", b.views)
                        putLong("b_likes", b.likes)
                    }
                    if (f != null) putLong("f_fans", f.follower)
                }.apply()
                stamp(ctx, "stats")
            }
        }
        val q = prefs(ctx)
        val ff = q.getLong("f_fans", 0L)
        val likes = W.fmt(q.getLong("b_likes", 0L))
        val at = q.getLong("at_stats", 0L)
        val stamp = if (at > 0L) {
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(at))
        } else ""
        return StatsData(
            fans = W.fmt(q.getLong("b_fans", 0L)),
            views = W.fmt(q.getLong("b_views", 0L)),
            likes = likes,
            sub = buildString {
                append(if (stamp.isEmpty()) "点刷新获取数据" else "更新于 $stamp")
                if (ff > 0L) append(" · 兽频道关注 ").append(W.fmt(ff))
            },
            subNarrow = "获赞 $likes" + if (stamp.isNotEmpty()) " · 更新于 $stamp" else "",
        )
    }

    suspend fun latest(ctx: Context): LatestData {
        if (!fresh(ctx, "latest")) {
            withTimeoutOrNull(10_000) {
                val c = runCatching { AssistantData.latestVideo(ctx) }.getOrNull()
                if (c != null) {
                    prefs(ctx).edit()
                        .putString("l_bvid", c.bvid)
                        .putString("l_title", c.title)
                        .putLong("l_play", c.play)
                        .putLong("l_dm", c.danmaku)
                        .putString("l_pic", c.pic)
                        .apply()
                    if (c.pic.isNotBlank()) runCatching { cacheCover(ctx, c.pic) }
                }
                stamp(ctx, "latest")
            }
        }
        val q = prefs(ctx)
        return LatestData(
            title = q.getString("l_title", null)?.takeIf { it.isNotBlank() } ?: "还没抓到稿件 · 点刷新",
            meta = "播放 " + W.fmt(q.getLong("l_play", 0L)) + " · 弹幕 " + W.fmt(q.getLong("l_dm", 0L)),
            cover = loadCachedCover(ctx),
            bvid = q.getString("l_bvid", null),
        )
    }

    suspend fun fs(ctx: Context): FsData {
        val q0 = prefs(ctx)
        // 应用内 WebView 刚拿到的数据更可靠（能过 CDN 的 JS 验证页），10 分钟内直接复用
        val okAt = q0.getLong("f_ok_at", 0L)
        if (okAt > 0L && System.currentTimeMillis() - okAt < 10 * 60_000L) {
            return FsData(
                count = q0.getLong("f_today", 0L).toString(),
                views = W.fmt(q0.getLong("f_views", 0L)),
                paws = W.fmt(q0.getLong("f_paws", 0L)),
                stale = false,
                staleAt = okAt,
            )
        }
        if (!fresh(ctx, "fs")) {
            withTimeoutOrNull(8_000) {
                val c = runCatching { AssistantData.today(ctx) }.getOrNull()
                if (c != null) {
                    prefs(ctx).edit()
                        .putLong("f_today", c.todayCount.toLong())
                        .putLong("f_views", c.todayViews)
                        .putLong("f_paws", c.todayPaws)
                        .putInt("f_err", 0)
                        .putLong("f_ok_at", System.currentTimeMillis())
                        .apply()
                } else {
                    // 抓取失败：保留上次成功值，只打一个「源异常」标记
                    prefs(ctx).edit().putInt("f_err", 1).apply()
                }
                stamp(ctx, "fs")
            }
        }
        val q = prefs(ctx)
        return FsData(
            count = q.getLong("f_today", 0L).toString(),
            views = W.fmt(q.getLong("f_views", 0L)),
            paws = W.fmt(q.getLong("f_paws", 0L)),
            stale = q.getInt("f_err", 0) == 1,
            staleAt = q.getLong("f_ok_at", 0L),
        )
    }

    suspend fun hot(ctx: Context): List<HotEntry> {
        if (!fresh(ctx, "hot")) {
            withTimeoutOrNull(10_000) {
                val list = runCatching { AssistantData.recentVideos(ctx, ps = 8) }.getOrNull()
                if (!list.isNullOrEmpty()) {
                    val s = list.sortedByDescending { it.play }.take(5)
                        .joinToString("\u0001") { "${it.bvid}\u0002${it.title}\u0002${it.play}" }
                    prefs(ctx).edit().putString("hot_list", s).apply()
                }
                stamp(ctx, "hot")
            }
        }
        val raw = prefs(ctx).getString("hot_list", null) ?: return emptyList()
        return raw.split('\u0001').mapNotNull { row ->
            val p = row.split('\u0002')
            if (p.size < 3) null
            else HotEntry(p[0], p[1], p[2].toLongOrNull() ?: 0L)
        }
    }

    private fun coverFile(ctx: Context) = File(ctx.cacheDir, "widget_cover_v2.png")

    private suspend fun cacheCover(ctx: Context, url: String) = withContext(Dispatchers.IO) {
        runCatching {
            val fixed = when {
                url.startsWith("//") -> "https:$url"
                url.startsWith("http") -> url
                else -> "https://$url"
            }
            val conn = URL(fixed).openConnection() as HttpURLConnection
            conn.connectTimeout = 5_000
            conn.readTimeout = 5_000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0")
            conn.setRequestProperty("Referer", "https://www.bilibili.com/")
            val src = conn.inputStream.use { BitmapFactory.decodeStream(it) } ?: return@runCatching
            val target = 320
            val side = minOf(src.width, src.height)
            val sq = Bitmap.createBitmap(
                src,
                (src.width - side) / 2, (src.height - side) / 2, side, side,
            )
            val scaled = if (side > target) Bitmap.createScaledBitmap(sq, target, target, true) else sq
            val shaped = ShapeArt.maskCover(ctx, scaled, ExpShapes.Arch, target)
            FileOutputStream(coverFile(ctx)).use { shaped.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun loadCachedCover(ctx: Context): Bitmap? {
        val f = coverFile(ctx)
        if (!f.exists() || f.length() == 0L) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }
}

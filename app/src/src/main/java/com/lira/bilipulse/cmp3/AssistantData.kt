package com.lira.bilipulse.cmp3

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class BiliCard(
    val bvid: String,
    val title: String,
    val pic: String,
    val play: Long,
    val like: Long,
    val danmaku: Long,
)

data class FsCard(
    val caption: String,
    val cover: String,
    val views: Long,
    val paws: Long,
    val todayCount: Int,
    val todayViews: Long,
    val todayPaws: Long,
)

/**
 * 助理覆盖层的数据源。不走 WebView —— 长按电源键后要秒出，
 * 起一个 WebView 光初始化就得一两秒，这里纯 HTTP 更合适。
 */

data class BiliTotal(
    val follower: Long,
    val following: Long,
    val videos: Long,
    val views: Long,
    val likes: Long,
)

data class FsTotal(
    val follower: Long,
    val following: Long,
    val level: Long,
    val works: Long,
)

/** 跨平台热度条目。 */
data class HotItem(
    val platform: String,
    val title: String,
    val cover: String,
    val heat: Long,
    val heatUnit: String,
    val extra: Long,
    val extraUnit: String,
)

object AssistantData {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/126.0 Mobile Safari/537.36"

    suspend fun latestVideo(ctx: Context): BiliCard? = withContext(Dispatchers.IO) {
        val sp = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE)
        val mid = sp.getString("mid", "") ?: return@withContext null
        if (!Regex("\\d{1,20}").matches(mid)) return@withContext null
        val cookie = sp.getString("bili_cookie", "") ?: ""

        var bvid = ""
        var title = ""
        var pic = ""
        var play = 0L
        var dm = 0L

        runCatching {
            val body = get(
                "https://api.bilibili.com/x/space/arc/search?mid=$mid&ps=1&pn=1&order=pubdate",
                "https://space.bilibili.com/$mid", cookie,
            ) ?: return@runCatching
            val j = JSONObject(body)
            if (j.optInt("code") != 0) return@runCatching
            val v = j.optJSONObject("data")?.optJSONObject("list")
                ?.optJSONArray("vlist")?.optJSONObject(0) ?: return@runCatching
            bvid = v.optString("bvid", "")
            title = v.optString("title", "")
            pic = v.optString("pic", "")
            play = v.optLong("play", 0)
            dm = v.optLong("video_review", 0)
        }

        if (bvid.isEmpty()) {
            runCatching {
                val body = get(
                    "https://member.bilibili.com/x/web/archives?status=pubed&pn=1&ps=1",
                    "https://member.bilibili.com/", cookie,
                ) ?: return@runCatching
                val j = JSONObject(body)
                if (j.optInt("code") != 0) return@runCatching
                val a = j.optJSONObject("data")?.optJSONArray("arc_audits")
                    ?.optJSONObject(0)?.optJSONObject("Archive") ?: return@runCatching
                bvid = a.optString("bvid", "")
                title = a.optString("title", "")
                pic = a.optString("pic", "")
                val st = a.optJSONObject("stat")
                if (st != null) {
                    play = st.optLong("view", 0)
                    dm = st.optLong("danmaku", 0)
                }
            }
        }

        if (bvid.isEmpty()) return@withContext null

        var like = 0L
        runCatching {
            val body = get(
                "https://api.bilibili.com/x/web-interface/view?bvid=$bvid",
                "https://www.bilibili.com/", cookie,
            ) ?: return@runCatching
            val j = JSONObject(body)
            if (j.optInt("code") != 0) return@runCatching
            val st = j.optJSONObject("data")?.optJSONObject("stat") ?: return@runCatching
            like = st.optLong("like", 0)
            if (play == 0L) play = st.optLong("view", 0)
            if (dm == 0L) dm = st.optLong("danmaku", 0)
        }

        BiliCard(bvid, title, pic, play, like, dm)
    }

    suspend fun today(ctx: Context): FsCard? = withContext(Dispatchers.IO) {
        val sp = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE)
        val user = sp.getString("fs_user", "") ?: return@withContext null
        if (user.isBlank()) return@withContext null
        val body = get(
            "https://api.fursuit.tv/api/today/users/" + URLEncoder.encode(user, "UTF-8") +
                "?platform=web&limit=10",
            "https://fursuit.tv/", "",
        ) ?: return@withContext null
        val j = JSONObject(body)
        val arr = j.optJSONObject("data")?.optJSONArray("todays") ?: return@withContext null
        if (arr.length() == 0) return@withContext null

        var sumViews = 0L
        var sumPaws = 0L
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            sumViews += t.optLong("view_count", 0)
            sumPaws += t.optLong("paw_count", 0)
        }
        val first = arr.optJSONObject(0)
        var caption = first?.optString("caption_suffix", "") ?: ""
        if (caption.isBlank()) caption = first?.optString("caption", "") ?: ""
        var cover = first?.optJSONArray("image_urls")?.optString(0, "") ?: ""
        if (cover.isBlank()) cover = first?.optJSONArray("images")?.optJSONObject(0)
            ?.optString("url", "") ?: ""

        FsCard(
            caption = caption,
            cover = cover,
            views = first?.optLong("view_count", 0) ?: 0L,
            paws = first?.optLong("paw_count", 0) ?: 0L,
            todayCount = arr.length(),
            todayViews = sumViews,
            todayPaws = sumPaws,
        )
    }

    /** 账号总数据：粉丝 / 关注 / 稿件数 / 总播放 / 总获赞。 */
    suspend fun biliTotals(ctx: Context): BiliTotal? = withContext(Dispatchers.IO) {
        val sp = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE)
        val mid = sp.getString("mid", "") ?: return@withContext null
        if (!Regex("\\d{1,20}").matches(mid)) return@withContext null
        val cookie = sp.getString("bili_cookie", "") ?: ""

        var follower = 0L
        var following = 0L
        var videos = 0L
        var views = 0L
        var likes = 0L

        runCatching {
            val body = get("https://api.bilibili.com/x/relation/stat?vmid=$mid",
                "https://space.bilibili.com/$mid", cookie) ?: return@runCatching
            val d = JSONObject(body).optJSONObject("data") ?: return@runCatching
            follower = d.optLong("follower", 0)
            following = d.optLong("following", 0)
        }
        runCatching {
            val body = get("https://api.bilibili.com/x/space/navnum?mid=$mid",
                "https://space.bilibili.com/$mid", cookie) ?: return@runCatching
            videos = JSONObject(body).optJSONObject("data")?.optLong("video", 0) ?: 0
        }
        runCatching {
            val body = get("https://api.bilibili.com/x/space/upstat?mid=$mid",
                "https://space.bilibili.com/$mid", cookie) ?: return@runCatching
            val d = JSONObject(body).optJSONObject("data") ?: return@runCatching
            views = d.optJSONObject("archive")?.optLong("view", 0) ?: 0
            likes = d.optLong("likes", 0)
        }

        if (follower == 0L && following == 0L && videos == 0L && views == 0L && likes == 0L) {
            return@withContext null
        }
        BiliTotal(follower, following, videos, views, likes)
    }

    /** 兽频道账号总数据。 */
    suspend fun fsTotals(ctx: Context): FsTotal? = withContext(Dispatchers.IO) {
        val sp = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE)
        val user = sp.getString("fs_user", "") ?: return@withContext null
        if (user.isBlank()) return@withContext null
        val body = get(
            "https://api.fursuit.tv/api/users/" + URLEncoder.encode(user, "UTF-8"),
            "https://fursuit.tv/", "",
        ) ?: return@withContext null
        val d = JSONObject(body).optJSONObject("data") ?: return@withContext null
        FsTotal(
            follower = d.optLong("follower_count", d.optLong("followers_count", d.optLong("followers", 0))),
            following = d.optLong("following_count", d.optLong("followings_count", 0)),
            level = d.optLong("level", 0),
            works = d.optLong("dynamic_count", d.optLong("dynamics_count", d.optLong("posts_count", 0))),
        )
    }

    /** 最近 N 条 B 站投稿。 */
    suspend fun recentVideos(ctx: Context, ps: Int = 10): List<BiliCard> = withContext(Dispatchers.IO) {
        val sp = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE)
        val mid = sp.getString("mid", "") ?: return@withContext emptyList()
        if (!Regex("\\d{1,20}").matches(mid)) return@withContext emptyList()
        val cookie = sp.getString("bili_cookie", "") ?: ""

        val out = ArrayList<BiliCard>()
        runCatching {
            val body = get(
                "https://api.bilibili.com/x/space/arc/search?mid=$mid&ps=$ps&pn=1&order=click",
                "https://space.bilibili.com/$mid", cookie,
            ) ?: return@runCatching
            val arr = JSONObject(body).optJSONObject("data")?.optJSONObject("list")
                ?.optJSONArray("vlist") ?: return@runCatching
            for (i in 0 until arr.length()) {
                val v = arr.optJSONObject(i) ?: continue
                val bvid = v.optString("bvid", "")
                if (bvid.isEmpty()) continue
                out.add(
                    BiliCard(
                        bvid = bvid,
                        title = v.optString("title", ""),
                        pic = v.optString("pic", ""),
                        play = v.optLong("play", 0),
                        like = 0,
                        danmaku = v.optLong("video_review", 0),
                    ),
                )
            }
        }
        out
    }

    /** 兽频道最近的动态列表。 */
    suspend fun fsRecent(ctx: Context, limit: Int = 12): List<HotItem> = withContext(Dispatchers.IO) {
        val sp = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE)
        val user = sp.getString("fs_user", "") ?: return@withContext emptyList()
        if (user.isBlank()) return@withContext emptyList()
        val body = get(
            "https://api.fursuit.tv/api/today/users/" + URLEncoder.encode(user, "UTF-8") +
                "?platform=web&limit=$limit",
            "https://fursuit.tv/", "",
        ) ?: return@withContext emptyList()
        val arr = JSONObject(body).optJSONObject("data")?.optJSONArray("todays")
            ?: return@withContext emptyList()

        val out = ArrayList<HotItem>()
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            var cap = t.optString("caption_suffix", "")
            if (cap.isBlank()) cap = t.optString("caption", "")
            var cover = t.optJSONArray("image_urls")?.optString(0, "") ?: ""
            if (cover.isBlank()) cover = t.optJSONArray("images")?.optJSONObject(0)
                ?.optString("url", "") ?: ""
            out.add(
                HotItem(
                    platform = "兽频道",
                    title = cap.ifBlank { "无配文的动态" },
                    cover = cover,
                    heat = t.optLong("view_count", 0),
                    heatUnit = "浏览",
                    extra = t.optLong("paw_count", 0),
                    extraUnit = "获赞",
                ),
            )
        }
        out
    }

    private fun get(url: String, referer: String, cookie: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Referer", referer)
                setRequestProperty("Accept", "application/json, text/plain, */*")
                if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}

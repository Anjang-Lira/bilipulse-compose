package com.lira.bilipulse.cmp3.data

import org.json.JSONArray
import org.json.JSONObject

/** 一次刷新拿到的 UP 主数据。字段与原 Web 版 payload 一一对应。 */
data class Up(
    val mid: String = "",
    val name: String = "",
    val face: String = "",
    val sign: String = "",
    val level: Int = 0,
)

data class Stats(
    val fans: Long = 0,
    val following: Long = 0,
    val views: Long = 0,
    val likes: Long = 0,
    val danmaku: Long = 0,
    val archiveCount: Long = 0,
    val series: Long = 0,
)

data class Video(
    val bvid: String = "",
    val title: String = "",
    val pic: String = "",
    val play: Long = 0,
    val danmaku: Long = 0,
    val like: Long = 0,
    val duration: String = "",
    val date: String = "",
    val url: String = "",
)

data class Payload(
    val up: Up,
    val stats: Stats,
    val videos: List<Video>,
    val loggedIn: Boolean,
    val partial: Boolean,
    val failed: Boolean,
    val pageUrl: String,
)

private fun countOf(raw: String): Long {
    val s = raw.trim().replace(",", "").replace(" ", "")
    if (s.isEmpty()) return 0L
    return when {
        s.endsWith("万") || s.endsWith("w") || s.endsWith("W") ->
            ((s.dropLast(1).toDoubleOrNull() ?: 0.0) * 10_000).toLong()
        s.endsWith("亿") -> ((s.dropLast(1).toDoubleOrNull() ?: 0.0) * 100_000_000).toLong()
        else -> s.filter { it.isDigit() }.toLongOrNull() ?: 0L
    }
}

private fun JSONObject.longOrStr(key: String): Long {
    val o = opt(key)
    if (o is Number) return o.toLong()
    val raw = optString(key, "")
    val parsed = countOf(raw)
    return if (parsed > 0L) parsed else optLong(key, 0)
}

fun parsePayload(json: String): Payload? = try {
    val o = JSONObject(json)
    val arr = o.optJSONArray("videos") ?: JSONArray()
    val list = ArrayList<Video>(arr.length())
    for (i in 0 until arr.length()) {
        val v = arr.optJSONObject(i) ?: continue
        list.add(
            Video(
                bvid = v.optString("bvid"),
                title = v.optString("title"),
                pic = v.optString("pic"),
                play = v.longOrStr("play"),
                danmaku = v.longOrStr("danmaku"),
                like = v.longOrStr("like"),
                duration = v.optString("duration"),
                date = v.optString("date"),
                url = v.optString("url"),
            )
        )
    }
    Payload(
        up = Up(
            mid = o.optString("mid"),
            name = o.optString("name"),
            face = o.optString("face"),
            sign = o.optString("sign"),
            level = o.optInt("level"),
        ),
        stats = Stats(
            fans = o.optLong("fans"),
            following = o.optLong("following"),
            views = o.optLong("views"),
            likes = o.optLong("likes"),
            danmaku = o.optLong("danmaku"),
            archiveCount = o.optLong("archiveCount"),
            series = o.optLong("series"),
        ),
        videos = list,
        loggedIn = o.optBoolean("loggedIn"),
        partial = o.optBoolean("partial"),
        failed = o.optBoolean("failed"),
        pageUrl = o.optString("pageUrl"),
    )
} catch (e: Exception) {
    null
}

// ---------------------------------------------------------------- 兽频道

data class FsCharacter(
    val name: String = "",
    val species: String = "",
    val gender: String = "",
    val img: String = "",
)

data class FsToday(
    val id: Long = 0,
    val date: String = "",
    val caption: String = "",
    val cover: String = "",
    val views: Long = 0,
    val paws: Long = 0,
    val comments: Long = 0,
    val images: Int = 1,
    val url: String = "",
)

data class FsPayload(
    val ok: Boolean = false,
    val msg: String = "",
    val source: String = "",
    val username: String = "",
    val nickname: String = "",
    val avatar: String = "",
    val banner: String = "",
    val species: String = "",
    val location: String = "",
    val intro: String = "",
    val level: Int = 0,
    val views: Long = 0,
    val likes: Long = 0,
    val relationships: Long = 0,
    val joinedAt: String = "",
    val characters: List<FsCharacter> = emptyList(),
    val today: List<FsToday> = emptyList(),
    val todayViews: Long = 0,
    val todayPaws: Long = 0,
)

fun parseFs(json: String): FsPayload? = try {
    val o = JSONObject(json)
    val charsArr = o.optJSONArray("characters") ?: JSONArray()
    val chars = ArrayList<FsCharacter>()
    for (i in 0 until charsArr.length()) {
        val c = charsArr.optJSONObject(i) ?: continue
        chars.add(
            FsCharacter(
                name = c.optString("name"),
                species = c.optString("species"),
                gender = c.optString("gender"),
                img = c.optString("img"),
            )
        )
    }
    val todayArr = o.optJSONArray("today") ?: JSONArray()
    val today = ArrayList<FsToday>()
    for (i in 0 until todayArr.length()) {
        val t = todayArr.optJSONObject(i) ?: continue
        today.add(
            FsToday(
                id = t.optLong("id"),
                date = t.optString("date"),
                caption = t.optString("caption"),
                cover = t.optString("cover"),
                views = t.optLong("views"),
                paws = t.optLong("paws"),
                comments = t.optLong("comments"),
                images = t.optInt("images", 1),
                url = t.optString("url"),
            )
        )
    }
    FsPayload(
        ok = o.optBoolean("ok"),
        msg = o.optString("msg"),
        source = o.optString("source"),
        username = o.optString("username"),
        nickname = o.optString("nickname"),
        avatar = o.optString("avatar"),
        banner = o.optString("banner"),
        species = o.optString("species"),
        location = o.optString("location"),
        intro = o.optString("intro"),
        level = o.optInt("level"),
        views = o.optLong("views"),
        likes = o.optLong("likes"),
        relationships = o.optLong("relationships"),
        joinedAt = o.optString("joinedAt"),
        characters = chars,
        today = today,
        todayViews = o.optLong("todayViews"),
        todayPaws = o.optLong("todayPaws"),
    )
} catch (e: Exception) {
    null
}

/** 数字格式化：与 Web 版一致（1.2万 / 1.35亿）。 */
fun fmt(v: Long): String = when {
    v >= 100_000_000 -> trim(v / 100_000_000.0) + "亿"
    v >= 10_000 -> trim(v / 10_000.0) + "万"
    else -> v.toString()
}

private fun trim(d: Double): String {
    val s = String.format(java.util.Locale.US, "%.2f", d)
    return s.trimEnd('0').trimEnd('.')
}

fun fmtFull(v: Long): String {
    val s = v.toString()
    val sb = StringBuilder()
    var count = 0
    for (i in s.length - 1 downTo 0) {
        sb.append(s[i])
        count++
        if (count % 3 == 0 && i != 0) sb.append(',')
    }
    return sb.reverse().toString()
}

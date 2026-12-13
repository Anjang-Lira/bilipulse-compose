package com.lira.bilipulse.cmp3

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lira.bilipulse.FetchEngine
import com.lira.bilipulse.cmp3.data.FsPayload
import com.lira.bilipulse.cmp3.data.Payload
import com.lira.bilipulse.cmp3.data.parseFs
import com.lira.bilipulse.cmp3.data.parsePayload
import org.json.JSONObject

/** 一次粉丝数采样，用于趋势折线。 */
data class Sample(val at: Long, val fans: Long)

data class VideoDetail(
    val ok: Boolean = false,
    val msg: String = "",
    val title: String = "",
    val pic: String = "",
    val desc: String = "",
    val owner: String = "",
    val tname: String = "",
    val duration: Int = 0,
    val view: Long = 0,
    val danmaku: Long = 0,
    val reply: Long = 0,
    val favorite: Long = 0,
    val coin: Long = 0,
    val share: Long = 0,
    val like: Long = 0,
    val pubdate: Long = 0,
)

fun parseDetail(json: String): VideoDetail = try {
    val o = JSONObject(json)
    VideoDetail(
        ok = o.optBoolean("ok"),
        msg = o.optString("msg"),
        title = o.optString("title"),
        pic = o.optString("pic"),
        desc = o.optString("desc"),
        owner = o.optString("owner"),
        tname = o.optString("tname"),
        duration = o.optInt("duration"),
        view = o.optLong("view"),
        danmaku = o.optLong("danmaku"),
        reply = o.optLong("reply"),
        favorite = o.optLong("favorite"),
        coin = o.optLong("coin"),
        share = o.optLong("share"),
        like = o.optLong("like"),
        pubdate = o.optLong("pubdate"),
    )
} catch (e: Exception) {
    VideoDetail(ok = false, msg = "详情解析失败")
}

/**
 * 全部界面状态。数据层（FetchEngine）只通过 Listener 往里推，界面只读这里。
 * 这是标准的单向数据流：Engine → State → Compose。
 */
class AppState {

    var payload by mutableStateOf<Payload?>(null)
    var fs by mutableStateOf<FsPayload?>(null)
    var fsError by mutableStateOf<String?>(null)
    var notice by mutableStateOf<String?>(null)

    /** 最近一次「完整」刷新成功的时间（毫秒），以及这次刷新耗时（毫秒） */
    var refreshedAt by mutableStateOf(0L)
    var refreshMs by mutableStateOf(0L)
    /** 用户点刷新那一刻的 elapsedRealtime，用来算耗时 */
    var refreshStart by mutableStateOf(0L)
    var progress by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)

    var loggedIn by mutableStateOf(false)
    var fsLoggedIn by mutableStateOf(false)

    var mid by mutableStateOf("2")

    /** 后台自动刷新间隔（分钟），0 = 关闭 */
    var autoMin by mutableStateOf(0)

    /** 通知点进来要打开的稿件 / 页面，消费后置空 */
    var pendingBvid by mutableStateOf<String?>(null)
    var pendingPage by mutableStateOf<String?>(null)
    var history by mutableStateOf<List<Sample>>(emptyList())

    // 设置项
    var mode by mutableStateOf("auto")
    var fsEnabled by mutableStateOf(true)
    var fsUser by mutableStateOf("LiraOnEverywhere")
    var fsMode by mutableStateOf("auto")
    var dark by mutableStateOf(false)
    var dynamicColor by mutableStateOf(true)
    var dynamicColor by mutableStateOf(true)
    var dynamicColor by mutableStateOf(true)
    var dynamicColor by mutableStateOf(true)
    var dynamicColor by mutableStateOf(true)
    var dynamicColor by mutableStateOf(true)

    var detail by mutableStateOf<VideoDetail?>(null)
    var pendingFsLogin by mutableStateOf(false)

    fun listener(ctx: Context): FetchEngine.Listener = object : FetchEngine.Listener {
        override fun onPayload(json: String, partial: Boolean) {
            val p = parsePayload(json) ?: return
            payload = p
            // 车机侧（AutoMediaService）读的是这份缓存，不联网
            try {
                ctx.getSharedPreferences("bp", android.content.Context.MODE_PRIVATE).edit()
                    .putString("last_json", json).apply()
            } catch (e: Exception) {
            }
            // 车机侧（AutoMediaService）读的是这份缓存，不联网
            try {
                ctx.getSharedPreferences("bp", android.content.Context.MODE_PRIVATE).edit()
                    .putString("last_json", json).apply()
                // 顺手把封面裁好落盘，车机绑定服务时不用现场下载
                com.lira.bilipulse.cmp3.auto.CoverStore.prefetch(ctx, p)
            } catch (e: Exception) {
            }
            loading = false
            if (!partial) {
                progress = null
                refreshedAt = System.currentTimeMillis()
                refreshMs = if (refreshStart > 0L) android.os.SystemClock.elapsedRealtime() - refreshStart else 0L
                refreshStart = 0L
                ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit()
                    .putLong("refresh_at", refreshedAt).apply()
            }
            // 只在本地没有 uid 时才采纳接口返回值，避免把用户手填的 uid 冲掉
            if (p.up.mid.isNotEmpty() && (mid.isBlank() || mid == "2")) {
                mid = p.up.mid
                persist(ctx)
            }
            if (p.up.mid.isNotEmpty()) loadHistory(ctx, p.up.mid)
            recordSample(ctx, p)
        }

        override fun onNotice(text: String) {
            notice = text
            loading = false
            progress = null
        }

        override fun onProgress(text: String) {
            progress = text
            loading = true
        }

        override fun onVideoDetail(json: String) {
            detail = parseDetail(json)
        }

        override fun onFsProgress(text: String) {
            progress = text
            fsError = null
        }

        override fun onFsPayload(json: String) {
            val f = parseFs(json)
            if (f != null && f.ok) {
                fs = f
                try {
                    ctx.getSharedPreferences("bp", android.content.Context.MODE_PRIVATE).edit()
                        .putString("last_fs_json", json).apply()
                } catch (e: Exception) {
                }
                try {
                    ctx.getSharedPreferences("bp", android.content.Context.MODE_PRIVATE).edit()
                        .putString("last_fs_json", json).apply()
                } catch (e: Exception) {
                }
                fsError = null
                // 把已经拿到的兽频道数据回写给小组件/磁贴，避免它们再单独发 HTTP 撞验证页
                try {
                    ctx.getSharedPreferences("widget", android.content.Context.MODE_PRIVATE).edit()
                        .putLong("f_today", f.today.size.toLong())
                        .putLong("f_views", f.todayViews)
                        .putLong("f_paws", f.todayPaws)
                        .putLong("f_ok_at", System.currentTimeMillis())
                        .putInt("f_err", 0)
                        .putLong("at_fs", System.currentTimeMillis())
                        .apply()
                } catch (e: Exception) {
                }
            } else {
                fsError = f?.msg?.ifEmpty { "兽频道没有返回数据" } ?: "兽频道没有返回数据"
                fs = null
            }
            progress = null
        }

        override fun onLoginState(loggedIn: Boolean) {
            this@AppState.loggedIn = loggedIn
        }

        override fun onFsLoginState(loggedIn: Boolean) {
            fsLoggedIn = loggedIn
        }

        override fun onRequestLogin(fursuit: Boolean) {
            pendingFsLogin = fursuit
        }

        override fun onRequestOpenUrl(url: String) {
            try {
                val it = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(it)
            } catch (e: Exception) {
                notice = "无法打开链接"
            }
        }
    }

    private fun recordSample(ctx: Context, p: Payload) {
        val now = System.currentTimeMillis()
        val list = history.toMutableList()
        if (list.isNotEmpty() && now - list.last().at < 60_000L) {
            list[list.size - 1] = Sample(now, p.stats.fans)
        } else {
            list.add(Sample(now, p.stats.fans))
        }
        while (list.size > 24) list.removeAt(0)
        history = list
        try {
            ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit()
                .putString("hist_" + p.up.mid, list.joinToString(",") { "${it.at}:${it.fans}" })
                .apply()
        } catch (e: Exception) {
        }
    }

    fun loadHistory(ctx: Context, target: String) {
        try {
            val raw = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE)
                .getString("hist_" + target, "") ?: ""
            history = raw.split(",").mapNotNull { part ->
                val bits = part.split(":")
                if (bits.size != 2) null else {
                    val at = bits[0].toLongOrNull()
                    val fans = bits[1].toLongOrNull()
                    if (at == null || fans == null) null else Sample(at, fans)
                }
            }
        } catch (e: Exception) {
            history = emptyList()
        }
    }

    /** 从 SharedPreferences 恢复设置项（与 Web 版共用同一份 bp 命名空间）。 */
    fun restore(ctx: Context) {
        val sp = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE)
        val m = sp.getInt("mode", 0)
        mode = when (m) {
            1 -> "member"
            2 -> "space"
            3 -> "api"
            else -> "auto"
        }
        mid = sp.getString("mid", "2") ?: "2"
        autoMin = sp.getInt("auto_min", 0)
        fsEnabled = sp.getBoolean("fs_enabled", true)
        fsUser = sp.getString("fs_user", "LiraOnEverywhere") ?: "LiraOnEverywhere"
        fsMode = when (sp.getInt("fs_mode", 0)) {
            1 -> "api"
            2 -> "web"
            else -> "auto"
        }
        refreshedAt = sp.getLong("refresh_at", 0L)
        dark = sp.getBoolean("dark", false)
        dynamicColor = sp.getBoolean("dynamic_color", true)
        dynamicColor = sp.getBoolean("dynamic_color", true)
        dynamicColor = sp.getBoolean("dynamic_color", true)
        dynamicColor = sp.getBoolean("dynamic_color", true)
        dynamicColor = sp.getBoolean("dynamic_color", true)
        dynamicColor = sp.getBoolean("dynamic_color", true)
        loadHistory(ctx, mid)
    }

    fun persist(ctx: Context) {
        ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit()
            .putString("mid", mid)
            .putInt("auto_min", autoMin)
            .putInt(
                "mode",
                when (mode) {
                    "member" -> 1
                    "space" -> 2
                    "api" -> 3
                    else -> 0
                }
            )
            .putBoolean("fs_enabled", fsEnabled)
            .putString("fs_user", fsUser)
            .putInt("fs_mode", when (fsMode) { "api" -> 1; "web" -> 2; else -> 0 })
            .putBoolean("dark", dark)
            .putBoolean("dynamic_color", dynamicColor)
            .putBoolean("dynamic_color", dynamicColor)
            .putBoolean("dynamic_color", dynamicColor)
            .putBoolean("dynamic_color", dynamicColor)
            .putBoolean("dynamic_color", dynamicColor)
            .putBoolean("dynamic_color", dynamicColor)
            .apply()
    }
}

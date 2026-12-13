package com.lira.bilipulse.cmp3

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 后台定时检查：B 站新稿件、兽频道新动态。
 * 只做纯 HTTP，不启动 WebView —— 后台被系统冻结时 WebView 渲染不可靠。
 * 首次运行只记录“已知最新一条”，不打扰用户。
 */
class UpdateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                if (Scheduler.minutes(ctx) > 0) check(ctx)
            } catch (_: Throwable) {
            } finally {
                Scheduler.schedule(ctx)
                try {
                    pending.finish()
                } catch (_: Throwable) {
                }
            }
        }.start()
    }

    private fun check(ctx: Context) {
        val sp = ctx.getSharedPreferences(Scheduler.PREFS, Context.MODE_PRIVATE)
        val mid = sp.getString("mid", "") ?: ""
        if (mid.matches(Regex("\\d{1,20}"))) checkBili(ctx, sp)
        val fsOn = sp.getBoolean("fs_enabled", true)
        if (fsOn) checkFs(ctx, sp)
    }

    private fun checkBili(ctx: Context, sp: android.content.SharedPreferences) {
        val mid = sp.getString("mid", "") ?: return
        val cookie = sp.getString("bili_cookie", "") ?: ""
        var bvid = ""
        var title = ""

        // 通道 1：空间页投稿接口（最直接，但无 Cookie 时容易被 -799 风控）
        runCatching {
            val body = http(
                "https://api.bilibili.com/x/space/arc/search?mid=$mid&ps=5&pn=1&order=pubdate",
                "https://space.bilibili.com/$mid", cookie,
            )
            val j = body?.let { JSONObject(it) }
            if (j != null && j.optInt("code") == 0) {
                val f = j.optJSONObject("data")?.optJSONObject("list")
                    ?.optJSONArray("vlist")?.optJSONObject(0)
                if (f != null) {
                    bvid = f.optString("bvid", "")
                    title = f.optString("title", "")
                }
            }
        }

        // 通道 2：创作中心稿件列表（登录后最稳，和 App 里那条路径一致）
        if (bvid.isEmpty()) {
            runCatching {
                val body = http(
                    "https://member.bilibili.com/x/web/archives?status=pubed&pn=1&ps=5",
                    "https://member.bilibili.com/", cookie,
                )
                val j = body?.let { JSONObject(it) }
                if (j != null && j.optInt("code") == 0) {
                    val arr = j.optJSONObject("data")?.optJSONArray("arc_audits")
                    val a = arr?.optJSONObject(0)?.optJSONObject("Archive")
                    if (a != null) {
                        bvid = a.optString("bvid", "")
                        title = a.optString("title", "")
                    }
                }
            }
        }

        if (bvid.isEmpty()) return
        val last = sp.getString("last_bvid", "") ?: ""
        if (bvid == last) return
        sp.edit()
            .putString("last_bvid", bvid)
            .putLong("last_check", System.currentTimeMillis())
            .apply()
        if (last.isEmpty()) return
        Notif.postBili(ctx, title, bvid)
    }

    private fun checkFs(ctx: Context, sp: android.content.SharedPreferences) {
        val user = sp.getString("fs_user", "") ?: ""
        if (user.isBlank()) return
        val body = http(
            "https://api.fursuit.tv/api/today/users/" + URLEncoder.encode(user, "UTF-8") +
                "?platform=web&limit=5",
            "https://fursuit.tv/",
            "",
        ) ?: return
        val j = runCatching { JSONObject(body) }.getOrNull() ?: return
        val todays = j.optJSONObject("data")?.optJSONArray("todays") ?: return
        if (todays.length() == 0) return
        val first = todays.optJSONObject(0) ?: return
        val id = first.optLong("id", 0)
        if (id <= 0L) return
        val last = sp.getLong("last_fs_id", 0)
        if (id == last) return
        sp.edit().putLong("last_fs_id", id).apply()
        if (last == 0L) return
        var caption = first.optString("caption_suffix", "")
        if (caption.isBlank()) caption = first.optString("caption", "")
        Notif.postFs(ctx, caption)
    }

    private fun http(url: String, referer: String, cookie: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 12000
                requestMethod = "GET"
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36",
                )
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

/** 开机或应用更新后，把闹钟重新排上（AlarmManager 在重启后会清空）。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { Scheduler.schedule(context.applicationContext) }
    }
}

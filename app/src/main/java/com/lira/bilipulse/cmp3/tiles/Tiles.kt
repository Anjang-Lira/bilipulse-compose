package com.lira.bilipulse.cmp3.tiles

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import androidx.glance.appwidget.updateAll
import com.lira.bilipulse.cmp3.AssistantActivity
import com.lira.bilipulse.cmp3.MainActivity
import com.lira.bilipulse.cmp3.glance.FsGlance
import com.lira.bilipulse.cmp3.glance.GData
import com.lira.bilipulse.cmp3.glance.HotGlance
import com.lira.bilipulse.cmp3.glance.LatestGlance
import com.lira.bilipulse.cmp3.glance.StatsGlance
import com.lira.bilipulse.cmp3.widget.W
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* ================= 磁贴公共逻辑 =================
 * 1. 任何异常都不许抛到系统（抛出去就是「应用已停止运行」）；
 * 2. 起界面优先用 API 34 起推荐的 PendingIntent 版 startActivityAndCollapse；
 * 3. Tile 状态更新全部 post 到主线程；
 * 4. 磁贴只读本地缓存，只有刷新磁贴联网。 */

private const val TAG = "BiliPulseTile"
private const val REQ_PAGE = 1001
private const val REQ_ASSIST = 1002
private const val REQ_VIDEO = 1003

private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val main = Handler(Looper.getMainLooper())

private fun TileService.qsPrefs() = getSharedPreferences("widget", Context.MODE_PRIVATE)

private fun hhmm(at: Long): String =
    if (at <= 0L) "点一下拉取"
    else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))

private fun TileService.safeApplyState(state: Int, subtitle: String?) {
    main.post {
        runCatching {
            val t = qsTile ?: return@post
            t.state = state
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && subtitle != null) {
                t.subtitle = subtitle
            }
            t.updateTile()
        }.onFailure { Log.w(TAG, "updateTile failed: ${it.message}") }
    }
}

private fun TileService.safeToast(msg: String) {
    main.post { runCatching { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() } }
}

/** 磁贴一律先起「中转页」，由中转页再起目标页——最稳的一条路径 */
private fun bridgeIntent(ctx: Context, target: String, page: String? = null, bvid: String? = null): Intent =
    Intent(ctx, TileBridgeActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        putExtra(TileBridgeActivity.EXTRA_TARGET, target)
        if (page != null) putExtra(TileBridgeActivity.EXTRA_PAGE, page)
        if (bvid != null) putExtra(TileBridgeActivity.EXTRA_BVID, bvid)
    }

/** 兜底用的直连 Intent（中转页也起不来时才会走到） */
private fun directIntent(ctx: Context, page: String? = null, bvid: String? = null, assist: Boolean = false): Intent =
    if (assist) {
        Intent(ctx, AssistantActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    } else {
        Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (page != null) putExtra("open_page", page)
            if (bvid != null) putExtra("open_bvid", bvid)
        }
    }

/** 从磁贴拉起界面：PendingIntent(34+) → Intent(旧) → startActivity 三级降级 */
private fun TileService.launchFromTile(
    intent: Intent,
    fallback: Intent,
    requestCode: Int,
    fallbackHint: String,
) {
    val go = Runnable {
        var done = false
        if (Build.VERSION.SDK_INT >= 34) {
            done = runCatching {
                val pi = PendingIntent.getActivity(
                    this,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                @Suppress("DEPRECATION")
                startActivityAndCollapse(pi)
            }.onFailure { Log.w(TAG, "PI collapse failed: ${it.message}") }.isSuccess
        }
        if (!done) {
            done = runCatching {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }.onFailure { Log.w(TAG, "intent collapse failed: ${it.message}") }.isSuccess
        }
        if (!done) {
            done = runCatching { startActivity(intent) }
                .onFailure { Log.w(TAG, "plain start failed: ${it.message}") }.isSuccess
        }
        if (!done) {
            // 中转页起不来，最后直连目标页
            done = runCatching { startActivity(fallback) }
                .onFailure { Log.w(TAG, "fallback start failed: ${it.message}") }.isSuccess
        }
        if (!done) safeToast(fallbackHint)
    }
    if (isLocked) {
        runCatching { unlockAndRun(go) }.onFailure {
            Log.w(TAG, "unlockAndRun failed: ${it.message}")
            go.run()
        }
    } else {
        go.run()
    }
}

/* ================= ① 刷新数据 ================= */

class RefreshTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        runCatching {
            val at = listOf("stats", "latest", "fs", "hot").maxOf { qsPrefs().getLong("at_$it", 0L) }
            safeApplyState(Tile.STATE_INACTIVE, "更新于 " + hhmm(at))
        }
    }

    override fun onClick() {
        super.onClick()
        safeApplyState(Tile.STATE_ACTIVE, "正在拉取…")
        val ctx = applicationContext
        io.launch {
            val ok = runCatching {
                listOf("stats", "latest", "fs", "hot").forEach { GData.invalidate(ctx, it) }
                GData.stats(ctx)
                GData.latest(ctx)
                GData.fs(ctx)
                GData.hot(ctx)
                true
            }.onFailure { Log.w(TAG, "refresh failed: ${it.message}") }.getOrDefault(false)
            if (ok) {
                runCatching { StatsGlance().updateAll(ctx) }
                runCatching { LatestGlance().updateAll(ctx) }
                runCatching { FsGlance().updateAll(ctx) }
                runCatching { HotGlance().updateAll(ctx) }
            }
            safeApplyState(Tile.STATE_INACTIVE, if (ok) "刚刚更新" else "拉取失败，再点一次")
            runCatching {
                TileService.requestListeningState(ctx, ComponentName(ctx, RefreshTileService::class.java))
            }
        }
    }
}

/* ================= ② 数据速览 ================= */

class StatsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        runCatching {
            val q = qsPrefs()
            val fans = W.fmt(q.getLong("b_fans", 0L))
            val views = W.fmt(q.getLong("b_views", 0L))
            safeApplyState(Tile.STATE_INACTIVE, "粉丝 $fans · 播放 $views")
        }
    }

    override fun onClick() {
        super.onClick()
        launchFromTile(
            bridgeIntent(this, TileBridgeActivity.TARGET_PAGE, page = "total"),
            directIntent(this, page = "total"),
            REQ_PAGE,
            "打不开，先从桌面图标进一次 BiliPulse",
        )
    }
}

/* ================= ③ 兽频道今天 ================= */

class FsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        runCatching {
            val q = qsPrefs()
            val c = q.getLong("f_today", 0L)
            val v = W.fmt(q.getLong("f_views", 0L))
            val p = W.fmt(q.getLong("f_paws", 0L))
            val bad = q.getInt("f_err", 0) == 1
            safeApplyState(
                if (c > 0L && !bad) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE,
                if (bad) "源异常 · 上次 $c 条" else "今天 $c 条 · 浏览 $v · 赞 $p",
            )
        }
    }

    override fun onClick() {
        super.onClick()
        launchFromTile(
            bridgeIntent(this, TileBridgeActivity.TARGET_PAGE, page = "fs-today"),
            directIntent(this, page = "fs-today"),
            REQ_PAGE,
            "打不开，先从桌面图标进一次 BiliPulse",
        )
    }
}

/* ================= ④ 最新稿件 ================= */

class LatestTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        runCatching {
            val q = qsPrefs()
            val title = q.getString("l_title", null)?.takeIf { it.isNotBlank() }
            val play = W.fmt(q.getLong("l_play", 0L))
            safeApplyState(
                Tile.STATE_INACTIVE,
                if (title == null) "点一下打开" else "播放 $play · " + title.take(12),
            )
        }
    }

    override fun onClick() {
        super.onClick()
        val bvid = runCatching { qsPrefs().getString("l_bvid", null) }.getOrNull()
        launchFromTile(
            bridgeIntent(this, TileBridgeActivity.TARGET_VIDEO, bvid = bvid),
            directIntent(this, bvid = bvid),
            REQ_VIDEO,
            "打不开，先从桌面图标进一次 BiliPulse",
        )
    }
}

/* ================= ⑤ 数字助理 ================= */

class AssistTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        safeApplyState(Tile.STATE_INACTIVE, "猜你想看")
    }

    override fun onClick() {
        super.onClick()
        // 助理是独立 task 的浮层，锁屏时必须先解锁
        launchFromTile(
            bridgeIntent(this, TileBridgeActivity.TARGET_ASSIST),
            directIntent(this, assist = true),
            REQ_ASSIST,
            "助理没起来，请用小组件「猜你想看」唤起",
        )
    }
}

/* ================= 安装后请求系统刷新磁贴列表 ================= */

internal fun requestAllTiles(ctx: Context) {
    runCatching {
        listOf(
            RefreshTileService::class.java,
            StatsTileService::class.java,
            FsTileService::class.java,
            LatestTileService::class.java,
            AssistTileService::class.java,
        ).forEach { TileService.requestListeningState(ctx, ComponentName(ctx, it)) }
    }
}

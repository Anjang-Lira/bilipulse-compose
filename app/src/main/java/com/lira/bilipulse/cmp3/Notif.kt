package com.lira.bilipulse.cmp3

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

object Notif {

    private const val CHANNEL = "updates"

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val ch = NotificationChannel(CHANNEL, "新内容提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "UP 主发布新稿件、兽频道有新动态时提醒"
            enableLights(true)
        }
        nm.createNotificationChannel(ch)
    }

    private fun fire(ctx: Context, id: Int, title: String, body: String, intent: Intent) {
        runCatching {
            ensureChannel(ctx)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
            val pi = PendingIntent.getActivity(ctx, id, intent, flags)
            val n: Notification = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(id, n)
        }
    }

    private fun openIntent(ctx: Context, bvid: String?, page: String?): Intent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (bvid != null) putExtra("open_bvid", bvid)
            if (page != null) putExtra("open_page", page)
        }
        return i
    }

    /** 哔哩哔哩：点通知 → 视频页 + 该稿件的详情弹窗 */
    fun postBili(ctx: Context, title: String, bvid: String) {
        fire(
            ctx, 9101,
            "你貌似在哔哩哔哩发布了新内容",
            if (title.isBlank()) "有一条新稿件" else title,
            openIntent(ctx, bvid, "videos"),
        )
    }

    /** 兽频道：点通知 → 今天页 */
    fun postFs(ctx: Context, title: String) {
        fire(
            ctx, 9102,
            "你貌似在兽频道发布了新内容",
            if (title.isBlank()) "有一条新的今日动态" else title,
            openIntent(ctx, null, "fs-today"),
        )
    }
}

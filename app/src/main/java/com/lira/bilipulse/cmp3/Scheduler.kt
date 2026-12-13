package com.lira.bilipulse.cmp3

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * 后台检查的闹钟调度。
 * 间隔由 auto_min 决定（0 = 关闭），用 setAndAllowWhileIdle，
 * Doze 下系统仍会放行（会略有延迟，这是 Android 的机制，不是 bug）。
 */
object Scheduler {

    private const val REQ = 8801
    const val PREFS = "bp"
    const val KEY_MIN = "auto_min"

    fun minutes(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_MIN, 0)

    private fun pending(ctx: Context): PendingIntent {
        val i = Intent(ctx, UpdateReceiver::class.java)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(ctx, REQ, i, flags)
    }

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pending(ctx)
        am.cancel(pi)
        val min = minutes(ctx)
        if (min <= 0) return
        val at = System.currentTimeMillis() + min * 60_000L
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (_: Throwable) {
            try {
                am.set(AlarmManager.RTC_WAKEUP, at, pi)
            } catch (_: Throwable) {
            }
        }
    }

    fun setMinutes(ctx: Context, min: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_MIN, min).apply()
        schedule(ctx)
    }
}

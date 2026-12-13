package com.lira.bilipulse.cmp3.tiles

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import com.lira.bilipulse.cmp3.AssistantActivity
import com.lira.bilipulse.cmp3.MainActivity

/**
 * 磁贴专用中转页：磁贴只负责拉起这个「无界面 Activity」，
 * 真正的目标页由它在 Activity 语境里再启动一次。
 * 这样绕开了「Service 直接起 singleInstance 浮层」的各种机型差异，
 * 也是磁贴起界面最稳的一步（磁贴起的永远只是一个普通空 Activity）。
 */
class TileBridgeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = intent?.getStringExtra(EXTRA_TARGET).orEmpty()
        try {
            val go = when (target) {
                TARGET_ASSIST -> Intent(this, AssistantActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                TARGET_VIDEO -> Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    intent?.getStringExtra(EXTRA_BVID)?.let { putExtra("open_bvid", it) }
                }
                else -> Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra("open_page", intent?.getStringExtra(EXTRA_PAGE) ?: "overview")
                }
            }
            startActivity(go)
        } catch (t: Throwable) {
            Log.w("BiliPulseTile", "bridge start failed: ${t.message}")
            runCatching { Toast.makeText(this, "打不开目标页：" + t.message, Toast.LENGTH_SHORT).show() }
        } finally {
            finish()
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val EXTRA_TARGET = "tile_target"
        const val EXTRA_PAGE = "tile_page"
        const val EXTRA_BVID = "tile_bvid"
        const val TARGET_PAGE = "page"
        const val TARGET_VIDEO = "video"
        const val TARGET_ASSIST = "assist"
    }
}

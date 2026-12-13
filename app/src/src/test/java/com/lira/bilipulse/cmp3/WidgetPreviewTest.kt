package com.lira.bilipulse.cmp3

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.lira.bilipulse.R
import com.lira.bilipulse.cmp3.widget.W
import org.junit.Rule
import org.junit.Test

/** 四个桌面小组件的静态预览（RemoteViews 布局直接 inflate）。 */
class WidgetPreviewTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false),
        showSystemUi = false,
    )

    private fun px(dp: Int): Int =
        (dp * paparazzi.context.resources.displayMetrics.density).toInt()

    private fun card(
        layout: Int,
        wDp: Int,
        hDp: Int,
        dark: Boolean,
        fill: (View) -> Unit,
    ): View {
        val ctx = paparazzi.context
        val v: View = paparazzi.inflate(layout)
        val skin = if (dark) {
            W.Skin(0xFF1F2226.toInt(), 0xFF262A2F.toInt(), 0xFFE3E6EA.toInt(), 0xFFB9BFC7.toInt(), 0xFFA8C7FA.toInt(), 0x00000000)
        } else {
            W.Skin(0xFFFFFFFF.toInt(), 0xFFF0F4F9.toInt(), 0xFF1B1C1E.toInt(), 0xFF44474D.toInt(), 0xFF1A73E8.toInt(), 0x00000000)
        }
        v.findViewById<ImageView>(R.id.bg).setImageBitmap(
            W.cardBitmap(px(wDp), px(hDp), 28f, skin.card, skin.outline, ctx),
        )
        fill(v)
        v.layoutParams = LinearLayout.LayoutParams(px(wDp), px(hDp))
        return v
    }

    private fun t(v: View, id: Int, s: String, color: Int? = null) {
        v.findViewById<TextView>(id).apply {
            text = s
            if (color != null) setTextColor(color)
        }
    }

    @Test
    fun widgets() {
        val root = LinearLayout(paparazzi.context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#DCE8F5"))
                setPadding(px(16), px(24), px(16), px(24))
                val dm = paparazzi.context.resources.displayMetrics
                layoutParams = ViewGroup.LayoutParams(dm.widthPixels, dm.heightPixels)
            }
            val on = 0xFF1B1C1E.toInt()
            val var1 = 0xFF44474D.toInt()
            val acc = 0xFF1A73E8.toInt()

            root.addView(card(R.layout.widget_stats, 330, 158, false) { v ->
                t(v, R.id.t_title, "数据速览", on)
                t(v, R.id.t_refresh, "刷新", acc)
                t(v, R.id.t_v1, "4.1万", on); t(v, R.id.t_l1, "粉丝", var1)
                t(v, R.id.t_v2, "2067", on); t(v, R.id.t_l2, "播放", var1)
                t(v, R.id.t_v3, "0", on); t(v, R.id.t_l3, "获赞", var1)
                t(v, R.id.t_sub, "兽频道 · 关注 1.2万", var1)
            })
            root.addView(View(paparazzi.context).apply {
                layoutParams = LinearLayout.LayoutParams(1, px(16))
            })
            root.addView(card(R.layout.widget_latest, 330, 158, false) { v ->
                t(v, R.id.t_kicker, "哔哩哔哩 · 最新稿件", var1)
                t(v, R.id.t_refresh, "刷新", acc)
                t(v, R.id.t_title, "【兽兽绘】深夜的便利店，和一只会说话的猫", on)
                t(v, R.id.t_meta, "播放 1.2万 · 弹幕 86", var1)
                v.findViewById<ImageView>(R.id.img_cover).setBackgroundColor(0xFFDDD3E8.toInt())
            })
            root.addView(View(paparazzi.context).apply {
                layoutParams = LinearLayout.LayoutParams(1, px(16))
            })
            root.addView(card(R.layout.widget_fs, 168, 168, true) { v ->
                t(v, R.id.t_title, "兽频道 · 今天", 0xFFA8C7FA.toInt())
                t(v, R.id.t_refresh, "刷新", 0xFFA8C7FA.toInt())
                t(v, R.id.t_big, "24", 0xFFE3E6EA.toInt())
                t(v, R.id.t_m1, "488", 0xFFE3E6EA.toInt()); t(v, R.id.t_l1, "浏览", 0xFFB9BFC7.toInt())
                t(v, R.id.t_m2, "290", 0xFFE3E6EA.toInt()); t(v, R.id.t_l2, "获赞", 0xFFB9BFC7.toInt())
            })
            root.addView(View(paparazzi.context).apply {
                layoutParams = LinearLayout.LayoutParams(1, px(16))
            })
            root.addView(card(R.layout.widget_assistant, 330, 92, true) { v ->
                t(v, R.id.t_title, "猜你想看", 0xFFE3E6EA.toInt())
                t(v, R.id.t_sub, "点开直接唤起助理浮层", 0xFFB9BFC7.toInt())
                t(v, R.id.t_go, "→", 0xFFA8C7FA.toInt())
            })
        paparazzi.snapshot(root, "20-widgets")
    }
}

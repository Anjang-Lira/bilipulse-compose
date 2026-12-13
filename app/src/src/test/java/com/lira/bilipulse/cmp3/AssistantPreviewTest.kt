package com.lira.bilipulse.cmp3

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.lira.bilipulse.cmp3.ui.BiliPulseTheme
import org.junit.Rule
import org.junit.Test

/** 数字助理浮层的窄屏预览（393×851dp）。 */
class AssistantPreviewTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false),
        theme = "android:Theme.Material.Light.NoActionBar",
        showSystemUi = false,
    )

    /** 造一张渐变假封面，避免预览里等网络。 */
    private fun fakeCover(): ImageBitmap {
        val w = 320
        val h = 180
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint()
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0xFF2BA6A0.toInt(), 0xFF7FD3C8.toInt()),
            null,
            android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp.asImageBitmap()
    }

    /** 假装用户当时正在用的那个 App。 */
    @Composable
    private fun Behind() {
        Column(Modifier.fillMaxSize().background(Color(0xFFF7F5FA))) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 28.dp)
                    .height(56.dp)
                    .background(Color(0xFFE7E2F0), RoundedCornerShape(18.dp)),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp)
                    .height(150.dp)
                    .background(Color(0xFFEFEAF6), RoundedCornerShape(18.dp)),
            )
            Text(
                "（下层：用户当时正在用的 App）",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF8C8797),
                modifier = Modifier.padding(start = 20.dp, top = 18.dp),
            )
        }
    }


    /** 深色下的"下层 App"。 */
    @Composable
    private fun BehindDark() {
        Column(Modifier.fillMaxSize().background(Color(0xFF141218))) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 28.dp)
                    .height(56.dp)
                    .background(Color(0xFF2B2830), RoundedCornerShape(18.dp)),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp)
                    .height(150.dp)
                    .background(Color(0xFF232028), RoundedCornerShape(18.dp)),
            )
            Text(
                "（下层：用户当时正在用的 App）",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF8C8797),
                modifier = Modifier.padding(start = 20.dp, top = 18.dp),
            )
        }
    }

    private val biliBlocks = listOf(
        MdBlock.Head("最新一期"),
        MdBlock.Para("【宣传片】一款好看，易用的几何画板应该是长什么样的？"),
        MdBlock.Img("cover"),
        MdBlock.Head("数据快照"),
        MdBlock.Bullet(listOf("播放 **428**", "点赞 **271**", "弹幕 **3**")),
        MdBlock.Chart(
            "播放 / 点赞 / 弹幕 的量级对比",
            listOf("播放" to 428f, "点赞" to 271f, "弹幕" to 3f),
            "",
        ),
        MdBlock.Rule,
        MdBlock.Para("点赞率约 **63.3%**，这条的互动在同类里算好的，封面和标题大概率对了。"),
    )

    private val fsBlocks = listOf(
        MdBlock.Head("今天"),
        MdBlock.Para("今天的两张成片，晚点再补一张背影"),
        MdBlock.Img("cover"),
        MdBlock.Head("数据快照"),
        MdBlock.Bullet(listOf("今日动态 **24** 条", "浏览 **488**", "获赞 **290**")),
        MdBlock.Chart("今日浏览 / 获赞 对比", listOf("浏览" to 488f, "获赞" to 290f), ""),
        MdBlock.Rule,
        MdBlock.Para("每百次浏览约 **59.4** 个赞，这一波挺稳，继续保持这个选图。"),
    )

    @Test
    fun idlePhone() = paparazzi.snapshot(name = "10-assist-idle-phone") {
        BiliPulseTheme {
            Box(Modifier.fillMaxSize()) {
                Behind()
                AssistantOverlay(still = true)
            }
        }
    }

    @Test
    fun menuPhone() = paparazzi.snapshot(name = "16-assist-menu-phone") {
        BiliPulseTheme {
            Box(Modifier.fillMaxSize()) {
                Behind()
                AssistantOverlay(startMenu = true)
            }
        }
    }

    @Test
    fun sheetPhone() = paparazzi.snapshot(name = "11-assist-sheet-phone") {
        BiliPulseTheme {
            Box(Modifier.fillMaxSize()) {
                Behind()
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
                TopSheet(visible = true, onDismiss = {}) {
                    SheetContent(
                        steps = listOf("正在校验登录状态", "正在读取最新一期投稿", "正在补齐播放与互动数据"),
                        activeStep = 3,
                        done = true,
                        blocks = biliBlocks,
                        error = null,
                        animate = false,
                        images = mapOf("cover" to fakeCover()),
                        onOpen = {},
                    )
                }
            }
        }
    }

    @Test
    fun loadingPhone() = paparazzi.snapshot(name = "12-assist-loading-phone") {
        BiliPulseTheme {
            Box(Modifier.fillMaxSize()) {
                Behind()
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
                TopSheet(visible = true, onDismiss = {}) {
                    SheetContent(
                        steps = listOf("正在连接兽频道", "正在拉取今天的动态", "正在汇总浏览与获赞"),
                        activeStep = 1,
                        done = false,
                        blocks = emptyList(),
                        error = null,
                        animate = false,
                        onOpen = {},
                    )
                }
            }
        }
    }

    @Test
    fun sheetFsPhone() = paparazzi.snapshot(name = "13-assist-sheet-fs-phone") {
        BiliPulseTheme {
            Box(Modifier.fillMaxSize()) {
                Behind()
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
                TopSheet(visible = true, onDismiss = {}) {
                    SheetContent(
                        steps = listOf("正在连接兽频道", "正在拉取今天的动态", "正在汇总浏览与获赞"),
                        activeStep = 3,
                        done = true,
                        blocks = fsBlocks,
                        error = null,
                        animate = false,
                        images = mapOf("cover" to fakeCover()),
                        onOpen = {},
                    )
                }
            }
        }
    }

    @Test
    fun sheetDarkPhone() = paparazzi.snapshot(name = "14-assist-sheet-dark-phone") {
        BiliPulseTheme(dark = true) {
            Box(Modifier.fillMaxSize().background(Color(0xFF141218))) {
                BehindDark()
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
                TopSheet(visible = true, onDismiss = {}) {
                    SheetContent(
                        steps = listOf("正在校验登录状态", "正在读取最新一期投稿", "正在补齐播放与互动数据"),
                        activeStep = 3,
                        done = true,
                        blocks = biliBlocks,
                        error = null,
                        animate = false,
                        images = mapOf("cover" to fakeCover()),
                        onOpen = {},
                    )
                }
            }
        }
    }

    @Test
    fun idleDarkPhone() = paparazzi.snapshot(name = "15-assist-idle-dark-phone") {
        BiliPulseTheme(dark = true) {
            Box(Modifier.fillMaxSize().background(Color(0xFF141218))) {
                BehindDark()
                AssistantOverlay(still = true)
            }
        }
    }

    private val hotBlocks = listOf(
        MdBlock.Head("热门稿件 · 全部"),
        MdBlock.Para("按热度从高到低，取前 3 条。"),
        MdBlock.Img("cover"),
        MdBlock.Bullet(
            listOf(
                "1. [哔哩哔哩] 【宣传片】一款好看，易用的几何 — **428** 播放",
                "2. [兽频道] 今天的两张成片，晚点再补一张 — **488** 浏览",
                "3. [哔哩哔哩] 演示 Furry 自动剪辑工作流 — **312** 播放",
            ),
        ),
        MdBlock.Chart(
            "前 3 条的热度量级",
            listOf("今天的两张成片" to 488f, "【宣传片】一款" to 428f, "演示 Furry" to 312f),
            "",
        ),
        MdBlock.Rule,
        MdBlock.Para("最高的是 **今天的两张成片**（兽频道），488 浏览、290 获赞。这条的题材值得再做一个同系列的。"),
    )

    @Test
    fun hotPhone() = paparazzi.snapshot(name = "17-assist-hot-phone") {
        BiliPulseTheme {
            Box(Modifier.fillMaxSize()) {
                Behind()
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
                TopSheet(visible = true, onDismiss = {}) {
                    SheetContent(
                        steps = listOf("正在读取两个平台的稿件", "正在按热度排序", "正在整理成一句话"),
                        activeStep = 3,
                        done = true,
                        blocks = hotBlocks,
                        error = null,
                        animate = false,
                        images = mapOf("cover" to fakeCover()),
                        onOpen = {},
                    )
                }
            }
        }
    }

    private val hotBlocks = listOf(
        MdBlock.Head("热门稿件 · 全部"),
        MdBlock.Para("按热度从高到低，取前 3 条。"),
        MdBlock.Img("cover"),
        MdBlock.Bullet(
            listOf(
                "1. [哔哩哔哩] 【宣传片】一款好看，易用的几何 — **428** 播放",
                "2. [兽频道] 今天的两张成片，晚点再补一张 — **488** 浏览",
                "3. [哔哩哔哩] 演示 Furry 自动剪辑工作流 — **312** 播放",
            ),
        ),
        MdBlock.Chart(
            "前 3 条的热度量级",
            listOf("今天的两张成片" to 488f, "【宣传片】一款" to 428f, "演示 Furry" to 312f),
            "",
        ),
        MdBlock.Rule,
        MdBlock.Para("最高的是 **今天的两张成片**（兽频道），488 浏览、290 获赞。这条的题材值得再做一个同系列的。"),
    )

    @Test
    fun menuPhone() = paparazzi.snapshot(name = "16-assist-menu-phone") {
        BiliPulseTheme {
            Box(Modifier.fillMaxSize()) {
                Behind()
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
                TopSheet(visible = true, onDismiss = {}) {
                    SheetContent(
                        steps = emptyList(),
                        activeStep = 0,
                        done = false,
                        blocks = emptyList(),
                        error = null,
                        animate = false,
                        menu = {
                            SheetMenu(
                                hotOpen = true,
                                tag = "兽频道",
                                onTotal = {},
                                onToggleHot = {},
                                onTag = {},
                            )
                        },
                        onOpen = {},
                    )
                }
            }
        }
    }

    @Test
    fun hotPhone() = paparazzi.snapshot(name = "17-assist-hot-phone") {
        BiliPulseTheme {
            Box(Modifier.fillMaxSize()) {
                Behind()
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
                TopSheet(visible = true, onDismiss = {}) {
                    SheetContent(
                        steps = listOf("正在读取两个平台的稿件", "正在按热度排序", "正在整理成一句话"),
                        activeStep = 3,
                        done = true,
                        blocks = hotBlocks,
                        error = null,
                        animate = false,
                        images = mapOf("cover" to fakeCover()),
                        menu = { SheetMenu(true, "全部", {}, {}, {}) },
                        onOpen = {},
                    )
                }
            }
        }
    }
}

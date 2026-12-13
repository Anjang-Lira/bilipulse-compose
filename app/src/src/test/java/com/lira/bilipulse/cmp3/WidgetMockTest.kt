package com.lira.bilipulse.cmp3

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.lira.bilipulse.cmp3.glance.ExpShapes
import com.lira.bilipulse.cmp3.glance.ShapeArt
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import org.junit.Rule
import org.junit.Test

/**
 * 2.0.0 小组件版面近似预览。
 * Glance 只能在真机 RemoteViews 宿主里渲染，这里用等价的 Material 3 组件复刻版式，
 * 用于检查留白、字号层级、图标按钮比例，不作为真机截图。
 */
class WidgetMockTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 1440, screenHeight = 980, softButtons = false),
        theme = "android:Theme.Material.Light.NoActionBar",
        showSystemUi = false,
    )

    private val accent = Color(0xFFD3E3FD)
    private val onAccent = Color(0xFF041E49)
    private val base = Color(0xFFE1E2EC)
    private val onBase = Color(0xFF44474F)
    private val surface = Color(0xFFFFFFFF)
    private val bg = Color(0xFFCFE0EA)

    @Composable
    private fun WCard(
        modifier: Modifier = Modifier,
        title: String? = null,
        body: @Composable () -> Unit,
    ) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(28.dp),
            color = surface,
        ) {
            Column(Modifier.fillMaxSize()) {
                if (title != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Star, null, tint = Color(0xFF191C20), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Color(0xFF191C20))
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier.size(36.dp).background(base, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Star, null, tint = onBase, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Box(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 4.dp)) { body() }
            }
        }
    }

    @Composable
    private fun Metric(v: String, l: String, size: Int = 34) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(v, fontSize = size.sp, fontWeight = FontWeight.Medium, color = Color(0xFF191C20))
            Text(l, fontSize = 12.sp, color = Color(0xFF44474F))
        }
    }

    @Composable
    private fun Phone() {
        val ctx = LocalContext.current
        Column(
            modifier = Modifier.fillMaxSize().background(bg).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                WCard(Modifier.width(330.dp).height(150.dp), "数据速览") {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        Metric("45", "粉丝")
                        Metric("2085", "播放")
                        Metric("77", "获赞")
                    }
                }
                WCard(Modifier.width(330.dp).height(150.dp), "最新稿件") {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            bitmap = ShapeArt.blob(ctx, ExpShapes.Arch, "arch", onBase.toArgbLocal(), 76f).asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.size(76.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("【宣传片】一款好看、易用的几何画板应该是长什么样的？", fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, color = Color(0xFF191C20))
                            Spacer(Modifier.height(4.dp))
                            Text("播放 14 · 弹幕 0", fontSize = 12.sp, color = Color(0xFF44474F))
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                WCard(Modifier.width(180.dp).height(180.dp), "兽频道") {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("10", fontSize = 36.sp, fontWeight = FontWeight.Medium, color = Color(0xFF3F5F90))
                            Spacer(Modifier.width(4.dp))
                            Text("条", fontSize = 12.sp, color = Color(0xFF44474F))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Metric("538", "浏览", 15)
                            Spacer(Modifier.width(18.dp))
                            Metric("331", "获赞", 15)
                        }
                    }
                }
                WCard(Modifier.width(150.dp).height(76.dp)) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).background(accent, CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.size(44.dp).background(base, CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.size(44.dp).background(base, CircleShape))
                    }
                }
                WCard(Modifier.width(180.dp).height(180.dp)) {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Row {
                            Image(ShapeArt.tile(ctx, ExpShapes.Cookie4Sided, "c4", accent.toArgbLocal(), onAccent.toArgbLocal(), "总览", 70f, 12f).asImageBitmap(), null, Modifier.size(70.dp))
                            Spacer(Modifier.width(8.dp))
                            Image(ShapeArt.tile(ctx, ExpShapes.Clover4Leaf, "cl", base.toArgbLocal(), onBase.toArgbLocal(), "视频", 70f, 12f).asImageBitmap(), null, Modifier.size(70.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Image(ShapeArt.tile(ctx, ExpShapes.Sunny, "su", base.toArgbLocal(), onBase.toArgbLocal(), "兽频道", 70f, 10f).asImageBitmap(), null, Modifier.size(70.dp))
                            Spacer(Modifier.width(8.dp))
                            Image(ShapeArt.tile(ctx, ExpShapes.Burst, "bu", base.toArgbLocal(), onBase.toArgbLocal(), "助理", 70f, 12f).asImageBitmap(), null, Modifier.size(70.dp))
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                WCard(Modifier.width(330.dp).height(150.dp), "热门稿件") {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                        listOf("1  BiliPulse 宣传片" to "1.2万", "2  几何画板为什么好看" to "8600", "3  兽频道今日精选" to "5300").forEach { (t, p) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(t, fontSize = 13.sp, color = Color(0xFF191C20), modifier = Modifier.weight(1f), maxLines = 1)
                                Text(p, fontSize = 12.sp, color = Color(0xFF44474F))
                            }
                        }
                    }
                }
                WCard(Modifier.width(330.dp).height(76.dp)) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).background(accent, CircleShape))
                        Spacer(Modifier.width(10.dp))
                        repeat(3) {
                            Box(Modifier.size(44.dp).background(base, CircleShape))
                            Spacer(Modifier.width(10.dp))
                        }
                    }
                }
            }
        }
    }

    @Test
    fun widgetMock() {
        paparazzi.snapshot { MaterialTheme { Phone() } }
    }
}

private fun Color.toArgbLocal(): Int = android.graphics.Color.argb(alpha, red, green, blue)

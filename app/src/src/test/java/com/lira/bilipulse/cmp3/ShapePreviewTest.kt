package com.lira.bilipulse.cmp3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.lira.bilipulse.cmp3.glance.ExpShapes
import com.lira.bilipulse.cmp3.glance.ShapeArt
import org.junit.Rule
import org.junit.Test

/** 验证 M3 Expressive 形态真的能画出来（Glance 无法在 Paparazzi 里渲染，所以单独验形状）。 */
class ShapePreviewTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false),
        theme = "android:Theme.Material.Light.NoActionBar",
        showSystemUi = false,
    )

    private fun fakePhoto(px: Int = 320): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFF8FB8D0.toInt()
        c.drawRect(0f, 0f, px.toFloat(), px.toFloat(), p)
        p.color = 0xFF3D6E8F.toInt()
        c.drawCircle(px * 0.28f, px * 0.3f, px * 0.12f, p)
        p.color = 0xFFE9C46A.toInt()
        c.drawCircle(px * 0.72f, px * 0.65f, px * 0.2f, p)
        p.color = 0xFF2D4A63.toInt()
        c.drawRect(0f, px * 0.78f, px.toFloat(), px.toFloat(), p)
        return b
    }

    @Composable
    private fun Sheet() {
        val ctx = LocalContext.current
        val accent = 0xFFD3E3FD.toInt()
        val onAccent = 0xFF041E49.toInt()
        val base = 0xFFE1E2EC.toInt()
        val onBase = 0xFF44474F.toInt()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFCFE0EA))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("快捷条 4×1（Clover4 / Cookie4 / Sunny / Cookie6）")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(
                    bitmap = ShapeArt.tile(ctx, ExpShapes.Clover4Leaf, "clover", accent, onAccent, "助理", 40f, 11f).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
                Image(
                    bitmap = ShapeArt.tile(ctx, ExpShapes.Cookie4Sided, "cookie4", base, onBase, "总览", 40f, 11f).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
                Image(
                    bitmap = ShapeArt.tile(ctx, ExpShapes.Sunny, "sunny", base, onBase, "视频", 40f, 11f).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
                Image(
                    bitmap = ShapeArt.tile(ctx, ExpShapes.Cookie6Sided, "cookie6", base, onBase, "兽频道", 40f, 9f).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
            }

            Text("四宫格 2×2")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(
                    bitmap = ShapeArt.tile(ctx, ExpShapes.Cookie4Sided, "cookie4", accent, onAccent, "总览", 64f, 12f).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                )
                Image(
                    bitmap = ShapeArt.tile(ctx, ExpShapes.Clover4Leaf, "clover", base, onBase, "视频", 64f, 12f).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(
                    bitmap = ShapeArt.tile(ctx, ExpShapes.Sunny, "sunny", base, onBase, "兽频道", 64f, 10f).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                )
                Image(
                    bitmap = ShapeArt.tile(ctx, ExpShapes.Burst, "burst", base, onBase, "助理", 64f, 12f).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                )
            }

            Text("封面 Arch 裁切（Google 照片类 widget 做法）")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    bitmap = ShapeArt.maskCover(ctx, fakePhoto(), ExpShapes.Arch, 200).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(100.dp),
                )
                Image(
                    bitmap = ShapeArt.maskCover(ctx, fakePhoto(), ExpShapes.Clover4Leaf, 200).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(100.dp),
                )
                Image(
                    bitmap = ShapeArt.maskCover(ctx, fakePhoto(), ExpShapes.Sunny, 200).asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(100.dp),
                )
            }
        }
    }

    @Test
    fun shapes() {
        paparazzi.snapshot { Sheet() }
    }
}

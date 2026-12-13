package com.lira.bilipulse.cmp3.glance

import android.content.Context
import android.os.Build
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import kotlinx.coroutines.withTimeout
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.graphics.shapes.RoundedPolygon
import com.lira.bilipulse.R
import com.lira.bilipulse.cmp3.AssistantActivity
import com.lira.bilipulse.cmp3.MainActivity
import com.lira.bilipulse.cmp3.widget.W

/* ================= 主题：系统动态取色（Material You） ================= */

internal fun colorsOf(ctx: Context): androidx.glance.color.ColorProviders {
    val light =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicLightColorScheme(ctx) else lightColorScheme()
    val dark =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicDarkColorScheme(ctx) else darkColorScheme()
    return ColorProviders(light = light, dark = dark)
}

/* ================= M3 字阶（数字 Bold、标题 Bold、标签 Medium，层次分明） ================= */

private object Type {
    val number = 42.sp      // 主数字
    val numberMid = 34.sp
    val numberSm = 26.sp
    val title = 17.sp       // 小组件标题
    val itemTitle = 15.sp   // 列表项标题
    val label = 12.sp       // 指标标签
    val meta = 12.sp        // 辅助信息
}

/* ================= 尺寸桶 ================= */

private val WIDE = setOf(DpSize(250.dp, 110.dp), DpSize(340.dp, 150.dp), DpSize(440.dp, 200.dp))
private val SQUARE = setOf(DpSize(110.dp, 110.dp), DpSize(180.dp, 180.dp), DpSize(300.dp, 300.dp))
private val BAR = setOf(DpSize(190.dp, 62.dp), DpSize(300.dp, 76.dp), DpSize(420.dp, 92.dp))

private data class Fit(val w: Dp, val h: Dp) {
    val narrow: Boolean get() = w.value < 210f
    val tall: Boolean get() = h.value >= 145f
    val big: Boolean get() = w.value >= 300f && h.value >= 150f
    val hasHeader: Boolean get() = tall || w.value >= 240f
}

@Composable
private fun fitOf(): Fit {
    val s = LocalSize.current
    return Fit(s.width, s.height)
}

/* ================= 自绘标题栏：固定 48dp，图标 20dp，刷新固定 34dp（不再溢出卡片） ================= */

@Composable
private fun WHeader(title: String, iconRes: Int, refresh: Action) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(48.dp).padding(16.dp, 0.dp, 12.dp, 0.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = null,
            modifier = GlanceModifier.size(20.dp),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
        )
        Spacer(GlanceModifier.width(10.dp))
        Text(
            text = title,
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                fontSize = Type.title,
                fontWeight = FontWeight.Bold,
                color = GlanceTheme.colors.onSurface,
            ),
        )
        Box(
            modifier = GlanceModifier
                .size(34.dp)
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(17.dp)
                .clickable(refresh),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_wp_refresh),
                contentDescription = "刷新",
                modifier = GlanceModifier.size(18.dp),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
            )
        }
    }
}

@Composable
private fun Shell(
    modifier: GlanceModifier = GlanceModifier,
    title: String? = null,
    icon: Int = R.drawable.ic_wp_stats,
    refresh: Action? = null,
    content: @Composable () -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        titleBar = {
            if (title != null && refresh != null) WHeader(title, icon, refresh)
        },
        backgroundColor = GlanceTheme.colors.widgetBackground,
        horizontalPadding = 0.dp,
        content = { content() },
    )
}

/* ================= 指标 ================= */

@Composable
private fun Metric(value: String, label: String, numberSize: TextUnit, modifier: GlanceModifier = GlanceModifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = value,
            maxLines = 1,
            style = TextStyle(
                fontSize = numberSize,
                fontWeight = FontWeight.Bold,
                color = GlanceTheme.colors.onSurface,
                textAlign = TextAlign.Center,
            ),
        )
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                fontSize = Type.label,
                fontWeight = FontWeight.Medium,
                color = GlanceTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

/* ================= M3 Expressive 形状底板（形状真的用在组件上） ================= */

@Composable
private fun ShapeSlab(
    poly: RoundedPolygon,
    key: String,
    text: String,
    bg: Color,
    fg: Color,
    sizeDp: Float,
    textSp: Float,
    modifier: GlanceModifier = GlanceModifier,
    action: Action? = null,
) {
    val bmp = ShapeArt.tile(LocalContext.current, poly, key, bg.toArgbInt(), fg.toArgbInt(), text, sizeDp, textSp)
    var m = modifier.size(sizeDp.dp)
    if (action != null) m = m.clickable(action)
    Image(provider = ImageProvider(bmp), contentDescription = text, modifier = m)
}

/* ================= 跳转 ================= */

private fun openPage(page: String): Action =
    actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>("open_page") to page))

private fun openVideo(bvid: String?): Action =
    actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>("open_bvid") to (bvid ?: "")))

private fun openAssistant(): Action = actionStartActivity<AssistantActivity>()

/* ================= 小组件兜底：数据拿不到也要先把卡片画出来 ================= */

/** 拿数据失败不抛给 Glance（抛了系统只会显示“无法加载小组件”，什么原因都看不到）。 */
private suspend fun <T> guarded(ms: Long = 7000, block: suspend () -> T): Pair<T?, String?> =
    try {
        withTimeout(ms) { block() } to null
    } catch (t: Throwable) {
        null to (t.message ?: t.javaClass.simpleName)
    }

private suspend fun GlanceAppWidget.failContent(title: String?, icon: Int, err: String?) {
    val msg = err ?: "未知原因"
    provideContent { GlanceTheme(colors = colorsOf(LocalContext.current)) { FailCard(title, icon, msg) } }
}

@Composable
private fun FailCard(title: String?, icon: Int, msg: String) {
    Shell(modifier = GlanceModifier.fillMaxSize(), title = title, icon = icon) {
        Text(
            text = "小组件没拿到数据\n$msg",
            maxLines = 4,
            modifier = GlanceModifier.padding(16.dp, 0.dp, 16.dp, 12.dp),
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                color = GlanceTheme.colors.onSurfaceVariant,
            ),
        )
    }
}

/* ================= ① 数据速览 ================= */

class StatsGlance : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(WIDE)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (data, err) = guarded { GData.stats(context) }
        if (data == null) {
            failContent("数据速览", R.drawable.ic_wp_stats, err)
            return
        }
        val d = data
        provideContent {
            val fit = fitOf()
            val ctx = LocalContext.current
            val cols = if (fit.narrow) 2 else 3
            val availW = fit.w.value - 32f
            val availH = fit.h.value - (if (fit.hasHeader) 48f else 0f) - 24f
            val cell = availW / cols
            val slab = minOf(cell - 10f, availH - 20f, 116f).coerceAtLeast(48f)
            val numSp = (slab * 0.26f).coerceIn(14f, 32f)
            val accent = GlanceTheme.colors.primaryContainer.getColor(ctx)
            val onAccent = GlanceTheme.colors.onPrimaryContainer.getColor(ctx)
            val base = GlanceTheme.colors.surfaceVariant.getColor(ctx)
            val onBase = GlanceTheme.colors.onSurfaceVariant.getColor(ctx)
            GlanceTheme(colors = colorsOf(context)) {
                Shell(
                    modifier = GlanceModifier.clickable(openPage("total")),
                    title = if (fit.hasHeader) "数据速览" else null,
                    icon = R.drawable.ic_wp_stats,
                    refresh = actionRunCallback<StatsRefresh>(),
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxSize().padding(16.dp, 0.dp, 16.dp, 12.dp),
                        verticalAlignment = Alignment.Vertical.CenterVertically,
                    ) {
                        StatCell("s_fans", d.fans, "粉丝", ExpShapes.Cookie4Sided, accent, onAccent, slab, numSp, GlanceModifier.defaultWeight())
                        StatCell("s_views", d.views, "播放", ExpShapes.Clover4Leaf, base, onBase, slab, numSp, GlanceModifier.defaultWeight())
                        if (cols == 3) StatCell("s_likes", d.likes, "获赞", ExpShapes.Sunny, base, onBase, slab, numSp, GlanceModifier.defaultWeight())
                    }
                }
            }
        }
    }
}

@Composable
internal fun StatCell(
    key: String,
    value: String,
    label: String,
    poly: RoundedPolygon,
    bg: Color,
    fg: Color,
    sizeDp: Float,
    textSp: Float,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(modifier, horizontalAlignment = Alignment.Horizontal.CenterHorizontally) {
        ShapeSlab(poly, key, value, bg, fg, sizeDp, textSp)
        Spacer(GlanceModifier.height(6.dp))
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                fontSize = Type.label,
                fontWeight = FontWeight.Medium,
                color = GlanceTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

class StatsRefresh : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        GData.invalidate(context, "stats")
        StatsGlance().update(context, glanceId)
    }
}

class StatsReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StatsGlance()
}

/* ================= ② 最新稿件 ================= */

class LatestGlance : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(WIDE)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (data, err) = guarded { GData.latest(context) }
        if (data == null) {
            failContent("最新稿件", R.drawable.ic_wp_latest, err)
            return
        }
        val d = data
        provideContent {
            val fit = fitOf()
            val ctx = LocalContext.current
            val cover = when {
                fit.big -> 96.dp
                fit.tall -> 84.dp
                else -> 62.dp
            }
            GlanceTheme(colors = colorsOf(context)) {
                Shell(
                    modifier = GlanceModifier.clickable(openVideo(d.bvid)),
                    title = if (fit.hasHeader) "最新稿件" else null,
                    icon = R.drawable.ic_wp_latest,
                    refresh = actionRunCallback<LatestRefresh>(),
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxSize().padding(16.dp, 0.dp, 16.dp, 12.dp),
                        verticalAlignment = Alignment.Vertical.CenterVertically,
                    ) {
                        if (d.cover != null) {
                            Image(
                                provider = ImageProvider(d.cover),
                                contentDescription = null,
                                modifier = GlanceModifier.size(cover),
                            )
                        } else {
                            Image(
                                provider = ImageProvider(
                                    ShapeArt.blob(
                                        ctx, ExpShapes.Arch, "arch_ph",
                                        GlanceTheme.colors.surfaceVariant.getColor(ctx).toArgbInt(),
                                        cover.value,
                                    )
                                ),
                                contentDescription = null,
                                modifier = GlanceModifier.size(cover),
                            )
                        }
                        Spacer(GlanceModifier.width(14.dp))
                        Column(modifier = GlanceModifier.defaultWeight()) {
                            Text(
                                text = d.title,
                                maxLines = if (fit.tall) 2 else 1,
                                style = TextStyle(
                                    fontSize = if (fit.big) 16.sp else Type.itemTitle,
                                    fontWeight = FontWeight.Bold,
                                    color = GlanceTheme.colors.onSurface,
                                ),
                            )
                            Spacer(GlanceModifier.height(6.dp))
                            Text(
                                text = d.meta,
                                maxLines = 1,
                                style = TextStyle(
                                    fontSize = Type.meta,
                                    fontWeight = FontWeight.Medium,
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

class LatestRefresh : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        GData.invalidate(context, "latest")
        LatestGlance().update(context, glanceId)
    }
}

class LatestReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LatestGlance()
}

/* ================= ③ 兽频道 · 今天（大数字落在 Sunny 形态上） ================= */

class FsGlance : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(SQUARE)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (data, err) = guarded { GData.fs(context) }
        if (data == null) {
            failContent("兽频道今天", R.drawable.ic_wp_fs, err)
            return
        }
        val d = data
        provideContent {
            val fit = fitOf()
            val ctx = LocalContext.current
            val headerH = if (fit.tall) 48f else 0f
            val showSub = fit.h.value >= 205f
            val subH = if (showSub) 54f else 0f
            // 数字板块吃掉全部剩余高度，元素不再「出奇地小」
            val slab = minOf(fit.w.value - 32f, fit.h.value - headerH - subH - 34f)
                .coerceIn(84f, 156f)
            val numSp = (slab * 0.36f).coerceIn(26f, 50f)
            val accent = GlanceTheme.colors.primaryContainer.getColor(ctx)
            val onAccent = GlanceTheme.colors.onPrimaryContainer.getColor(ctx)
            GlanceTheme(colors = colorsOf(context)) {
                Shell(
                    modifier = GlanceModifier.clickable(openPage("fs-today")),
                    title = if (fit.tall) "兽频道" else null,
                    icon = R.drawable.ic_wp_fs,
                    refresh = actionRunCallback<FsRefresh>(),
                ) {
                    Column(
                        modifier = GlanceModifier.fillMaxSize().padding(14.dp, 0.dp, 14.dp, 10.dp),
                        verticalAlignment = Alignment.Vertical.CenterVertically,
                        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                    ) {
                        ShapeSlab(ExpShapes.Sunny, "fs_count", d.count, accent, onAccent, slab, numSp)
                        Spacer(GlanceModifier.height(4.dp))
                        Text(
                            text = if (d.stale) "数据源异常 · 显示上次值" else "今天新增",
                            maxLines = 1,
                            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurfaceVariant),
                        )
                        if (showSub) {
                            Spacer(GlanceModifier.height(10.dp))
                            Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                                Metric(d.views, "浏览", 24.sp)
                                Spacer(GlanceModifier.width(30.dp))
                                Metric(d.paws, "获赞", 24.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

class FsRefresh : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        GData.invalidate(context, "fs")
        FsGlance().update(context, glanceId)
    }
}

class FsReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FsGlance()
}

/* ================= ④ 助理 ================= */

class AssistantGlance : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(BAR)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val fit = fitOf()
            GlanceTheme(colors = colorsOf(context)) {
                Shell {
                    Row(
                        modifier = GlanceModifier.fillMaxSize().padding(14.dp, 6.dp, 14.dp, 6.dp),
                        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                        verticalAlignment = Alignment.Vertical.CenterVertically,
                    ) {
                        CircleIconButton(
                            imageProvider = ImageProvider(R.drawable.ic_wp_assist),
                            contentDescription = "助理",
                            onClick = openAssistant(),
                            backgroundColor = GlanceTheme.colors.primaryContainer,
                            contentColor = GlanceTheme.colors.onPrimaryContainer,
                        )
                        Spacer(GlanceModifier.width(12.dp))
                        CircleIconButton(
                            imageProvider = ImageProvider(R.drawable.ic_wp_overview),
                            contentDescription = "总览",
                            onClick = openPage("overview"),
                            backgroundColor = GlanceTheme.colors.surfaceVariant,
                            contentColor = GlanceTheme.colors.onSurfaceVariant,
                        )
                        if (!fit.narrow) {
                            Spacer(GlanceModifier.width(12.dp))
                            CircleIconButton(
                                imageProvider = ImageProvider(R.drawable.ic_wp_video),
                                contentDescription = "视频",
                                onClick = openPage("videos"),
                                backgroundColor = GlanceTheme.colors.surfaceVariant,
                                contentColor = GlanceTheme.colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

class AssistantReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AssistantGlance()
}

/* ================= ⑤ 快捷启动条 ================= */

class ShortcutGlance : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(BAR)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme(colors = colorsOf(context)) {
                Shell {
                    Row(
                        modifier = GlanceModifier.fillMaxSize().padding(14.dp, 6.dp, 14.dp, 6.dp),
                        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                        verticalAlignment = Alignment.Vertical.CenterVertically,
                    ) {
                        CircleIconButton(
                            imageProvider = ImageProvider(R.drawable.ic_wp_overview),
                            contentDescription = "总览",
                            onClick = openPage("overview"),
                            backgroundColor = GlanceTheme.colors.primaryContainer,
                            contentColor = GlanceTheme.colors.onPrimaryContainer,
                        )
                        Spacer(GlanceModifier.width(12.dp))
                        CircleIconButton(
                            imageProvider = ImageProvider(R.drawable.ic_wp_video),
                            contentDescription = "视频",
                            onClick = openPage("videos"),
                            backgroundColor = GlanceTheme.colors.surfaceVariant,
                            contentColor = GlanceTheme.colors.onSurfaceVariant,
                        )
                        Spacer(GlanceModifier.width(12.dp))
                        CircleIconButton(
                            imageProvider = ImageProvider(R.drawable.ic_wp_fs),
                            contentDescription = "兽频道",
                            onClick = openPage("fs-today"),
                            backgroundColor = GlanceTheme.colors.surfaceVariant,
                            contentColor = GlanceTheme.colors.onSurfaceVariant,
                        )
                        Spacer(GlanceModifier.width(12.dp))
                        CircleIconButton(
                            imageProvider = ImageProvider(R.drawable.ic_wp_hot),
                            contentDescription = "热门",
                            onClick = openPage("videos"),
                            backgroundColor = GlanceTheme.colors.surfaceVariant,
                            contentColor = GlanceTheme.colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

class ShortcutReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShortcutGlance()
}

/* ================= ⑦ 热门稿件（序号用 Cookie 形态） ================= */

class HotGlance : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(WIDE)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (list, err) = guarded { GData.hot(context) }
        if (list == null) {
            failContent("热门稿件", R.drawable.ic_wp_hot, err)
            return
        }
        val items = list
        provideContent {
            val fit = fitOf()
            val ctx = LocalContext.current
            val badge = if (fit.tall) 26f else 22f
            val accent = GlanceTheme.colors.primaryContainer.getColor(ctx)
            val onAccent = GlanceTheme.colors.onPrimaryContainer.getColor(ctx)
            val base = GlanceTheme.colors.surfaceVariant.getColor(ctx)
            val onBase = GlanceTheme.colors.onSurfaceVariant.getColor(ctx)
            GlanceTheme(colors = colorsOf(context)) {
                Shell(
                    title = if (fit.hasHeader) "热门稿件" else null,
                    icon = R.drawable.ic_wp_hot,
                    refresh = actionRunCallback<HotRefresh>(),
                ) {
                    Column(
                        modifier = GlanceModifier.fillMaxSize().padding(16.dp, 0.dp, 16.dp, 12.dp),
                        verticalAlignment = Alignment.Vertical.CenterVertically,
                    ) {
                        if (items.isEmpty()) {
                            Text(
                                text = "还没有数据，点右上角刷新",
                                maxLines = 1,
                                style = TextStyle(fontSize = Type.meta, color = GlanceTheme.colors.onSurfaceVariant),
                            )
                        }
                        val show = when {
                            fit.h.value >= 180f -> 3
                            fit.h.value >= 150f -> 2
                            else -> 1
                        }
                        items.take(show).forEachIndexed { i, e ->
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .clickable(openVideo(e.bvid))
                                    .padding(0.dp, 4.dp, 0.dp, 4.dp),
                                verticalAlignment = Alignment.Vertical.CenterVertically,
                            ) {
                                ShapeSlab(
                                    ExpShapes.Cookie4Sided,
                                    "rank$i",
                                    "${i + 1}",
                                    if (i == 0) accent else base,
                                    if (i == 0) onAccent else onBase,
                                    badge,
                                    12f,
                                )
                                Spacer(GlanceModifier.width(10.dp))
                                Text(
                                    text = e.title,
                                    maxLines = 1,
                                    modifier = GlanceModifier.defaultWeight(),
                                    style = TextStyle(
                                        fontSize = Type.itemTitle,
                                        fontWeight = FontWeight.Medium,
                                        color = GlanceTheme.colors.onSurface,
                                    ),
                                )
                                Spacer(GlanceModifier.width(10.dp))
                                Text(
                                    text = W.fmt(e.play),
                                    maxLines = 1,
                                    style = TextStyle(
                                        fontSize = Type.meta,
                                        fontWeight = FontWeight.Medium,
                                        color = GlanceTheme.colors.onSurfaceVariant,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

class HotRefresh : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        GData.invalidate(context, "hot")
        HotGlance().update(context, glanceId)
    }
}

class HotReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HotGlance()
}

/* ================= 小工具 ================= */

private fun Color.toArgbInt(): Int = toArgb()

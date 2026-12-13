package com.lira.bilipulse.cmp3

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lira.bilipulse.cmp3.data.fmt
import com.lira.bilipulse.cmp3.ui.BiliPulseTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 数字助理覆盖层。
 * 透明窗口 + 独立 task，浮在用户当前界面之上，不把 BiliPulse 主窗口带出来。
 * 画面只有：左上角关闭、右下角几个建议胶囊；抽屉里还有一层二级菜单
 * （总数据 / 热门稿件 · 三个 tag），每次点都重新抓一遍再流式输出。
 */
class AssistantActivity : ComponentActivity() {

    private var pendingAction: (() -> Unit)? = null
    private val reqAuth = 431

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sp = getSharedPreferences("bp", MODE_PRIVATE)

        // 锁屏呼出（需要在设置里过一次身份验证才会打开这一项）
        if (sp.getBoolean("assist_lockscreen", false)) {
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
        }

        // 浮层也走边到边，系统栏透明，只让状态栏和导航栏图标跟着深色走
        edgeToEdgeBars(sp.getBoolean("dark", false))
        onBackPressedDispatcher.addCallback(this) { finish() }
        setContent {
            // 深色：设置里开了强制深色，或者系统本身就是深色
            val dark = sp.getBoolean("dark", false) || isSystemInDarkTheme()
            BiliPulseTheme(
                dark = dark,
                dynamic = sp.getBoolean("dynamic_color", true),
            ) {
                AssistantOverlay(authThen = { it -> authThen(it) })
            }
        }
    }

    /**
     * 锁屏状态下想跳出浮层去做别的事（打开主应用等）前先验一次身份。
     * 用系统凭据界面：PIN / 图案 / 密码 / 指纹都由系统统一处理，验证通过即解锁。
     */
    private fun authThen(action: () -> Unit) {
        val km = getSystemService(KeyguardManager::class.java)
        val needAuth = km != null && km.isDeviceSecure && km.isKeyguardLocked
        if (!needAuth) {
            action()
            return
        }
        val i = runCatching {
            km.createConfirmDeviceCredentialIntent("解锁 BiliPulse 助理", "验证身份后继续")
        }.getOrNull()
        if (i == null) {
            action()
            return
        }
        pendingAction = action
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(i, reqAuth)
        }.onFailure { pendingAction = null }
    }

    @Deprecated("兼容旧路径")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqAuth) {
            val a = pendingAction
            pendingAction = null
            if (resultCode == RESULT_OK) a?.invoke()
        }
    }
}

internal enum class Ask { Bili, Fs, Total, HotBili, HotFs, HotAll }

private sealed interface Res {
    data class B(val c: BiliCard) : Res
    data class F(val c: FsCard) : Res
    data class T(val b: BiliTotal?, val f: FsTotal?) : Res
    data class H(val items: List<HotItem>, val scope: String) : Res
}

@Composable
internal fun AssistantOverlay(
    startMenu: Boolean = false,
    still: Boolean = false,
    authThen: (() -> Unit) -> Unit = { it() },
    /** 调试用：固定动画相位，快照渲染时用。 */
    debugPhase: Float? = null,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf<Ask?>(null) }
    var res by remember { mutableStateOf<Res?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf(false) }
    var activeStep by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(startMenu) }
    var hotSub by remember { mutableStateOf(false) }
    var tag by remember { mutableStateOf("全部") }
    var lastAsk by remember { mutableStateOf<Ask?>(null) }

    fun close() {
        (ctx as? Activity)?.finish()
    }

    fun openMain(bvid: String?, page: String?) {
        val i = android.content.Intent(ctx, MainActivity::class.java).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            if (bvid != null) putExtra("open_bvid", bvid)
            if (page != null) putExtra("open_page", page)
        }
        authThen {
            runCatching { ctx.startActivity(i) }
            close()
        }
    }

    fun run(which: Ask) {
        sheet = true
        lastAsk = which
        res = null
        error = null
        loading = which
        done = false
        activeStep = 0
        scope.launch {
            val r: Res? = when (which) {
                Ask.Bili -> AssistantData.latestVideo(ctx)?.let { Res.B(it) }
                Ask.Fs -> AssistantData.today(ctx)?.let { Res.F(it) }
                Ask.Total -> {
                    val b = runCatching { AssistantData.biliTotals(ctx) }.getOrNull()
                    val f = runCatching { AssistantData.fsTotals(ctx) }.getOrNull()
                    if (b == null && f == null) null else Res.T(b, f)
                }
                Ask.HotBili -> {
                    val list = runCatching { AssistantData.recentVideos(ctx) }.getOrNull().orEmpty()
                    if (list.isEmpty()) null
                    else Res.H(
                        list.sortedByDescending { it.play }.take(6).map {
                            HotItem("哔哩哔哩", it.title, it.pic, it.play, "播放", it.danmaku, "弹幕")
                        },
                        "哔哩哔哩",
                    )
                }
                Ask.HotFs -> {
                    val list = runCatching { AssistantData.fsRecent(ctx) }.getOrNull().orEmpty()
                    if (list.isEmpty()) null
                    else Res.H(list.sortedByDescending { it.heat }.take(6), "兽频道")
                }
                Ask.HotAll -> {
                    val bili = runCatching { AssistantData.recentVideos(ctx) }.getOrNull().orEmpty()
                    val fsList = runCatching { AssistantData.fsRecent(ctx) }.getOrNull().orEmpty()
                    val merged = ArrayList<HotItem>()
                    bili.forEach {
                        merged.add(HotItem("哔哩哔哩", it.title, it.pic, it.play, "播放", it.danmaku, "弹幕"))
                    }
                    merged.addAll(fsList)
                    if (merged.isEmpty()) null
                    else Res.H(merged.sortedByDescending { it.heat }.take(6), "全部")
                }
            }
            loading = null
            done = true
            if (r == null) error = "没取到数据，可能没登录、限流或者这个平台是空的" else res = r
        }
    }

    val steps = if (loading == null && res == null) emptyList() else when (loading ?: lastAsk) {
        Ask.Total -> listOf("正在拉哔哩哔哩账号数据", "正在拉兽频道账号数据", "正在合并两边口径")
        Ask.HotBili, Ask.HotFs, Ask.HotAll -> listOf("正在读取两个平台的稿件", "正在按热度排序", "正在整理成一句话")
        Ask.Fs -> FS_STEPS
        else -> BILI_STEPS
    }

    LaunchedEffect(loading) {
        if (loading != null) {
            activeStep = 1
            delay(900)
            if (loading != null) activeStep = 2
        }
    }

    val blocks = res?.let { resBlocks(it) }.orEmpty()

    // —— 朗读：默认开，设置里可以关 ——
    val speakOn = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).getBoolean("assist_tts", true)
    val tts = remember { AssistantTts(ctx) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { tts.shutdown() }
    }
    LaunchedEffect(done, blocks) {
        if (done && blocks.isNotEmpty()) {
            if (speakOn) tts.speak(blocksPlainText(blocks)) else tts.stop()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val edge = if (wide) 30.dp else 14.dp
        // 边到边之后状态栏会压在内容上，顶部元素统一让出状态栏高度
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

        // 只有一层压暗，没有面板、没有圆角底、没有色块
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (isDark) 0.42f else 0.16f)),
        )

        // 全屏跑马灯：沿四边跑的描边流光（无面板、无色块）
        EdgeMarquee(
            intensity = when {
                loading != null -> 1f
                sheet -> 0.5f
                else -> 0.85f
            },
            fixedPhase = debugPhase ?: if (still) 0.2f else null,
        )

        // 左上角关闭
        Surface(
            onClick = { close() },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = edge, top = edge + statusTop)
                .size(36.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            tonalElevation = 0.dp,
            shadowElevation = 5.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, "关闭", Modifier.size(18.dp))
            }
        }

        // 边到边之后手势导航条会压在内容上，底部一律让出一条导航栏的高度
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        // 右下角：猜你想看
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = edge, bottom = edge + navBottom),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = "猜你想看",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    letterSpacing = 0.6.sp,
                    shadow = androidx.compose.ui.graphics.Shadow(
                        color = Color.Black.copy(alpha = 0.38f),
                        offset = androidx.compose.ui.geometry.Offset(0f, 1.2f),
                        blurRadius = 8f,
                    ),
                ),
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                modifier = Modifier.padding(end = 4.dp),
            )
            Spacer(Modifier.height(12.dp))

            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("打开BiliPulse", false) { openMain(null, null) }
                    Pill("兽频道“今天”的数据", res is Res.F) { run(Ask.Fs) }
                    Pill("哔哩哔哩最新一期视频的数据", res is Res.B) { run(Ask.Bili) }
                    Pill("更多…", res is Res.T || res is Res.H) { menuOpen = !menuOpen; hotSub = false }
                }
            } else {
                Column(horizontalAlignment = Alignment.End) {
                    Pill("打开BiliPulse", false) { openMain(null, null) }
                    Spacer(Modifier.height(9.dp))
                    Pill("哔哩哔哩最新一期视频的数据", res is Res.B) { run(Ask.Bili) }
                    Spacer(Modifier.height(9.dp))
                    Pill("兽频道“今天”的数据", res is Res.F) { run(Ask.Fs) }
                    Spacer(Modifier.height(9.dp))
                    Pill("更多…", res is Res.T || res is Res.H) { menuOpen = !menuOpen; hotSub = false }
                }
            }
        }

        // —— 二级菜单：浮在「更多」上方，点外面就收 ——
        if (menuOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) {
                        menuOpen = false
                        hotSub = false
                    },
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = edge,
                        bottom = (if (wide) edge + 50.dp else edge + 222.dp) + navBottom,
                    )
                    .width(200.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 2.dp,
                shadowElevation = 10.dp,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                ),
            ) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    MenuRow("总数据") {
                        menuOpen = false
                        hotSub = false
                        run(Ask.Total)
                    }
                    MenuRow(if (hotSub) "热门稿件 ▾" else "热门稿件 ▸") { hotSub = !hotSub }
                    AnimatedVisibility(
                        visible = hotSub,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Column {
                            listOf("哔哩哔哩", "兽频道", "全部").forEach { t ->
                                MenuRow(
                                    "　$t",
                                    sub = true,
                                ) {
                                    tag = t
                                    menuOpen = false
                                    hotSub = false
                                    run(
                                        when (t) {
                                            "哔哩哔哩" -> Ask.HotBili
                                            "兽频道" -> Ask.HotFs
                                            else -> Ask.HotAll
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    TopSheet(visible = sheet, onDismiss = { close() }) {
        SheetContent(
            steps = steps,
            activeStep = if (done) steps.size else activeStep,
            done = done,
            blocks = blocks,
            error = error,
            animate = true,
            onOpen = {
                val b = (res as? Res.B)?.c
                val f = res is Res.F
                openMain(b?.bvid, if (f) "fs-today" else "videos")
            },
        )
    }
}

private val BILI_STEPS = listOf(
    "正在校验登录状态",
    "正在读取最新一期投稿",
    "正在补齐播放与互动数据",
)

private val FS_STEPS = listOf(
    "正在连接兽频道",
    "正在拉取今天的动态",
    "正在汇总浏览与获赞",
)

private fun resBlocks(res: Res): List<MdBlock> = when (res) {
    is Res.B -> biliBlocks(res.c)
    is Res.F -> fsBlocks(res.c)
    is Res.T -> totalBlocks(res.b, res.f)
    is Res.H -> hotBlocks(res.items, res.scope)
}

private fun totalBlocks(b: BiliTotal?, f: FsTotal?): List<MdBlock> {
    val out = ArrayList<MdBlock>()
    out.add(MdBlock.Head("总数据"))

    if (b != null) {
        out.add(MdBlock.Head("哔哩哔哩"))
        out.add(
            MdBlock.Bullet(
                listOf(
                    "粉丝 **${fmt(b.follower)}** · 关注 **${fmt(b.following)}**",
                    "稿件 **${fmt(b.videos)}** 条",
                    "总播放 **${fmt(b.views)}** · 总获赞 **${fmt(b.likes)}**",
                ),
            ),
        )
        out.add(
            MdBlock.Chart(
                caption = "哔哩哔哩：播放 / 获赞 / 粉丝",
                bars = listOf(
                    "播放" to b.views.toFloat(),
                    "获赞" to b.likes.toFloat(),
                    "粉丝" to b.follower.toFloat(),
                ),
                unit = "",
            ),
        )
    }
    if (f != null) {
        out.add(MdBlock.Head("兽频道"))
        out.add(
            MdBlock.Bullet(
                listOf(
                    "粉丝 **${fmt(f.follower)}** · 关注 **${fmt(f.following)}**",
                    "动态 **${fmt(f.works)}** 条 · 等级 **L${f.level}**",
                ),
            ),
        )
        out.add(
            MdBlock.Chart(
                caption = "兽频道：粉丝 / 关注 / 动态",
                bars = listOf(
                    "粉丝" to f.follower.toFloat(),
                    "关注" to f.following.toFloat(),
                    "动态" to f.works.toFloat(),
                ),
                unit = "",
            ),
        )
    }

    out.add(MdBlock.Rule)
    val bLine = if (b != null && b.views > 0) {
        val per = b.likes * 100f / b.views
        "哔哩哔哩每百次播放约 **${"%.1f".format(per)}** 个赞"
    } else null
    val fLine = if (f != null && f.follower > 0 && f.works > 0) {
        "兽频道平均每条动态涨 **${"%.1f".format(f.follower.toFloat() / f.works)}** 个粉丝"
    } else null
    val joins = listOfNotNull(bLine, fLine)
    out.add(
        MdBlock.Para(
            if (joins.isEmpty()) "两个平台都没拿到完整的数字，检查一下登录状态。"
            else joins.joinToString("；") + "。",
        ),
    )
    return out
}

private fun hotBlocks(items: List<HotItem>, scope: String): List<MdBlock> {
    val out = ArrayList<MdBlock>()
    out.add(MdBlock.Head("热门稿件 · $scope"))
    out.add(MdBlock.Para("按热度从高到低，取前 ${items.size} 条。"))
    if (items.isNotEmpty()) out.add(MdBlock.Img(items[0].cover))
    out.add(
        MdBlock.Bullet(
            items.mapIndexed { i, it ->
                "${i + 1}. [${it.platform}] ${it.title.take(26)} — **${fmt(it.heat)}** ${it.heatUnit}"
            },
        ),
    )
    if (items.size >= 2) {
        out.add(
            MdBlock.Chart(
                caption = "前 ${minOf(items.size, 5)} 条的热度量级",
                bars = items.take(5).map { it.title.take(5) to it.heat.toFloat() },
                unit = "",
            ),
        )
    }
    out.add(MdBlock.Rule)
    val top = items.firstOrNull()
    out.add(
        MdBlock.Para(
            if (top == null) "没有可排的稿件。"
            else "最高的是 **${top.title.take(18)}**（${top.platform}），" +
                "${fmt(top.heat)} ${top.heatUnit}、${fmt(top.extra)} ${top.extraUnit}。" +
                "这条的题材值得再做一个同系列的。",
        ),
    )
    return out
}

private fun biliBlocks(card: BiliCard): List<MdBlock> {
    val rate = if (card.play > 0) card.like * 100f / card.play else 0f
    return listOf(
        MdBlock.Head("最新一期"),
        MdBlock.Para(card.title),
        MdBlock.Img(card.pic),
        MdBlock.Head("数据快照"),
        MdBlock.Bullet(
            listOf(
                "播放 **${fmt(card.play)}**",
                "点赞 **${fmt(card.like)}**",
                "弹幕 **${fmt(card.danmaku)}**",
            ),
        ),
        MdBlock.Chart(
            caption = "播放 / 点赞 / 弹幕 的量级对比",
            bars = listOf(
                "播放" to card.play.toFloat(),
                "点赞" to card.like.toFloat(),
                "弹幕" to card.danmaku.toFloat(),
            ),
            unit = "",
        ),
        MdBlock.Rule,
        MdBlock.Para(
            "点赞率约 **${"%.1f".format(rate)}%**，" +
                if (rate >= 5f) "这条的互动在同类里算好的，封面和标题大概率对了。"
                else "互动偏低，可能是标题不够钩人，或者发布时间偏晚。",
        ),
    )
}

private fun fsBlocks(card: FsCard): List<MdBlock> {
    val perView = if (card.todayViews > 0) card.todayPaws * 100f / card.todayViews else 0f
    return listOf(
        MdBlock.Head("今天"),
        MdBlock.Para(card.caption.ifBlank { "今天还没有配文。" }),
        MdBlock.Img(card.cover),
        MdBlock.Head("数据快照"),
        MdBlock.Bullet(
            listOf(
                "今日动态 **${card.todayCount}** 条",
                "浏览 **${fmt(card.todayViews)}**",
                "获赞 **${fmt(card.todayPaws)}**",
            ),
        ),
        MdBlock.Chart(
            caption = "今日浏览 / 获赞 对比",
            bars = listOf(
                "浏览" to card.todayViews.toFloat(),
                "获赞" to card.todayPaws.toFloat(),
            ),
            unit = "",
        ),
        MdBlock.Rule,
        MdBlock.Para(
            "每百次浏览约 **${"%.1f".format(perView)}** 个赞，" +
                if (perView >= 50f) "这一波挺稳，继续保持这个选图。"
                else "不算高，可以试试换更抓眼的第一张。",
        ),
    )
}

/**
 * 全圆角卡片：从右上角垂下，四边都圆，顶部让出状态栏空间。
 * 把手在底边，往上推收回；高度跟着内容长。
 */
@Composable
internal fun TopSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        val cfg = LocalConfiguration.current
        val wide = cfg.screenWidthDp >= 600
        val edge = if (wide) 30.dp else 12.dp
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val topGap = statusTop + if (wide) 10.dp else 8.dp

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = if (wide) {
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = edge, top = topGap)
                    .width(430.dp)
            } else {
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(start = edge, end = edge, top = topGap)
                    .fillMaxWidth()
            },
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                    )
                    .pointerInput(Unit) {
                        var acc = 0f
                        detectVerticalDragGestures(
                            onDragStart = { acc = 0f },
                            onDragEnd = { if (acc < -70f) onDismiss() },
                        ) { _, d -> acc += d }
                    },
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = 16.dp,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                ),
            ) {
                Column(
                    Modifier
                        .heightIn(max = (cfg.screenHeightDp * 0.82f).dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp)) { content() }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .background(
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                                    CircleShape,
                                ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SheetContent(
    steps: List<String>,
    activeStep: Int,
    done: Boolean,
    blocks: List<MdBlock>,
    error: String?,
    animate: Boolean = true,
    images: Map<String, ImageBitmap?> = emptyMap(),
    onOpen: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {

        // —— 灰字步骤 ——
        Column {
            steps.forEachIndexed { i, s ->
                val state = when {
                    done -> 2
                    i < activeStep -> 2
                    i == activeStep -> 1
                    else -> 0
                }
                StepLine(s, state)
            }
        }

        Spacer(Modifier.height(10.dp))

        if (done && blocks.isNotEmpty()) {
            StreamingBlocks(
                blocks = blocks,
                images = images,
                animate = animate,
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(Modifier.height(16.dp))
            Surface(
                onClick = onOpen,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                tonalElevation = 0.dp,
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            ) {
                Text(
                    text = "打开BiliPulse",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }

        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun MenuRow(text: String, sub: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        contentColor = if (sub) MaterialTheme.colorScheme.onSurfaceVariant
        else MaterialTheme.colorScheme.onSurface,
    ) {
        Text(
            text = text,
            style = if (sub) MaterialTheme.typography.bodyMedium
            else MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 11.dp),
        )
    }
}

/** 实心不透明胶囊按钮，带阴影；高亮态加一圈主题色描边。 */
@Composable
internal fun Pill(text: String, highlight: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = if (highlight) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        border = if (highlight) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 19.dp, vertical = 11.dp),
        )
    }
}

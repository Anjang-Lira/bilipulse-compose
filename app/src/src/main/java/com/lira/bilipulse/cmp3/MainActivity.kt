package com.lira.bilipulse.cmp3

import android.content.Intent
import android.widget.FrameLayout
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lira.bilipulse.FetchEngine
import com.lira.bilipulse.cmp3.data.Video
import com.lira.bilipulse.cmp3.data.fmt
import com.lira.bilipulse.cmp3.ui.AnalyticsPage
import com.lira.bilipulse.cmp3.ui.BiliPulseTheme
import com.lira.bilipulse.cmp3.ui.FansPage
import com.lira.bilipulse.cmp3.ui.FsRankPage
import com.lira.bilipulse.cmp3.ui.FsTodayPage
import com.lira.bilipulse.cmp3.ui.KvRow
import com.lira.bilipulse.cmp3.ui.LocalEngine
import com.lira.bilipulse.cmp3.ui.OverviewPage
import com.lira.bilipulse.cmp3.ui.RemoteImage
import com.lira.bilipulse.cmp3.ui.SettingsPage
import com.lira.bilipulse.cmp3.ui.TotalPage
import com.lira.bilipulse.cmp3.ui.VideosPage
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** 通知点进来的 Intent，交给 Compose 侧消费 */
    private var incoming by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 边到边：系统栏全透明，图标明暗跟 App 自己的深色开关走
        val darkUi = getSharedPreferences("bp", MODE_PRIVATE).getBoolean("dark", false)
        edgeToEdgeBars(darkUi)
        incoming = intent
        runCatching { Notif.ensureChannel(this) }
        runCatching { Scheduler.schedule(this) }
        setContent {
            val state = remember { AppState().also { it.restore(this) } }
            val engine = remember { FetchEngine(this, state.listener(this)) }
            val launcher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) {
                engine.onLoginReturned(state.pendingFsLogin)
            }

            LaunchedEffect(incoming) {
                incoming?.let { i ->
                    i.getStringExtra("open_bvid")?.takeIf { it.isNotBlank() }?.let { state.pendingBvid = it }
                    i.getStringExtra("open_page")?.takeIf { it.isNotBlank() }?.let { state.pendingPage = it }
                    incoming = null
                }
            }

            DisposableEffect(Unit) {
                engine.setLoginHandler { fursuit ->
                    state.pendingFsLogin = fursuit
                    try {
                        launcher.launch(engine.loginIntent(fursuit))
                    } catch (e: Exception) {
                        // 任何启动失败都只提示，不让界面崩掉
                        state.notice = "打不开登录页：" + (e.message ?: e.javaClass.simpleName)
                    }
                }
                engine.notifyResume()
                // 冷启动固定全量刷新一次，保证打开即是新数据
                engine.api().refresh()
                if (state.fsEnabled) engine.api().refreshFs(state.fsUser)
                onDispose { engine.release() }
            }

            BiliPulseTheme(dark = state.dark, dynamic = state.dynamicColor) {
                CompositionLocalProvider(LocalEngine provides engine) {
                    BiliApp(state, engine)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = intent
    }
}

// ---------------------------------------------------------------- 导航模型

private data class Dest(val id: String, val label: String, val icon: ImageVector)

private val NAV_BILI = listOf(
    Dest("overview", "总览", Icons.Filled.Home),
    Dest("videos", "视频", Icons.Filled.PlayArrow),
    Dest("fans", "粉丝", Icons.Filled.Person),
    Dest("analytics", "数据", Icons.Filled.DateRange),
)
private val NAV_FS = listOf(
    Dest("fs-today", "今天", Icons.Filled.Face),
    Dest("fs-likes", "点赞", Icons.Filled.Favorite),
    Dest("fs-views", "浏览", Icons.Filled.Info),
)
private val NAV_TOTAL = listOf(
    Dest("total", "总数据", Icons.Filled.List),
    Dest("settings", "设置", Icons.Filled.Settings),
)
private val PAGE_TITLE = (NAV_BILI + NAV_FS + NAV_TOTAL).associate { it.id to it.label }

@Composable
fun BiliApp(state: AppState, engine: FetchEngine) {
    var page by remember { mutableStateOf("overview") }
    var showMid by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.notice) {
        val n = state.notice
        if (n != null) {
            snackbar.showSnackbar(n)
            state.notice = null
        }
    }

    BackHandler(enabled = page != "overview") { page = "overview" }

    // 抓取用的隐藏宿主：1dp、近乎全透明。WebView 自身的 layout 尺寸仍是
    // 1180×900dp 的桌面视口，所以 B 站空间页不会切成窄屏 DOM。
    AndroidView(
        factory = { c -> FrameLayout(c).also { engine.attachHost(it) } },
        modifier = Modifier.size(1.dp).alpha(0.01f),
    )

    LaunchedEffect(state.fsEnabled) {
        if (!state.fsEnabled && page.startsWith("fs-")) page = "overview"
    }

    // 通知点进来：兽频道 → 今天页
    LaunchedEffect(state.pendingPage) {
        val p = state.pendingPage ?: return@LaunchedEffect
        page = p
        state.pendingPage = null
    }

    // 通知点进来：B 站 → 视频页 + 该稿件详情弹窗
    LaunchedEffect(state.pendingBvid) {
        val b = state.pendingBvid ?: return@LaunchedEffect
        page = "videos"
        engine.api().videoStat(b)
        state.pendingBvid = null
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    ) {
        val wide = maxWidth >= 840.dp
        val medium = maxWidth >= 600.dp

        if (wide) {
            Row(Modifier.fillMaxSize()) {
                PermanentPane(page, state.fsEnabled) { page = it }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MainPane(page, state, engine, snackbar, false, false, {}, { page = it })
            }
        } else if (medium) {
            Row(Modifier.fillMaxSize()) {
                RailPane(page, state.fsEnabled) { page = it }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MainPane(page, state, engine, snackbar, false, false, {}, { page = it })
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet {
                        DrawerContent(page, state.fsEnabled) {
                            page = it
                            scope.launch { drawerState.close() }
                        }
                    }
                },
            ) {
                MainPane(
                    page, state, engine, snackbar,
                    showBottomBar = true,
                    showMenu = true,
                    onMenu = { scope.launch { drawerState.open() } },
                    onPick = { page = it },
                )
            }
        }
    }

    state.detail?.let { d ->
        DetailDialog(d) { state.detail = null }
    }
}

@Composable
private fun PermanentPane(page: String, fsEnabled: Boolean, onPick: (String) -> Unit) {
    Column(
        Modifier.width(280.dp).fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
    ) {
        DrawerContent(page, fsEnabled, onPick)
    }
}

@Composable
private fun RailPane(page: String, fsEnabled: Boolean, onPick: (String) -> Unit) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
        Spacer(Modifier.height(8.dp))
        (NAV_BILI + (if (fsEnabled) NAV_FS else emptyList()) + NAV_TOTAL).forEach { d ->
            NavigationRailItem(
                selected = page == d.id,
                onClick = { onPick(d.id) },
                icon = { Icon(d.icon, contentDescription = d.label) },
                label = { Text(d.label) },
            )
        }
    }
}

@Composable
private fun DrawerContent(page: String, fsEnabled: Boolean, onPick: (String) -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp)) {
        Text(
            text = "BiliPulse",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
        )
        Text(
            text = "Material 3 · Compose 原生",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, bottom = 12.dp),
        )
        NavGroup("哔哩哔哩", NAV_BILI, page, onPick)
        if (fsEnabled) {
            Spacer(Modifier.height(8.dp))
            NavGroup("兽频道", NAV_FS, page, onPick)
        }
        Spacer(Modifier.height(8.dp))
        NavGroup("其它", NAV_TOTAL, page, onPick)
    }
}

@Composable
private fun NavGroup(title: String, items: List<Dest>, page: String, onPick: (String) -> Unit) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
    )
    items.forEach { d ->
        NavigationDrawerItem(
            label = { Text(d.label) },
            icon = { Icon(d.icon, contentDescription = null) },
            selected = page == d.id,
            onClick = { onPick(d.id) },
            modifier = Modifier.padding(vertical = 2.dp),
            colors = NavigationDrawerItemDefaults.colors(
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
                selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainPane(
    page: String,
    state: AppState,
    engine: FetchEngine,
    snackbar: SnackbarHostState,
    showBottomBar: Boolean,
    showMenu: Boolean,
    onMenu: () -> Unit,
    onPick: (String) -> Unit,
) {
    val ctx = LocalContext.current

    // 刷新完成的可见反馈：耗时 + 成功时刻（失败走 state.notice，不会重复弹）
    LaunchedEffect(state.refreshedAt) {
        if (state.refreshedAt > 0L && state.refreshMs > 0L) {
            val cost = state.refreshMs / 1000f
            snackbar.showSnackbar(
                "已更新 · 用时 " + String.format(Locale.getDefault(), "%.1f", cost) + "s"
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = PAGE_TITLE[page] ?: "BiliPulse",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = state.progress ?: state.refreshedAt.takeIf { it > 0L }?.let {
                            "更新于 " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it))
                        }
                        if (sub != null) {
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (showMenu) {
                        IconButton(onClick = onMenu) {
                            Icon(Icons.Filled.Menu, contentDescription = "打开导航")
                        }
                    }
                },
                actions = {
                    val scope = rememberCoroutineScope()
                    IconButton(
                        enabled = !state.loading,
                        onClick = {
                            state.refreshStart = SystemClock.elapsedRealtime()
                            engine.api().refresh()
                            scope.launch { snackbar.showSnackbar("正在刷新…") }
                        },
                    ) {
                        if (state.loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    if (state.fsEnabled) {
                        val inFs = page.startsWith("fs-")
                        NavigationBarItem(
                            selected = !inFs,
                            onClick = { if (inFs) onPick("overview") },
                            icon = { Icon(Icons.Filled.Home, contentDescription = "哔哩哔哩") },
                            label = { Text("哔哩哔哩", maxLines = 1) },
                        )
                        NavigationBarItem(
                            selected = inFs,
                            onClick = { if (!inFs) onPick("fs-today") },
                            icon = { Icon(Icons.Filled.Face, contentDescription = "兽频道") },
                            label = { Text("兽频道", maxLines = 1) },
                        )
                    } else {
                        NAV_BILI.forEach { d ->
                            NavigationBarItem(
                                selected = page == d.id,
                                onClick = { onPick(d.id) },
                                icon = { Icon(d.icon, contentDescription = d.label) },
                                label = { Text(d.label) },
                            )
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Box(
            Modifier.padding(pad).fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (state.loading && state.payload == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
            Box(Modifier.fillMaxSize().widthIn(max = 1200.dp)) {
                PageContent(page, state, engine) { url ->
                    try {
                        val it = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        ctx.startActivity(it)
                    } catch (e: Exception) {
                        state.notice = "无法打开链接"
                    }
                }
            }
        }
    }
}

@Composable
private fun PageContent(
    page: String,
    state: AppState,
    engine: FetchEngine,
    onOpen: (String) -> Unit,
) {
    val onVideo: (Video) -> Unit = { v ->
        if (v.bvid.isNotEmpty()) {
            state.detail = VideoDetail(ok = false, msg = "正在读取详情…")
            engine.api().videoStat(v.bvid)
        }
    }
    when (page) {
        "overview" -> OverviewPage(state, onVideo)
        "videos" -> VideosPage(state, onVideo)
        "fans" -> FansPage(state)
        "analytics" -> AnalyticsPage(state)
        "fs-today" -> FsTodayPage(state, onOpen)
        "fs-likes" -> FsRankPage(state, byLikes = true, onOpen = onOpen)
        "fs-views" -> FsRankPage(state, byLikes = false, onOpen = onOpen)
        "total" -> TotalPage(state)
        "settings" -> SettingsPage(state, engine)
        else -> OverviewPage(state, onVideo)
    }
}

@Composable
private fun MidDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("切换 UP 主") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() }.take(20) },
                    label = { Text("uid") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "uid 可以在 B 站个人空间地址里看到。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotEmpty()) onConfirm(text) }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun DetailDialog(d: VideoDetail, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = d.title.ifEmpty { "视频详情" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!d.ok && d.msg.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(d.msg, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    RemoteImage(
                        url = d.pic,
                        modifier = Modifier.fillMaxWidth().height(150.dp),
                        corner = 12.dp,
                    )
                    Spacer(Modifier.height(12.dp))
                    if (d.owner.isNotEmpty()) KvRow("UP 主", d.owner)
                    if (d.tname.isNotEmpty()) KvRow("分区", d.tname)
                    KvRow("播放", fmt(d.view))
                    KvRow("弹幕", fmt(d.danmaku))
                    KvRow("点赞", fmt(d.like))
                    KvRow("投币", fmt(d.coin))
                    KvRow("收藏", fmt(d.favorite))
                    KvRow("评论", fmt(d.reply))
                    KvRow("分享", fmt(d.share))
                    if (d.desc.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text(
                            text = d.desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

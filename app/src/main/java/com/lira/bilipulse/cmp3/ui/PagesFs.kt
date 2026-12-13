package com.lira.bilipulse.cmp3.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.lira.bilipulse.cmp3.Scheduler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lira.bilipulse.FetchEngine
import com.lira.bilipulse.cmp3.AppState
import com.lira.bilipulse.cmp3.data.FsPayload
import com.lira.bilipulse.cmp3.data.FsToday
import com.lira.bilipulse.cmp3.data.fmt
import com.lira.bilipulse.cmp3.data.fmtFull

@Composable
fun FsHero(f: FsPayload) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column {
            RemoteImage(
                url = f.banner,
                modifier = Modifier.fillMaxWidth().height(96.dp),
                corner = 0.dp,
            )
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                RemoteImage(
                    url = f.avatar,
                    modifier = Modifier.size(56.dp),
                    corner = 28.dp,
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = f.nickname.ifEmpty { f.username },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (f.level > 0) {
                            Spacer(Modifier.width(8.dp))
                            Chip("LV${f.level}")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (f.species.isNotEmpty()) Chip(f.species, tonal = false)
                        if (f.location.isNotEmpty()) Chip(f.location, tonal = false)
                    }
                }
            }
            if (f.intro.isNotEmpty()) {
                Text(
                    text = f.intro,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun FsTodayCard(t: FsToday, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column {
            RemoteImage(
                url = t.cover,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                corner = 0.dp,
            )
            Column(Modifier.padding(10.dp)) {
                Text(
                    text = t.caption.ifEmpty { t.date },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "浏览 ${fmt(t.views)} · 爪 ${fmt(t.paws)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun FsTodayPage(state: AppState, onOpen: (String) -> Unit) {
    val f = state.fs
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val cols = when {
        maxWidth >= 1200.dp -> 4
        maxWidth >= 840.dp -> 3
        else -> 2
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (f == null) {
            item {
                EmptyState(
                    "兽频道还没有数据",
                    state.fsError ?: "到设置里打开兽频道，然后刷新",
                )
            }
        } else {
            item { FsHero(f) }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("今日动态", "${f.today.size}", null, Modifier.weight(1f))
                    StatCard("今日浏览", fmt(f.todayViews), null, Modifier.weight(1f))
                    StatCard("今日获赞", fmt(f.todayPaws), null, Modifier.weight(1f))
                }
            }
            if (f.today.isEmpty()) {
                item { EmptyState("今天还没有动态", "明天再来看看") }
            } else {
                item { SectionTitle("今天", "${f.today.size} 条") }
                f.today.chunked(cols).forEach { pair ->
                    item {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            pair.forEach { t ->
                                Box(Modifier.weight(1f)) {
                                    FsTodayCard(t) { if (t.url.isNotEmpty()) onOpen(t.url) }
                                }
                            }
                            repeat(cols - pair.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
fun FsRankPage(state: AppState, byLikes: Boolean, onOpen: (String) -> Unit) {
    val f = state.fs
    val sorted = f?.today?.sortedByDescending { if (byLikes) it.paws else it.views } ?: emptyList()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (sorted.isEmpty()) {
            item {
                EmptyState(
                    if (byLikes) "还没有点赞数据" else "还没有浏览数据",
                    state.fsError ?: "到设置里打开兽频道，然后刷新",
                )
            }
        } else {
            item {
                SectionTitle(
                    if (byLikes) "今日动态 · 按爪排序" else "今日动态 · 按浏览排序",
                    "共 ${sorted.size} 条",
                )
            }
            sorted.forEachIndexed { i, t ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (t.url.isNotEmpty()) onOpen(t.url)
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${i + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(28.dp),
                            )
                            RemoteImage(
                                url = t.cover,
                                modifier = Modifier.size(56.dp),
                                corner = 8.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = t.caption.ifEmpty { t.date },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "浏览 ${fmt(t.views)} · 爪 ${fmt(t.paws)} · 评论 ${fmt(t.comments)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TotalPage(state: AppState) {
    val p = state.payload
    val f = state.fs
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (p == null && f == null) {
            item { EmptyState("还没有数据", "先刷新一次") }
            return@LazyColumn
        }
        item {
            SectionCard(Modifier.fillMaxWidth()) {
                SectionTitle("双平台对比")
                Spacer(Modifier.height(14.dp))
                CompareBar(
                    leftLabel = "B 站播放",
                    leftValue = p?.stats?.views ?: 0,
                    leftColor = MaterialTheme.colorScheme.primary,
                    rightLabel = "兽频道浏览",
                    rightValue = f?.views ?: 0,
                    rightColor = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.height(18.dp))
                CompareBar(
                    leftLabel = "B 站获赞",
                    leftValue = p?.stats?.likes ?: 0,
                    leftColor = MaterialTheme.colorScheme.primary,
                    rightLabel = "兽频道获赞",
                    rightValue = f?.likes ?: 0,
                    rightColor = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("B 站粉丝", fmt(p?.stats?.fans ?: 0), p?.up?.name ?: "未加载", Modifier.weight(1f))
                StatCard("兽频道关注", fmt(f?.relationships ?: 0), f?.nickname ?: "未加载", Modifier.weight(1f))
            }
        }
        item {
            SectionCard(Modifier.fillMaxWidth()) {
                SectionTitle("合计")
                Spacer(Modifier.height(8.dp))
                KvRow("内容总量", fmt((p?.stats?.archiveCount ?: 0) + (f?.today?.size?.toLong() ?: 0)))
                KvRow("总互动", fmt((p?.stats?.likes ?: 0) + (f?.likes ?: 0)))
                KvRow("总浏览", fmt((p?.stats?.views ?: 0) + (f?.views ?: 0)))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(state: AppState, engine: FetchEngine) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var midInput by remember { mutableStateOf(state.mid) }
    var userInput by remember { mutableStateOf(state.fsUser) }
    val api = remember { engine.api() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(Modifier.fillMaxWidth()) {
                SectionTitle("UP 主 uid")
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = midInput,
                        onValueChange = { midInput = it.filter { c -> c.isDigit() }.take(20) },
                        label = { Text("uid") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = {
                        if (midInput.isNotEmpty()) {
                            state.mid = midInput
                            api.setMid(midInput)
                            state.loadHistory(ctx, midInput)
                            api.refresh(midInput)
                        }
                    }) { Text("刷新") }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (state.loggedIn) "已登录 B 站 · 可读创作中心" else "未登录 · 只能读公开数据",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard(Modifier.fillMaxWidth()) {
                SectionTitle("数据源")
                Spacer(Modifier.height(4.dp))
                val modes = listOf(
                    "auto" to "自动（推荐）",
                    "member" to "创作中心",
                    "space" to "空间页",
                    "api" to "接口",
                )
                modes.forEach { (key, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            state.mode = key
                            api.setMode(key)
                            state.persist(ctx)
                        }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = state.mode == key, onClick = {
                            state.mode = key
                            api.setMode(key)
                            state.persist(ctx)
                        })
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "创作中心最稳，只能读本人账号；空间页走真实渲染，接口容易被风控。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard(Modifier.fillMaxWidth()) {
                var fsOpen by rememberSaveable { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().clickable { fsOpen = !fsOpen },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "兽频道集成",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = when {
                                state.fsEnabled && state.fsLoggedIn -> "已启用 · 已登录 fursuit.tv"
                                state.fsEnabled -> "已启用 · 未登录走公开接口"
                                else -> "已禁用"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = if (fsOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (fsOpen) "收起" else "展开",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = fsOpen) {
                    Column {
                        HorizontalDivider(Modifier.padding(vertical = 12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("启用兽频道集成", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "关闭后底栏、侧栏与菜单不再出现兽频道，账号与登录态仍保留",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Switch(
                                checked = state.fsEnabled,
                                onCheckedChange = {
                                    state.fsEnabled = it
                                    api.setFsEnabled(it)
                                    state.persist(ctx)
                                },
                            )
                        }
                        if (state.fsEnabled) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = userInput,
                                    onValueChange = { userInput = it.trim() },
                                    label = { Text("用户名") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(10.dp))
                                Button(onClick = {
                                    state.fsUser = userInput
                                    api.setFsUser(userInput)
                                    state.persist(ctx)
                                }) { Text("读取") }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text("读取方式", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(8.dp))
                            val opts = listOf("auto" to "自动", "api" to "接口", "web" to "页面")
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                opts.forEachIndexed { i, (key, label) ->
                                    SegmentedButton(
                                        selected = state.fsMode == key,
                                        onClick = {
                                            state.fsMode = key
                                            api.setFsMode(key)
                                            state.persist(ctx)
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(index = i, count = opts.size),
                                    ) { Text(label) }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard(Modifier.fillMaxWidth()) {
                SectionTitle("账号")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { engine.requestLogin(false) },
                        modifier = Modifier.weight(1f),
                    ) { Text("登录 B 站") }
                    OutlinedButton(
                        onClick = { engine.requestLogin(true) },
                        modifier = Modifier.weight(1f),
                    ) { Text("登录兽频道") }
                }
            }
        }

        item {
            SectionCard(Modifier.fillMaxWidth()) {
                SectionTitle("数字助理")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "设为系统默认助理后，长按电源键（部分机型是长按 Home）会直接弹出 BiliPulse 覆盖层，" +
                        "可以就地看最新一期视频和三平台今天的数据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { requestAssistantRole(ctx) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (assistantHeld(ctx)) "已是默认数字助理" else "设为默认数字助理") }

                Spacer(Modifier.height(14.dp))
                var ttsOn by remember {
                    mutableStateOf(ctx.getSharedPreferences("bp", 0).getBoolean("assist_tts", true))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "朗读分析结果",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "用系统 TTS 把助理写的结论念出来",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = ttsOn,
                        onCheckedChange = {
                            ttsOn = it
                            ctx.getSharedPreferences("bp", 0).edit()
                                .putBoolean("assist_tts", it).apply()
                        },
                    )
                }

                Spacer(Modifier.height(14.dp))

                // 锁屏呼出：开启前先过系统凭据（PIN / 图案 / 密码 / 指纹都由系统那套界面统一处理）
                val prefs = ctx.getSharedPreferences("bp", 0)
                var lockAssist by remember { mutableStateOf(prefs.getBoolean("assist_lockscreen", false)) }
                var pendingEnable by remember { mutableStateOf(false) }
                var authMsg by remember { mutableStateOf<String?>(null) }

                val authLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { r ->
                    if (pendingEnable && r.resultCode == android.app.Activity.RESULT_OK) {
                        prefs.edit().putBoolean("assist_lockscreen", true).apply()
                        lockAssist = true
                        authMsg = "已验证身份，锁屏呼出已开启"
                    } else if (pendingEnable) {
                        authMsg = "没通过验证，锁屏呼出保持关闭"
                    }
                    pendingEnable = false
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "允许在锁屏呼出",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "锁屏状态也能长按电源键唤出助理；开启前会让系统验证一次身份，验证通过才生效",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = lockAssist,
                        onCheckedChange = { want ->
                            if (!want) {
                                prefs.edit().putBoolean("assist_lockscreen", false).apply()
                                lockAssist = false
                                authMsg = null
                                return@Switch
                            }
                            val km = ctx.getSystemService(android.app.KeyguardManager::class.java)
                            val secure = km?.isDeviceSecure == true
                            if (!secure) {
                                // 没设锁屏密码，直接开
                                prefs.edit().putBoolean("assist_lockscreen", true).apply()
                                lockAssist = true
                                authMsg = "这台设备没有锁屏密码，已直接开启"
                                return@Switch
                            }
                            val intent = runCatching {
                                km!!.createConfirmDeviceCredentialIntent(
                                    "开启锁屏呼出",
                                    "验证身份后才能让助理在锁屏上出现",
                                )
                            }.getOrNull()
                            if (intent == null) {
                                authMsg = "系统没有可用的身份验证界面"
                                return@Switch
                            }
                            pendingEnable = true
                            runCatching { authLauncher.launch(intent) }.onFailure {
                                pendingEnable = false
                                authMsg = "打不开验证界面：" + (it.message ?: it.javaClass.simpleName)
                            }
                        },
                    )
                }
                authMsg?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

            }
        }

        item {
            SectionCard(Modifier.fillMaxWidth()) {
                SectionTitle("晃一晃唤出")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Googlebook 的 Magic Pointer：晃一下光标就唤醒 Gemini，按指向的内容给建议。" +
                        "这里复刻的是它的手势——手机晃一下机身呼出助理；接了鼠标/触控板时，把指针在窗口里来回晃也能触发。" +
                        "只有我们的界面在前台时有效，不做常驻监听。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))

                val shp = ctx.getSharedPreferences("bp", 0)
                var shakeOn by remember { mutableStateOf(shp.getBoolean("shake_assist", false)) }
                var mouseOn by remember { mutableStateOf(shp.getBoolean("shake_mouse", true)) }
                var level by remember { mutableIntStateOf(shp.getInt("shake_level", 1)) }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("摇一摇呼出助理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "关闭状态下加速度计完全不注册",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = shakeOn,
                        onCheckedChange = {
                            shakeOn = it
                            shp.edit().putBoolean("shake_assist", it).apply()
                        },
                    )
                }

                Spacer(Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("轻", "中", "重").forEachIndexed { i, label ->
                        SegmentedButton(
                            selected = level == i,
                            onClick = {
                                level = i
                                shp.edit().putInt("shake_level", i).apply()
                            },
                            shape = SegmentedButtonDefaults.itemShape(i, 3),
                            enabled = shakeOn,
                        ) { Text(label) }
                    }
                }
                Text(
                    text = "灵敏度：越往「轻」越省力，越往「重」越不容易误触",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("鼠标/触控板晃一晃", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "指针在窗口内 0.9 秒来回 5 次触发；需要鼠标已连接",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = mouseOn,
                        enabled = shakeOn,
                        onCheckedChange = {
                            mouseOn = it
                            shp.edit().putBoolean("shake_mouse", it).apply()
                        },
                    )
                }
            }
        }

        item {
            SectionCard(Modifier.fillMaxWidth()) {
                val usable = supportsDynamicColor()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("动态取色", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (usable) "跟随壁纸生成整套 M3 配色（Android 12+）"
                            else "需要 Android 12 及以上",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.dynamicColor && usable,
                        enabled = usable,
                        onCheckedChange = {
                            state.dynamicColor = it
                            state.persist(ctx)
                        },
                    )
                }
            }
        }

        item {
            SectionCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("深色主题", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "跟随 M3 深色配色（primary80 / neutral6）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.dark,
                        onCheckedChange = {
                            state.dark = it
                            state.persist(ctx)
                        },
                    )
                }
            }
        }

        item {
            SectionCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "后台自动刷新",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (state.autoMin > 0) "每 ${state.autoMin} 分钟检查一次新内容"
                            else "关闭中，只在打开应用时刷新",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.autoMin > 0,
                        onCheckedChange = { on ->
                            state.autoMin = if (on) 15 else 0
                            Scheduler.setMinutes(ctx, state.autoMin)
                            state.persist(ctx)
                        },
                    )
                }
                if (state.autoMin > 0) {
                    Spacer(Modifier.height(12.dp))
                    Text("检查间隔", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    val mins = listOf(15, 30, 60)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        mins.forEachIndexed { i, m ->
                            SegmentedButton(
                                selected = state.autoMin == m,
                                onClick = {
                                    state.autoMin = m
                                    Scheduler.setMinutes(ctx, m)
                                    state.persist(ctx)
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = i, count = mins.size),
                            ) { Text("$m 分钟") }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "发现新稿件或新动态时，会发通知提醒（关闭兽频道集成后不再提醒兽频道）。" +
                            "系统可能限制后台运行，建议允许电池优化豁免。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { openBatterySettings(ctx) },
                            modifier = Modifier.weight(1f),
                        ) { Text("电池优化") }
                        OutlinedButton(
                            onClick = { askNotifPermission(ctx) },
                            modifier = Modifier.weight(1f),
                        ) { Text("通知权限") }
                    }
                }
            }
        }

        item {
            SectionCard(Modifier.fillMaxWidth()) {
                SectionTitle("关于")
                Spacer(Modifier.height(8.dp))
                KvRow("版本", "2.3.4-beta4")
                KvRow("界面", "Jetpack Compose Material 3 · 动态取色")
                KvRow("构建", "AGP 8.7.3 · Kotlin 2.0.21 · Compose BOM 2024.09")
                HorizontalDivider(Modifier.padding(vertical = 10.dp))
                Text(
                    text = "所有界面元素都来自 androidx.compose.material3；数据由内置 WebView 抓取，" +
                            "沿用同一套 Cookie 容器，不依赖任何第三方接口服务。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun openBatterySettings(ctx: android.content.Context) {
    runCatching {
        val i = android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        i.data = android.net.Uri.parse("package:" + ctx.packageName)
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }
}

private fun askNotifPermission(ctx: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        runCatching {
            (ctx as android.app.Activity)
                .requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 77)
        }
    }
}

private fun assistantHeld(ctx: android.content.Context): Boolean {
    if (android.os.Build.VERSION.SDK_INT < 29) return false
    return runCatching {
        val rm = ctx.getSystemService(android.app.role.RoleManager::class.java)
        rm?.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT) == true
    }.getOrDefault(false)
}

private fun requestAssistantRole(ctx: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT < 29) return
    runCatching {
        val rm = ctx.getSystemService(android.app.role.RoleManager::class.java) ?: return@runCatching
        if (!rm.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)) return@runCatching
        if (rm.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT)) return@runCatching
        (ctx as android.app.Activity).startActivityForResult(
            rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT), 88
        )
    }
}

package com.lira.bilipulse.cmp3

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.lira.bilipulse.cmp3.data.parseFs
import com.lira.bilipulse.cmp3.data.parsePayload
import com.lira.bilipulse.cmp3.ui.AnalyticsPage
import com.lira.bilipulse.cmp3.ui.BiliPulseTheme
import com.lira.bilipulse.cmp3.ui.FansPage
import com.lira.bilipulse.cmp3.ui.FsTodayPage
import com.lira.bilipulse.cmp3.ui.LocalPreviewImage
import com.lira.bilipulse.cmp3.ui.OverviewPage
import com.lira.bilipulse.cmp3.ui.TotalPage
import com.lira.bilipulse.cmp3.ui.VideosPage
import org.junit.Rule
import org.junit.Test

/**
 * 用 Paparazzi（layoutlib）在 JVM 上把真实 Compose 界面渲染成 PNG。
 * 这台机器没有 /dev/kvm，跑不了模拟器，这是唯一能出真实截图的方式。
 */
class PreviewTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_C.copy(softButtons = false),
        theme = "android:Theme.Material.Light.NoActionBar",
        showSystemUi = false,
    )

    private val local = HashMap<String, ImageBitmap?>()
    private val remote = HashMap<String, ImageBitmap?>()

    private fun localBitmap(name: String): ImageBitmap? = local.getOrPut(name) {
        try {
            val bytes = javaClass.classLoader!!.getResourceAsStream("demo/$name.jpg")!!.readBytes()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!.asImageBitmap()
        } catch (e: Throwable) {
            null
        }
    }

    /** 预览用真实照片：picsum 同一 seed 稳定返回同一张，失败退回本地色块。 */
    private fun photo(seed: Int, w: Int = 480, h: Int = 270): ImageBitmap? =
        remote.getOrPut("$seed-$w-$h") {
            try {
                val url = java.net.URL("https://picsum.photos/seed/$seed/$w/$h")
                val bytes = url.openStream().use { it.readBytes() }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (e: Throwable) {
                null
            }
        }

    private val provider: (String) -> ImageBitmap? = { url ->
        if (url.contains("avatar") || url.contains("face")) {
            photo(7, 192, 192) ?: localBitmap("avatar")
        } else {
            val n = (1..9).firstOrNull { url.endsWith("$it") } ?: 1
            photo(n * 31) ?: localBitmap("demo$n")
        }
    }

    private fun state() = AppState().apply {
        payload = parsePayload(BILLI)
        fs = parseFs(FS)
        mid = "546195"
        history = listOf(
            Sample(1, 41_200), Sample(2, 41_680), Sample(3, 42_010),
            Sample(4, 42_400), Sample(5, 42_330), Sample(6, 42_900),
            Sample(7, 43_120), Sample(8, 43_560),
        )
        fsEnabled = true
        loggedIn = true
    }

    private fun shot(name: String, content: @Composable () -> Unit) {
        paparazzi.snapshot(name = name) {
            CompositionLocalProvider(
                LocalPreviewImage provides provider
            ) {
                BiliPulseTheme { content() }
            }
        }
    }

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Composable
    private fun Shell(title: String, bottom: Boolean = true, content: @Composable () -> Unit) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    actions = {
                        IconButton({}) { Icon(Icons.Filled.Search, null) }
                        IconButton({}) { Icon(Icons.Filled.Refresh, null) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            },
            bottomBar = {
                if (bottom) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        listOf(
                            "总览" to Icons.Filled.Home,
                            "视频" to Icons.Filled.PlayArrow,
                            "粉丝" to Icons.Filled.Person,
                            "数据" to Icons.Filled.DateRange,
                        ).forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(
                                selected = i == 0,
                                onClick = {},
                                icon = { Icon(icon, null) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            },
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) { content() }
        }
    }

    @Test
    fun overview() = shot("01-overview") {
        Shell("总览") { OverviewPage(state(), onVideo = {}) }
    }

    @Test
    fun videos() = shot("02-videos") {
        Shell("视频") { VideosPage(state(), onVideo = {}) }
    }

    @Test
    fun fans() = shot("03-fans") {
        Shell("粉丝") { FansPage(state()) }
    }

    @Test
    fun analytics() = shot("04-analytics") {
        Shell("数据") { AnalyticsPage(state()) }
    }

    @Test
    fun fsToday() = shot("05-fs-today") {
        Shell("今天") { FsTodayPage(state(), onOpen = {}) }
    }

    @Test
    fun total() = shot("06-total") {
        Shell("总数据") { TotalPage(state()) }
    }

    @Test
    fun dark() {
        paparazzi.snapshot(name = "07-dark") {
            CompositionLocalProvider(
                LocalPreviewImage provides provider
            ) {
                BiliPulseTheme(dark = true) {
                    Shell("总览") { OverviewPage(state(), onVideo = {}) }
                }
            }
        }
    }

    companion object {
        internal val BILLI = """
        {
          "mid":"546195","name":"老番茄","face":"https://i0.hdslb.com/bfs/face/avatar.jpg",
          "sign":"这个人很懒，什么都没写","level":6,
          "fans":19345000,"following":88,"views":2840000000,"likes":186000000,
          "danmaku":42100000,"archiveCount":436,"series":12,
          "loggedIn":true,"partial":false,"failed":false,"pageUrl":"https://space.bilibili.com/546195/video",
          "videos":[
            {"bvid":"BV1xx411c7mD","title":"我把整个宿舍改造成了海底世界","pic":"https://i0.hdslb.com/bfs/archive/demo1.jpg","play":"4821000","danmaku":"12800","duration":"12:34","date":"12-01","url":"https://www.bilibili.com/video/BV1xx411c7mD"},
            {"bvid":"BV1yy411c7mE","title":"用 3000 块在县城生活一个月","pic":"https://i0.hdslb.com/bfs/archive/demo2.jpg","play":"3210000","danmaku":"8900","duration":"18:02","date":"11-26","url":"https://www.bilibili.com/video/BV1yy411c7mE"},
            {"bvid":"BV1zz411c7mF","title":"凌晨四点的菜市场，藏着这座城市最真实的一面","pic":"https://i0.hdslb.com/bfs/archive/demo3.jpg","play":"2670000","danmaku":"6400","duration":"09:47","date":"11-20","url":"https://www.bilibili.com/video/BV1zz411c7mF"},
            {"bvid":"BV1aa411c7mG","title":"我把十年前的旧电脑修好了","pic":"https://i0.hdslb.com/bfs/archive/demo4.jpg","play":"1980000","danmaku":"5200","duration":"15:11","date":"11-14","url":"https://www.bilibili.com/video/BV1aa411c7mG"}
          ]
        }
        """.trimIndent()

        internal val FS = """
        {
          "ok":true,"source":"api","username":"LiraOnEverywhere","nickname":"Fanlan_梵兰",
          "avatar":"https://ugc.fursuit.tv/avatar.jpg","banner":"https://ugc.fursuit.tv/demo2.jpg",
          "species":"狼","location":"南宁","intro":"一只在南方写代码的狼，偶尔画画。",
          "level":3,"views":84,"likes":33,"relationships":0,"joinedAt":"2025-04-11",
          "todayViews":128,"todayPaws":41,
          "characters":[{"name":"米耶纳兰德","species":"狼","gender":"男","img":""}],
          "today":[
            {"id":1,"date":"12-06","caption":"今天的南宁有点冷","cover":"https://ugc.fursuit.tv/demo1.jpg","views":42,"paws":15,"comments":3,"images":2,"url":"https://fursuit.tv/@LiraOnEverywhere/today/1"},
            {"id":2,"date":"12-06","caption":"新到的毛","cover":"https://ugc.fursuit.tv/demo2.jpg","views":31,"paws":11,"comments":1,"images":1,"url":"https://fursuit.tv/@LiraOnEverywhere/today/2"},
            {"id":3,"date":"12-05","caption":"画了一整天","cover":"https://ugc.fursuit.tv/demo3.jpg","views":28,"paws":9,"comments":0,"images":3,"url":"https://fursuit.tv/@LiraOnEverywhere/today/3"},
            {"id":4,"date":"12-05","caption":"凌晨的天空","cover":"https://ugc.fursuit.tv/demo4.jpg","views":27,"paws":6,"comments":2,"images":1,"url":"https://fursuit.tv/@LiraOnEverywhere/today/4"}
          ]
        }
        """.trimIndent()
    }
}

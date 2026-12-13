package com.lira.bilipulse.cmp3

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.lira.bilipulse.cmp3.ui.BiliPulseTheme
import com.lira.bilipulse.cmp3.ui.FsTodayPage
import com.lira.bilipulse.cmp3.ui.LocalPreviewImage
import com.lira.bilipulse.cmp3.ui.OverviewPage
import org.junit.Rule
import org.junit.Test

/** 手机窄屏（393×851dp）下的同一套界面。 */
class PreviewPhoneTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false),
        theme = "android:Theme.Material.Light.NoActionBar",
        showSystemUi = false,
    )

    private val remote = HashMap<String, ImageBitmap?>()

    private fun photo(seed: Int, w: Int = 480, h: Int = 270): ImageBitmap? =
        remote.getOrPut("$seed-$w-$h") {
            try {
                val bytes = java.net.URL("https://picsum.photos/seed/$seed/$w/$h")
                    .openStream().use { it.readBytes() }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (e: Throwable) {
                null
            }
        }

    private val provider: (String) -> ImageBitmap? = { url ->
        if (url.contains("avatar") || url.contains("face")) photo(7, 192, 192)
        else {
            val n = (1..9).firstOrNull { url.endsWith("$it") } ?: 1
            photo(n * 31)
        }
    }

    private fun state() = AppState().apply {
        payload = com.lira.bilipulse.cmp3.data.parsePayload(PreviewTest.BILLI)
        fs = com.lira.bilipulse.cmp3.data.parseFs(PreviewTest.FS)
        mid = "546195"
        history = listOf(
            Sample(1, 41_200), Sample(2, 41_680), Sample(3, 42_010),
            Sample(4, 42_400), Sample(5, 42_330), Sample(6, 42_900),
        )
        fsEnabled = true
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Shell(title: String, content: @Composable () -> Unit) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) },
                    actions = {
                        IconButton({}) { Icon(Icons.Filled.Search, null) }
                        IconButton({}) { Icon(Icons.Filled.Refresh, null) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            },
            bottomBar = {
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
            },
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) { content() }
        }
    }

    @Test
    fun overview() = paparazzi.snapshot(name = "08-phone") {
        CompositionLocalProvider(LocalPreviewImage provides provider) {
            BiliPulseTheme { Shell("总览") { OverviewPage(state(), onVideo = {}) } }
        }
    }

    @Test
    fun fsToday() = paparazzi.snapshot(name = "09-phone-fs") {
        CompositionLocalProvider(LocalPreviewImage provides provider) {
            BiliPulseTheme { Shell("今天") { FsTodayPage(state(), onOpen = {}) } }
        }
    }
}

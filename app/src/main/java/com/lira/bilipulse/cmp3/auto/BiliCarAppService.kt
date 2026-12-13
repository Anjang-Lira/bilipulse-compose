package com.lira.bilipulse.cmp3.auto

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.core.graphics.drawable.IconCompat
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.MessageTemplate
import androidx.car.app.validation.HostValidator
import com.lira.bilipulse.cmp3.MainActivity
import com.lira.bilipulse.cmp3.data.Payload
import com.lira.bilipulse.cmp3.data.parsePayload
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Android Auto 的「模板」入口：走 Car App Library 的 GridTemplate，
 * 车机上是一屏两列的卡片墙 —— 大封面 + 下面的播放量/浏览量。
 *
 * 分类借用 IOT（AA 只给固定类别开放模板能力，数据看板不在其中），
 * 侧载可以跑，过 Play 审核过不了，这点在 README 里标注了。
 */
class BiliCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = CarSession()
}

class CarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = CardScreen(carContext)
}

private class CardScreen(carContext: CarContext) : Screen(carContext) {

    private val payload: Payload? = carContext
        .getSharedPreferences("bp", Context.MODE_PRIVATE)
        .getString("last_json", null)
        ?.let { parsePayload(it) }

    /** 已下好的封面，避免每次 invalidate 都重下 */
    private val ready = HashMap<String, Bitmap>()

    init {
        payload?.videos?.take(6)?.forEach { v ->
            if (v.pic.isBlank()) return@forEach
            if (ready.containsKey(v.pic)) return@forEach
            load(v.pic) { bmp ->
                ready[v.pic] = bmp
                invalidate()
            }
        }
    }

    override fun onGetTemplate(): androidx.car.app.model.Template {
        val p = payload
        if (p == null) {
            return MessageTemplate.Builder("还没有数据，先在手机上打开 BiliPulse 刷新一次")
                .setTitle("BiliPulse")
                .setHeaderAction(Action.APP_ICON)
                .build()
        }

        val list = ItemList.Builder()
        // 顶上两张：最新稿件的封面卡片
        p.videos.take(6).forEach { v ->
            val bmp = ready[v.pic]
            val builder = GridItem.Builder()
                .setTitle(v.title.ifBlank { "未命名稿件" })
                .setText("播放 ${AutoMediaService.fmt(v.play)} · 弹幕 ${AutoMediaService.fmt(v.danmaku)}")
                .setOnClickListener {
                    screenManager.push(DetailScreen(carContext, v.title, v.play, v.danmaku, v.date, v.url))
                }
            if (bmp != null) {
                builder.setImage(
                    CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build(),
                    GridItem.IMAGE_TYPE_LARGE,
                )
            }
            list.addItem(builder.build())
        }

        return GridTemplate.Builder()
            .setTitle("BiliPulse")
            .setHeaderAction(Action.APP_ICON)
            .setSingleList(list.build())
            .build()
    }

    private fun load(url: String, done: (Bitmap) -> Unit) {
        val cached = CoverCache.get(url)
        if (cached != null) {
            done(cached)
            return
        }
        thread(isDaemon = true) {
            val bmp = CoverCache.fetch(url)
            if (bmp != null) {
                CoverCache.put(url, bmp)
                carContext.mainExecutor.execute { done(bmp) }
            }
        }
    }
}

/** 数值详情：模板里塞不下的东西放这里，顺带一个「在手机上打开」 */
private class DetailScreen(
    carContext: CarContext,
    private val title: String,
    private val play: Long,
    private val danmaku: Long,
    private val date: String,
    private val url: String,
) : Screen(carContext) {

    override fun onGetTemplate(): androidx.car.app.model.Template {
        val text = buildString {
            append("播放 ").append(AutoMediaService.fmt(play))
            append(" · 弹幕 ").append(AutoMediaService.fmt(danmaku))
            if (date.isNotBlank()) append("\n").append(date)
        }
        val open = Action.Builder()
            .setTitle("在手机上打开")
            .setOnClickListener {
                val i = if (url.isNotBlank()) {
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                } else {
                    Intent(carContext, MainActivity::class.java)
                }
                carContext.startCarApp(i)
            }
            .build()
        return MessageTemplate.Builder(text)
            .setTitle(title.ifBlank { "稿件" })
            .setHeaderAction(Action.BACK)
            .addAction(open)
            .build()
    }
}

/** 封面缓存：下载后统一裁成 16:9（规整卡片用），失败就退回纯色占位。 */
private object CoverCache {
    private val lru = object : LruCache<String, Bitmap>(12) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    fun get(url: String): Bitmap? = lru.get(url)

    fun put(url: String, bmp: Bitmap) {
        lru.put(url, bmp)
    }

    fun fetch(url: String): Bitmap? = try {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 8000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0")
            setRequestProperty("Referer", "https://www.bilibili.com/")
        }
        conn.inputStream.use { input ->
            val raw = BitmapFactory.decodeStream(input)
            raw?.let { crop16x9(it) }
        }
    } catch (e: Exception) {
        null
    }

    /** 居中裁成 16:9，再缩到 800 宽——卡片要求封面比例一致，不然一屏里高矮不齐。 */
    private fun crop16x9(src: Bitmap): Bitmap {
        val target = 16f / 9f
        val w = src.width
        val h = src.height
        val (cw, ch) = if (w / h.toFloat() > target) (h * target).toInt() to h
        else w to (w / target).toInt()
        val x = (w - cw) / 2
        val y = (h - ch) / 2
        val cropped = Bitmap.createBitmap(src, x, y, cw, ch)
        val outW = 800
        val outH = (outW / target).toInt()
        return Bitmap.createScaledBitmap(cropped, outW, outH, true)
    }
}

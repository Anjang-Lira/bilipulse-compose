package com.lira.bilipulse.cmp3.auto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.lira.bilipulse.cmp3.data.Payload
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * 封面仓库：抓取时顺手把稿件封面裁成 16:9 存到本地，
 * 车机侧读文件、不联网——AA 在绑定服务时对响应时间很敏感，
 * 当场下载封面会被当成卡死。
 */
object CoverStore {

    private val mem = object : LruCache<String, Bitmap>(24) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    private fun dir(ctx: Context) = File(ctx.filesDir, "covers").apply { mkdirs() }

    private fun file(ctx: Context, id: String): File = File(dir(ctx), "$id.jpg")

    /** 磁盘里的 JPEG 原样返回，直接交给 CarIcon / MediaMetadata 的 artworkData */
    fun bytes(ctx: Context, id: String): ByteArray? {
        if (id.isBlank()) return null
        val f = file(ctx, id)
        return if (f.exists() && f.length() > 0) runCatching { f.readBytes() }.getOrNull() else null
    }

    fun bitmap(ctx: Context, id: String): Bitmap? {
        if (id.isBlank()) return null
        mem.get(id)?.let { return it }
        val b = bytes(ctx, id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: return null
        mem.put(id, b)
        return b
    }

    /** 后台把最新几期稿件的封面裁好落盘，最多 6 张 */
    fun prefetch(ctx: Context, payload: Payload?) {
        val videos = payload?.videos?.take(6) ?: return
        thread(isDaemon = true) {
            videos.forEach { v ->
                if (v.pic.isBlank()) return@forEach
                val f = file(ctx, v.bvid.ifBlank { v.pic.hashCode().toString() })
                if (f.exists() && f.length() > 0) return@forEach
                val bmp = download(v.pic) ?: return@forEach
                runCatching {
                    FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                }
            }
        }
    }

    private fun download(url: String): Bitmap? = try {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 7000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13)")
            setRequestProperty("Referer", "https://www.bilibili.com/")
        }
        conn.inputStream.use { input ->
            BitmapFactory.decodeStream(input)?.let { crop16x9(it) }
        }
    } catch (e: Exception) {
        null
    }

    /** 居中裁 16:9：车机卡片的封面比例必须一致，不然一屏里高矮不齐 */
    private fun crop16x9(src: Bitmap): Bitmap {
        val target = 16f / 9f
        val w = src.width
        val h = src.height
        val cw = if (w / h.toFloat() > target) (h * target).toInt() else w
        val ch = if (w / h.toFloat() > target) h else (w / target).toInt()
        val cropped = Bitmap.createBitmap(src, (w - cw) / 2, (h - ch) / 2, cw, ch)
        val outW = 720
        return Bitmap.createScaledBitmap(cropped, outW, (outW / target).toInt(), true)
    }
}

package com.lira.bilipulse.cmp3.auto

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.lira.bilipulse.cmp3.MainActivity
import com.lira.bilipulse.cmp3.data.Payload
import com.lira.bilipulse.cmp3.data.parseFs
import com.lira.bilipulse.cmp3.data.parsePayload
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * AA 的媒体通道（media3 版）。
 *
 * 之前是 MediaBrowserServiceCompat + 空会话，车机上只剩一张列表：没有时长、队列、进度条，
 * 因为那些能力都来自「真播放器」。这版是 MediaLibrarySession + ExoPlayer：
 * 每条数据 = 一条 20 秒静默「曲目」（不发声，但有真实时长/进度/队列），
 * 封面是抓取时裁好的 16:9，副标题写播放量、弹幕。
 *
 * 浏览树分三层：根 → 哔哩哔哩 / 兽频道 / 最新稿件 → 具体条目，
 * 至少能把两个站分开；能不能并排成三个 tab 由宿主决定。
 */
class AutoMediaService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(SilenceFactory())
            .build()
        player.repeatMode = Player.REPEAT_MODE_OFF

        session = MediaLibrarySession.Builder(this, player, Library())
            .setSessionActivity(openApp())
            .build()

        val queue = biliItems() + videoItems()
        if (queue.isNotEmpty()) {
            player.setMediaItems(queue.map { it.toMediaItem(this) }, 0, 0L)
            player.prepare()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    // ------------------------------------------------------------------ 浏览树

    private inner class Library : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("BiliPulse")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                )
                .build()
            return Futures.immediateFuture(
                LibraryResult.ofItem(root, LibraryParams.Builder().setRecent(true).build())
            )
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            // 宿主带的「最近」参数直接回最新稿件，其余按浏览树往下走
            val list: List<StatItem> = when {
                params?.isRecent == true -> videoItems()
                parentId == ROOT -> sections()
                parentId == SECTION_BILI -> biliItems()
                parentId == SECTION_FS -> fsItems()
                parentId == SECTION_VIDEO -> videoItems()
                else -> emptyList()
            }
            return Futures.immediateFuture(
                LibraryResult.ofItemList(
                    ImmutableList.copyOf(list.map { it.toMediaItem(this@AutoMediaService) }),
                    null,
                )
            )
        }

        /**
         * 车机点某一条时，宿主是拿 mediaId 回来问「这一条长什么样」的。
         * media3 的默认实现直接返回 ERROR_BAD_VALUE，于是车机上就只剩
         * 「无法加载您所选的内容」——这不是写不进详情，是压根没解析到条目。
         */
        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val item = find(mediaId)
                ?: return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            return Futures.immediateFuture(
                LibraryResult.ofItem(item.toMediaItem(this@AutoMediaService), null)
            )
        }

        override fun onAddMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.map { resolve(it.mediaId) }
            return Futures.immediateFuture(resolved.toMutableList())
        }

        override fun onSetMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val resolved = mediaItems.map { resolve(it.mediaId) }
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    resolved,
                    if (startIndex in resolved.indices) startIndex else 0,
                    if (startPositionMs >= 0L) startPositionMs else 0L,
                )
            )
        }

        /** 车机开机时恢复「上次在放什么」，不给就又是一张空卡片 */
        override fun onPlaybackResumption(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val queue = (videoItems() + biliItems()).map { it.toMediaItem(this@AutoMediaService) }
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(ImmutableList.copyOf(queue), 0, 0L)
            )
        }
    }

    /** 把 mediaId 还原成一条带封面、带时长、能进的条目 */
    private fun resolve(mediaId: String): MediaItem =
        find(mediaId)?.toMediaItem(this) ?: MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri("bilipulse://$mediaId")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("BiliPulse")
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setDurationMs(20_000L)
                    .build()
            )
            .build()

    private fun find(mediaId: String): StatItem? =
        (sections() + biliItems() + fsItems() + videoItems()).firstOrNull { it.id == mediaId }

    // ------------------------------------------------------------------ 数据

    private fun prefs() = getSharedPreferences("bp", Context.MODE_PRIVATE)

    private fun payload(): Payload? = prefs().getString("last_json", null)?.let { parsePayload(it) }

    private fun updatedAt(): String = prefs().getLong("refresh_at", 0L).takeIf { it > 0L }
        ?.let { SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(it)) } ?: "未知"

    /** 根下的三个分组：哔哩哔哩 / 兽频道 / 最新稿件 */
    private fun sections(): List<StatItem> {
        val p = payload()
        val fs = prefs().getString("last_fs_json", null)?.let { parseFs(it) }
        return listOf(
            StatItem(
                SECTION_BILI, "哔哩哔哩",
                if (p != null) "粉丝 ${fmt(p.stats.fans)} · 播放 ${fmt(p.stats.views)}" else "还没有数据",
                "B站 UP 主数据", "", 0L, browsable = true, album = "BiliPulse",
            ),
            StatItem(
                SECTION_FS, "兽频道",
                if (fs?.ok == true) "今日浏览 ${fmt(fs.todayViews)} · 爪印 ${fmt(fs.todayPaws)}" else "还没有数据",
                "兽频道今日数据", "", 0L, browsable = true, album = "BiliPulse",
            ),
            StatItem(
                SECTION_VIDEO, "最新稿件",
                if (p != null) "${p.videos.size} 条 · 更新 ${updatedAt()}" else "还没有数据",
                "最近发布的稿件", "", 0L, browsable = true, album = "BiliPulse",
            ),
        )
    }

    private fun biliItems(): List<StatItem> {
        val p = payload() ?: return emptyList()
        val t = updatedAt()
        fun metric(id: String, name: String, v: Long) = StatItem(
            id, name, "${fmt(v)} · 更新 $t", "", "", 20_000L, album = "哔哩哔哩",
        )
        return listOf(
            StatItem(
                "up", p.up.name.ifBlank { "BiliPulse" },
                "UID ${p.up.mid} · 更新 $t", p.up.sign, "up", 20_000L, album = "哔哩哔哩",
            ),
            metric("fans", "粉丝", p.stats.fans),
            metric("views", "播放", p.stats.views),
            metric("likes", "获赞", p.stats.likes),
            metric("archive", "稿件数", p.stats.archiveCount),
            metric("danmaku", "弹幕", p.stats.danmaku),
        )
    }

    private fun fsItems(): List<StatItem> {
        val f = prefs().getString("last_fs_json", null)?.let { parseFs(it) } ?: return emptyList()
        if (!f.ok) return emptyList()
        return listOf(
            StatItem("fs_v", "今日浏览", "${fmt(f.todayViews)} 次", "兽频道 · 今日", "", 20_000L, album = "兽频道"),
            StatItem("fs_p", "今日爪印", "${fmt(f.todayPaws)} 个", "兽频道 · 今日", "", 20_000L, album = "兽频道"),
            StatItem("fs_t", "总浏览", "${fmt(f.views)} 次", "兽频道 · 累计", "", 20_000L, album = "兽频道"),
            StatItem("fs_l", "总获赞", "${fmt(f.likes)} 个", "兽频道 · 累计", "", 20_000L, album = "兽频道"),
        )
    }

    private fun videoItems(): List<StatItem> = payload()?.videos?.take(6)?.map { v ->
        StatItem(
            "v_${v.bvid}",
            v.title.ifBlank { "未命名稿件" },
            "播放 ${fmt(v.play)} · 弹幕 ${fmt(v.danmaku)}",
            listOf(v.bvid, v.date, v.duration)
                .filter { it.isNotBlank() }.joinToString(" · "),
            v.bvid.ifBlank { v.pic.hashCode().toString() },
            // 轨道长度用稿件的真实时长，进度条才会走成视频的长度
            clockMs(v.duration).takeIf { it > 1_000L } ?: 20_000L,
            album = "哔哩哔哩 · 稿件",
        )
    } ?: emptyList()

    /** "12:34" / "1:02:03" → 毫秒 */
    private fun clockMs(clock: String): Long {
        if (clock.isBlank()) return 0L
        val parts = clock.split(':').mapNotNull { it.trim().toIntOrNull() }
        if (parts.isEmpty()) return 0L
        var sec = 0L
        for (x in parts) sec = sec * 60 + x
        return sec * 1000L
    }

    companion object {
        const val ROOT = "root"
        const val SECTION_BILI = "sec_bili"
        const val SECTION_FS = "sec_fs"
        const val SECTION_VIDEO = "sec_video"

        fun fmt(v: Long): String = when {
            v >= 100_000_000 -> String.format(Locale.US, "%.1f亿", v / 100_000_000.0)
            v >= 10_000 -> String.format(Locale.US, "%.1f万", v / 10_000.0)
            else -> v.toString()
        }
    }
}

/** 一条「曲目」= 一项数据；browsable 的则是浏览树里的分组节点 */
private data class StatItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val desc: String,
    val coverId: String,
    val durMs: Long,
    val browsable: Boolean = false,
    val album: String = "",
) {
    fun toMediaItem(ctx: Context): MediaItem {
        val art = CoverStore.bytes(ctx, coverId)
        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(subtitle)
            .setDescription(desc)
            .setIsBrowsable(browsable)
            .setIsPlayable(!browsable)
            .apply {
                if (!browsable) setDurationMs(durMs)
                if (album.isNotBlank()) setAlbumTitle(album)
                if (art != null) setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri("bilipulse://$id")
            .setMediaMetadata(meta)
            .build()
    }
}

/** 所有 URI 都映射成静默音轨：没有声音，但有时长、有进度、能进队列 */
private class SilenceFactory : MediaSource.Factory {

    override fun setDrmSessionManagerProvider(
        drmSessionManagerProvider: DrmSessionManagerProvider,
    ): MediaSource.Factory = this

    override fun setLoadErrorHandlingPolicy(
        loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
    ): MediaSource.Factory = this

    override fun getSupportedTypes(): IntArray = intArrayOf(C.TRACK_TYPE_AUDIO)

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        SilenceMediaSource(20_000_000L)
}

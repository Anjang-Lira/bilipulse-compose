package com.lira.bilipulse.cmp3

import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.lira.bilipulse.cmp3.data.fmt
import java.net.HttpURLConnection
import java.net.URL

/** 助理回答里的一段内容。刻意做得很小，够表达"像 AI 在写字"就够了。 */
internal sealed interface MdBlock {
    data class Head(val text: String) : MdBlock
    data class Para(val text: String) : MdBlock
    data class Bullet(val items: List<String>) : MdBlock
    data class Img(val url: String) : MdBlock
    data class Chart(val caption: String, val bars: List<Pair<String, Float>>, val unit: String) : MdBlock
    object Rule : MdBlock
}

private fun MdBlock.chars(): Int = when (this) {
    is MdBlock.Head -> text.length
    is MdBlock.Para -> text.length
    is MdBlock.Bullet -> items.sumOf { it.length }
    else -> 0
}

/** 把流式进度切成"整块已显示 / 当前块显示前 n 字 / 未开始"。 */
@Composable
internal fun StreamingBlocks(
    blocks: List<MdBlock>,
    images: Map<String, ImageBitmap?>,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val total = remember(blocks) { blocks.sumOf { it.chars() } }
    var shown by remember(blocks) { mutableIntStateOf(if (animate) 0 else total) }

    LaunchedEffect(blocks, animate) {
        if (!animate) return@LaunchedEffect
        while (shown < total) {
            delay(18)
            shown = (shown + 2).coerceAtMost(total)
        }
    }

    Column(modifier.fillMaxWidth()) {
        var consumed = 0
        blocks.forEach { block ->
            val left = (shown - consumed).coerceAtLeast(0)
            if (block.chars() > 0 && left <= 0) {
                consumed += block.chars()
                return@forEach
            }
            when (block) {
                is MdBlock.Head -> {
                    val t = block.text.take(left)
                    if (t.isNotEmpty()) {
                        Text(
                            text = t,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                        )
                    }
                }

                is MdBlock.Para -> {
                    val t = block.text.take(left)
                    if (t.isNotEmpty()) {
                        Text(
                            text = mdSpan(t),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }

                is MdBlock.Bullet -> {
                    var used = 0
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        block.items.forEachIndexed { i, item ->
                            val avail = (left - used).coerceAtLeast(0)
                            if (avail <= 0) return@forEachIndexed
                            used += item.length
                            val t = item.take(avail)
                            if (t.isEmpty()) return@forEachIndexed
                            Row(Modifier.fillMaxWidth()) {
                                Text(
                                    "•",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = mdSpan(t),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                is MdBlock.Img -> {
                    Cover(
                        url = block.url,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .height(132.dp)
                            .clip(RoundedCornerShape(18.dp)),
                        fallback = images[block.url],
                    )
                }

                is MdBlock.Chart -> {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        BarChart(block.bars, block.unit)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = block.caption,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        )
                    }
                }

                MdBlock.Rule -> {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    )
                }
            }
            consumed += block.chars()
        }
    }
}

/** 极简 markdown：只认 **加粗**。 */
private fun mdSpan(raw: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < raw.length) {
        val start = raw.indexOf("**", i)
        if (start < 0) {
            append(raw.substring(i))
            break
        }
        append(raw.substring(i, start))
        val end = raw.indexOf("**", start + 2)
        if (end < 0) {
            append(raw.substring(start))
            break
        }
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
            append(raw.substring(start + 2, end))
        }
        i = end + 2
    }
}

@Composable
private fun BarChart(bars: List<Pair<String, Float>>, unit: String) {
    val maxV = bars.maxOfOrNull { it.second }?.coerceAtLeast(1f) ?: 1f
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(Modifier.fillMaxWidth()) {
        bars.forEachIndexed { i, (label, v) ->
            val frac by animateFloatAsState(v / maxV, label = "bar$i")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.width(66.dp),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(12.dp)
                        .clip(CircleShape)
                        .background(track),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(track),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(frac.coerceIn(0.02f, 1f))
                            .fillMaxSize()
                            .background(if (i % 2 == 0) primary else tertiary, CircleShape),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = fmt(v.toLong()) + unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.width(46.dp),
                )
            }
        }
    }
}

@Composable
internal fun Cover(url: String, modifier: Modifier = Modifier, fallback: ImageBitmap? = null) {
    val bmp by produceState<ImageBitmap?>(initialValue = fallback, url) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                var u = url.trim()
                if (u.startsWith("//")) u = "https:$u"
                if (u.isEmpty()) return@runCatching null
                val conn = (URL(u).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36",
                    )
                    setRequestProperty("Referer", "https://www.bilibili.com/")
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
        if (loaded != null) value = loaded
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        bmp?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 抓取过程中的灰色步骤行：做完打勾，当前那条转圈。 */
@Composable
internal fun StepLine(text: String, state: Int) {
    val ring = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 3.dp),
    ) {
        Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
            when (state) {
                0 -> Box(
                    Modifier.size(14.dp),
                ) {
                    Canvas(Modifier.size(14.dp)) {
                        drawCircle(
                            color = ring,
                            radius = size.minDimension / 2 - 1.dp.toPx(),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()),
                        )
                    }
                }

                1 -> androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.8.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                else -> {
                    Box(
                        Modifier
                            .size(14.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "✓",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(9.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (state == 2) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.92f),
        )
    }
}

/** 给 TTS 用的纯文本，去掉 markdown 标记。 */
internal fun blocksPlainText(blocks: List<MdBlock>): String = buildString {
    blocks.forEach { b ->
        when (b) {
            is MdBlock.Head -> appendLine(b.text)
            is MdBlock.Para -> appendLine(b.text.replace("**", ""))
            is MdBlock.Bullet -> b.items.forEach { appendLine(it.replace("**", "")) }
            is MdBlock.Chart -> appendLine(
                b.caption + "。" + b.bars.joinToString("，") { "${it.first} ${it.second.toLong()}" },
            )
            else -> Unit
        }
    }
}.trim()

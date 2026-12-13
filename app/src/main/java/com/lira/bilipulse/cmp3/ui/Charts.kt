package com.lira.bilipulse.cmp3.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lira.bilipulse.cmp3.data.fmt

/**
 * 折线图。Compose 没有官方图表组件，按 M3 数据可视化规范自绘：
 * 24% 透明度的面积渐变 + 2dp 主色描边 + 数据点。
 */
@Composable
fun LineChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        for (i in 0..3) {
            val y = h * i / 3f
            drawLine(
                color = grid.copy(alpha = 0.6f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f,
            )
        }
        if (values.size < 2) return@Canvas
        val minV = values.min()
        val maxV = values.max()
        val span = (maxV - minV).let { if (it <= 0f) 1f else it }
        val pad = 6.dp.toPx()
        val pts = values.mapIndexed { i, v ->
            Offset(
                x = pad + (w - pad * 2) * (i.toFloat() / (values.size - 1)),
                y = h - pad - (h - pad * 2) * ((v - minV) / span),
            )
        }
        val line = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
        }
        val area = Path().apply {
            addPath(line)
            lineTo(pts.last().x, h)
            lineTo(pts.first().x, h)
            close()
        }
        drawPath(
            path = area,
            brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)),
        )
        drawPath(
            path = line,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        pts.forEach { drawCircle(color, radius = 3.dp.toPx(), center = it) }
    }
}

/** 环形占比图：官方没有，按 M3 规范自绘，环宽 14dp、圆角端点。 */
@Composable
fun Donut(
    parts: List<Triple<String, Float, Color>>,
    modifier: Modifier = Modifier,
    centerTitle: String = "",
    centerSub: String = "",
) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke),
            )
            val total = parts.sumOf { it.second.toDouble() }.toFloat().takeIf { it > 0f } ?: 1f
            var start = -90f
            parts.forEach { (_, value, color) ->
                val sweep = 360f * (value / total)
                if (sweep > 0f) {
                    drawArc(
                        color = color,
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    start += sweep
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (centerSub.isNotEmpty()) {
                Text(
                    text = centerSub,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 横向条形：标签 + 数值 + 轨道条，用于「投稿 / 播放 / 弹幕 / 获赞」这类不同量级指标。 */
@Composable
fun BarRow(
    label: String,
    value: Long,
    max: Long,
    color: Color,
    suffix: String = "",
) {
    val frac = if (max <= 0L) 0f else (value.toFloat() / max).coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Spacer(Modifier.weight(1f))
            Text(
                text = fmt(value) + suffix,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(5.dp))
                    .background(color)
            )
        }
    }
}

/** 双平台对比条：一条轨道里按比例切两段。 */
@Composable
fun CompareBar(
    leftLabel: String,
    leftValue: Long,
    leftColor: Color,
    rightLabel: String,
    rightValue: Long,
    rightColor: Color,
) {
    val total = (leftValue + rightValue).takeIf { it > 0 } ?: 1L
    val lf = (leftValue.toFloat() / total).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(leftColor))
                Spacer(Modifier.width(6.dp))
                Text(leftLabel, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(6.dp))
                Text(fmt(leftValue), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(rightColor))
                Spacer(Modifier.width(6.dp))
                Text(rightLabel, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(6.dp))
                Text(fmt(rightValue), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (lf > 0f) {
                Box(Modifier.fillMaxWidth(lf).fillMaxHeight().background(leftColor))
            }
            if (lf < 1f) {
                Box(Modifier.weight(1f).fillMaxHeight().background(rightColor))
            }
        }
    }
}

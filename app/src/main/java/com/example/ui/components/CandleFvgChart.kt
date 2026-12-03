package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.domain.Candle
import com.example.domain.FvgZone
import com.example.domain.QuantAnalyzer
import com.example.domain.TradeDirection
import com.example.ui.theme.BearishCrimson
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.Gold24K
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.TelegramSky
import kotlin.math.max
import kotlin.math.min

@Composable
fun CandleFvgChart(
    candles: List<Candle>,
    fvgZones: List<FvgZone>,
    direction: TradeDirection,
    entry: Double?,
    stopLoss: Double?,
    tp1: Double?,
    tp2: Double?,
    modifier: Modifier = Modifier
) {
    val visibleCandles = remember(candles) { candles.takeLast(55) }
    if (visibleCandles.isEmpty()) return

    val quant = remember { QuantAnalyzer() }
    val closes = remember(visibleCandles) { visibleCandles.map { it.close } }
    val ema9 = remember(closes) { quant.calculateEmaSeries(closes, 9) }
    val ema21 = remember(closes) { quant.calculateEmaSeries(closes, 21) }
    val ema50 = remember(closes) { quant.calculateEmaSeries(closes, 50) }

    val startOffsetIndex = (candles.size - visibleCandles.size).coerceAtLeast(0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianBg)
            .border(1.dp, ObsidianOutline, RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "الشموع المستخرجة (${visibleCandles.size}) + FVG (${fvgZones.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LegendDot("EMA9", Gold24K)
                LegendDot("EMA21", TelegramSky)
                LegendDot("FVG", BullishEmerald)
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
        ) {
            val w = size.width
            val h = size.height

            val allPrices = buildList {
                visibleCandles.forEach {
                    add(it.high)
                    add(it.low)
                }
                entry?.let { add(it) }
                stopLoss?.let { add(it) }
                tp1?.let { add(it) }
                tp2?.let { add(it) }
            }
            val rawMin = allPrices.minOrNull() ?: return@Canvas
            val rawMax = allPrices.maxOrNull() ?: return@Canvas
            val padding = ((rawMax - rawMin) * 0.08).coerceAtLeast(rawMax * 0.0005)
            val minPrice = rawMin - padding
            val maxPrice = rawMax + padding
            val priceSpan = (maxPrice - minPrice).coerceAtLeast(1e-6)

            fun priceToY(p: Double): Float {
                val norm = ((maxPrice - p) / priceSpan).toFloat()
                return (norm * h).coerceIn(0f, h)
            }

            // Subtle horizontal grid
            for (g in 1..3) {
                val gy = h * (g / 4f)
                drawLine(
                    color = Color(0x229AA7BD),
                    start = Offset(0f, gy),
                    end = Offset(w, gy),
                    strokeWidth = 1f
                )
            }

            val slotW = w / visibleCandles.size.coerceAtLeast(1)
            val bodyW = (slotW * 0.62f).coerceIn(2f, 12f)

            // Draw FVG zones
            fvgZones.forEach { zone ->
                val relStart = (zone.startIndex - startOffsetIndex).coerceIn(0, visibleCandles.lastIndex)
                val leftX = relStart * slotW
                val topY = priceToY(zone.topPrice)
                val botY = priceToY(zone.bottomPrice)
                val rectTop = min(topY, botY)
                val rectHeight = max(4f, kotlin.math.abs(botY - topY))
                val fillColor = if (zone.isBullish) {
                    BullishEmerald.copy(alpha = 0.16f)
                } else {
                    BearishCrimson.copy(alpha = 0.16f)
                }
                val borderColor = if (zone.isBullish) {
                    BullishEmerald.copy(alpha = 0.7f)
                } else {
                    BearishCrimson.copy(alpha = 0.7f)
                }
                drawRect(
                    color = fillColor,
                    topLeft = Offset(leftX, rectTop),
                    size = Size(w - leftX, rectHeight)
                )
                drawRect(
                    color = borderColor,
                    topLeft = Offset(leftX, rectTop),
                    size = Size(w - leftX, rectHeight),
                    style = Stroke(width = 1.2f)
                )
            }

            // Draw candlesticks
            visibleCandles.forEachIndexed { i, c ->
                val cx = i * slotW + slotW / 2f
                val bull = c.close >= c.open
                val candleColor = if (bull) BullishEmerald else BearishCrimson

                drawLine(
                    color = candleColor,
                    start = Offset(cx, priceToY(c.high)),
                    end = Offset(cx, priceToY(c.low)),
                    strokeWidth = 1.6f
                )

                val openY = priceToY(c.open)
                val closeY = priceToY(c.close)
                val top = min(openY, closeY)
                val bodyH = max(2.2f, kotlin.math.abs(closeY - openY))
                drawRect(
                    color = candleColor,
                    topLeft = Offset(cx - bodyW / 2f, top),
                    size = Size(bodyW, bodyH)
                )
            }

            // Draw EMA lines
            fun drawEmaLine(series: List<Double>, color: Color) {
                if (series.size < 2) return
                val path = Path()
                series.forEachIndexed { idx, v ->
                    val x = idx * slotW + slotW / 2f
                    val y = priceToY(v)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path = path, color = color, style = Stroke(width = 2.2f))
            }

            drawEmaLine(ema50, Color(0xFF9E7BFF))
            drawEmaLine(ema21, TelegramSky)
            drawEmaLine(ema9, Gold24K)

            // Draw Trade Levels (Entry, SL, TP1, TP2)
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
            fun drawLevel(p: Double?, color: Color) {
                if (p == null) return
                val y = priceToY(p)
                drawLine(
                    color = color,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 2f,
                    pathEffect = dash
                )
            }

            if (direction != TradeDirection.NONE) {
                drawLevel(entry, Gold24K)
                drawLevel(stopLoss, BearishCrimson)
                drawLevel(tp1, BullishEmerald)
                drawLevel(tp2, Color(0xFF34D399))
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(color)
                .padding(horizontal = 4.dp, vertical = 4.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

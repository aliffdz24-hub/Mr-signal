package com.example.domain

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class BitmapCandleScanner {

    fun scanFromBitmap(
        bitmap: Bitmap,
        metadata: Mt5OcrMetadata
    ): Result<Phase2ExtractionPayload> = runCatching {
        val calibration = metadata.axisCalibration
            ?: throw IllegalStateException("تعذر معايرة محور الأسعار من الشاشة — تأكد أن شارت MT5 ظاهر بوضوح")

        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        scanFromPixels(
            pixels = pixels,
            width = width,
            height = height,
            metadata = metadata,
            calibration = calibration
        )
    }

    fun scanFromPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        metadata: Mt5OcrMetadata,
        calibration: AxisCalibration
    ): Phase2ExtractionPayload {
        val left = metadata.plotLeftPx.coerceIn(0, width - 2)
        val right = metadata.plotRightPx.coerceIn(left + 10, width - 1)
        val top = metadata.plotTopPx.coerceIn(0, height - 2)
        val bottom = metadata.plotBottomPx.coerceIn(top + 20, height - 1)
        val plotW = right - left + 1

        // 1. Estimate plot background color by sampling evenly spaced points
        val bgRgb = estimateBackgroundColor(pixels, width, left, top, right, bottom)
        val bgR = red(bgRgb)
        val bgG = green(bgRgb)
        val bgB = blue(bgRgb)
        val isDarkTheme = (bgR + bgG + bgB) / 3 < 128

        // 2. Classify each pixel inside plot area & strip full-width horizontal lines (grid / current price line)
        val plotH = bottom - top + 1
        // 0 = bg, 1 = bull, 2 = bear, 3 = neutral contrast
        val mask = ByteArray(plotW * plotH)
        val rowLitCount = IntArray(plotH)

        for (dy in 0 until plotH) {
            val y = top + dy
            val rowBase = y * width
            var litInRow = 0
            for (dx in 0 until plotW) {
                val x = left + dx
                val px = pixels[rowBase + x]
                val cls = classifyPixel(px, bgR, bgG, bgB, isDarkTheme)
                if (cls != 0.toByte()) {
                    mask[dy * plotW + dx] = cls
                    litInRow++
                }
            }
            rowLitCount[dy] = litInRow
        }

        // Mask out horizontal lines (e.g. current bid price line spanning across chart)
        val horizontalLineThreshold = (plotW * 0.40).toInt().coerceAtLeast(12)
        for (dy in 0 until plotH) {
            if (rowLitCount[dy] >= horizontalLineThreshold) {
                val offset = dy * plotW
                for (dx in 0 until plotW) {
                    mask[offset + dx] = 0
                }
            }
        }

        // Ignore top-left MT5 symbol/OHLC text area so white text isn't misread as candles
        val textMaskW = (plotW * 0.62).toInt()
        val textMaskH = (plotH * 0.14).toInt()
        for (dy in 0 until min(plotH, textMaskH)) {
            val offset = dy * plotW
            for (dx in 0 until min(plotW, textMaskW)) {
                if (mask[offset + dx] == 3.toByte()) {
                    mask[offset + dx] = 0
                }
            }
        }

        // 3. Column-wise scan to find candle clusters
        val colHasCandle = BooleanArray(plotW)
        val colHighDy = IntArray(plotW) { -1 }
        val colLowDy = IntArray(plotW) { -1 }
        for (dx in 0 until plotW) {
            var firstDy = -1
            var lastDy = -1
            var count = 0
            for (dy in 0 until plotH) {
                if (mask[dy * plotW + dx] != 0.toByte()) {
                    if (firstDy == -1) firstDy = dy
                    lastDy = dy
                    count++
                }
            }
            // Require at least 3 lit pixels in column to avoid single-dot grid artifacts
            if (count >= 3 && (lastDy - firstDy) >= 2) {
                colHasCandle[dx] = true
                colHighDy[dx] = firstDy
                colLowDy[dx] = lastDy
            }
        }

        val clusters = mutableListOf<IntRange>()
        var dx = 0
        while (dx < plotW) {
            if (colHasCandle[dx]) {
                val start = dx
                while (dx + 1 < plotW && colHasCandle[dx + 1]) {
                    dx++
                }
                val end = dx
                val clusterWidth = end - start + 1
                // Discard unrealistically wide non-candle blobs (> 8% of chart width)
                if (clusterWidth <= max(24, (plotW * 0.08).toInt())) {
                    clusters += (start..end)
                }
            }
            dx++
        }

        val extracted = mutableListOf<Candle>()
        for (range in clusters) {
            val clusterW = range.last - range.first + 1
            var minDy = Int.MAX_VALUE
            var maxDy = Int.MIN_VALUE
            var bullVotes = 0
            var bearVotes = 0

            val rowWidths = IntArray(plotH)
            for (dy in 0 until plotH) {
                var rowActive = 0
                for (cx in range) {
                    val c = mask[dy * plotW + cx]
                    if (c != 0.toByte()) {
                        rowActive++
                        if (c == 1.toByte()) bullVotes++
                        if (c == 2.toByte()) bearVotes++
                    }
                }
                rowWidths[dy] = rowActive
                if (rowActive > 0) {
                    if (dy < minDy) minDy = dy
                    if (dy > maxDy) maxDy = dy
                }
            }

            if (minDy == Int.MAX_VALUE || maxDy <= minDy) continue
            val totalHeight = maxDy - minDy + 1

            // Filter dotted vertical grid lines: dotted line has very low fill density across tall span
            val nonEmptyRows = (minDy..maxDy).count { rowWidths[it] > 0 }
            if (clusterW == 1 && nonEmptyRows < totalHeight * 0.45 && (bullVotes + bearVotes) < 4) {
                continue
            }

            // Separate candle body from thin wicks
            val bodyThreshold = if (clusterW >= 3) max(2, (clusterW * 0.55).toInt()) else 1
            var bodyTopDy = -1
            var bodyBottomDy = -1
            for (dy in minDy..maxDy) {
                if (rowWidths[dy] >= bodyThreshold) {
                    if (bodyTopDy == -1) bodyTopDy = dy
                    bodyBottomDy = dy
                }
            }
            if (bodyTopDy == -1) {
                bodyTopDy = minDy + (totalHeight * 0.25).toInt()
                bodyBottomDy = maxDy - (totalHeight * 0.25).toInt()
            }
            if (bodyBottomDy < bodyTopDy) bodyBottomDy = bodyTopDy

            val highPrice = calibration.yToPrice((top + minDy).toFloat())
            val lowPrice = calibration.yToPrice((top + maxDy).toFloat())
            val topBodyPrice = calibration.yToPrice((top + bodyTopDy).toFloat())
            val botBodyPrice = calibration.yToPrice((top + bodyBottomDy).toFloat())

            if (highPrice <= 0.0 || lowPrice <= 0.0 || topBodyPrice <= 0.0 || botBodyPrice <= 0.0) {
                continue
            }

            val isBullish = bullVotes >= bearVotes
            val openP = if (isBullish) botBodyPrice else topBodyPrice
            val closeP = if (isBullish) topBodyPrice else botBodyPrice
            val safeHigh = max(highPrice, max(openP, closeP))
            val safeLow = min(lowPrice, min(openP, closeP))
            val xCenterPx = left + (range.first + range.last) / 2f

            extracted += Candle(
                index = extracted.size,
                open = openP,
                high = safeHigh,
                low = safeLow,
                close = closeP,
                xRatio = xCenterPx / width.toFloat()
            )
        }

        // Snap the rightmost candle to exact MT5 header OHLC if close matches axis
        val header = metadata.headerOhlc
        val axisCurrent = header?.close
            ?: metadata.currentPrice
            ?: extracted.lastOrNull()?.close
            ?: 0.0

        if (header != null && extracted.isNotEmpty() && axisCurrent > 0.0) {
            val last = extracted.last()
            val diffRatio = abs(last.close - header.close) / header.close
            if (diffRatio <= 0.015) {
                extracted[extracted.lastIndex] = last.copy(
                    open = header.open,
                    high = header.high,
                    low = header.low,
                    close = header.close
                )
            }
        }

        return Phase2ExtractionPayload(
            symbol = metadata.symbol,
            timeframe = metadata.timeframe,
            axisCurrentPrice = axisCurrent,
            axisMinPrice = calibration.yToPrice(bottom.toFloat()),
            axisMaxPrice = calibration.yToPrice(top.toFloat()),
            candles = extracted,
            plotLeftRatio = left / width.toFloat(),
            plotTopRatio = top / height.toFloat(),
            plotRightRatio = right / width.toFloat(),
            plotBottomRatio = bottom / height.toFloat(),
            isMarketClosed = metadata.isMarketClosed
        )
    }

    private fun estimateBackgroundColor(
        pixels: IntArray,
        width: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): Int {
        val rs = IntArray(49)
        val gs = IntArray(49)
        val bs = IntArray(49)
        var k = 0
        for (iy in 1..7) {
            val y = top + ((bottom - top) * iy) / 8
            for (ix in 1..7) {
                val x = left + ((right - left) * ix) / 8
                val px = pixels[y * width + x]
                rs[k] = red(px)
                gs[k] = green(px)
                bs[k] = blue(px)
                k++
            }
        }
        rs.sort()
        gs.sort()
        bs.sort()
        return rgb(rs[24], gs[24], bs[24])
    }

    private fun classifyPixel(
        px: Int,
        bgR: Int,
        bgG: Int,
        bgB: Int,
        isDarkTheme: Boolean
    ): Byte {
        val r = red(px)
        val g = green(px)
        val b = blue(px)

        val dist = abs(r - bgR) + abs(g - bgG) + abs(b - bgB)
        if (dist < 42) return 0

        // Chromatic bull/bear candle detection (MT5 default green/teal vs red/orange)
        if (g > r + 14 && g > bgG + 18) return 1
        if (r > g + 14 && r > bgR + 18) return 2

        // Neutral contrast (wicks or monochrome candles) - skip dim gray grid lines
        val luma = (r + g + b) / 3
        val bgLuma = (bgR + bgG + bgB) / 3
        val lumaContrast = abs(luma - bgLuma)
        if (isDarkTheme && lumaContrast > 95) return 3
        if (!isDarkTheme && lumaContrast > 95) return 3

        return 0
    }

    private fun red(px: Int): Int = (px ushr 16) and 0xFF
    private fun green(px: Int): Int = (px ushr 8) and 0xFF
    private fun blue(px: Int): Int = px and 0xFF
    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
}

package com.example.domain

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

data class OcrPriceTick(
    val yCenter: Float,
    val xLeft: Float,
    val price: Double
)

data class AxisCalibration(
    val slope: Double,
    val intercept: Double
) {
    fun yToPrice(y: Float): Double = (slope * y) + intercept

    fun priceToY(price: Double): Float {
        if (abs(slope) < 1e-12) return 0f
        return ((price - intercept) / slope).toFloat()
    }
}

data class Mt5OcrMetadata(
    val symbol: String,
    val timeframe: String,
    val headerOhlc: Candle?,
    val currentPrice: Double?,
    val plotLeftPx: Int,
    val plotTopPx: Int,
    val plotRightPx: Int,
    val plotBottomPx: Int,
    val axisCalibration: AxisCalibration?,
    val isMarketClosed: Boolean
)

class Mt5ChartOcrExtractor {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun extractMetadata(bitmap: Bitmap): Result<Mt5OcrMetadata> = runCatching {
        val text = recognizeText(bitmap)
        parseOcrText(text, bitmap.width, bitmap.height)
    }

    private suspend fun recognizeText(bitmap: Bitmap): Text =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { err ->
                    if (cont.isActive) cont.resumeWithException(err)
                }
        }

    private fun parseOcrText(text: Text, width: Int, height: Int): Mt5OcrMetadata {
        val lines = text.textBlocks.flatMap { it.lines }
        val w = width.toFloat()
        val h = height.toFloat()

        var symbol = "XAUUSD"
        var timeframe = "M5"
        var headerOhlc: Candle? = null
        var isMarketClosed = false

        val plotTopPx = (h * 0.102f).toInt()
        var plotBottomPx = (h * 0.80f).toInt()
        var plotRightPx = (w * 0.825f).toInt()
        val plotLeftPx = (w * 0.015f).toInt()

        val symbolTfRegex = Regex("""\b([A-Z]{3,10}(?:[./-]?[A-Z0-9]{1,6})?)\b.*?(\b(?:M1|M5|M15|M30|H1|H4|D1|W1|MN1?)\b)""")
        val standaloneTfRegex = Regex("""\b(M1|M5|M15|M30|H1|H4|D1|W1|MN)\b""")
        val standaloneSymbolRegex = Regex("""\b([A-Z]{6}|XAUUSD|XAGUSD|US30|NAS100|SPX500|GER40|UK100|BTCUSD|ETHUSD)\b""")
        val numberRegex = Regex("""\d{1,6}\.\d{1,5}""")
        val indicatorOrAxisRegex = Regex("""^(RSI|MACD|ATR|OsMA|Stoch|CCI|ADX|AO|WPR|MFI|OBV|Bulls|Bears)\b""", RegexOption.IGNORE_CASE)
        val dateAxisRegex = Regex("""\b(\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)|\d{4}\.\d{2}\.\d{2})\b""", RegexOption.IGNORE_CASE)

        val candidateTicks = mutableListOf<OcrPriceTick>()
        val subPaneTopCandidates = mutableListOf<Int>()

        for (line in lines) {
            val box: Rect = line.boundingBox ?: continue
            val raw = line.text.trim()
            if (raw.isBlank()) continue

            if (raw.contains("السوق مغلق") || raw.contains("Market closed", ignoreCase = true)) {
                isMarketClosed = true
            }

            // Detect top toolbar / chart header symbol & timeframe
            if (box.centerY() < h * 0.24f && box.centerX() < w * 0.78f) {
                val combined = symbolTfRegex.find(raw.uppercase())
                if (combined != null) {
                    val sym = combined.groupValues[1]
                    if (sym !in setOf("SELL", "BUY", "GOLD", "DOLLAR", "MT5")) {
                        symbol = sym
                    }
                    timeframe = combined.groupValues[2]
                } else {
                    standaloneSymbolRegex.find(raw.uppercase())?.let { m ->
                        val cand = m.groupValues[1]
                        if (cand !in setOf("DOLLAR", "SIGNAL")) symbol = cand
                    }
                    standaloneTfRegex.find(raw.uppercase())?.let { m ->
                        timeframe = m.groupValues[1]
                    }
                }

                // Detect OHLC line: 4 numbers like 3728.342 3729.841 3727.995 3728.392
                if (headerOhlc == null && box.centerY() > h * 0.09f) {
                    val nums = numberRegex.findAll(raw.replace(",", ".")).mapNotNull {
                        it.value.toDoubleOrNull()
                    }.toList()
                    if (nums.size >= 4) {
                        val o = nums[0]
                        val hi = nums[1]
                        val lo = nums[2]
                        val cl = nums[3]
                        if (o > 0 && hi >= lo && cl > 0) {
                            headerOhlc = Candle(
                                index = 0,
                                open = o,
                                high = maxOf(hi, o, cl),
                                low = minOf(lo, o, cl),
                                close = cl
                            )
                        }
                    }
                }
            }

            // Detect bottom boundary of main price chart (RSI/MACD/ATR sub-panes or time axis)
            if (box.top > h * 0.28f && box.bottom < h * 0.85f && box.left < w * 0.75f) {
                if (indicatorOrAxisRegex.containsMatchIn(raw) || dateAxisRegex.containsMatchIn(raw)) {
                    subPaneTopCandidates += (box.top - (h * 0.012f).toInt())
                }
            }

            // Detect right price axis labels
            if (box.left >= w * 0.76f && box.centerY() > h * 0.09f && box.centerY() < h * 0.84f) {
                // Ignore countdown timers like 04:40
                if (!raw.contains(":")) {
                    val cleaned = raw.replace(" ", "").replace(",", ".")
                    val priceVal = numberRegex.find(cleaned)?.value?.toDoubleOrNull()
                        ?: cleaned.toDoubleOrNull()
                    if (priceVal != null && priceVal > 0.0) {
                        candidateTicks += OcrPriceTick(
                            yCenter = box.centerY().toFloat(),
                            xLeft = box.left.toFloat(),
                            price = priceVal
                        )
                    }
                }
            }
        }

        if (subPaneTopCandidates.isNotEmpty()) {
            val minSubPaneTop = subPaneTopCandidates.minOrNull()!!
            plotBottomPx = minSubPaneTop.coerceIn((h * 0.35f).toInt(), (h * 0.83f).toInt())
        }

        // Keep ticks inside the main price pane
        val mainPaneTicks = candidateTicks
            .filter { it.yCenter >= plotTopPx && it.yCenter <= plotBottomPx }
            .sortedBy { it.yCenter }

        if (mainPaneTicks.size >= 2) {
            val leftMedian = mainPaneTicks.map { it.xLeft }.sorted()[mainPaneTicks.size / 2]
            plotRightPx = (leftMedian - 6f).toInt().coerceIn((w * 0.74f).toInt(), (w * 0.89f).toInt())
        }

        val calibration = fitAxisCalibration(mainPaneTicks)
        val currentPrice = headerOhlc?.close
            ?: mainPaneTicks.firstOrNull { tick ->
                calibration != null && abs(tick.price - calibration.yToPrice(tick.yCenter)) / tick.price < 0.01
            }?.price

        return Mt5OcrMetadata(
            symbol = symbol,
            timeframe = timeframe,
            headerOhlc = headerOhlc,
            currentPrice = currentPrice,
            plotLeftPx = plotLeftPx,
            plotTopPx = plotTopPx,
            plotRightPx = plotRightPx,
            plotBottomPx = plotBottomPx,
            axisCalibration = calibration,
            isMarketClosed = isMarketClosed
        )
    }

    companion object {
        fun fitAxisCalibration(ticks: List<OcrPriceTick>): AxisCalibration? {
            if (ticks.size < 2) return null

            val slopes = mutableListOf<Double>()
            for (i in 0 until ticks.size) {
                for (j in i + 1 until ticks.size) {
                    val dy = (ticks[j].yCenter - ticks[i].yCenter).toDouble()
                    val dp = ticks[j].price - ticks[i].price
                    if (dy > 18.0 && dp < 0.0) {
                        slopes += dp / dy
                    }
                }
            }
            if (slopes.isEmpty()) return null
            slopes.sort()
            val medianSlope = slopes[slopes.size / 2]

            val intercepts = ticks.map { it.price - medianSlope * it.yCenter }.sorted()
            val medianIntercept = intercepts[intercepts.size / 2]

            val inliers = ticks.filter { tick ->
                val predicted = medianSlope * tick.yCenter + medianIntercept
                predicted > 0.0 && abs(tick.price - predicted) / predicted <= 0.008
            }
            if (inliers.size < 2) {
                return AxisCalibration(medianSlope, medianIntercept)
            }

            val meanY = inliers.map { it.yCenter.toDouble() }.average()
            val meanP = inliers.map { it.price }.average()
            var num = 0.0
            var den = 0.0
            for (t in inliers) {
                val dy = t.yCenter - meanY
                num += dy * (t.price - meanP)
                den += dy * dy
            }
            if (abs(den) < 1e-6) return AxisCalibration(medianSlope, medianIntercept)
            val finalSlope = num / den
            if (finalSlope >= 0.0) return AxisCalibration(medianSlope, medianIntercept)
            val finalIntercept = meanP - finalSlope * meanY
            return AxisCalibration(finalSlope, finalIntercept)
        }
    }
}

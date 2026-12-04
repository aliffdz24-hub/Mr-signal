package com.example

import com.example.domain.AxisCalibration
import com.example.domain.BitmapCandleScanner
import com.example.domain.Candle
import com.example.domain.Mt5ChartOcrExtractor
import com.example.domain.Mt5OcrMetadata
import com.example.domain.OcrPriceTick
import com.example.domain.Phase2ExtractionPayload
import com.example.domain.QuantAnalyzer
import com.example.domain.TradeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Mt5LocalVisionTest {

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    @Test
    fun axisCalibrationIgnoresOutliersAndFitsLinearly() {
        val ticks = listOf(
            OcrPriceTick(yCenter = 200f, xLeft = 850f, price = 3800.0),
            OcrPriceTick(yCenter = 400f, xLeft = 850f, price = 3750.0),
            OcrPriceTick(yCenter = 500f, xLeft = 850f, price = 440.0), // OCR glitch outlier
            OcrPriceTick(yCenter = 600f, xLeft = 850f, price = 3700.0),
            OcrPriceTick(yCenter = 800f, xLeft = 850f, price = 3650.0)
        )
        val cal = Mt5ChartOcrExtractor.fitAxisCalibration(ticks)
        assertNotNull(cal)
        assertEquals(3725.0, cal!!.yToPrice(500f), 0.5)
    }

    @Test
    fun pixelScannerExtractsCandlesAndIgnoresHorizontalBidLine() {
        val width = 400
        val height = 400
        val black = argb(0, 0, 0)
        val pixels = IntArray(width * height) { black }

        val bullColor = argb(0, 180, 110)
        val bearColor = argb(220, 60, 60)
        val bidLineColor = argb(180, 180, 180)

        for (i in 0 until 35) {
            val xStart = 20 + i * 8
            val isBull = i % 2 == 0
            val cColor = if (isBull) bullColor else bearColor
            val topY = 120 + (i % 5) * 10
            val botY = topY + 30
            for (y in topY..botY) {
                for (dx in 0..3) {
                    pixels[y * width + (xStart + dx)] = cColor
                }
            }
            for (y in (topY - 8)..(botY + 8)) {
                pixels[y * width + (xStart + 1)] = cColor
            }
        }

        for (x in 10 until 340) {
            pixels[140 * width + x] = bidLineColor
        }

        val calibration = AxisCalibration(slope = -0.5, intercept = 3850.0)
        val metadata = Mt5OcrMetadata(
            symbol = "XAUUSD",
            timeframe = "M5",
            headerOhlc = null,
            currentPrice = calibration.yToPrice(135f),
            plotLeftPx = 10,
            plotTopPx = 40,
            plotRightPx = 340,
            plotBottomPx = 320,
            axisCalibration = calibration,
            isMarketClosed = false
        )

        val scanner = BitmapCandleScanner()
        val payload = scanner.scanFromPixels(pixels, width, height, metadata, calibration)
        assertEquals(35, payload.candles.size)
        assertTrue(payload.candles.all { it.high >= it.low && it.close > 0.0 })
    }

    @Test
    fun marketClosedSuppressesTradeSignalsEvenWithConfluence() {
        val candles = List(52) { i ->
            val base = 3700.0 + i
            Candle(i, open = base, high = base + 10.0, low = base - 1.0, close = base + 8.0)
        }
        val payload = Phase2ExtractionPayload(
            symbol = "XAUUSD",
            timeframe = "M1",
            axisCurrentPrice = candles.last().close,
            candles = candles,
            isMarketClosed = true
        )
        val result = QuantAnalyzer().analyze(payload, emptyList())
        assertTrue(result.isValid)
        assertEquals(TradeDirection.NONE, result.signal)
    }
}

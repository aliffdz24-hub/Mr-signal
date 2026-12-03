package com.example

import com.example.domain.Candle
import com.example.domain.Phase2ExtractionPayload
import com.example.domain.QuantAnalyzer
import com.example.domain.TradeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuantAnalyzerTest {

    private val analyzer = QuantAnalyzer()

    @Test
    fun rejectsExtractionWithFewerThan30Candles() {
        val candles = List(29) { i ->
            Candle(i, open = 2600.0 + i, high = 2602.0 + i, low = 2599.0 + i, close = 2601.0 + i)
        }
        val payload = Phase2ExtractionPayload(
            symbol = "XAUUSD",
            timeframe = "M15",
            axisCurrentPrice = candles.last().close,
            candles = candles
        )
        val result = analyzer.analyze(payload, emptyList())
        assertFalse(result.isValid)
        assertTrue(result.rejectionReason?.contains("30") == true)
    }

    @Test
    fun rejectsExtractionWithZeroPriceValues() {
        val candles = MutableList(35) { i ->
            Candle(i, open = 2600.0 + i, high = 2602.0 + i, low = 2599.0 + i, close = 2601.0 + i)
        }
        candles[12] = candles[12].copy(low = 0.0)
        val payload = Phase2ExtractionPayload(
            symbol = "XAUUSD",
            timeframe = "M15",
            axisCurrentPrice = candles.last().close,
            candles = candles
        )
        val result = analyzer.analyze(payload, emptyList())
        assertFalse(result.isValid)
    }

    @Test
    fun rejectsExtractionWhenLastCloseDiffersMoreThanHalfPercent() {
        val candles = List(35) { i ->
            Candle(i, open = 2600.0, high = 2605.0, low = 2598.0, close = 2602.0)
        }
        val payload = Phase2ExtractionPayload(
            symbol = "XAUUSD",
            timeframe = "M15",
            axisCurrentPrice = 2650.0, // ~1.8% away
            candles = candles
        )
        val result = analyzer.analyze(payload, emptyList())
        assertFalse(result.isValid)
        assertTrue(result.rejectionReason?.contains("0.5%") == true)
    }

    @Test
    fun mergesOverlappingCandlesAcrossScans() {
        val scan1 = List(35) { i ->
            val base = 2600.0 + i
            Candle(i, timeLabel = "T$i", open = base, high = base + 2.0, low = base - 1.0, close = base + 1.0)
        }
        val scan2 = List(35) { j ->
            val i = j + 10 // shifts forward by 10 candles, overlapping 25
            val base = 2600.0 + i
            Candle(j, timeLabel = "T$i", open = base, high = base + 2.0, low = base - 1.0, close = base + 1.0)
        }
        val merged = analyzer.mergeCandles(scan1, scan2)
        assertEquals(45, merged.size)
        assertEquals("T0", merged.first().timeLabel)
        assertEquals("T44", merged.last().timeLabel)
    }

    @Test
    fun triggersBullishSignalOnEmaConfluenceAndBreakoutWithAtrLevels() {
        // 50 candles steadily rising, ending with a strong 48-bar high breakout
        val candles = List(52) { i ->
            val base = 2600.0 + (i * 1.2)
            if (i < 51) {
                Candle(i, open = base, high = base + 1.5, low = base - 1.0, close = base + 0.8)
            } else {
                // Strong breakout bar above all prior highs
                Candle(i, open = base, high = base + 18.0, low = base - 0.5, close = base + 16.0)
            }
        }
        val payload = Phase2ExtractionPayload(
            symbol = "XAUUSD",
            timeframe = "M15",
            axisCurrentPrice = candles.last().close,
            candles = candles
        )
        val result = analyzer.analyze(payload, emptyList())
        assertTrue(result.isValid)
        assertEquals(TradeDirection.BUY, result.signal)
        assertEquals(
            "الشموع مستخرجة من لقطة شاشة، دقة أقل من بيانات الوسيط",
            result.source
        )
        assertNotNull(result.stopLoss)
        assertNotNull(result.tp1)
        assertNotNull(result.tp2)
        assertTrue(result.stopLoss!! < result.entry!!)
        assertTrue(result.tp1!! > result.entry)
        assertTrue(result.tp2!! > result.tp1)
    }

    @Test
    fun detectsBullishAndBearishFvgZones() {
        val candles = listOf(
            Candle(0, open = 100.0, high = 102.0, low = 99.0, close = 101.0),
            Candle(1, open = 101.5, high = 110.0, low = 101.0, close = 109.0),
            Candle(2, open = 109.0, high = 112.0, low = 105.0, close = 111.0) // low 105 > candle0 high 102 => Bullish FVG
        )
        val fvgs = analyzer.detectFvgZones(candles)
        assertEquals(1, fvgs.size)
        assertTrue(fvgs.first().isBullish)
        assertEquals(105.0, fvgs.first().topPrice, 0.01)
        assertEquals(102.0, fvgs.first().bottomPrice, 0.01)
    }
}

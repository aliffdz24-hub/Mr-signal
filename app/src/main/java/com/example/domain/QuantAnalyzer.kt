package com.example.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class QuantAnalyzer {

    fun validateExtraction(payload: Phase2ExtractionPayload): String? {
        if (payload.candles.size < 30) {
            return "تم رفض الاستخلاص: عدد الشموع المستخرجة (${payload.candles.size}) أقل من 30 شمعة"
        }
        if (!payload.axisCurrentPrice.isFinite() || payload.axisCurrentPrice <= 0.0) {
            return "تم رفض الاستخلاص: السعر الحالي على المحور غير صالح"
        }
        for (c in payload.candles) {
            if (!c.open.isFinite() || !c.high.isFinite() || !c.low.isFinite() || !c.close.isFinite()) {
                return "تم رفض الاستخلاص: يحتوي على قيم غير رقمية"
            }
            if (c.open <= 0.0 || c.high <= 0.0 || c.low <= 0.0 || c.close <= 0.0) {
                return "تم رفض الاستخلاص: يحتوي على قيم صفرية أو سالبة"
            }
            if (c.high < c.low) {
                return "تم رفض الاستخلاص: قمة الشمعة أقل من قاعها"
            }
        }
        val lastClose = payload.candles.last().close
        val diffRatio = abs(lastClose - payload.axisCurrentPrice) / payload.axisCurrentPrice
        if (diffRatio > 0.005) {
            val pct = String.format(java.util.Locale.US, "%.2f", diffRatio * 100.0)
            return "تم رفض الاستخلاص: إغلاق آخر شمعة يختلف بنسبة $pct% (> 0.5%) عن سعر المحور"
        }
        return null
    }

    fun mergeCandles(existing: List<Candle>, incoming: List<Candle>): List<Candle> {
        if (existing.isEmpty()) {
            return incoming.takeLast(MAX_MERGED_CANDLES).mapIndexed { i, c -> c.copy(index = i) }
        }
        if (incoming.isEmpty()) {
            return existing.takeLast(MAX_MERGED_CANDLES).mapIndexed { i, c -> c.copy(index = i) }
        }

        val maxOverlap = min(existing.size, incoming.size)
        var bestOverlap = 0
        for (k in maxOverlap downTo 3) {
            var allMatch = true
            for (i in 0 until k) {
                val e = existing[existing.size - k + i]
                val n = incoming[i]
                if (!candlesMatch(e, n)) {
                    allMatch = false
                    break
                }
            }
            if (allMatch) {
                bestOverlap = k
                break
            }
        }

        val combined = if (bestOverlap > 0) {
            existing.dropLast(bestOverlap) + incoming
        } else {
            val lastExistingClose = existing.last().close
            val firstIncomingOpen = incoming.first().open
            val gapRatio = abs(firstIncomingOpen - lastExistingClose) / lastExistingClose
            if (gapRatio <= 0.015) {
                existing + incoming
            } else {
                incoming
            }
        }

        return combined
            .takeLast(MAX_MERGED_CANDLES)
            .mapIndexed { idx, c -> c.copy(index = idx) }
    }

    fun analyze(
        payload: Phase2ExtractionPayload,
        existingCandles: List<Candle>
    ): Phase2QuantResult {
        val rejection = validateExtraction(payload)
        if (rejection != null) {
            return Phase2QuantResult(
                isValid = false,
                rejectionReason = rejection,
                symbol = payload.symbol,
                timeframe = payload.timeframe,
                axisCurrentPrice = payload.axisCurrentPrice,
                axisMinPrice = payload.axisMinPrice,
                axisMaxPrice = payload.axisMaxPrice,
                extractedCount = payload.candles.size,
                mergedCandleCount = existingCandles.size,
                signal = TradeDirection.NONE,
                entry = null,
                stopLoss = null,
                tp1 = null,
                tp2 = null,
                confidence = 0,
                ema9 = null,
                ema21 = null,
                ema50 = null,
                rsi14 = null,
                atr14 = null,
                rangeHigh48 = null,
                rangeLow48 = null,
                triggeredRules = emptyList(),
                fvgZones = emptyList(),
                mergedCandles = existingCandles,
                plotLeftRatio = payload.plotLeftRatio,
                plotTopRatio = payload.plotTopRatio,
                plotRightRatio = payload.plotRightRatio,
                plotBottomRatio = payload.plotBottomRatio
            )
        }

        val merged = mergeCandles(existingCandles, payload.candles)
        val closes = merged.map { it.close }

        val ema9Series = calculateEmaSeries(closes, 9)
        val ema21Series = calculateEmaSeries(closes, 21)
        val ema50Series = calculateEmaSeries(closes, 50)
        val rsi14Series = calculateRsiSeries(closes, 14)
        val atr14 = calculateAtr14(merged, 14)
        val fvgZones = detectFvgZones(merged)

        val ema9 = ema9Series.last()
        val ema21 = ema21Series.last()
        val ema50 = ema50Series.last()
        val currRsi = rsi14Series.last()
        val prevRsi = if (rsi14Series.size >= 2) rsi14Series[rsi14Series.size - 2] else currRsi
        val recentRsiWindow = rsi14Series.takeLast(4)
        val lastCandle = merged.last()
        val entryPrice = payload.axisCurrentPrice

        val lookbackWindow = merged.dropLast(1).takeLast(48)
        val rangeHigh48 = lookbackWindow.maxOf { it.high }
        val rangeLow48 = lookbackWindow.minOf { it.low }

        val bullRules = mutableListOf<String>()
        val bearRules = mutableListOf<String>()

        // Core Rule 1: EMA 9/21 + EMA 50 Trend Filter
        if (ema9 > ema21 && lastCandle.close > ema50 && ema21 >= ema50 * 0.999) {
            bullRules += "توافق EMA 9/21 الصاعد فوق فلتر الاتجاه EMA 50"
        }
        if (ema9 < ema21 && lastCandle.close < ema50 && ema21 <= ema50 * 1.001) {
            bearRules += "توافق EMA 9/21 الهابط أسفل فلتر الاتجاه EMA 50"
        }

        // Core Rule 2: RSI 14 bounce at 30 / 70 aligned with Trend
        val dippedNear30 = recentRsiWindow.any { it <= 30.5 }
        val peakedNear70 = recentRsiWindow.any { it >= 69.5 }
        if (lastCandle.close > ema50 && dippedNear30 && currRsi > prevRsi && currRsi > 30.0) {
            bullRules += "ارتداد RSI(14) من منطقة 30 متوافق مع الاتجاه الصاعد"
        }
        if (lastCandle.close < ema50 && peakedNear70 && currRsi < prevRsi && currRsi < 70.0) {
            bearRules += "ارتداد RSI(14) من منطقة 70 متوافق مع الاتجاه الهابط"
        }

        // Core Rule 3: 48-candle range breakout
        if (lastCandle.close > rangeHigh48) {
            bullRules += "اختراق قمة نطاق آخر ${lookbackWindow.size} شمعة"
        }
        if (lastCandle.close < rangeLow48) {
            bearRules += "كسر قاع نطاق آخر ${lookbackWindow.size} شمعة"
        }

        // Hidden Institutional Scalping Strategy A: Liquidity Sweep + Rejection Wick
        val recentSwingWindow = merged.dropLast(2).takeLast(12)
        if (recentSwingWindow.isNotEmpty()) {
            val swingLow = recentSwingWindow.minOf { it.low }
            val swingHigh = recentSwingWindow.maxOf { it.high }
            val barRange = (lastCandle.high - lastCandle.low).coerceAtLeast(1e-6)
            val lowerWick = min(lastCandle.open, lastCandle.close) - lastCandle.low
            val upperWick = lastCandle.high - max(lastCandle.open, lastCandle.close)

            if (lastCandle.low < swingLow && lastCandle.close > swingLow && lowerWick / barRange >= 0.38) {
                bullRules += "سحب سيولة سفلي مع ذيل رفض شرائي"
            }
            if (lastCandle.high > swingHigh && lastCandle.close < swingHigh && upperWick / barRange >= 0.38) {
                bearRules += "سحب سيولة علوي مع ذيل رفض بيعي"
            }
        }

        // Hidden Institutional Scalping Strategy B: Unmitigated FVG Tap aligned with Trend
        val activeBullFvgRetest = fvgZones.any {
            it.isBullish && !it.mitigated &&
                lastCandle.low <= it.topPrice && lastCandle.close >= it.bottomPrice
        }
        val activeBearFvgRetest = fvgZones.any {
            !it.isBullish && !it.mitigated &&
                lastCandle.high >= it.bottomPrice && lastCandle.close <= it.topPrice
        }
        if (activeBullFvgRetest && lastCandle.close >= ema50) {
            bullRules += "إعادة اختبار فجوة قيمة عادلة شرائية (FVG)"
        }
        if (activeBearFvgRetest && lastCandle.close <= ema50) {
            bearRules += "إعادة اختبار فجوة قيمة عادلة بيعية (FVG)"
        }

        // Hidden Institutional Scalping Strategy C: EMA Pullback Micro-Momentum
        if (merged.size >= 4) {
            val prev = merged[merged.size - 2]
            val bodyRatio = abs(lastCandle.close - lastCandle.open) /
                (lastCandle.high - lastCandle.low).coerceAtLeast(1e-6)
            if (ema9 > ema21 && prev.low <= ema21 * 1.0008 &&
                lastCandle.close > ema9 && lastCandle.close > lastCandle.open && bodyRatio >= 0.45
            ) {
                bullRules += "ارتداد سكالبينج من متوسط EMA 21 مع زخم صاعد"
            }
            if (ema9 < ema21 && prev.high >= ema21 * 0.9992 &&
                lastCandle.close < ema9 && lastCandle.close < lastCandle.open && bodyRatio >= 0.45
            ) {
                bearRules += "ارتداد سكالبينج من متوسط EMA 21 مع زخم هابط"
            }
        }

        // Hidden Dead-Market Volatility Gate
        val avgRange = merged.takeLast(20).map { it.high - it.low }.average()
        val isDeadVolatility = avgRange <= 0.0 || atr14 < avgRange * 0.35

        val direction = when {
            payload.isMarketClosed || isDeadVolatility -> TradeDirection.NONE
            bullRules.size >= 2 && bullRules.size > bearRules.size -> TradeDirection.BUY
            bearRules.size >= 2 && bearRules.size > bullRules.size -> TradeDirection.SELL
            else -> TradeDirection.NONE
        }

        val activeRules = when {
            payload.isMarketClosed -> listOf("السوق مغلق حالياً — تم إيقاف إشارات الدخول")
            isDeadVolatility -> listOf("تذبذب ضعيف جداً (ركود سيولة)")
            direction == TradeDirection.BUY -> bullRules
            direction == TradeDirection.SELL -> bearRules
            else -> (bullRules + bearRules).ifEmpty {
                listOf("توافق أقل من قاعدتين (Buy=${bullRules.size}, Sell=${bearRules.size})")
            }
        }

        val safeAtr = atr14.coerceAtLeast(entryPrice * 0.0005)
        val sl = when (direction) {
            TradeDirection.BUY -> entryPrice - (1.5 * safeAtr)
            TradeDirection.SELL -> entryPrice + (1.5 * safeAtr)
            TradeDirection.NONE -> null
        }
        val tp1 = when (direction) {
            TradeDirection.BUY -> entryPrice + (2.0 * safeAtr)
            TradeDirection.SELL -> entryPrice - (2.0 * safeAtr)
            TradeDirection.NONE -> null
        }
        val tp2 = when (direction) {
            TradeDirection.BUY -> entryPrice + (3.5 * safeAtr)
            TradeDirection.SELL -> entryPrice - (3.5 * safeAtr)
            TradeDirection.NONE -> null
        }

        val confidence = when (direction) {
            TradeDirection.BUY -> (56 + (bullRules.size * 10)).coerceIn(55, 96)
            TradeDirection.SELL -> (56 + (bearRules.size * 10)).coerceIn(55, 96)
            TradeDirection.NONE -> 0
        }

        return Phase2QuantResult(
            isValid = true,
            rejectionReason = null,
            symbol = payload.symbol,
            timeframe = payload.timeframe,
            axisCurrentPrice = entryPrice,
            axisMinPrice = payload.axisMinPrice,
            axisMaxPrice = payload.axisMaxPrice,
            extractedCount = payload.candles.size,
            mergedCandleCount = merged.size,
            signal = direction,
            entry = if (direction != TradeDirection.NONE) entryPrice else null,
            stopLoss = sl,
            tp1 = tp1,
            tp2 = tp2,
            confidence = confidence,
            ema9 = ema9,
            ema21 = ema21,
            ema50 = ema50,
            rsi14 = currRsi,
            atr14 = atr14,
            rangeHigh48 = rangeHigh48,
            rangeLow48 = rangeLow48,
            triggeredRules = activeRules,
            fvgZones = fvgZones,
            mergedCandles = merged,
            plotLeftRatio = payload.plotLeftRatio,
            plotTopRatio = payload.plotTopRatio,
            plotRightRatio = payload.plotRightRatio,
            plotBottomRatio = payload.plotBottomRatio
        )
    }

    fun calculateEmaSeries(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val k = 2.0 / (period + 1.0)
        val result = MutableList(values.size) { 0.0 }
        val seedWindow = min(values.size, period)
        var ema = values.take(seedWindow).average()
        for (i in values.indices) {
            ema = if (i < seedWindow - 1) {
                values.take(i + 1).average()
            } else if (i == seedWindow - 1) {
                values.take(seedWindow).average()
            } else {
                (values[i] * k) + (ema * (1.0 - k))
            }
            result[i] = ema
        }
        return result
    }

    fun calculateRsiSeries(closes: List<Double>, period: Int = 14): List<Double> {
        if (closes.size < 2) return List(closes.size) { 50.0 }
        val result = MutableList(closes.size) { 50.0 }
        val effectivePeriod = min(period, closes.size - 1)

        var gainSum = 0.0
        var lossSum = 0.0
        for (i in 1..effectivePeriod) {
            val change = closes[i] - closes[i - 1]
            if (change > 0) gainSum += change else lossSum += abs(change)
        }
        var avgGain = gainSum / effectivePeriod
        var avgLoss = lossSum / effectivePeriod

        result[effectivePeriod] = computeRsiFromAvg(avgGain, avgLoss)
        for (i in (effectivePeriod + 1) until closes.size) {
            val change = closes[i] - closes[i - 1]
            val gain = if (change > 0) change else 0.0
            val loss = if (change < 0) abs(change) else 0.0
            avgGain = ((avgGain * (effectivePeriod - 1)) + gain) / effectivePeriod
            avgLoss = ((avgLoss * (effectivePeriod - 1)) + loss) / effectivePeriod
            result[i] = computeRsiFromAvg(avgGain, avgLoss)
        }
        return result
    }

    fun calculateAtr14(candles: List<Candle>, period: Int = 14): Double {
        if (candles.isEmpty()) return 0.0
        if (candles.size == 1) return candles[0].high - candles[0].low

        val trList = MutableList(candles.size) { 0.0 }
        trList[0] = candles[0].high - candles[0].low
        for (i in 1 until candles.size) {
            val curr = candles[i]
            val prevClose = candles[i - 1].close
            val tr = max(
                curr.high - curr.low,
                max(abs(curr.high - prevClose), abs(curr.low - prevClose))
            )
            trList[i] = tr
        }

        val effectivePeriod = min(period, trList.size)
        var atr = trList.take(effectivePeriod).average()
        for (i in effectivePeriod until trList.size) {
            atr = ((atr * (effectivePeriod - 1)) + trList[i]) / effectivePeriod
        }
        return atr
    }

    fun detectFvgZones(candles: List<Candle>): List<FvgZone> {
        if (candles.size < 3) return emptyList()
        val zones = mutableListOf<FvgZone>()
        for (i in 2 until candles.size) {
            val left = candles[i - 2]
            val right = candles[i]
            val minGap = right.close * 0.00015

            if (right.low - left.high > minGap) {
                val top = right.low
                val bottom = left.high
                val mitigated = (i + 1 until candles.size).any { j -> candles[j].low <= bottom }
                zones += FvgZone(
                    isBullish = true,
                    startIndex = i - 2,
                    endIndex = i,
                    topPrice = top,
                    bottomPrice = bottom,
                    mitigated = mitigated,
                    startXRatio = left.xRatio,
                    endXRatio = right.xRatio
                )
            }

            if (left.low - right.high > minGap) {
                val top = left.low
                val bottom = right.high
                val mitigated = (i + 1 until candles.size).any { j -> candles[j].high >= top }
                zones += FvgZone(
                    isBullish = false,
                    startIndex = i - 2,
                    endIndex = i,
                    topPrice = top,
                    bottomPrice = bottom,
                    mitigated = mitigated,
                    startXRatio = left.xRatio,
                    endXRatio = right.xRatio
                )
            }
        }
        return zones.filter { !it.mitigated }.takeLast(6)
    }

    private fun computeRsiFromAvg(avgGain: Double, avgLoss: Double): Double {
        if (avgLoss == 0.0) return if (avgGain == 0.0) 50.0 else 100.0
        val rs = avgGain / avgLoss
        return 100.0 - (100.0 / (1.0 + rs))
    }

    private fun candlesMatch(a: Candle, b: Candle): Boolean {
        if (!a.timeLabel.isNullOrBlank() && !b.timeLabel.isNullOrBlank()) {
            return a.timeLabel == b.timeLabel
        }
        return closeEnough(a.open, b.open) &&
            closeEnough(a.high, b.high) &&
            closeEnough(a.low, b.low) &&
            closeEnough(a.close, b.close)
    }

    private fun closeEnough(x: Double, y: Double): Boolean {
        if (x <= 0.0 || y <= 0.0) return false
        return abs(x - y) / x <= 0.0025
    }

    companion object {
        private const val MAX_MERGED_CANDLES = 300
    }
}

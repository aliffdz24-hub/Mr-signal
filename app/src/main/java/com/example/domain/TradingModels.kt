package com.example.domain

enum class TradeDirection {
    BUY,
    SELL,
    NONE;

    val arabicLabel: String
        get() = when (this) {
            BUY -> "شراء (BUY)"
            SELL -> "بيع (SELL)"
            NONE -> "لا توجد صفقة"
        }
}

data class Candle(
    val index: Int,
    val timeLabel: String? = null,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val xRatio: Float? = null
)

data class FvgZone(
    val isBullish: Boolean,
    val startIndex: Int,
    val endIndex: Int,
    val topPrice: Double,
    val bottomPrice: Double,
    val mitigated: Boolean = false,
    val startXRatio: Float? = null,
    val endXRatio: Float? = null
)

data class Phase1AnalysisResult(
    val symbol: String,
    val timeframe: String,
    val currentPrice: Double,
    val trend: String,
    val keyLevels: List<Double>,
    val signal: TradeDirection,
    val entry: Double?,
    val stopLoss: Double?,
    val tp1: Double?,
    val tp2: Double?,
    val confidence: Int,
    val reasoning: String,
    val axisMinPrice: Double? = null,
    val axisMaxPrice: Double? = null,
    val fvgZones: List<FvgZone> = emptyList()
)

data class Phase2ExtractionPayload(
    val symbol: String,
    val timeframe: String,
    val axisCurrentPrice: Double,
    val axisMinPrice: Double? = null,
    val axisMaxPrice: Double? = null,
    val candles: List<Candle>,
    val plotLeftRatio: Float = 0.03f,
    val plotTopRatio: Float = 0.12f,
    val plotRightRatio: Float = 0.83f,
    val plotBottomRatio: Float = 0.78f,
    val isMarketClosed: Boolean = false
)

data class Phase2QuantResult(
    val isValid: Boolean,
    val rejectionReason: String? = null,
    val symbol: String,
    val timeframe: String,
    val axisCurrentPrice: Double,
    val axisMinPrice: Double? = null,
    val axisMaxPrice: Double? = null,
    val extractedCount: Int,
    val mergedCandleCount: Int,
    val signal: TradeDirection,
    val entry: Double?,
    val stopLoss: Double?,
    val tp1: Double?,
    val tp2: Double?,
    val confidence: Int,
    val ema9: Double?,
    val ema21: Double?,
    val ema50: Double?,
    val rsi14: Double?,
    val atr14: Double?,
    val rangeHigh48: Double?,
    val rangeLow48: Double?,
    val triggeredRules: List<String>,
    val fvgZones: List<FvgZone>,
    val mergedCandles: List<Candle>,
    val plotLeftRatio: Float = 0.03f,
    val plotTopRatio: Float = 0.12f,
    val plotRightRatio: Float = 0.83f,
    val plotBottomRatio: Float = 0.78f,
    val source: String = PHASE_TWO_SOURCE_TAG
) {
    companion object {
        const val PHASE_TWO_SOURCE_TAG =
            "الشموع مستخرجة من لقطة شاشة، دقة أقل من بيانات الوسيط"
    }
}

data class ChartOverlayPayload(
    val symbol: String,
    val timeframe: String,
    val direction: TradeDirection,
    val currentPrice: Double,
    val entry: Double?,
    val stopLoss: Double?,
    val tp1: Double?,
    val tp2: Double?,
    val axisMinPrice: Double,
    val axisMaxPrice: Double,
    val fvgZones: List<FvgZone>,
    val totalCandleCount: Int,
    val plotLeftRatio: Float = 0.03f,
    val plotTopRatio: Float = 0.12f,
    val plotRightRatio: Float = 0.83f,
    val plotBottomRatio: Float = 0.78f,
    val timestamp: Long = System.currentTimeMillis()
)

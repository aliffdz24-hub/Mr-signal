package com.example.data

import com.example.data.local.CandleRecordEntity
import com.example.data.local.MrSignalDao
import com.example.data.local.SignalRecordEntity
import com.example.data.local.TelegramSubscriberEntity
import com.example.domain.Candle
import com.example.domain.FvgZone
import com.example.domain.Phase1AnalysisResult
import com.example.domain.Phase2QuantResult
import com.example.domain.TradeDirection
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

class MrSignalRepository(private val dao: MrSignalDao) {

    val signalsFlow: Flow<List<SignalRecordEntity>> = dao.observeSignals()
    val subscribersFlow: Flow<List<TelegramSubscriberEntity>> = dao.observeActiveSubscribers()
    val totalStoredCandlesFlow: Flow<Int> = dao.observeTotalStoredCandles()

    suspend fun loadMergedCandles(symbol: String, timeframe: String): List<Candle> {
        val key = buildSeriesKey(symbol, timeframe)
        return dao.getCandlesForSeries(key).map {
            Candle(
                index = it.sequenceIndex,
                timeLabel = it.timeLabel,
                open = it.open,
                high = it.high,
                low = it.low,
                close = it.close
            )
        }
    }

    suspend fun saveMergedCandles(
        symbol: String,
        timeframe: String,
        candles: List<Candle>
    ) {
        val normalizedSymbol = normalizeKeyPart(symbol)
        val normalizedTf = normalizeKeyPart(timeframe)
        val key = buildSeriesKey(normalizedSymbol, normalizedTf)
        val now = System.currentTimeMillis()
        val entities = candles.mapIndexed { idx, c ->
            CandleRecordEntity(
                seriesKey = key,
                symbol = normalizedSymbol,
                timeframe = normalizedTf,
                sequenceIndex = idx,
                timeLabel = c.timeLabel,
                open = c.open,
                high = c.high,
                low = c.low,
                close = c.close,
                updatedAt = now
            )
        }
        dao.replaceSeriesCandles(key, entities)
    }

    suspend fun savePhase1Signal(
        result: Phase1AnalysisResult,
        telegramSentCount: Int
    ): Long {
        val rulesJson = JSONArray(
            listOfNotNull(
                "الاتجاه: ${result.trend}",
                if (result.keyLevels.isNotEmpty()) {
                    "مستويات رئيسية: ${result.keyLevels.joinToString(", ")}"
                } else null
            )
        ).toString()

        val record = SignalRecordEntity(
            symbol = result.symbol.ifBlank { "UNKNOWN" },
            timeframe = result.timeframe.ifBlank { "M15" },
            direction = result.signal.name,
            phase = 1,
            currentPrice = result.currentPrice,
            entry = result.entry,
            stopLoss = result.stopLoss,
            tp1 = result.tp1,
            tp2 = result.tp2,
            confidence = result.confidence,
            source = "تحليل الذكاء الاصطناعي المباشر (المرحلة 1)",
            summary = result.reasoning,
            rulesJson = rulesJson,
            fvgCount = result.fvgZones.size,
            fvgJson = serializeFvgZones(result.fvgZones),
            candlesJson = "[]",
            telegramSentCount = telegramSentCount
        )
        return dao.insertSignal(record)
    }

    suspend fun savePhase2Signal(
        result: Phase2QuantResult,
        telegramSentCount: Int
    ): Long {
        val summary = buildString {
            append("EMA9=${formatVal(result.ema9)} | EMA21=${formatVal(result.ema21)} | EMA50=${formatVal(result.ema50)}")
            append(" | RSI14=${formatVal(result.rsi14, 1)} | ATR14=${formatVal(result.atr14)}")
            append(" | شموع مدمجة: ${result.mergedCandleCount}")
        }
        val record = SignalRecordEntity(
            symbol = result.symbol.ifBlank { "UNKNOWN" },
            timeframe = result.timeframe.ifBlank { "M15" },
            direction = result.signal.name,
            phase = 2,
            currentPrice = result.axisCurrentPrice,
            entry = result.entry,
            stopLoss = result.stopLoss,
            tp1 = result.tp1,
            tp2 = result.tp2,
            confidence = result.confidence,
            source = result.source,
            summary = summary,
            rulesJson = JSONArray(result.triggeredRules).toString(),
            fvgCount = result.fvgZones.size,
            fvgJson = serializeFvgZones(result.fvgZones),
            candlesJson = serializeCandles(result.mergedCandles.takeLast(80)),
            telegramSentCount = telegramSentCount
        )
        return dao.insertSignal(record)
    }

    suspend fun updateTelegramSentCount(signalId: Long, count: Int) {
        dao.updateSignalTelegramCount(signalId, count)
    }

    suspend fun clearSignalHistory() {
        dao.clearSignals()
    }

    suspend fun upsertTelegramSubscriber(
        chatId: Long,
        username: String?,
        firstName: String?
    ) {
        dao.upsertSubscriber(
            TelegramSubscriberEntity(
                chatId = chatId,
                username = username,
                firstName = firstName,
                isActive = true,
                subscribedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun unsubscribeTelegramUser(chatId: Long) {
        dao.setSubscriberActive(chatId, false)
    }

    suspend fun getActiveSubscribers(): List<TelegramSubscriberEntity> {
        return dao.getActiveSubscribersOnce()
    }

    suspend fun markSubscribersNotified(chatIds: List<Long>) {
        if (chatIds.isNotEmpty()) {
            dao.markSubscribersNotified(chatIds, System.currentTimeMillis())
        }
    }

    private fun buildSeriesKey(symbol: String, timeframe: String): String {
        return "${normalizeKeyPart(symbol)}|${normalizeKeyPart(timeframe)}"
    }

    private fun normalizeKeyPart(raw: String): String {
        return raw.trim().uppercase().ifBlank { "UNKNOWN" }
    }

    private fun formatVal(value: Double?, decimals: Int = 2): String {
        return if (value == null) "--" else String.format(java.util.Locale.US, "%.${decimals}f", value)
    }

    companion object {
        fun serializeFvgZones(zones: List<FvgZone>): String {
            val arr = JSONArray()
            zones.forEach { z ->
                arr.put(
                    JSONObject().apply {
                        put("isBullish", z.isBullish)
                        put("startIndex", z.startIndex)
                        put("endIndex", z.endIndex)
                        put("topPrice", z.topPrice)
                        put("bottomPrice", z.bottomPrice)
                        put("mitigated", z.mitigated)
                    }
                )
            }
            return arr.toString()
        }

        fun parseFvgZones(json: String): List<FvgZone> {
            return runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { idx ->
                    val o = arr.getJSONObject(idx)
                    FvgZone(
                        isBullish = o.getBoolean("isBullish"),
                        startIndex = o.getInt("startIndex"),
                        endIndex = o.getInt("endIndex"),
                        topPrice = o.getDouble("topPrice"),
                        bottomPrice = o.getDouble("bottomPrice"),
                        mitigated = o.optBoolean("mitigated", false)
                    )
                }
            }.getOrDefault(emptyList())
        }

        fun serializeCandles(candles: List<Candle>): String {
            val arr = JSONArray()
            candles.forEach { c ->
                arr.put(
                    JSONObject().apply {
                        put("index", c.index)
                        put("timeLabel", c.timeLabel ?: "")
                        put("open", c.open)
                        put("high", c.high)
                        put("low", c.low)
                        put("close", c.close)
                    }
                )
            }
            return arr.toString()
        }

        fun parseCandles(json: String): List<Candle> {
            return runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { idx ->
                    val o = arr.getJSONObject(idx)
                    Candle(
                        index = o.optInt("index", idx),
                        timeLabel = o.optString("timeLabel").takeIf { it.isNotBlank() },
                        open = o.getDouble("open"),
                        high = o.getDouble("high"),
                        low = o.getDouble("low"),
                        close = o.getDouble("close")
                    )
                }
            }.getOrDefault(emptyList())
        }

        fun parseRules(json: String): List<String> {
            return runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { idx -> arr.getString(idx) }
            }.getOrDefault(emptyList())
        }

        fun parseDirection(raw: String): TradeDirection {
            return runCatching { TradeDirection.valueOf(raw) }.getOrDefault(TradeDirection.NONE)
        }
    }
}

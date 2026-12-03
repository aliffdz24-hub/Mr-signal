package com.example.data.network

import com.example.domain.Candle
import com.example.domain.FvgZone
import com.example.domain.Phase1AnalysisResult
import com.example.domain.Phase2ExtractionPayload
import com.example.domain.TradeDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class OpenAiVisionClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(35, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun analyzePhase1(
        baseUrl: String,
        apiKey: String,
        model: String,
        imageBase64DataUrl: String
    ): Result<Phase1AnalysisResult> = withContext(Dispatchers.IO) {
        runCatching {
            val prompt = """
                You are an institutional MetaTrader 5 chart analyst. Inspect this trading chart screenshot carefully.
                Read the symbol, timeframe, current price on the price axis, overall trend, key support/resistance levels, and any visible Fair Value Gaps (FVG).
                Return ONLY a valid JSON object (no markdown, no extra commentary) with exact keys:
                {
                  "symbol": "XAUUSD",
                  "timeframe": "M15",
                  "current_price": 2650.50,
                  "axis_min_price": 2630.00,
                  "axis_max_price": 2665.00,
                  "trend": "BULLISH" | "BEARISH" | "SIDEWAYS",
                  "key_levels": [2642.0, 2658.0],
                  "signal": "BUY" | "SELL" | "NONE",
                  "entry": 2650.50,
                  "stop_loss": 2644.00,
                  "tp1": 2658.00,
                  "tp2": 2666.00,
                  "confidence": 82,
                  "reasoning": "Concise Arabic explanation of the setup or why NONE",
                  "fvg_zones": [
                    { "is_bullish": true, "top_price": 2648.0, "bottom_price": 2645.0 }
                  ]
                }
                Only return BUY or SELL if there is a clear high-probability trade setup with valid entry, stop_loss, tp1, tp2. Otherwise set signal to "NONE" and nulls for entry/sl/tp1/tp2.
            """.trimIndent()

            val rawContent = executeChatCompletion(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = model,
                prompt = prompt,
                imageDataUrl = imageBase64DataUrl
            )
            parsePhase1Json(extractJsonObject(rawContent))
        }
    }

    suspend fun extractPhase2Candles(
        baseUrl: String,
        apiKey: String,
        model: String,
        imageBase64DataUrl: String
    ): Result<Phase2ExtractionPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val prompt = """
                Extract all visible OHLC candlesticks from left to right on this MetaTrader 5 chart screenshot, calibrated accurately against the vertical price axis on the right.
                Include at least 35 to 60 visible candles if present on screen. Ensure the last candle's close closely matches the current price shown on the right price axis.
                Return ONLY a valid JSON object (no markdown, no extra commentary) with exact keys:
                {
                  "symbol": "XAUUSD",
                  "timeframe": "M15",
                  "axis_current_price": 2650.50,
                  "axis_min_price": 2630.00,
                  "axis_max_price": 2665.00,
                  "candles": [
                    { "index": 0, "time_label": "10:00", "open": 2640.1, "high": 2642.5, "low": 2639.8, "close": 2641.9 }
                  ]
                }
                Every open, high, low, close MUST be strictly > 0 and high >= max(open, close) and low <= min(open, close).
            """.trimIndent()

            val rawContent = executeChatCompletion(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = model,
                prompt = prompt,
                imageDataUrl = imageBase64DataUrl
            )
            parsePhase2Json(extractJsonObject(rawContent))
        }
    }

    private fun executeChatCompletion(
        baseUrl: String,
        apiKey: String,
        model: String,
        prompt: String,
        imageDataUrl: String
    ): String {
        if (apiKey.isBlank()) {
            throw IllegalStateException("مفتاح API غير مضبوط في الإعدادات")
        }
        val endpoint = "${baseUrl.trim().trimEnd('/')}/chat/completions"
        val firstTry = sendCompletionRequest(endpoint, apiKey, model, prompt, imageDataUrl, includeResponseFormat = true)
        return firstTry.getOrElse { err ->
            if (err.message?.contains("400") == true) {
                sendCompletionRequest(endpoint, apiKey, model, prompt, imageDataUrl, includeResponseFormat = false)
                    .getOrThrow()
            } else {
                throw err
            }
        }
    }

    private fun sendCompletionRequest(
        endpoint: String,
        apiKey: String,
        model: String,
        prompt: String,
        imageDataUrl: String,
        includeResponseFormat: Boolean
    ): Result<String> = runCatching {
        val contentArray = JSONArray().apply {
            put(JSONObject().apply {
                put("type", "text")
                put("text", prompt)
            })
            put(JSONObject().apply {
                put("type", "image_url")
                put("image_url", JSONObject().apply {
                    put("url", imageDataUrl)
                })
            })
        }

        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0.1)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", contentArray)
                })
            })
            if (includeResponseFormat) {
                put("response_format", JSONObject().apply {
                    put("type", "json_object")
                })
            }
        }

        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("API HTTP ${response.code}: ${bodyStr.take(240)}")
            }
            val json = JSONObject(bodyStr)
            val choices = json.optJSONArray("choices")
                ?: throw IllegalStateException("الاستجابة لا تحتوي على choices")
            if (choices.length() == 0) {
                throw IllegalStateException("قائمة choices فارغة")
            }
            val message = choices.getJSONObject(0).getJSONObject("message")
            message.optString("content").ifBlank {
                throw IllegalStateException("محتوى الاستجابة فارغ")
            }
        }
    }

    private fun extractJsonObject(raw: String): JSONObject {
        val cleaned = raw
            .trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start == -1 || end <= start) {
            throw IllegalStateException("النموذج لم يرجع كائن JSON صالح")
        }
        return JSONObject(cleaned.substring(start, end + 1))
    }

    private fun parsePhase1Json(obj: JSONObject): Phase1AnalysisResult {
        val signalStr = obj.optString("signal", "NONE").trim().uppercase()
        val direction = when (signalStr) {
            "BUY" -> TradeDirection.BUY
            "SELL" -> TradeDirection.SELL
            else -> TradeDirection.NONE
        }
        val levelsArr = obj.optJSONArray("key_levels")
        val keyLevels = buildList {
            if (levelsArr != null) {
                for (i in 0 until levelsArr.length()) {
                    val v = levelsArr.optDouble(i, Double.NaN)
                    if (v.isFinite() && v > 0.0) add(v)
                }
            }
        }
        val fvgArr = obj.optJSONArray("fvg_zones")
        val fvgZones = buildList {
            if (fvgArr != null) {
                for (i in 0 until fvgArr.length()) {
                    val f = fvgArr.optJSONObject(i) ?: continue
                    val top = f.optDouble("top_price", Double.NaN)
                    val bottom = f.optDouble("bottom_price", Double.NaN)
                    if (top.isFinite() && bottom.isFinite() && top > bottom) {
                        add(
                            FvgZone(
                                isBullish = f.optBoolean("is_bullish", true),
                                startIndex = i,
                                endIndex = i + 2,
                                topPrice = top,
                                bottomPrice = bottom
                            )
                        )
                    }
                }
            }
        }

        return Phase1AnalysisResult(
            symbol = obj.optString("symbol", "UNKNOWN").uppercase(),
            timeframe = obj.optString("timeframe", "M15").uppercase(),
            currentPrice = obj.optDouble("current_price", 0.0),
            trend = obj.optString("trend", "SIDEWAYS").uppercase(),
            keyLevels = keyLevels,
            signal = direction,
            entry = obj.optNullableDouble("entry"),
            stopLoss = obj.optNullableDouble("stop_loss"),
            tp1 = obj.optNullableDouble("tp1"),
            tp2 = obj.optNullableDouble("tp2"),
            confidence = obj.optInt("confidence", 0).coerceIn(0, 100),
            reasoning = obj.optString("reasoning", ""),
            axisMinPrice = obj.optNullableDouble("axis_min_price"),
            axisMaxPrice = obj.optNullableDouble("axis_max_price"),
            fvgZones = fvgZones
        )
    }

    private fun parsePhase2Json(obj: JSONObject): Phase2ExtractionPayload {
        val candlesArr = obj.optJSONArray("candles") ?: JSONArray()
        val candles = buildList {
            for (i in 0 until candlesArr.length()) {
                val c = candlesArr.optJSONObject(i) ?: continue
                add(
                    Candle(
                        index = c.optInt("index", i),
                        timeLabel = c.optString("time_label").takeIf { it.isNotBlank() && it != "null" },
                        open = c.optDouble("open", 0.0),
                        high = c.optDouble("high", 0.0),
                        low = c.optDouble("low", 0.0),
                        close = c.optDouble("close", 0.0)
                    )
                )
            }
        }
        return Phase2ExtractionPayload(
            symbol = obj.optString("symbol", "UNKNOWN").uppercase(),
            timeframe = obj.optString("timeframe", "M15").uppercase(),
            axisCurrentPrice = obj.optDouble("axis_current_price", 0.0),
            axisMinPrice = obj.optNullableDouble("axis_min_price"),
            axisMaxPrice = obj.optNullableDouble("axis_max_price"),
            candles = candles
        )
    }

    private fun JSONObject.optNullableDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val v = optDouble(key, Double.NaN)
        return if (v.isFinite() && v > 0.0) v else null
    }
}

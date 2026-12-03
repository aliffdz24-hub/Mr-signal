package com.example.data.network

import com.example.data.local.TelegramSubscriberEntity
import com.example.domain.TradeDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class TelegramUpdateEvent(
    val updateId: Long,
    val chatId: Long,
    val username: String?,
    val firstName: String?,
    val text: String
)

class TelegramBotClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun pollUpdates(token: String, offset: Long): Result<List<TelegramUpdateEvent>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanToken = token.trim()
                if (cleanToken.isBlank()) throw IllegalStateException("توكن تلغرام فارغ")

                val url = "https://api.telegram.org/bot$cleanToken/getUpdates?offset=$offset&timeout=0&limit=50"
                val request = Request.Builder().url(url).get().build()

                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Telegram HTTP ${response.code}")
                    }
                    val root = JSONObject(body)
                    if (!root.optBoolean("ok", false)) {
                        throw IllegalStateException(root.optString("description", "Telegram API error"))
                    }
                    val arr = root.optJSONArray("result") ?: return@runCatching emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val u = arr.getJSONObject(i)
                            val updateId = u.getLong("update_id")
                            val msg = u.optJSONObject("message") ?: continue
                            val chat = msg.optJSONObject("chat") ?: continue
                            val from = msg.optJSONObject("from")
                            val text = msg.optString("text", "").trim()
                            add(
                                TelegramUpdateEvent(
                                    updateId = updateId,
                                    chatId = chat.getLong("id"),
                                    username = from?.optString("username")?.takeIf { it.isNotBlank() }
                                        ?: chat.optString("username").takeIf { it.isNotBlank() },
                                    firstName = from?.optString("first_name")?.takeIf { it.isNotBlank() }
                                        ?: chat.optString("first_name").takeIf { it.isNotBlank() },
                                    text = text
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun sendMessage(token: String, chatId: Long, text: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanToken = token.trim()
                if (cleanToken.isBlank()) throw IllegalStateException("توكن تلغرام فارغ")

                val payload = JSONObject().apply {
                    put("chat_id", chatId)
                    put("text", text)
                    put("parse_mode", "HTML")
                    put("disable_web_page_preview", true)
                }

                val request = Request.Builder()
                    .url("https://api.telegram.org/bot$cleanToken/sendMessage")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Telegram sendMessage HTTP ${response.code}")
                    }
                }
                Unit
            }
        }

    suspend fun broadcastSignal(
        token: String,
        subscribers: List<TelegramSubscriberEntity>,
        symbol: String,
        timeframe: String,
        direction: TradeDirection,
        entry: Double?,
        stopLoss: Double?,
        tp1: Double?,
        tp2: Double?,
        confidence: Int,
        source: String,
        rules: List<String>,
        fvgCount: Int
    ): List<Long> {
        if (token.isBlank() || subscribers.isEmpty() || direction == TradeDirection.NONE) {
            return emptyList()
        }
        val message = formatSignalMessage(
            symbol = symbol,
            timeframe = timeframe,
            direction = direction,
            entry = entry,
            stopLoss = stopLoss,
            tp1 = tp1,
            tp2 = tp2,
            confidence = confidence,
            source = source,
            rules = rules,
            fvgCount = fvgCount
        )
        val delivered = mutableListOf<Long>()
        for (sub in subscribers) {
            val res = sendMessage(token, sub.chatId, message)
            if (res.isSuccess) {
                delivered += sub.chatId
            }
        }
        return delivered
    }

    fun formatSignalMessage(
        symbol: String,
        timeframe: String,
        direction: TradeDirection,
        entry: Double?,
        stopLoss: Double?,
        tp1: Double?,
        tp2: Double?,
        confidence: Int,
        source: String,
        rules: List<String>,
        fvgCount: Int
    ): String {
        val header = if (direction == TradeDirection.BUY) {
            "🟢 <b>إشارة شراء (BUY) - Mr Signal</b>"
        } else {
            "🔴 <b>إشارة بيع (SELL) - Mr Signal</b>"
        }
        val rulesBlock = if (rules.isNotEmpty()) {
            "\n<b>المعايير المتوافقة:</b>\n• " + rules.joinToString("\n• ")
        } else ""

        return buildString {
            appendLine(header)
            appendLine("━━━━━━━━━━━━━━━━━━")
            appendLine("📊 <b>الرمز:</b> $symbol | ⏱ <b>الإطار:</b> $timeframe")
            appendLine("🎯 <b>نقطة الدخول:</b> ${fmt(entry)}")
            appendLine("🛑 <b>وقف الخسارة (SL):</b> ${fmt(stopLoss)}")
            appendLine("✅ <b>الهدف الأول (TP1):</b> ${fmt(tp1)}")
            appendLine("🚀 <b>الهدف الثاني (TP2):</b> ${fmt(tp2)}")
            appendLine("🔥 <b>مستوى الثقة:</b> $confidence%")
            if (fvgCount > 0) {
                appendLine("📐 <b>مناطق FVG النشطة:</b> $fvgCount")
            }
            if (rulesBlock.isNotEmpty()) appendLine(rulesBlock)
            appendLine("ℹ️ <b>المصدر:</b> $source")
        }
    }

    private fun fmt(value: Double?): String {
        return if (value == null) "--" else String.format(Locale.US, "%.2f", value)
    }
}

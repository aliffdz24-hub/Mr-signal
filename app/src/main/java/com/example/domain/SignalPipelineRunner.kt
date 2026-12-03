package com.example.domain

import android.graphics.Bitmap
import android.util.Base64
import com.example.data.MrSignalRepository
import com.example.data.network.OpenAiVisionClient
import com.example.data.network.TelegramBotClient
import com.example.data.settings.SettingsRepository
import com.example.service.ServerStateHolder
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

class SignalPipelineRunner(
    private val settingsRepository: SettingsRepository,
    private val repository: MrSignalRepository,
    private val visionClient: OpenAiVisionClient = OpenAiVisionClient(),
    private val quantAnalyzer: QuantAnalyzer = QuantAnalyzer(),
    private val telegramBotClient: TelegramBotClient = TelegramBotClient()
) {

    suspend fun runAnalysisFromBitmap(bitmap: Bitmap): Result<String> {
        ServerStateHolder.update {
            it.copy(
                isScanning = true,
                lastError = null,
                scanStageText = "تجهيز لقطة الشاشة..."
            )
        }

        return try {
            val settings = settingsRepository.getCurrentSettings()
            if (settings.apiKey.isBlank()) {
                val msg = "يرجى إدخال مفتاح API في الإعدادات أولاً"
                ServerStateHolder.update {
                    it.copy(isScanning = false, lastError = msg, scanStageText = "مفتاح API مفقود")
                }
                return Result.failure(IllegalStateException(msg))
            }

            val dataUrl = encodeBitmapToDataUrl(bitmap)

            // Phase 1: Direct AI Chart Analysis
            ServerStateHolder.update {
                it.copy(scanStageText = "المرحلة 1: قراءة الرسم البياني...")
            }

            val phase1 = visionClient.analyzePhase1(
                baseUrl = settings.baseUrl,
                apiKey = settings.apiKey,
                model = settings.model,
                imageBase64DataUrl = dataUrl
            ).getOrElse { err ->
                val msg = "فشل المرحلة 1: ${err.message ?: "خطأ اتصال"}"
                ServerStateHolder.update {
                    it.copy(isScanning = false, lastError = msg, scanStageText = "خطأ في التحليل")
                }
                return Result.failure(err)
            }

            if (phase1.signal != TradeDirection.NONE && phase1.entry != null && phase1.stopLoss != null) {
                val subscribers = repository.getActiveSubscribers()
                val delivered = telegramBotClient.broadcastSignal(
                    token = settings.telegramBotToken,
                    subscribers = subscribers,
                    symbol = phase1.symbol,
                    timeframe = phase1.timeframe,
                    direction = phase1.signal,
                    entry = phase1.entry,
                    stopLoss = phase1.stopLoss,
                    tp1 = phase1.tp1,
                    tp2 = phase1.tp2,
                    confidence = phase1.confidence,
                    source = "تحليل الذكاء الاصطناعي المباشر (المرحلة 1)",
                    rules = listOfNotNull(
                        "الاتجاه: ${phase1.trend}",
                        phase1.reasoning.takeIf { it.isNotBlank() }
                    ),
                    fvgCount = phase1.fvgZones.size
                )
                repository.markSubscribersNotified(delivered)
                repository.savePhase1Signal(phase1, delivered.size)

                val minP = phase1.axisMinPrice ?: listOfNotNull(
                    phase1.stopLoss, phase1.entry, phase1.tp1, phase1.tp2, phase1.currentPrice
                ).minOrNull()?.times(0.997) ?: (phase1.currentPrice * 0.995)
                val maxP = phase1.axisMaxPrice ?: listOfNotNull(
                    phase1.stopLoss, phase1.entry, phase1.tp1, phase1.tp2, phase1.currentPrice
                ).maxOrNull()?.times(1.003) ?: (phase1.currentPrice * 1.005)

                val overlayPayload = if (settings.fvgOverlayEnabled) {
                    ChartOverlayPayload(
                        symbol = phase1.symbol,
                        timeframe = phase1.timeframe,
                        direction = phase1.signal,
                        currentPrice = phase1.currentPrice,
                        entry = phase1.entry,
                        stopLoss = phase1.stopLoss,
                        tp1 = phase1.tp1,
                        tp2 = phase1.tp2,
                        axisMinPrice = minP,
                        axisMaxPrice = maxP,
                        fvgZones = phase1.fvgZones,
                        totalCandleCount = 0
                    )
                } else null

                val statusMsg = "${phase1.signal.arabicLabel} ${phase1.symbol} @ ${fmt(phase1.entry)}"
                ServerStateHolder.update {
                    it.copy(
                        isScanning = false,
                        scanStageText = statusMsg,
                        lastError = null,
                        activeOverlayPayload = overlayPayload,
                        scansCompleted = it.scansCompleted + 1
                    )
                }
                return Result.success(statusMsg)
            }

            // Phase 2: Extract OHLC candles, validate, merge locally, and run programmatic Quant Engine
            ServerStateHolder.update {
                it.copy(scanStageText = "المرحلة 2: استخراج الشموع والحساب الكمي...")
            }

            val extraction = visionClient.extractPhase2Candles(
                baseUrl = settings.baseUrl,
                apiKey = settings.apiKey,
                model = settings.model,
                imageBase64DataUrl = dataUrl
            ).getOrElse { err ->
                val msg = "فشل استخراج الشموع (المرحلة 2): ${err.message ?: "خطأ"}"
                ServerStateHolder.update {
                    it.copy(isScanning = false, lastError = msg, scanStageText = "فشل استخراج الشموع")
                }
                return Result.failure(err)
            }

            val resolvedSymbol = extraction.symbol.takeIf { it != "UNKNOWN" } ?: phase1.symbol
            val resolvedTf = extraction.timeframe.takeIf { it.isNotBlank() } ?: phase1.timeframe
            val normalizedPayload = extraction.copy(symbol = resolvedSymbol, timeframe = resolvedTf)

            val existingCandles = repository.loadMergedCandles(resolvedSymbol, resolvedTf)
            val quantResult = quantAnalyzer.analyze(normalizedPayload, existingCandles)

            if (!quantResult.isValid) {
                val rejection = quantResult.rejectionReason ?: "استخلاص غير صالح"
                ServerStateHolder.update {
                    it.copy(
                        isScanning = false,
                        lastError = rejection,
                        scanStageText = "تم رفض الاستخلاص",
                        scansCompleted = it.scansCompleted + 1
                    )
                }
                return Result.failure(IllegalArgumentException(rejection))
            }

            // Save merged candles locally in Room
            repository.saveMergedCandles(resolvedSymbol, resolvedTf, quantResult.mergedCandles)

            var sentCount = 0
            if (quantResult.signal != TradeDirection.NONE) {
                val subscribers = repository.getActiveSubscribers()
                val delivered = telegramBotClient.broadcastSignal(
                    token = settings.telegramBotToken,
                    subscribers = subscribers,
                    symbol = resolvedSymbol,
                    timeframe = resolvedTf,
                    direction = quantResult.signal,
                    entry = quantResult.entry,
                    stopLoss = quantResult.stopLoss,
                    tp1 = quantResult.tp1,
                    tp2 = quantResult.tp2,
                    confidence = quantResult.confidence,
                    source = quantResult.source,
                    rules = quantResult.triggeredRules,
                    fvgCount = quantResult.fvgZones.size
                )
                repository.markSubscribersNotified(delivered)
                sentCount = delivered.size
            }

            repository.savePhase2Signal(quantResult, sentCount)

            val candleLow = quantResult.mergedCandles.takeLast(50).minOf { it.low }
            val candleHigh = quantResult.mergedCandles.takeLast(50).maxOf { it.high }
            val minP = quantResult.axisMinPrice ?: min(candleLow, quantResult.stopLoss ?: candleLow)
            val maxP = quantResult.axisMaxPrice ?: max(candleHigh, quantResult.tp2 ?: candleHigh)

            val overlayPayload = if (settings.fvgOverlayEnabled &&
                (quantResult.signal != TradeDirection.NONE || quantResult.fvgZones.isNotEmpty())
            ) {
                ChartOverlayPayload(
                    symbol = resolvedSymbol,
                    timeframe = resolvedTf,
                    direction = quantResult.signal,
                    currentPrice = quantResult.axisCurrentPrice,
                    entry = quantResult.entry,
                    stopLoss = quantResult.stopLoss,
                    tp1 = quantResult.tp1,
                    tp2 = quantResult.tp2,
                    axisMinPrice = minP,
                    axisMaxPrice = maxP,
                    fvgZones = quantResult.fvgZones,
                    totalCandleCount = quantResult.mergedCandles.size
                )
            } else null

            val finalStatus = if (quantResult.signal != TradeDirection.NONE) {
                "${quantResult.signal.arabicLabel} $resolvedSymbol (كمي)"
            } else {
                "لا توجد صفقة | دمج ${quantResult.mergedCandleCount} شمعة | FVG: ${quantResult.fvgZones.size}"
            }

            ServerStateHolder.update {
                it.copy(
                    isScanning = false,
                    scanStageText = finalStatus,
                    lastError = null,
                    activeOverlayPayload = overlayPayload,
                    scansCompleted = it.scansCompleted + 1
                )
            }
            Result.success(finalStatus)
        } catch (t: Throwable) {
            val msg = t.message ?: "خطأ غير متوقع"
            ServerStateHolder.update {
                it.copy(isScanning = false, lastError = msg, scanStageText = "خطأ أثناء التحليل")
            }
            Result.failure(t)
        }
    }

    private fun encodeBitmapToDataUrl(source: Bitmap): String {
        val maxDimension = 1280
        val width = source.width
        val height = source.height
        val scaled = if (width > maxDimension || height > maxDimension) {
            val ratio = min(
                maxDimension.toFloat() / width.toFloat(),
                maxDimension.toFloat() / height.toFloat()
            )
            Bitmap.createScaledBitmap(
                source,
                (width * ratio).toInt().coerceAtLeast(1),
                (height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            source
        }

        val stream = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 86, stream)
        if (scaled !== source) {
            scaled.recycle()
        }
        val base64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        return "data:image/jpeg;base64,$base64"
    }

    private fun fmt(v: Double?): String {
        return if (v == null) "--" else String.format(java.util.Locale.US, "%.2f", v)
    }
}

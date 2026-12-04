package com.example.domain

import android.graphics.Bitmap
import android.util.Base64
import com.example.data.MrSignalRepository
import com.example.data.network.OpenAiVisionClient
import com.example.data.network.TelegramBotClient
import com.example.data.settings.AppSettings
import com.example.data.settings.SettingsRepository
import com.example.service.ServerStateHolder
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

class SignalPipelineRunner(
    private val settingsRepository: SettingsRepository,
    private val repository: MrSignalRepository,
    private val ocrExtractor: Mt5ChartOcrExtractor = Mt5ChartOcrExtractor(),
    private val candleScanner: BitmapCandleScanner = BitmapCandleScanner(),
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
            if (settings.useLocalEnginePrimary) {
                runLocalFirstPipeline(bitmap, settings)
            } else {
                runAiPrimaryPipeline(bitmap, settings)
            }
        } catch (t: Throwable) {
            val msg = t.message ?: "خطأ غير متوقع"
            ServerStateHolder.update {
                it.copy(isScanning = false, lastError = msg, scanStageText = "خطأ أثناء التحليل")
            }
            Result.failure(t)
        }
    }

    private suspend fun runLocalFirstPipeline(
        bitmap: Bitmap,
        settings: AppSettings
    ): Result<String> {
        ServerStateHolder.update {
            it.copy(scanStageText = "قراءة محور السعر والزوج محلياً...")
        }

        val metadata = ocrExtractor.extractMetadata(bitmap).getOrElse { err ->
            val msg = "تعذر قراءة نصوص MT5: ${err.message ?: "خطأ OCR"}"
            ServerStateHolder.update {
                it.copy(isScanning = false, lastError = msg, scanStageText = "فشل قراءة الشارت")
            }
            return Result.failure(err)
        }

        ServerStateHolder.update {
            it.copy(scanStageText = "مسح الشموع (${metadata.symbol} ${metadata.timeframe})...")
        }

        val extraction = candleScanner.scanFromBitmap(bitmap, metadata).getOrElse { err ->
            val msg = err.message ?: "تعذر استخراج الشموع من الشاشة"
            ServerStateHolder.update {
                it.copy(isScanning = false, lastError = msg, scanStageText = "فشل مسح الشموع")
            }
            return Result.failure(err)
        }

        val existingCandles = repository.loadMergedCandles(extraction.symbol, extraction.timeframe)
        val quantResult = quantAnalyzer.analyze(extraction, existingCandles)

        if (!quantResult.isValid) {
            val rejection = quantResult.rejectionReason ?: "استخلاص غير صالح"
            ServerStateHolder.update {
                it.copy(
                    isScanning = false,
                    lastError = rejection,
                    scanStageText = "تم رفض المسح",
                    scansCompleted = it.scansCompleted + 1
                )
            }
            return Result.failure(IllegalArgumentException(rejection))
        }

        repository.saveMergedCandles(extraction.symbol, extraction.timeframe, quantResult.mergedCandles)

        // Optional non-blocking AI confirmation if user explicitly enabled it and configured an API key
        var finalRules = quantResult.triggeredRules
        if (settings.useAiConfirmation && settings.apiKey.isNotBlank() && quantResult.signal != TradeDirection.NONE) {
            ServerStateHolder.update {
                it.copy(scanStageText = "تأكيد الذكاء الاصطناعي الاختياري...")
            }
            val aiCheck = runCatching {
                val dataUrl = encodeBitmapToDataUrl(bitmap)
                visionClient.analyzePhase1(
                    baseUrl = settings.baseUrl,
                    apiKey = settings.apiKey,
                    model = settings.model,
                    imageBase64DataUrl = dataUrl
                ).getOrNull()
            }.getOrNull()

            if (aiCheck != null && aiCheck.signal == quantResult.signal) {
                finalRules = finalRules + "تأكيد الذكاء الاصطناعي: ${aiCheck.signal.name} (${aiCheck.confidence}%)"
            }
        }

        val finalQuant = quantResult.copy(triggeredRules = finalRules)

        var sentCount = 0
        if (finalQuant.signal != TradeDirection.NONE) {
            val subscribers = repository.getActiveSubscribers()
            val delivered = telegramBotClient.broadcastSignal(
                token = settings.telegramBotToken,
                subscribers = subscribers,
                symbol = finalQuant.symbol,
                timeframe = finalQuant.timeframe,
                direction = finalQuant.signal,
                entry = finalQuant.entry,
                stopLoss = finalQuant.stopLoss,
                tp1 = finalQuant.tp1,
                tp2 = finalQuant.tp2,
                confidence = finalQuant.confidence,
                source = finalQuant.source,
                rules = finalQuant.triggeredRules,
                fvgCount = finalQuant.fvgZones.size
            )
            repository.markSubscribersNotified(delivered)
            sentCount = delivered.size
        }

        repository.savePhase2Signal(finalQuant, sentCount)

        val minP = finalQuant.axisMinPrice ?: finalQuant.mergedCandles.takeLast(50).minOf { it.low }
        val maxP = finalQuant.axisMaxPrice ?: finalQuant.mergedCandles.takeLast(50).maxOf { it.high }

        val overlayPayload = if (settings.fvgOverlayEnabled &&
            (finalQuant.signal != TradeDirection.NONE || finalQuant.fvgZones.isNotEmpty())
        ) {
            ChartOverlayPayload(
                symbol = finalQuant.symbol,
                timeframe = finalQuant.timeframe,
                direction = finalQuant.signal,
                currentPrice = finalQuant.axisCurrentPrice,
                entry = finalQuant.entry,
                stopLoss = finalQuant.stopLoss,
                tp1 = finalQuant.tp1,
                tp2 = finalQuant.tp2,
                axisMinPrice = minP,
                axisMaxPrice = maxP,
                fvgZones = finalQuant.fvgZones,
                totalCandleCount = finalQuant.mergedCandles.size,
                plotLeftRatio = finalQuant.plotLeftRatio,
                plotTopRatio = finalQuant.plotTopRatio,
                plotRightRatio = finalQuant.plotRightRatio,
                plotBottomRatio = finalQuant.plotBottomRatio
            )
        } else null

        val statusText = when {
            extraction.isMarketClosed ->
                "السوق مغلق • ${finalQuant.symbol} | FVG: ${finalQuant.fvgZones.size}"
            finalQuant.signal != TradeDirection.NONE ->
                "${finalQuant.signal.arabicLabel} ${finalQuant.symbol} @ ${fmt(finalQuant.entry)} | FVG: ${finalQuant.fvgZones.size}"
            else ->
                "${finalQuant.symbol} ${finalQuant.timeframe} • لا صفقة (${finalQuant.extractedCount} شمعة | FVG: ${finalQuant.fvgZones.size})"
        }

        ServerStateHolder.update {
            it.copy(
                isScanning = false,
                scanStageText = statusText,
                lastError = null,
                activeOverlayPayload = overlayPayload,
                scansCompleted = it.scansCompleted + 1
            )
        }
        return Result.success(statusText)
    }

    private suspend fun runAiPrimaryPipeline(
        bitmap: Bitmap,
        settings: AppSettings
    ): Result<String> {
        if (settings.apiKey.isBlank()) {
            val msg = "يرجى إدخال مفتاح API أو تفعيل المحرك المحلي في الإعدادات"
            ServerStateHolder.update {
                it.copy(isScanning = false, lastError = msg, scanStageText = "مفتاح API مفقود")
            }
            return Result.failure(IllegalStateException(msg))
        }

        val dataUrl = encodeBitmapToDataUrl(bitmap)

        ServerStateHolder.update {
            it.copy(scanStageText = "المرحلة 1: قراءة الرسم البياني...")
        }

        val phase1 = visionClient.analyzePhase1(
            baseUrl = settings.baseUrl,
            apiKey = settings.apiKey,
            model = settings.model,
            imageBase64DataUrl = dataUrl
        ).getOrElse {
            // Automatic resilient fallback to on-device scanner if remote AI fails
            return runLocalFirstPipeline(bitmap, settings)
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

        // Phase 2 fallback via local scanner if AI returned NONE or remote extraction fails
        return runLocalFirstPipeline(bitmap, settings)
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

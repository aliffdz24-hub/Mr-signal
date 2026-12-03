package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "candle_records",
    indices = [Index(value = ["seriesKey", "sequenceIndex"])]
)
data class CandleRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val seriesKey: String,
    val symbol: String,
    val timeframe: String,
    val sequenceIndex: Int,
    val timeLabel: String?,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "signal_records")
data class SignalRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbol: String,
    val timeframe: String,
    val direction: String,
    val phase: Int,
    val currentPrice: Double,
    val entry: Double?,
    val stopLoss: Double?,
    val tp1: Double?,
    val tp2: Double?,
    val confidence: Int,
    val source: String,
    val summary: String,
    val rulesJson: String,
    val fvgCount: Int,
    val fvgJson: String,
    val candlesJson: String,
    val telegramSentCount: Int,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "telegram_subscribers")
data class TelegramSubscriberEntity(
    @PrimaryKey val chatId: Long,
    val username: String?,
    val firstName: String?,
    val isActive: Boolean = true,
    val subscribedAt: Long = System.currentTimeMillis(),
    val lastNotifiedAt: Long? = null
)

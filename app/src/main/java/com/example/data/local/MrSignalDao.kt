package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MrSignalDao {

    @Query("SELECT * FROM candle_records WHERE seriesKey = :seriesKey ORDER BY sequenceIndex ASC")
    suspend fun getCandlesForSeries(seriesKey: String): List<CandleRecordEntity>

    @Query("SELECT COUNT(*) FROM candle_records")
    fun observeTotalStoredCandles(): Flow<Int>

    @Query("DELETE FROM candle_records WHERE seriesKey = :seriesKey")
    suspend fun deleteCandlesForSeries(seriesKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCandles(candles: List<CandleRecordEntity>)

    @Transaction
    suspend fun replaceSeriesCandles(seriesKey: String, candles: List<CandleRecordEntity>) {
        deleteCandlesForSeries(seriesKey)
        insertCandles(candles)
    }

    @Query("SELECT * FROM signal_records ORDER BY createdAt DESC LIMIT 50")
    fun observeSignals(): Flow<List<SignalRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSignal(signal: SignalRecordEntity): Long

    @Query("UPDATE signal_records SET telegramSentCount = :sentCount WHERE id = :signalId")
    suspend fun updateSignalTelegramCount(signalId: Long, sentCount: Int)

    @Query("DELETE FROM signal_records")
    suspend fun clearSignals()

    @Query("SELECT * FROM telegram_subscribers WHERE isActive = 1 ORDER BY subscribedAt DESC")
    fun observeActiveSubscribers(): Flow<List<TelegramSubscriberEntity>>

    @Query("SELECT * FROM telegram_subscribers WHERE isActive = 1")
    suspend fun getActiveSubscribersOnce(): List<TelegramSubscriberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubscriber(subscriber: TelegramSubscriberEntity)

    @Query("UPDATE telegram_subscribers SET isActive = :active WHERE chatId = :chatId")
    suspend fun setSubscriberActive(chatId: Long, active: Boolean)

    @Query("UPDATE telegram_subscribers SET lastNotifiedAt = :timestamp WHERE chatId IN (:chatIds)")
    suspend fun markSubscribersNotified(chatIds: List<Long>, timestamp: Long)
}

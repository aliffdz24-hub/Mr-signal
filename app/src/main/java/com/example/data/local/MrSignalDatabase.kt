package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CandleRecordEntity::class,
        SignalRecordEntity::class,
        TelegramSubscriberEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MrSignalDatabase : RoomDatabase() {
    abstract fun mrSignalDao(): MrSignalDao

    companion object {
        @Volatile
        private var INSTANCE: MrSignalDatabase? = null

        fun getInstance(context: Context): MrSignalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MrSignalDatabase::class.java,
                    "mr_signal_db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

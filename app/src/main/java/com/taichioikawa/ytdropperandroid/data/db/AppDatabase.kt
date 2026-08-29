package com.taichioikawa.ytdropperandroid.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(entities = [DownloadJob::class], version = 1, exportSchema = false)
@TypeConverters(DownloadConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun downloadJobDao(): DownloadJobDao

    companion object {
        private const val DATABASE_NAME = "ytdlp-downloads.db"

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DATABASE_NAME,
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
                .also { instance = it }
        }
    }
}

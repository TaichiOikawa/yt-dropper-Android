package com.taichioikawa.ytdropperandroid.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadJobDao {

    @Query("SELECT * FROM download_jobs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadJob>>

    @Query("SELECT * FROM download_jobs WHERE status IN ('QUEUED', 'DOWNLOADING') ORDER BY createdAt ASC")
    fun observeActive(): Flow<List<DownloadJob>>

    @Query("SELECT * FROM download_jobs WHERE id = :id")
    fun observeById(id: String): Flow<DownloadJob?>

    @Query("SELECT * FROM download_jobs WHERE id = :id")
    suspend fun findById(id: String): DownloadJob?

    @Query("SELECT * FROM download_jobs WHERE status IN ('QUEUED', 'DOWNLOADING')")
    suspend fun findActive(): List<DownloadJob>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(job: DownloadJob)

    @Update
    suspend fun update(job: DownloadJob)

    @Query("UPDATE download_jobs SET progress = :progress, etaSeconds = :eta, updatedAt = :now WHERE id = :id")
    suspend fun updateProgress(id: String, progress: Float, eta: Long, now: Long)

    @Query("UPDATE download_jobs SET status = :status, error = :error, updatedAt = :now WHERE id = :id")
    suspend fun updateStatus(
        id: String,
        status: DownloadStatus,
        error: String?,
        now: Long,
    )

    @Query("DELETE FROM download_jobs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM download_jobs WHERE status IN ('DONE', 'ERROR', 'CANCELED')")
    suspend fun deleteFinished()

    /** アプリが強制終了された場合に残る「実行中」を復帰時に片付ける */
    @Query("UPDATE download_jobs SET status = 'ERROR', error = :message, updatedAt = :now WHERE status IN ('QUEUED', 'DOWNLOADING')")
    suspend fun failStaleJobs(message: String, now: Long)
}

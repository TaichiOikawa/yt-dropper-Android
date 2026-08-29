package com.taichioikawa.ytdropperandroid.data

import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import com.taichioikawa.ytdropperandroid.data.db.DownloadJobDao
import com.taichioikawa.ytdropperandroid.data.db.DownloadStatus
import kotlinx.coroutines.flow.Flow

class DownloadRepository(private val dao: DownloadJobDao) {

    fun observeAll(): Flow<List<DownloadJob>> = dao.observeAll()

    fun observeActive(): Flow<List<DownloadJob>> = dao.observeActive()

    fun observeById(id: String): Flow<DownloadJob?> = dao.observeById(id)

    suspend fun find(id: String): DownloadJob? = dao.findById(id)

    suspend fun insert(job: DownloadJob) = dao.insert(job)

    suspend fun update(job: DownloadJob) = dao.update(job.copy(updatedAt = System.currentTimeMillis()))

    suspend fun updateProgress(id: String, progress: Float, etaSeconds: Long) =
        dao.updateProgress(id, progress.coerceIn(0f, 100f), etaSeconds, System.currentTimeMillis())

    suspend fun updateStatus(id: String, status: DownloadStatus, error: String? = null) =
        dao.updateStatus(id, status, error, System.currentTimeMillis())

    suspend fun delete(id: String) = dao.deleteById(id)

    suspend fun deleteFinished() = dao.deleteFinished()

    /** プロセスごと落ちた場合に残る中途半端なジョブを失敗扱いにする */
    suspend fun failStaleJobs(message: String) =
        dao.failStaleJobs(message, System.currentTimeMillis())
}

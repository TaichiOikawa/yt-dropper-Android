package com.taichioikawa.ytdropperandroid.di

import android.content.Context
import com.taichioikawa.ytdropperandroid.data.DownloadRepository
import com.taichioikawa.ytdropperandroid.data.SettingsRepository
import com.taichioikawa.ytdropperandroid.data.db.AppDatabase
import com.taichioikawa.ytdropperandroid.download.DownloadCoordinator
import com.taichioikawa.ytdropperandroid.update.UpdateManager
import kotlinx.coroutines.CoroutineScope

/** DI ライブラリを使わない簡易コンテナ。生成順の依存だけをここで解決する。 */
class AppContainer(
    private val context: Context,
    private val applicationScope: CoroutineScope,
) {

    private val database: AppDatabase by lazy { AppDatabase.get(context) }

    val downloadRepository: DownloadRepository by lazy {
        DownloadRepository(database.downloadJobDao())
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(context)
    }

    val updateManager: UpdateManager by lazy {
        UpdateManager(
            context = context,
            settings = settingsRepository,
            scope = applicationScope,
        )
    }

    val downloadCoordinator: DownloadCoordinator by lazy {
        DownloadCoordinator(
            context = context,
            repository = downloadRepository,
            settings = settingsRepository,
            scope = applicationScope,
        )
    }
}

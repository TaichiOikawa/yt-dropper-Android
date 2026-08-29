package com.taichioikawa.ytdropperandroid.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.taichioikawa.ytdropperandroid.core.model.DownloadFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** yt-dlp の更新チャンネル */
enum class YtDlpUpdateChannel(val label: String) {
    STABLE("安定版"),
    NIGHTLY("Nightly"),
    MASTER("Master"),
}

/** 端末への保存先 */
enum class SaveLocation {
    /** 動画は Movies/、音声は Music/ に保存する */
    MEDIA,

    /** すべて Downloads/ に保存する */
    DOWNLOADS,
}

data class AppSettings(
    val maxConcurrentDownloads: Int = DEFAULT_CONCURRENCY,
    val defaultFormat: DownloadFormat = DownloadFormat.MP4,
    val saveLocation: SaveLocation = SaveLocation.MEDIA,
    val saveSubDirectory: String = DEFAULT_SUBDIRECTORY,
    val useCookies: Boolean = false,
    val customArguments: String = "",
    val embedThumbnail: Boolean = false,
    val writeSubtitles: Boolean = false,
    /** yt-dlp を定期的に自動更新する */
    val autoUpdateYtDlp: Boolean = true,
    val ytDlpUpdateChannel: YtDlpUpdateChannel = YtDlpUpdateChannel.STABLE,
    val lastYtDlpUpdateAt: Long = 0L,
    /** アプリ本体の更新を自動で確認する */
    val autoCheckAppUpdate: Boolean = true,
    val lastAppUpdateCheckAt: Long = 0L,
    /** 「このバージョンは通知しない」と指定されたタグ */
    val skippedAppVersion: String = "",
) {
    companion object {
        const val DEFAULT_CONCURRENCY = 2
        const val MAX_CONCURRENCY = 5
        const val DEFAULT_SUBDIRECTORY = "yt-dropper Android"
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        val DEFAULT_FORMAT = stringPreferencesKey("default_format")
        val SAVE_LOCATION = stringPreferencesKey("save_location")
        val SAVE_SUBDIR = stringPreferencesKey("save_subdirectory")
        val USE_COOKIES = booleanPreferencesKey("use_cookies")
        val CUSTOM_ARGS = stringPreferencesKey("custom_arguments")
        val EMBED_THUMBNAIL = booleanPreferencesKey("embed_thumbnail")
        val WRITE_SUBTITLES = booleanPreferencesKey("write_subtitles")
        val AUTO_UPDATE_YTDLP = booleanPreferencesKey("auto_update_ytdlp")
        val YTDLP_UPDATE_CHANNEL = stringPreferencesKey("ytdlp_update_channel")
        val LAST_YTDLP_UPDATE_AT = longPreferencesKey("last_ytdlp_update_at")
        val AUTO_CHECK_APP_UPDATE = booleanPreferencesKey("auto_check_app_update")
        val LAST_APP_UPDATE_CHECK_AT = longPreferencesKey("last_app_update_check_at")
        val SKIPPED_APP_VERSION = stringPreferencesKey("skipped_app_version")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { preferences ->
        AppSettings(
            maxConcurrentDownloads = preferences[Keys.MAX_CONCURRENT]
                ?.coerceIn(1, AppSettings.MAX_CONCURRENCY)
                ?: AppSettings.DEFAULT_CONCURRENCY,
            defaultFormat = preferences[Keys.DEFAULT_FORMAT]
                ?.let { runCatching { DownloadFormat.valueOf(it) }.getOrNull() }
                ?: DownloadFormat.MP4,
            saveLocation = preferences[Keys.SAVE_LOCATION]
                ?.let { runCatching { SaveLocation.valueOf(it) }.getOrNull() }
                ?: SaveLocation.MEDIA,
            saveSubDirectory = preferences[Keys.SAVE_SUBDIR]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_SUBDIRECTORY,
            useCookies = preferences[Keys.USE_COOKIES] ?: false,
            customArguments = preferences[Keys.CUSTOM_ARGS].orEmpty(),
            embedThumbnail = preferences[Keys.EMBED_THUMBNAIL] ?: false,
            writeSubtitles = preferences[Keys.WRITE_SUBTITLES] ?: false,
            autoUpdateYtDlp = preferences[Keys.AUTO_UPDATE_YTDLP] ?: true,
            ytDlpUpdateChannel = preferences[Keys.YTDLP_UPDATE_CHANNEL]
                ?.let { runCatching { YtDlpUpdateChannel.valueOf(it) }.getOrNull() }
                ?: YtDlpUpdateChannel.STABLE,
            lastYtDlpUpdateAt = preferences[Keys.LAST_YTDLP_UPDATE_AT] ?: 0L,
            autoCheckAppUpdate = preferences[Keys.AUTO_CHECK_APP_UPDATE] ?: true,
            lastAppUpdateCheckAt = preferences[Keys.LAST_APP_UPDATE_CHECK_AT] ?: 0L,
            skippedAppVersion = preferences[Keys.SKIPPED_APP_VERSION].orEmpty(),
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setMaxConcurrentDownloads(value: Int) = edit {
        it[Keys.MAX_CONCURRENT] = value.coerceIn(1, AppSettings.MAX_CONCURRENCY)
    }

    suspend fun setDefaultFormat(value: DownloadFormat) = edit { it[Keys.DEFAULT_FORMAT] = value.name }

    suspend fun setSaveLocation(value: SaveLocation) = edit { it[Keys.SAVE_LOCATION] = value.name }

    suspend fun setSaveSubDirectory(value: String) = edit {
        it[Keys.SAVE_SUBDIR] = value.trim().trim('/').ifBlank { AppSettings.DEFAULT_SUBDIRECTORY }
    }

    suspend fun setUseCookies(value: Boolean) = edit { it[Keys.USE_COOKIES] = value }

    suspend fun setCustomArguments(value: String) = edit { it[Keys.CUSTOM_ARGS] = value.trim() }

    suspend fun setEmbedThumbnail(value: Boolean) = edit { it[Keys.EMBED_THUMBNAIL] = value }

    suspend fun setWriteSubtitles(value: Boolean) = edit { it[Keys.WRITE_SUBTITLES] = value }

    suspend fun setAutoUpdateYtDlp(value: Boolean) = edit { it[Keys.AUTO_UPDATE_YTDLP] = value }

    suspend fun setYtDlpUpdateChannel(value: YtDlpUpdateChannel) =
        edit { it[Keys.YTDLP_UPDATE_CHANNEL] = value.name }

    suspend fun setLastYtDlpUpdateAt(value: Long) = edit { it[Keys.LAST_YTDLP_UPDATE_AT] = value }

    suspend fun setAutoCheckAppUpdate(value: Boolean) = edit { it[Keys.AUTO_CHECK_APP_UPDATE] = value }

    suspend fun setLastAppUpdateCheckAt(value: Long) =
        edit { it[Keys.LAST_APP_UPDATE_CHECK_AT] = value }

    suspend fun setSkippedAppVersion(value: String) = edit { it[Keys.SKIPPED_APP_VERSION] = value }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }

    /** cookies.txt の保存先。yt-dlp には `--cookies` で渡す。 */
    val cookiesFile: File
        get() = File(context.filesDir, "cookies/cookies.txt")

    fun hasCookiesFile(): Boolean = cookiesFile.isFile && cookiesFile.length() > 0

    suspend fun cookiesFileIfEnabled(): File? {
        val enabled = current().useCookies
        return cookiesFile.takeIf { enabled && it.isFile && it.length() > 0 }
    }

    fun saveCookies(content: String) {
        val file = cookiesFile
        file.parentFile?.mkdirs()
        file.writeText(content)
    }

    fun deleteCookies(): Boolean = cookiesFile.delete()
}

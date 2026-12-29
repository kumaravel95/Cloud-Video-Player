package me.kumaravel.cloudvideoplayer.util

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class DataSource {
    CLOUD_URL,
    LOCAL_LIBRARY
}

interface ConfigUrlStore {
    val configUrl: Flow<String>
    val dataSource: Flow<DataSource> get() = flowOf(DataSource.CLOUD_URL)
    val syncKey: Flow<String> get() = flowOf("")
    val deviceName: String get() = "Android"

    suspend fun saveConfigUrl(url: String)
    suspend fun saveDataSource(source: DataSource) {}
    suspend fun saveSyncKey(key: String) {}
}

class SettingsManager(private val context: Context) : ConfigUrlStore {
    private val configUrlKey = stringPreferencesKey("movies_config_url")
    private val dataSourceKey = stringPreferencesKey("data_source")
    private val syncKeyPref = stringPreferencesKey("lan_sync_key")

    override val deviceName: String
        get() = listOfNotNull(Build.MANUFACTURER, Build.MODEL)
            .joinToString(" ")
            .trim()
            .ifBlank { "Android Device" }

    override val configUrl: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[configUrlKey] ?: Constants.MOVIES_CONFIG_URL
    }

    override val dataSource: Flow<DataSource> = context.dataStore.data.map { preferences ->
        when (preferences[dataSourceKey]) {
            DataSource.LOCAL_LIBRARY.name -> DataSource.LOCAL_LIBRARY
            else -> DataSource.CLOUD_URL
        }
    }

    override val syncKey: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[syncKeyPref].orEmpty()
    }

    override suspend fun saveConfigUrl(url: String) {
        context.dataStore.edit { preferences ->
            preferences[configUrlKey] = url
        }
    }

    override suspend fun saveDataSource(source: DataSource) {
        context.dataStore.edit { preferences ->
            preferences[dataSourceKey] = source.name
        }
    }

    override suspend fun saveSyncKey(key: String) {
        context.dataStore.edit { preferences ->
            preferences[syncKeyPref] = key.trim().uppercase()
        }
    }

    suspend fun ensureSyncKey(): String {
        var existing = ""
        context.dataStore.edit { preferences ->
            val current = preferences[syncKeyPref].orEmpty().trim()
            if (current.length >= 4) {
                existing = current
            } else {
                val generated = generateSyncKey()
                preferences[syncKeyPref] = generated
                existing = generated
            }
        }
        return existing
    }

    companion object {
        private const val KEY_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        fun generateSyncKey(length: Int = 6): String {
            val random = SecureRandom()
            return buildString(length) {
                repeat(length) {
                    append(KEY_CHARS[random.nextInt(KEY_CHARS.length)])
                }
            }
        }
    }
}

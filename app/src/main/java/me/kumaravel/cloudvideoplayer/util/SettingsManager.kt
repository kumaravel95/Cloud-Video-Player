package me.kumaravel.cloudvideoplayer.util

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

interface ConfigUrlStore {
    val configUrl: Flow<String>
    suspend fun saveConfigUrl(url: String)
}

class SettingsManager(private val context: Context) : ConfigUrlStore {
    private val configUrlKey = stringPreferencesKey("movies_config_url")

    override val configUrl: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[configUrlKey] ?: Constants.MOVIES_CONFIG_URL
    }

    override suspend fun saveConfigUrl(url: String) {
        context.dataStore.edit { preferences ->
            preferences[configUrlKey] = url
        }
    }
}

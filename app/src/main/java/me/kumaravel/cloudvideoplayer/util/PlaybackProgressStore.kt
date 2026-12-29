package me.kumaravel.cloudvideoplayer.util

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val Context.playbackProgressDataStore by preferencesDataStore(name = "playback_progress")

@Serializable
data class PlaybackProgress(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long = 0L
)

interface PlaybackProgressStore {
    val progressMap: Flow<Map<String, PlaybackProgress>>
    suspend fun getProgress(url: String): PlaybackProgress?
    suspend fun saveProgress(url: String, positionMs: Long, durationMs: Long, updatedAtMs: Long = System.currentTimeMillis())
    suspend fun clearProgress(url: String)
}

object PlaybackProgressPolicy {
    const val RESUME_REWIND_MS = 5_000L
    const val MIN_SAVE_POSITION_MS = 3_000L
    const val COMPLETED_REMAINING_MS = 10_000L
    const val COMPLETED_FRACTION = 0.95f
    const val MAX_STORED_ENTRIES = 200

    fun isCompleted(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        val remaining = durationMs - positionMs
        val fraction = positionMs.toFloat() / durationMs.toFloat()
        return remaining <= COMPLETED_REMAINING_MS || fraction >= COMPLETED_FRACTION
    }

    /**
     * Computes the position to resume from, rewinding by [rewindMs] (default 5 seconds).
     * Returns 0L when there is no meaningful progress or when the video is already completed.
     */
    fun computeResumePositionMs(
        savedPositionMs: Long,
        durationMs: Long,
        rewindMs: Long = RESUME_REWIND_MS
    ): Long {
        if (savedPositionMs < MIN_SAVE_POSITION_MS) return 0L
        if (isCompleted(savedPositionMs, durationMs)) return 0L
        return (savedPositionMs - rewindMs).coerceAtLeast(0L)
    }

    /**
     * Returns null when the entry should be cleared (completed), the original progress when it
     * should be persisted, or keeps existing behavior for very short positions.
     */
    fun shouldSave(positionMs: Long, durationMs: Long): Boolean {
        return positionMs >= MIN_SAVE_POSITION_MS && !isCompleted(positionMs, durationMs)
    }

    fun progressFraction(progress: PlaybackProgress): Float {
        if (progress.durationMs <= 0L) return 0f
        return (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
    }

    fun pruneOldEntries(
        map: Map<String, PlaybackProgress>,
        maxEntries: Int = MAX_STORED_ENTRIES
    ): Map<String, PlaybackProgress> {
        if (map.size <= maxEntries) return map
        return map.entries
            .sortedByDescending { it.value.updatedAtMs }
            .take(maxEntries)
            .associate { it.key to it.value }
    }

    fun formatTimestamp(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }
}

class DataStorePlaybackProgressStore(
    private val context: Context
) : PlaybackProgressStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val mapKey = stringPreferencesKey("progress_map")
    private val mapSerializer = MapSerializer(String.serializer(), PlaybackProgress.serializer())

    override val progressMap: Flow<Map<String, PlaybackProgress>> =
        context.playbackProgressDataStore.data.map { prefs ->
            decodeMap(prefs[mapKey])
        }

    override suspend fun getProgress(url: String): PlaybackProgress? {
        return progressMap.first()[url]
    }

    override suspend fun saveProgress(
        url: String,
        positionMs: Long,
        durationMs: Long,
        updatedAtMs: Long
    ) {
        if (url.isBlank()) return
        if (PlaybackProgressPolicy.isCompleted(positionMs, durationMs)) {
            clearProgress(url)
            return
        }
        if (!PlaybackProgressPolicy.shouldSave(positionMs, durationMs)) {
            return
        }

        context.playbackProgressDataStore.edit { prefs ->
            val current = decodeMap(prefs[mapKey]).toMutableMap()
            current[url] = PlaybackProgress(
                positionMs = positionMs,
                durationMs = durationMs.coerceAtLeast(0L),
                updatedAtMs = updatedAtMs
            )
            prefs[mapKey] = json.encodeToString(
                mapSerializer,
                PlaybackProgressPolicy.pruneOldEntries(current)
            )
        }
    }

    override suspend fun clearProgress(url: String) {
        if (url.isBlank()) return
        context.playbackProgressDataStore.edit { prefs ->
            val current = decodeMap(prefs[mapKey]).toMutableMap()
            if (current.remove(url) != null) {
                prefs[mapKey] = json.encodeToString(mapSerializer, current)
            }
        }
    }

    private fun decodeMap(raw: String?): Map<String, PlaybackProgress> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            json.decodeFromString(mapSerializer, raw)
        } catch (_: Exception) {
            emptyMap()
        }
    }
}

package me.kumaravel.cloudvideoplayer.util

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import me.kumaravel.cloudvideoplayer.data.model.Movie
import java.util.UUID

private val Context.localLibraryDataStore by preferencesDataStore(name = "local_library")

@Serializable
data class LocalMovie(
    val id: String,
    val title: String,
    val url: String,
    val poster: String? = null,
    val description: String? = null,
    val playlist: String? = null,
    val updatedAtMs: Long,
    val deleted: Boolean = false
) {
    fun toMovie(): Movie = Movie(
        title = title,
        url = url,
        poster = poster?.takeIf { it.isNotBlank() },
        description = description?.takeIf { it.isNotBlank() },
        playlist = playlist?.takeIf { it.isNotBlank() }
    )
}

data class MergeResult(
    val merged: List<LocalMovie>,
    val changed: Boolean
)

/**
 * Pure Last-Write-Wins CRDT-style merger for Local Library entries across LAN peers.
 */
object LocalLibraryMerger {
    const val TOMBSTONE_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L

    fun merge(
        local: List<LocalMovie>,
        remote: List<LocalMovie>,
        nowMs: Long = System.currentTimeMillis()
    ): MergeResult {
        val localById = local.associateBy { it.id }
        val resultById = localById.toMutableMap()
        var changed = false

        for (candidate in remote) {
            val existing = resultById[candidate.id]
            val winner = when {
                existing == null -> candidate
                candidate.updatedAtMs > existing.updatedAtMs -> candidate
                candidate.updatedAtMs < existing.updatedAtMs -> existing
                candidate.deleted && !existing.deleted -> candidate
                existing.deleted && !candidate.deleted -> existing
                else -> if (candidate.title >= existing.title && candidate.url >= existing.url) candidate else existing
            }
            if (existing != winner) {
                resultById[candidate.id] = winner
                changed = true
            }
        }

        val pruned = resultById.values
            .filter { entry -> !entry.deleted || (nowMs - entry.updatedAtMs) <= TOMBSTONE_RETENTION_MS }
            .sortedByDescending { it.updatedAtMs }

        return MergeResult(
            merged = pruned,
            changed = changed
        )
    }

    fun activeMovies(entries: List<LocalMovie>): List<Movie> {
        return entries
            .filter { !it.deleted }
            .sortedByDescending { it.updatedAtMs }
            .map { it.toMovie() }
    }
}

interface LocalLibraryStore {
    val entriesFlow: Flow<List<LocalMovie>>
    val activeMoviesFlow: Flow<List<Movie>>

    suspend fun getAllEntries(): List<LocalMovie>
    suspend fun upsertMovie(
        id: String?,
        title: String,
        url: String,
        poster: String? = null,
        description: String? = null,
        playlist: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): LocalMovie

    suspend fun deleteMovie(id: String, nowMs: Long = System.currentTimeMillis()): Boolean
    suspend fun importFromMovies(movies: List<Movie>, nowMs: Long = System.currentTimeMillis()): Int
    suspend fun mergeRemote(remote: List<LocalMovie>, nowMs: Long = System.currentTimeMillis()): Boolean
}

class DataStoreLocalLibraryStore(
    private val context: Context
) : LocalLibraryStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val listKey = stringPreferencesKey("local_movies_json")
    private val listSerializer = ListSerializer(LocalMovie.serializer())

    override val entriesFlow: Flow<List<LocalMovie>> =
        context.localLibraryDataStore.data.map { prefs -> decodeList(prefs[listKey]) }

    override val activeMoviesFlow: Flow<List<Movie>> =
        entriesFlow.map { LocalLibraryMerger.activeMovies(it) }

    override suspend fun getAllEntries(): List<LocalMovie> = entriesFlow.first()

    override suspend fun upsertMovie(
        id: String?,
        title: String,
        url: String,
        poster: String?,
        description: String?,
        playlist: String?,
        nowMs: Long
    ): LocalMovie {
        val entry = LocalMovie(
            id = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            title = title.trim(),
            url = url.trim(),
            poster = poster?.trim()?.takeIf { it.isNotBlank() },
            description = description?.trim()?.takeIf { it.isNotBlank() },
            playlist = playlist?.trim()?.takeIf { it.isNotBlank() },
            updatedAtMs = nowMs,
            deleted = false
        )
        context.localLibraryDataStore.edit { prefs ->
            val current = decodeList(prefs[listKey])
            val merged = LocalLibraryMerger.merge(current, listOf(entry), nowMs).merged
            prefs[listKey] = json.encodeToString(listSerializer, merged)
        }
        return entry
    }

    override suspend fun deleteMovie(id: String, nowMs: Long): Boolean {
        var found = false
        context.localLibraryDataStore.edit { prefs ->
            val current = decodeList(prefs[listKey])
            val target = current.firstOrNull { it.id == id } ?: return@edit
            found = true
            val tombstone = target.copy(updatedAtMs = maxOf(nowMs, target.updatedAtMs + 1L), deleted = true)
            val merged = LocalLibraryMerger.merge(current, listOf(tombstone), nowMs).merged
            prefs[listKey] = json.encodeToString(listSerializer, merged)
        }
        return found
    }

    override suspend fun importFromMovies(movies: List<Movie>, nowMs: Long): Int {
        var importedCount = 0
        context.localLibraryDataStore.edit { prefs ->
            val current = decodeList(prefs[listKey])
            val existingActiveUrls = current.filter { !it.deleted }.map { it.url.trim() }.toSet()
            val newEntries = movies.mapIndexedNotNull { idx, movie ->
                val cleanUrl = movie.url.trim()
                if (cleanUrl.isEmpty() || cleanUrl in existingActiveUrls) {
                    null
                } else {
                    LocalMovie(
                        id = UUID.randomUUID().toString(),
                        title = movie.title.trim().ifBlank { cleanUrl },
                        url = cleanUrl,
                        poster = movie.poster?.trim()?.takeIf { it.isNotBlank() },
                        description = movie.description?.trim()?.takeIf { it.isNotBlank() },
                        playlist = movie.playlist?.trim()?.takeIf { it.isNotBlank() },
                        updatedAtMs = nowMs - idx,
                        deleted = false
                    )
                }
            }
            importedCount = newEntries.size
            if (newEntries.isNotEmpty()) {
                val merged = LocalLibraryMerger.merge(current, newEntries, nowMs).merged
                prefs[listKey] = json.encodeToString(listSerializer, merged)
            }
        }
        return importedCount
    }

    override suspend fun mergeRemote(remote: List<LocalMovie>, nowMs: Long): Boolean {
        var changed = false
        context.localLibraryDataStore.edit { prefs ->
            val current = decodeList(prefs[listKey])
            val result = LocalLibraryMerger.merge(current, remote, nowMs)
            changed = result.changed
            if (result.changed) {
                prefs[listKey] = json.encodeToString(listSerializer, result.merged)
            }
        }
        return changed
    }

    private fun decodeList(raw: String?): List<LocalMovie> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString(listSerializer, raw)
        } catch (_: Exception) {
            emptyList()
        }
    }
}

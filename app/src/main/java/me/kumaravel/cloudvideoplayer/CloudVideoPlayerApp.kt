package me.kumaravel.cloudvideoplayer

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import me.kumaravel.cloudvideoplayer.data.remote.MovieApi
import me.kumaravel.cloudvideoplayer.data.repository.M3uRepository
import me.kumaravel.cloudvideoplayer.data.repository.MovieRepository
import me.kumaravel.cloudvideoplayer.ui.MovieViewModelFactory
import me.kumaravel.cloudvideoplayer.util.Constants
import me.kumaravel.cloudvideoplayer.util.DataStoreLocalLibraryStore
import me.kumaravel.cloudvideoplayer.util.DataStorePlaybackProgressStore
import me.kumaravel.cloudvideoplayer.util.FileLocalM3uStore
import me.kumaravel.cloudvideoplayer.util.LanSyncManager
import me.kumaravel.cloudvideoplayer.util.LocalLibraryStore
import me.kumaravel.cloudvideoplayer.util.LocalM3uStore
import me.kumaravel.cloudvideoplayer.util.PlaybackProgressStore
import me.kumaravel.cloudvideoplayer.util.PlaybackQueueHolder
import me.kumaravel.cloudvideoplayer.util.SettingsManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit

class CloudVideoPlayerApp : Application() {

    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var settingsManager: SettingsManager
        private set

    lateinit var playbackProgressStore: PlaybackProgressStore
        private set

    val playbackQueueHolder: PlaybackQueueHolder = PlaybackQueueHolder()

    lateinit var localLibraryStore: LocalLibraryStore
        private set

    lateinit var localM3uStore: LocalM3uStore
        private set

    lateinit var lanSyncManager: LanSyncManager
        private set

    lateinit var movieRepository: MovieRepository
        private set

    lateinit var m3uRepository: M3uRepository
        private set

    lateinit var movieViewModelFactory: MovieViewModelFactory
        private set

    override fun onCreate() {
        super.onCreate()

        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()

        val json = Json { ignoreUnknownKeys = true }

        val retrofit = Retrofit.Builder()
            .baseUrl(Constants.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        settingsManager = SettingsManager(applicationContext)
        playbackProgressStore = DataStorePlaybackProgressStore(applicationContext)
        localLibraryStore = DataStoreLocalLibraryStore(applicationContext)
        localM3uStore = FileLocalM3uStore(File(applicationContext.filesDir, "local_m3u"))
        lanSyncManager = LanSyncManager(
            context = applicationContext,
            settingsManager = settingsManager,
            localLibraryStore = localLibraryStore,
            scope = applicationScope,
            localM3uStore = localM3uStore
        )
        val movieApi = retrofit.create(MovieApi::class.java)
        movieRepository = MovieRepository(movieApi, settingsManager)
        m3uRepository = M3uRepository(okHttpClient, localM3uStore)
        movieViewModelFactory = MovieViewModelFactory(movieRepository, settingsManager, localLibraryStore)
    }
}

package me.kumaravel.cloudvideoplayer

import android.app.Application
import kotlinx.serialization.json.Json
import me.kumaravel.cloudvideoplayer.data.remote.MovieApi
import me.kumaravel.cloudvideoplayer.data.repository.MovieRepository
import me.kumaravel.cloudvideoplayer.ui.MovieViewModelFactory
import me.kumaravel.cloudvideoplayer.util.Constants
import me.kumaravel.cloudvideoplayer.util.SettingsManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class CloudVideoPlayerApp : Application() {

    lateinit var settingsManager: SettingsManager
        private set

    lateinit var movieRepository: MovieRepository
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
        val movieApi = retrofit.create(MovieApi::class.java)
        movieRepository = MovieRepository(movieApi, settingsManager)
        movieViewModelFactory = MovieViewModelFactory(movieRepository, settingsManager)
    }
}

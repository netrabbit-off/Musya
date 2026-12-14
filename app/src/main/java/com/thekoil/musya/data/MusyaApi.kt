package com.thekoil.musya.data

import com.thekoil.musya.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class PlaylistDto(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null
)

data class TrackDto(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    // This must be a directly playable URL, or an endpoint returning audio bytes.
    val streamUrl: String,
    val artworkUrl: String? = null
)

data class FeedbackRequest(val value: String)
data class PlaybackEventRequest(
    val event: String,
    val positionMs: Long
)

interface MusyaApi {
    @GET("v1/playlists")
    suspend fun getPlaylists(): List<PlaylistDto>

    @GET("v1/playlists/{id}")
    suspend fun getPlaylistTracks(@Path("id") id: String): List<TrackDto>

    @PUT("v1/me/tracks/{id}/feedback")
    suspend fun sendFeedback(
        @Path("id") trackId: String,
        @Body body: FeedbackRequest
    )

    @POST("v1/me/tracks/{id}/playback-events")
    suspend fun reportPlayback(
        @Path("id") trackId: String,
        @Body body: PlaybackEventRequest
    )
}

object ApiClient {
    val api: MusyaApi by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(logging)
            .build()

        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MusyaApi::class.java)
    }
}

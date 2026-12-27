package com.thekoil.musya.data

import retrofit2.http.*

data class Playlist(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String? = null
)

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val streamUrl: String,
    val artworkUrl: String? = null
)

data class FeedbackRequest(val value: String)
data class PlaybackEventRequest(val event: String, val positionMs: Long)

interface MusyaApi {
    @GET("v1/playlists")
    suspend fun playlists(): List<Playlist>

    @GET("v1/playlists/{id}")
    suspend fun playlistTracks(@Path("id") id: String): List<Track>

    @POST("v1/playlists/{id}/next")
    suspend fun nextBatch(@Path("id") id: String): List<Track>

    @PUT("v1/me/tracks/{id}/feedback")
    suspend fun feedback(@Path("id") trackId: String, @Body body: FeedbackRequest)

    @POST("v1/me/tracks/{id}/playback-events")
    suspend fun playbackEvent(@Path("id") trackId: String, @Body body: PlaybackEventRequest)

    @GET("v1/tracks/{id}/similar")
    suspend fun similarTracks(@Path("id") trackId: String): List<Track>

    @GET("v1/tracks/search")
    suspend fun searchTracks(@Query("q") query: String): List<Track>

    @GET("v1/me/feedback")
    suspend fun feedbackAll(): Map<String, String>
}
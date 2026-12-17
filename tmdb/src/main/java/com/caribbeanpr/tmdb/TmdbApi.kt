package com.caribbeanpr.tmdb

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** Endpoints oficiales de TMDB v3 (https://developer.themoviedb.org/reference). */
interface TmdbApi {
    @GET("authentication")
    suspend fun authentication(): TmdbAuth

    @GET("trending/{type}/week")
    suspend fun trending(@Path("type") type: String, @Query("language") language: String, @Query("page") page: Int = 1): TmdbPage

    @GET("movie/{list}")
    suspend fun movieList(@Path("list") list: String, @Query("language") language: String, @Query("page") page: Int = 1): TmdbPage

    @GET("tv/{list}")
    suspend fun tvList(@Path("list") list: String, @Query("language") language: String, @Query("page") page: Int = 1): TmdbPage

    @GET("search/multi")
    suspend fun search(@Query("query") query: String, @Query("language") language: String, @Query("page") page: Int = 1): TmdbPage

    @GET("movie/{id}")
    suspend fun movie(
        @Path("id") id: Long,
        @Query("language") language: String,
        @Query("append_to_response") append: String = "credits,recommendations",
    ): TmdbDetail

    @GET("tv/{id}")
    suspend fun tv(
        @Path("id") id: Long,
        @Query("language") language: String,
        @Query("append_to_response") append: String = "credits,recommendations",
    ): TmdbDetail

    @GET("tv/{id}/season/{season}")
    suspend fun season(@Path("id") id: Long, @Path("season") season: Int, @Query("language") language: String): TmdbSeason
}

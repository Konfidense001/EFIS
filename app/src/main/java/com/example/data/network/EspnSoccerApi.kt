package com.example.data.network

import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

interface EspnSoccerService {
    @GET("apis/site/v2/sports/soccer/{league}/scoreboard")
    suspend fun getScoreboard(
        @Path("league") leagueSlug: String,
        @Query("dates") dates: String? = null
    ): Response<ResponseBody>

    @GET("apis/site/v2/sports/soccer/{league}/summary")
    suspend fun getMatchSummary(
        @Path("league") leagueSlug: String,
        @Query("event") eventId: String
    ): Response<ResponseBody>

    @GET
    suspend fun getStandingsRaw(@Url url: String): Response<ResponseBody>
}

object EspnApiClient {
    private const val BASE_URL = "https://site.api.espn.com/"

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Accept", "application/json")
                    .header("User-Agent", "EFIS-Android/1.0")
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    val service: EspnSoccerService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .build()
            .create(EspnSoccerService::class.java)
    }

    fun standingsUrl(leagueSlug: String): String =
        "https://site.api.espn.com/apis/v2/sports/soccer/$leagueSlug/standings"
}

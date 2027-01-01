package com.easyradio.core.network.podcast

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

object ItunesSearchApiFactory {

    private const val BASE_URL = "https://itunes.apple.com/"
    private const val SELF_HOSTED_TIMEOUT_SECONDS = 4L

    fun create(okHttpClient: OkHttpClient = defaultClient()): ItunesSearchApi =
        build(BASE_URL.toHttpUrl(), okHttpClient)

    /**
     * Client for a self-hosted search server that answers in Apple's response shape
     * (https://github.com/Derek-Wooters/podcast-api), or null if [baseUrl] is not a usable https
     * address. The short timeout keeps search responsive when the server is out of reach.
     */
    fun createSelfHosted(baseUrl: String): ItunesSearchApi? {
        val url = baseUrl.trim().trimEnd('/').plus("/").toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return null
        val client = defaultClient().newBuilder().callTimeout(SELF_HOSTED_TIMEOUT_SECONDS, TimeUnit.SECONDS).build()
        return build(url, client)
    }

    private fun build(baseUrl: HttpUrl, okHttpClient: OkHttpClient): ItunesSearchApi {
        val json = Json { ignoreUnknownKeys = true }

        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        return retrofit.create(ItunesSearchApi::class.java)
    }

    fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
        .build()
}

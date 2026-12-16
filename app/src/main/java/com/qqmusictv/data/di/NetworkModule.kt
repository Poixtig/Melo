package com.qqmusictv.data.di

import com.qqmusictv.BuildConfig
import com.qqmusictv.data.ServerPreferences
import com.qqmusictv.data.datasource.RadioSource
import com.qqmusictv.data.datasource.RadioSourceImpl
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(serverPrefs: ServerPreferences): OkHttpClient {
        // Rewrites the host/port of every request to the currently-configured PC server
        val serverUrlInterceptor = Interceptor { chain ->
            val base = serverPrefs.effectiveBaseUrl()
            val newBase = if (base == BuildConfig.PROXY_BASE_URL) null else base.toHttpUrlOrNull()
            val req = if (newBase == null) {
                chain.request()
            } else {
                val orig = chain.request().url
                val newUrl = orig.newBuilder()
                    .scheme(newBase.scheme)
                    .host(newBase.host)
                    .port(newBase.port)
                    .build()
                chain.request().newBuilder().url(newUrl).build()
            }
            chain.proceed(req)
        }

        val netLogInterceptor = Interceptor { chain ->
            val req = chain.request()
            val t0 = System.currentTimeMillis()
            val resp = chain.proceed(req)
            com.qqmusictv.data.NetworkLog.add(
                req.method, req.url.toString(), resp.code, System.currentTimeMillis() - t0)
            resp
        }

        return SharedHttp.baseClient.newBuilder()
            .addInterceptor(serverUrlInterceptor)
            .addInterceptor(netLogInterceptor)
            .build()
    }

    @Provides
    @Singleton
    fun provideMoshi(): Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @Provides
    @Singleton
    fun provideRadioSource(): RadioSource = RadioSourceImpl()
}

/** Process-wide shared OkHttp pool/dispatcher to avoid multiplying threads in 32-bit TV processes. */
object SharedHttp {
    val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(okhttp3.ConnectionPool(8, 5, java.util.concurrent.TimeUnit.MINUTES))
            .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }
}

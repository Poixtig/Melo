package com.poixtig.melo

import android.app.Application
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.poixtig.melo.auth.MeloVault
import com.poixtig.melo.data.prefs.MeloPrefs
import com.poixtig.melo.data.source.MeloRepository
import com.poixtig.melo.diag.MeloDiagnostics
import com.poixtig.melo.update.MeloUpdater
import kotlinx.coroutines.Dispatchers
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class MeloApp : Application(), ImageLoaderFactory {

    lateinit var httpClient: OkHttpClient
        private set
    lateinit var vault: MeloVault
        private set
    lateinit var prefs: MeloPrefs
        private set
    lateinit var repository: MeloRepository
        private set
    lateinit var updater: MeloUpdater
        private set

    override fun onCreate() {
        super.onCreate()
        MeloDiagnostics.init(this)
        MeloUpdater.cleanupStaleApks(this)

        httpClient = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        vault = MeloVault(this)
        prefs = MeloPrefs(this)
        repository = MeloRepository(httpClient, vault, prefs)
        updater = MeloUpdater(this, httpClient)
    }

    override fun newImageLoader(): ImageLoader {
        val imgClient = httpClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(imgClient)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowHardware(false)
            .dispatcher(Dispatchers.IO.limitedParallelism(3))
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.16)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "melo_img_cache"))
                    .maxSizeBytes(48L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}

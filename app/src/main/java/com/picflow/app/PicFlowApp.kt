package com.picflow.app

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.decode.ImageDecoderDecoder
import coil.decode.GifDecoder
import coil.memory.MemoryCache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 图片加载器配置。四条线：并发、缓存预算、解码尺寸、动图。
 *
 * 1. 并发：Coil 默认 OkHttp 的 maxRequestsPerHost 只有 5，而列表里 30 张图全在同一个
 *    CDN 域名下会排长队。放宽到 32 之后首屏基本就是「最慢那一张」的时间。
 *
 * 2. 缓存预算：以前只写了 maxSizePercent(0.20)，在 memoryClass 512MB 的机器上等于
 *    允许 100MB 位图常驻 —— 加上解码时同时在飞的几张原图，很容易顶到 heap 上限被 LMK 杀。
 *    现在把「百分比」和「绝对上限 48MB」取小，宁可多走一次磁盘缓存也别 OOM。
 *
 * 3. 解码尺寸：Coil 会按 **控件尺寸** 降采样，所以列表里的缩略图永远不是原图分辨率。
 *    唯一会解码原尺寸的是「设壁纸」那条路径，已经在 Saver 里单独做了 inSampleSize。
 *
 * 4. 动图：Coil 2 默认不带 GIF 解码器，只解第一帧 —— 表现就是「GIF 不动 / 像坏图」。
 *    这里按系统版本挂 AnimatedImageDecoder（API 28+）或 GifDecoder（24~27）。
 */
class PicFlowApp : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader {
        val dispatcher = Dispatcher().apply {
            maxRequests = 96
            maxRequestsPerHost = 32
        }
        val client = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        val builder = ImageLoader.Builder(this)
            .okHttpClient(client)
            .crossfade(160)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(memoryCacheBudget())
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(200L * 1024 * 1024)
                    .build()
            }

        builder.components {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add(ImageDecoderDecoder.Factory())
            } else {
                add(GifDecoder.Factory())
            }
        }

        return builder.build()
    }

    /**
     * 位图内存缓存预算：可用堆的 15%，且不超过 48MB。
     * 用 ActivityManager.memoryClass 而不是 Runtime.maxMemory，是因为前者在部分机型上
     * 反映的是应用真实可用上限（被 largeHeap / 系统限流影响过）。
     */
    private fun memoryCacheBudget(): Int {
        val am = getSystemService(ActivityManager::class.java)
        val heapMb = am?.memoryClass ?: 128
        val byPercent = heapMb * 1024 * 1024 * 15 / 100
        return byPercent.coerceAtMost(48 * 1024 * 1024).coerceAtLeast(12 * 1024 * 1024)
    }
}

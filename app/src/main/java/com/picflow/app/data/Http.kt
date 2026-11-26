package com.picflow.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 极简网络层。只依赖 OkHttp，不做响应缓存（列表缓存在 Sources，图片缓存在 Coil 那层）。
 *
 * 相比 1.0 增加了三点，都是多图源需要的：
 *  1. **内存 CookieJar**：百度图片的 acjson 接口必须先拿到 BAIDUID，否则直接返回
 *     {"antiFlag":1,"message":"Forbid spider access"}；堆糖、花瓣的部分接口也看 cookie。
 *  2. **自定义 Header**：堆糖 CDN 有防盗链，图片必须带 Referer；不同源对 UA 的要求也不同。
 *  3. **流式下载**：`download()` 边读边写、边回报进度，避免一次性把几十 MB 原图读进堆。
 *
 * 关键点保持不变：请求走 enqueue + suspendCancellableCoroutine，而不是阻塞的 execute()。
 * 阻塞版在协程被取消后仍然会把请求跑完 —— 用户改个关键词重搜，旧请求还占着连接和带宽，
 * 新请求排在后面，表现就是「一直转圈不出图」。现在取消即 call.cancel()，连接立刻释放。
 */
object Http {

    const val UA_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0.0.0 Safari/537.36"

    /** 兼容 1.0 的常量名，Yandex 用桌面入口，UA 也统一桌面版 */
    const val UA = UA_DESKTOP

    private val cookieStore = ConcurrentHashMap<String, MutableMap<String, Cookie>>()

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (cookies.isEmpty()) return
            val host = url.host
            val bag = cookieStore.getOrPut(host) { ConcurrentHashMap() }
            for (c in cookies) bag[c.name] = c
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val bag = cookieStore[url.host] ?: return emptyList()
            val now = System.currentTimeMillis()
            return bag.values.filter { it.expiresAt > now || it.expiresAt == Long.MAX_VALUE }
        }
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(12, TimeUnit.SECONDS)
            // Yandex 结果页 ~500KB，跨境直连偶尔要 20s+，给足读超时
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            // 多源聚合时会出现 4~6 个并发请求
            .build()
    }

    suspend fun get(
        url: String,
        referer: String? = null,
        headers: Map<String, String> = emptyMap()
    ): String = withContext(Dispatchers.IO) {
        execute(build(url, referer, headers)).use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            resp.body?.string() ?: throw IOException("响应为空")
        }
    }

    suspend fun bytes(
        url: String,
        referer: String? = null,
        headers: Map<String, String> = emptyMap()
    ): ByteArray = withContext(Dispatchers.IO) {
        execute(build(url, referer, headers)).use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            resp.body?.bytes() ?: throw IOException("响应为空")
        }
    }

    /**
     * 流式下载到目标文件。进度回调在 IO 线程触发，调用方自行切主线程。
     * @return 实际写入字节数
     */
    suspend fun download(
        url: String,
        dest: File,
        referer: String? = null,
        headers: Map<String, String> = emptyMap(),
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> }
    ): Long = withContext(Dispatchers.IO) {
        dest.parentFile?.mkdirs()
        execute(build(url, referer, headers)).use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("响应为空")
            val total = body.contentLength()
            var read = 0L
            body.byteStream().use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        onProgress(read, total)
                    }
                }
            }
            if (read <= 0L) throw IOException("下载内容为空")
            read
        }
    }

    /** 预热 cookie（百度图片首次访问会下发 BAIDUID） */
    suspend fun warmUp(url: String, referer: String? = null) {
        runCatching { get(url, referer) }
    }

    private suspend fun execute(request: Request): Response = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation {
            runCatching { call.cancel() }
        }
        call.enqueue(object : Callback {
            override fun onFailure(c: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(c: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response)
                } else {
                    // 协程已经取消，把响应体关掉，别泄漏连接
                    runCatching { response.close() }
                }
            }
        })
    }

    private fun build(
        url: String,
        referer: String?,
        headers: Map<String, String>
    ): Request {
        val b = Request.Builder()
            .url(url)
            .header("User-Agent", headers["User-Agent"] ?: UA_DESKTOP)
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        if (!referer.isNullOrBlank()) b.header("Referer", referer)
        for ((k, v) in headers) {
            if (k != "User-Agent") b.header(k, v)
        }
        return b.build()
    }

    /** 统一给图片加载（Coil / 下载）用的 Referer 规则 */
    fun refererFor(url: String): String? = when {
        url.contains("dtstatic.com") || url.contains("duitang.com") -> "https://www.duitang.com/"
        url.contains("baidu.com") -> "https://image.baidu.com/"
        url.contains("huaban.com") || url.contains("huabanimg.com") -> "https://huaban.com/"
        url.contains("hdslb.com") || url.contains("byteimg.com") -> "https://www.toutiao.com/"
        url.contains("bing.com") || url.contains("bing.net") -> "https://www.bing.com/"
        url.contains("yandex") -> "https://yandex.ru/images/"
        url.contains("myqcloud.com") || url.contains("doiduoyi") -> "https://www.doiduoyi.com/"
        url.contains("qhimgs") || url.contains("so.com") -> "https://image.so.com/"
        else -> null
    }
}
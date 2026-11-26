package com.picflow.app.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import com.picflow.app.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * 保存 / 设壁纸 / 分享。全部走系统能力，不需要登录，不需要任何账号。
 *
 * 2.0 的下载改成边下边写临时文件、边回报进度：
 *  - 1.0 是一次性 body.bytes()，几十 MB 的原图期间只有一个转圈，用户不知道卡没卡；
 *  - 现在 `onProgress(downloaded, total)` 每 64KB 回调一次，total 未知时传 -1；
 *  - 写相册时从临时文件拷贝，不再把整张图读进堆，低内存机型也不会因为下载 OOM。
 */
object Saver {

    private val OK_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    fun fileName(title: String, url: String, bytes: ByteArray? = null): String {
        // 有些 CDN 的地址没有正常后缀（Yandex 是 ?id=xxx&n=13），靠文件头判断真实格式
        val suffix = (bytes?.let { sniff(it) } ?: run {
            val ext = url.substringAfterLast('/').substringAfterLast('.', "").lowercase()
            if (ext in OK_EXT) ext else null
        }) ?: "jpg"
        val base = title.replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t ]"), "_").trim('_').take(32)
        val name = base.ifBlank { "picflow_${System.currentTimeMillis()}" }
        return "$name.${suffix}"
    }

    private fun sniff(b: ByteArray): String? = when {
        b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpg"
        b.size > 8 && b[0] == 0x89.toByte() && b[1] == 0x50.toByte() -> "png"
        b.size > 3 && b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() -> "gif"
        b.size > 12 && b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte() -> "webp"
        b.size > 2 && b[0] == 'B'.code.toByte() && b[1] == 'M'.code.toByte() -> "bmp"
        else -> null
    }

    private fun mime(ext: String) = when (ext) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        else -> "image/jpeg"
    }

    /** 1.0 兼容入口 */
    suspend fun save(context: Context, url: String, title: String): String =
        save(context, url, title, null)

    /**
     * 下载并写入相册。Q 及以上不需要存储权限。
     * @param onProgress 进度回调，在 IO 线程触发；total <= 0 表示服务端没给 Content-Length
     * @return 可直接展示给用户的提示文案
     */
    suspend fun save(
        context: Context,
        url: String,
        title: String,
        onProgress: ((downloaded: Long, total: Long) -> Unit)?
    ): String = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "picflow_dl_${System.currentTimeMillis()}.tmp")
        try {
            Http.download(
                url = url,
                dest = tmp,
                referer = Http.refererFor(url),
                onProgress = { d, t -> onProgress?.invoke(d, t) }
            )
            if (!tmp.exists() || tmp.length() <= 0L) throw IOException("下载失败：内容为空")

            // 只读前 16 字节判格式，避免把整张图读进内存
            val head = ByteArray(16)
            val n = tmp.inputStream().use { it.read(head) }.coerceAtLeast(0)
            val name = fileName(title, url, head.copyOf(n))
            val mime = mime(name.substringAfterLast('.'))

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PicFlow")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("无法创建相册条目")
                try {
                    tmp.inputStream().use { input ->
                        resolver.openOutputStream(uri)?.use { out -> input.copyTo(out, 64 * 1024) }
                            ?: throw IOException("写入失败")
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                "已保存到相册 Pictures/PicFlow"
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "PicFlow"
                )
                if (!dir.exists() && !dir.mkdirs()) throw IOException("无法创建目录")
                val file = File(dir, name)
                tmp.inputStream().use { input -> file.outputStream().use { input.copyTo(it, 64 * 1024) } }
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
                "已保存到 ${file.absolutePath}"
            }
        } finally {
            runCatching { tmp.delete() }
        }
    }

    suspend fun setWallpaper(context: Context, url: String): String = withContext(Dispatchers.IO) {
        val bytes = Http.bytes(url, referer = Http.refererFor(url))
        // 以前是 wm.setStream(bytes.inputStream())：系统会把整张图按原尺寸解出来，
        // 遇到 3840×1462 甚至 5472×3072 的壁纸就是 60MB+ 的位图，低内存机型直接 OOM。
        // 这里先按 inSampleSize 降到屏幕够用的尺寸再交出去，内存占用锁死在个位数 MB。
        val target = run {
            val dm = context.resources.displayMetrics
            (maxOf(dm.widthPixels, dm.heightPixels) * 1.5f).toInt().coerceIn(1280, 2560)
        }
        val bitmap = decodeBounded(bytes, target)
        val wm = android.app.WallpaperManager.getInstance(context)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                wm.setBitmap(
                    bitmap,
                    null,
                    true,
                    android.app.WallpaperManager.FLAG_SYSTEM or android.app.WallpaperManager.FLAG_LOCK
                )
            } else {
                @Suppress("DEPRECATION")
                wm.setBitmap(bitmap)
            }
        } finally {
            bitmap.recycle()
        }
        "已设为桌面壁纸"
    }

    /** 只按需要的尺寸解码，绝不把原图整张读进堆 */
    private fun decodeBounded(bytes: ByteArray, maxSide: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("图片解码失败")

        var sample = 1
        val longSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (longSide / (sample * 2) >= maxSide) sample *= 2

        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw IOException("图片解码失败")
    }

    fun share(context: Context, url: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, "$title\n$url")
        }
        context.startActivity(Intent.createChooser(intent, "分享图片链接"))
    }

    fun openInBrowser(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(context, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
        }
    }
}
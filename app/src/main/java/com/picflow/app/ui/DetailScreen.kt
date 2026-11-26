package com.picflow.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import com.picflow.app.data.PicItem
import com.picflow.app.data.Sources
import com.picflow.app.util.Saver
import kotlinx.coroutines.launch

/** 预览页要展示的列表 + 起始位置 */
data class DetailTarget(val items: List<PicItem>, val index: Int)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(target: DetailTarget, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 图集展开：点「图集」按钮后把当前 pager 换成同图集的多张图
    var galleryItems by remember { mutableStateOf<List<PicItem>?>(null) }
    var galleryTitle by remember { mutableStateOf<String?>(null) }
    var loadingGallery by remember { mutableStateOf(false) }
    // 从图集卡片直接点进来时自动展开，不再要求用户再点一次「图集」
    var autoExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(target) {
        galleryItems = null
        galleryTitle = null
        loadingGallery = false
        autoExpanded = false
    }

    val currentItems = galleryItems ?: target.items
    val pager = rememberPagerState(initialPage = target.index.coerceIn(0, (target.items.size - 1).coerceAtLeast(0))) {
        currentItems.size
    }

    var zoomed by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var permissionUnlocked by remember { mutableStateOf(false) }

    val item = currentItems.getOrNull(pager.currentPage) ?: currentItems.firstOrNull() ?: return
    val toast = { msg: String -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }

    // 手动点「图集」展开时，返回先收起图集；自动展开的套图不拦截返回
    BackHandler(enabled = galleryItems != null && !autoExpanded) { galleryItems = null }

    // 图集卡片点进来：自动加载同图集的所有图片（堆糖专辑）
    LaunchedEffect(target, item.galleryId) {
        val gid = item.galleryId
        if (!gid.isNullOrBlank() && galleryItems == null) {
            galleryTitle = item.title
            loadingGallery = true
            try {
                val list = Sources.albumPhotos(gid)
                if (list.isNotEmpty()) {
                    autoExpanded = true
                    galleryItems = list
                    pager.scrollToPage(0)
                }
            } finally {
                loadingGallery = false
            }
        }
    }

    // 图源没给真实尺寸（壁纸/图集封面就是这种）时，进预览按需问一次，几百字节的 JSON，
    // 比把整张图下来量便宜。拿不到就干脆不显示，绝不显示占位值。
    var realSize by remember(item.fullUrl) { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(item.fullUrl) {
        if (!item.sizeKnown) realSize = Sources.imageInfo(item.fullUrl)
    }
    val dims = realSize ?: if (item.sizeKnown) item.width to item.height else null
    val sizeText = dims?.takeIf { it.first > 0 && it.second > 0 }
        ?.let { "${it.first}×${it.second} · " }.orEmpty()

    fun startDownload() {
        if (working) return
        working = true
        progress = -1f
        scope.launch {
            try {
                val backup = item.fallbackUrl
                val msg = try {
                    Saver.save(context, item.fullUrl, item.title) { downloaded, total ->
                        // 回调在 IO 线程；Compose 的 mutableState 支持跨线程写，快照会触发重组
                        progress = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else -1f
                    }
                } catch (primaryError: Exception) {
                    // 百度原图常指向已失效的外站；失败时自动退回 750px 档再试一次
                    if (isImageUrl(backup) && backup != item.fullUrl) {
                        progress = -1f
                        Saver.save(context, backup!!, item.title) { downloaded, total ->
                            progress = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else -1f
                        }
                    } else {
                        throw primaryError
                    }
                }
                toast(msg)
            } catch (e: Exception) {
                toast("保存失败：${e.message ?: "未知错误"}")
            } finally {
                working = false
                progress = -1f
            }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) permissionUnlocked = true else toast("没有存储权限，无法保存")
    }

    LaunchedEffect(permissionUnlocked) {
        if (permissionUnlocked) {
            permissionUnlocked = false
            startDownload()
        }
    }

    fun requestDownload() {
        val needPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        if (needPerm) {
            permLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            startDownload()
        }
    }

    fun openGallery() {
        val gid = item.galleryId ?: return
        if (loadingGallery) return
        loadingGallery = true
        scope.launch {
            try {
                val list = Sources.albumPhotos(gid)
                if (list.isEmpty()) {
                    toast(
                        if (gid.startsWith("hb:")) "花瓣画板内页接口已改为签名调用，请点「原图」去网页查看"
                        else "图集加载失败或已删除"
                    )
                } else {
                    galleryTitle = item.title
                    autoExpanded = false
                    galleryItems = list
                    pager.scrollToPage(0)
                }
            } catch (e: Exception) {
                toast("图集加载失败：${e.message ?: "未知错误"}")
            } finally {
                loadingGallery = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {

        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !zoomed
        ) { pageIndex ->
            val pageItem = currentItems[pageIndex]
            ZoomableImage(
                url = pageItem.fullUrl,
                thumbUrl = pageItem.thumbUrl,
                fallbackUrl = pageItem.fallbackUrl,
                referer = pageItem.referer,
                onZoomChanged = { zoomed = it }
            )
        }

        // 顶部信息条
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .align(Alignment.TopCenter)
                .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .background(Color(0x33000000), CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, "关闭", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    galleryTitle?.let { "图集 · $it" } ?: item.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = androidx.compose.ui.text.TextStyle(
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = Color(0xB3000000),
                            blurRadius = 7f
                        )
                    )
                )
                val size = sizeText
                Text(
                    "$size${item.from} · ${pager.currentPage + 1}/${currentItems.size}",
                    color = Color(0xCCFFFFFF),
                    fontSize = 10.5.sp,
                    style = androidx.compose.ui.text.TextStyle(
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = Color(0xB3000000),
                            blurRadius = 6f
                        )
                    )
                )
            }
        }

        // 底部操作条
        Row(
            Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xD9000000))
                    )
                )
                .navigationBarsPadding()
                .padding(top = 26.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionButton(
                icon = { Icon(Icons.Rounded.Download, null, tint = Color.White, modifier = Modifier.size(21.dp)) },
                label = when {
                    !working -> "下载"
                    progress >= 0f -> "${(progress * 100).toInt()}%"
                    else -> "保存中"
                },
                onClick = { requestDownload() }
            )
            ActionButton(
                icon = { Icon(Icons.Rounded.Wallpaper, null, tint = Color.White, modifier = Modifier.size(21.dp)) },
                label = "壁纸",
                onClick = {
                    scope.launch {
                        try {
                            toast(Saver.setWallpaper(context, item.fullUrl))
                        } catch (e: Exception) {
                            toast("设置失败：${e.message ?: "未知错误"}")
                        }
                    }
                }
            )
            // 只有图集入口才显示；普通图片不占位置
            if (item.isAlbum) {
                ActionButton(
                    icon = {
                        Icon(
                            Icons.Rounded.Collections,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    },
                    label = if (loadingGallery) "加载中" else "图集",
                    onClick = { openGallery() }
                )
            }
            ActionButton(
                icon = { Icon(Icons.Rounded.Share, null, tint = Color.White, modifier = Modifier.size(21.dp)) },
                label = "分享",
                onClick = { Saver.share(context, item.fullUrl, item.title) }
            )
            ActionButton(
                icon = { Icon(Icons.Rounded.OpenInBrowser, null, tint = Color.White, modifier = Modifier.size(21.dp)) },
                label = "原图",
                onClick = { Saver.openInBrowser(context, item.fallbackUrl ?: item.fullUrl) }
            )
        }
    }
}

/** 备用地址必须是图片直链；花瓣的 fallback 是画板网页，不能拿去「下载」 */
private fun isImageUrl(url: String?): Boolean {
    if (url.isNullOrBlank() || !url.startsWith("http")) return false
    val u = url.lowercase()
    return u.contains(".jpg") || u.contains(".jpeg") || u.contains(".png") ||
        u.contains(".webp") || u.contains(".gif") || u.contains(".bmp") ||
        u.contains("img") || u.contains("dtstatic") || u.contains("huabanimg")
}

@Composable
private fun ActionButton(
    icon: @Composable () -> Unit,
    label: String,
    onClick: () -> Unit
) {
    Column(
        Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon()
        Spacer(Modifier.height(5.dp))
        Text(label, color = Color(0xE6FFFFFF), fontSize = 10.5.sp)
    }
}

/** 支持双指缩放、双击放大、放大后拖拽；主图失败时自动退回备用地址 */
@Composable
private fun ZoomableImage(
    url: String,
    thumbUrl: String?,
    fallbackUrl: String?,
    referer: String?,
    onZoomChanged: (Boolean) -> Unit
) {
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    var useFallback by remember(url) { mutableStateOf(false) }
    val context = LocalContext.current

    fun applyScale(next: Float) {
        scale = next.coerceIn(1f, 5f)
        if (scale <= 1.02f) offset = Offset.Zero
        onZoomChanged(scale > 1.02f)
    }

    val model = if (useFallback && fallbackUrl != null) fallbackUrl else url

    // 显式限制解码尺寸：预览只需要屏幕这么大。
    // 不加这句也能靠 Compose 的约束降采样，但一旦哪层布局给出的是无限约束，
    // Coil 就会按原图解码（壁纸源里 5472×3072 的图 = 67MB 一张），一翻页就 OOM。
    val dm = context.resources.displayMetrics
    val capW = dm.widthPixels.coerceIn(1, 1440)
    val capH = dm.heightPixels.coerceIn(1, 2600)

    val request = remember(model, capW, capH, referer) {
        ImageRequest.Builder(context)
            .data(model)
            .size(capW, capH)
            .crossfade(true)
            .apply { referer?.let { addHeader("Referer", it) } }
            .listener(onError = { _, _ ->
                // 主图挂了就换原始地址再试一次，只重试一次
                if (!useFallback && fallbackUrl != null) useFallback = true
            })
            .build()
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
                .pointerInput(url) {
                    // 1x 状态下**不消费**单指拖动，否则 HorizontalPager 永远收不到事件、翻不了页。
                    // 只有双指（缩放）或已经放大后的单指拖动才拦截。
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var multiTouch = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed == 0) break
                            if (pressed > 1) multiTouch = true
                            if (!multiTouch && scale <= 1.02f) continue

                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                val next = (scale * zoomChange).coerceIn(1f, 5f)
                                scale = next
                                onZoomChanged(next > 1.02f)
                                offset = if (next <= 1.02f) Offset.Zero else offset + panChange
                            }
                            event.changes.forEach { if (it.pressed) it.consume() }
                        }
                    }
                }
                .pointerInput(url) {
                    detectTapGestures(
                        onDoubleTap = { if (scale > 1.02f) applyScale(1f) else applyScale(2.5f) }
                    )
                }
        ) {
            // 缩略图先顶上：列表里已经缓存过，进预览瞬间就有画面，
            // 原图在后台继续下，到货后直接覆盖，不用对着转圈等几秒。
            if (!thumbUrl.isNullOrBlank() && thumbUrl != url) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(thumbUrl)
                        .apply { referer?.let { addHeader("Referer", it) } }
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            SubcomposeAsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                loading = { /* 透出下面的缩略图 */ },
                error = {
                    if (thumbUrl.isNullOrBlank()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("图片加载失败", color = TextSub, fontSize = 13.sp)
                        }
                    }
                },
                success = { SubcomposeAsyncImageContent() }
            )
        }
    }
}
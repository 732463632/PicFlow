package com.picflow.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.picflow.app.data.PicItem

/** 瀑布流单卡 */
@Composable
fun PicCard(
    item: PicItem,
    /** 卡片允许的宽高比区间。壁纸是 16:9 横图，需要比搜索流更宽的范围 */
    ratioRange: ClosedFloatingPointRange<Float> = 0.62f..1.55f,
    onClick: () -> Unit
) {
    val ratio = item.ratio.coerceIn(ratioRange.start, ratioRange.endInclusive)
    // 缩略图挂了依次退回原图、备用地址，总比留一块灰色强
    var attempt by remember(item.thumbUrl) { mutableStateOf(0) }
    val displayUrl = when (attempt) {
        0 -> if (item.isGif) item.fullUrl else item.thumbUrl
        1 -> item.fullUrl
        else -> item.fallbackUrl ?: item.fullUrl
    }
    // 图片到位后就不再跑呼吸动画：否则几十张卡每帧都在重组，白白吃 CPU 和内存带宽
    var loaded by remember(item.thumbUrl) { mutableStateOf(false) }
    val pulse = rememberInfiniteTransition(label = "placeholder")
    val phAlpha by pulse.animateFloat(
        initialValue = 0.26f,
        targetValue = 0.44f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "alpha"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Surface1)
            .clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .background(Surface2.copy(alpha = if (loaded) 0.30f else phAlpha))
        )
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(displayUrl)
                .crossfade(160)
                .apply { item.referer?.let { addHeader("Referer", it) } }
                .listener(
                    onSuccess = { _, _ -> loaded = true },
                    onError = { req, err ->
                        android.util.Log.w("PicFlow", "load fail ${req.data} -> ${err.throwable}")
                        if (attempt < 2) attempt++
                    }
                )
                .build(),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(52.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xB3000000))
                    )
                )
        )
        Text(
            text = item.title,
            color = Color(0xFFEDEDF2),
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
        )
        // 图集/动图角标：列表里一眼能区分「点开是一张」还是「点开是一组/会动」
        if (item.isAlbum || item.isGif) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xB3000000))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (item.isAlbum) {
                        if (item.galleryCount > 0) "图集 ${item.galleryCount}" else "图集"
                    } else "GIF",
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/** 首屏骨架卡：让「正在加载」有形状，而不是空列表 + 一个转圈 */
@Composable
private fun SkeletonCard(ratio: Float) {
    val pulse = rememberInfiniteTransition(label = "skeleton")
    val alpha by pulse.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.46f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeletonAlpha"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .aspectRatio(ratio)
            .background(Surface3.copy(alpha = alpha))
    )
}

/** 通用瀑布流：发现页 / 搜索页 / 壁纸页共用 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PicWaterfall(
    items: List<PicItem>,
    loading: Boolean,
    endReached: Boolean,
    error: String?,
    moreError: String?,
    onOpen: (Int) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onRetryMore: () -> Unit,
    modifier: Modifier = Modifier,
    /** 壁纸是横图，单列大卡看着舒服；搜索/推荐保持双列 */
    columns: Int = 2,
    ratioRange: ClosedFloatingPointRange<Float> = 0.62f..1.55f,
    header: (@Composable () -> Unit)? = null
) {
    val state = rememberLazyStaggeredGridState()

    // 接近底部就预加载下一页。
    // 之前是把 LaunchedEffect 塞在每个 item 里，加载失败一次后 key 不变、再也不会重试，
    // 于是列表就卡在当页（用户看到的就是「只有 20 张」）。这里改成监听真实滚动位置。
    val curLoading by rememberUpdatedState(loading)
    val curEnd by rememberUpdatedState(endReached)
    val curMoreErr by rememberUpdatedState(moreError)
    LaunchedEffect(state, items.size) {
        if (items.isEmpty()) return@LaunchedEffect
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                if (!curEnd && !curLoading && curMoreErr == null && last >= items.size - 4) {
                    onLoadMore()
                }
            }
    }

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(columns),
        state = state,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalItemSpacing = 10.dp
    ) {
        if (header != null) {
            item(span = StaggeredGridItemSpan.FullLine) { header() }
        }

        // 首屏还没有数据时先铺骨架：用户能看到「列表在建」，而不是空白等一个转圈。
        // 骨架高度交替，视觉上和真实瀑布流一致，图片到位后直接替换，不会跳版。
        if (items.isEmpty() && loading) {
            items(count = 6) { index ->
                SkeletonCard(ratio = if (columns == 1) 16f / 9f else if (index % 4 == 1) 0.72f else 1.3f)
            }
        }

        itemsIndexed(items, key = { _, item -> item.id + "|" + item.fullUrl }) { index, item ->
            PicCard(item, ratioRange) { onOpen(index) }
        }

        item(span = StaggeredGridItemSpan.FullLine) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    // 骨架已经在上面撑着了，这里不再重复转圈
                    loading && items.isNotEmpty() -> CircularProgressIndicator(
                        color = Accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp)
                    )

                    loading -> Unit

                    moreError != null && items.isNotEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(moreError, color = TextSub, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        TextButton(onClick = onRetryMore) {
                            Icon(Icons.Rounded.Refresh, null, tint = Accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("点击重试", color = Accent, fontSize = 13.sp)
                        }
                    }

                    error != null && items.isEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error, color = Color(0xFFFF8A8A), fontSize = 13.sp)
                        Spacer(Modifier.height(4.dp))
                        TextButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, null, tint = Accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重试", color = Accent, fontSize = 13.sp)
                        }
                    }

                    // 只有「真的搜过且确实没结果」才提示，初始态保持干净
                    items.isEmpty() && endReached -> Text("没有找到相关图片", color = TextSub, fontSize = 13.sp)
                    endReached -> Text("— 没有更多了 —", color = TextSub, fontSize = 12.sp)
                }
            }
        }
    }
}

/** 今日精选（必应每日壁纸） */
@Composable
fun BingStrip(items: List<PicItem>, onOpen: (Int) -> Unit) {
    if (items.isEmpty()) return
    Column(Modifier.padding(top = 6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("今日精选", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Text("必应每日 · 4K 原图", color = TextSub, fontSize = 11.sp)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items) { item ->
                Box(
                    Modifier
                        .width(232.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Surface2)
                        .clickable { onOpen(items.indexOf(item)) }
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(item.thumbUrl)
                            .crossfade(true)
                            .apply { item.referer?.let { addHeader("Referer", it) } }
                            .build(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(48.dp)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xC7000000))))
                    )
                    Text(
                        item.title,
                        color = Color.White,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    )
                }
            }
        }
    }
}

/** 分类胶囊 */
@Composable
fun CategoryRow(categories: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(categories) { cat ->
            val active = cat == selected
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (active) Accent else Surface2)
                    .clickable { onSelect(cat) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    cat,
                    color = if (active) Color(0xFF1A0E06) else TextSub,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

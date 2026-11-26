package com.picflow.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.picflow.app.data.PicItem
import kotlinx.coroutines.launch

/**
 * 首页：对齐参考图 / 原 App 的「多板块 + 2 列网格」结构。
 *
 * 顶部：品牌 + 刷新 + 搜索框 + 「首页 / 猜你喜欢 / 最新 / 精选」四个 Tab；
 * 每个板块：「标题 + 副标题 + 换一换」+ 2×2 图片网格 + 「查看更多」；
 * 右下角滚动后出现「返回顶部」悬浮按钮。
 *
 * 板块进入可见区域才自动加载（首屏预热前 3 块），互不阻塞。
 */
@Composable
fun HomeScreen(
    vm: HomeViewModel,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenChannel: (HomeViewModel.SectionSpec) -> Unit,
    onOpen: (List<PicItem>, Int) -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val sections = vm.sections

    LaunchedEffect(vm.mode) {
        sections.take(3).forEach { vm.ensure(it) }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 92.dp)
        ) {
            item { HomeHeader(dark = dark, onToggleTheme = onToggleTheme, onOpenSearch = onOpenSearch, onRefresh = { vm.refreshAll() }) }
            item { ModeTabs(current = vm.mode, onSelect = { vm.selectMode(it) }) }

            items(
                sections.size,
                key = { idx -> vm.keyFor(sections[idx]) }
            ) { idx ->
                val spec = sections[idx]
                SectionGrid(
                    spec = spec,
                    state = vm.stateOf(spec),
                    onEnsure = { vm.ensure(spec) },
                    onShuffle = { vm.shuffle(spec) },
                    onMore = {
                        if (spec.channel == "bing") onOpenSearch() else onOpenChannel(spec)
                    },
                    onRetry = { vm.retry(spec) },
                    onOpen = onOpen
                )
            }

            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Surface1)
                        .clickable(onClick = onOpenSearch)
                        .padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, tint = Accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "搜索更多图片 / 壁纸 / 插画",
                            color = Accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = listState.firstVisibleItemIndex > 2,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 108.dp)
        ) {
            FloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                containerColor = Accent,
                contentColor = Color(0xFF1A0E06),
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, "返回顶部", modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun HomeHeader(
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onOpenSearch: () -> Unit,
    onRefresh: () -> Unit
) {
    Column(Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("拾图", color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    "多板块浏览 · 原图下载 · 无需登录",
                    color = TextSub,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Surface2)
                    .clickable(onClick = onToggleTheme),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    if (dark) "切换到亮色" else "切换到暗色",
                    tint = TextSub,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Surface2)
                    .clickable(onClick = onRefresh),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Refresh, "刷新", tint = TextSub, modifier = Modifier.size(17.dp))
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(Surface2)
                .clickable(onClick = onOpenSearch)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, tint = TextSub, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            Text("搜索图片、壁纸、插画", color = TextSub, fontSize = 13.sp)
        }
    }
}

/** 顶部四个 Tab，对齐参考图的「首页 / 猜你喜欢 / 最新 / 精选」 */
@Composable
private fun ModeTabs(current: HomeViewModel.Mode, onSelect: (HomeViewModel.Mode) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HomeViewModel.Mode.values().forEach { mode ->
            val active = mode == current
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(mode) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        mode.label,
                        color = if (active) Accent else TextSub,
                        fontSize = if (active) 15.sp else 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .width(if (active) 18.dp else 0.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (active) Accent else Color.Transparent)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionGrid(
    spec: HomeViewModel.SectionSpec,
    state: HomeViewModel.SectionState?,
    onEnsure: () -> Unit,
    onShuffle: () -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (List<PicItem>, Int) -> Unit
) {
    LaunchedEffect(spec.id) { onEnsure() }

    Column(Modifier.padding(top = 18.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Accent)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(spec.label, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(spec.subtitle, color = TextSub, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(Surface1)
                    .clickable(onClick = onShuffle)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Refresh, null, tint = TextSub, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text("换一换", color = TextSub, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(9.dp))

        when {
            state == null || (state.loading && state.items.isEmpty()) -> {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    repeat(2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            repeat(2) {
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(spec.cardHeight.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Surface2.copy(alpha = 0.4f))
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            state.error != null && state.items.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Surface1)
                        .clickable(onClick = onRetry)
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${state.error} · 点击重试", color = TextSub, fontSize = 12.sp)
                }
            }

            state.items.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("这个板块暂时没有内容", color = TextSub, fontSize = 12.sp)
                }
            }

            else -> {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    state.items.chunked(2).take(2).forEachIndexed { rowIdx, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEachIndexed { colIdx, item ->
                                GridPicCard(
                                    item = item,
                                    height = spec.cardHeight.dp,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onOpen(state.items, rowIdx * 2 + colIdx)
                                    }
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onMore)
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("查看更多 ›", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun GridPicCard(
    item: PicItem,
    height: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var attempt by remember(item.thumbUrl) { mutableStateOf(0) }
    val displayUrl = when (attempt) {
        0 -> if (item.isGif) item.fullUrl else item.thumbUrl
        1 -> item.fullUrl
        else -> item.fallbackUrl ?: item.fullUrl
    }
    var loaded by remember(item.thumbUrl) { mutableStateOf(false) }

    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(Surface1)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(displayUrl)
                .crossfade(150)
                .apply { item.referer?.let { addHeader("Referer", it) } }
                .listener(
                    onSuccess = { _, _ -> loaded = true },
                    onError = { _, _ -> if (attempt < 2) attempt++ }
                )
                .build(),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(40.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000))))
        )
        Text(
            item.title,
            color = Color(0xFFEDEDF2),
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
        )
        if (item.isAlbum || item.isGif) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xB3000000))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    if (item.isAlbum) {
                        if (item.galleryCount > 0) "图集 ${item.galleryCount}" else "图集"
                    } else "GIF",
                    color = Color.White,
                    fontSize = 9.sp
                )
            }
        }
        if (!loaded) {
            Box(Modifier.fillMaxSize().background(Surface2.copy(alpha = 0.30f)))
        }
    }
}
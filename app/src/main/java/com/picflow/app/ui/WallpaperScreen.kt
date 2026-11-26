package com.picflow.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.picflow.app.data.PicItem
import com.picflow.app.data.Sources
import com.picflow.app.util.Saver

/**
 * 壁纸模块。原 App 的壁纸频道分「手机 / 电脑 / 超清」，数据来自私有聚合接口；
 * 这里用公开图源 + 尺寸过滤复刻同样的入口：
 *
 *  - 手机壁纸：360 竖图（ratio < 0.82）
 *  - 电脑壁纸：360 横图（ratio > 1.2）
 *  - 光影壁纸：doiduoyi 壁纸源（1.0 保留的独立模块，接口公开、无鉴权）
 *
 * 三者共用 FeedViewModel + PicWaterfall，区别只在于频道、列数和比例区间。
 */
@Composable
fun WallpaperScreen(
    vm: FeedViewModel,
    onOpen: (List<PicItem>, Int) -> Unit
) {
    val context = LocalContext.current
    var modeId by rememberSaveable { mutableStateOf(MODES.first().id) }
    val mode = MODES.firstOrNull { it.id == modeId } ?: MODES.first()

    LaunchedEffect(Unit) {
        vm.switchMode(mode.channel, mode.source, mode.query)
    }

    fun pick(next: WallpaperMode) {
        if (next.id == mode.id) return
        modeId = next.id
        vm.switchMode(next.channel, next.source, next.query)
    }

    PicWaterfall(
        items = vm.items,
        loading = vm.loading,
        endReached = vm.endReached,
        error = vm.error,
        moreError = vm.moreError,
        onOpen = { index -> onOpen(vm.items, index) },
        onLoadMore = { vm.loadMore() },
        onRetry = { vm.retry() },
        onRetryMore = { vm.retryMore() },
        columns = if (mode.id == "phone") 2 else 1,
        ratioRange = if (mode.id == "phone") 0.5f..0.78f else 1.1f..2.2f
    ) {
        WallpaperHeader(
            mode = mode,
            modes = MODES,
            loaded = vm.items.size,
            total = if (mode.source == Sources.SOURCE_WALLPAPER) Sources.wallpaperTotal else 0,
            loading = vm.loading,
            onPick = { pick(it) },
            onRefresh = { vm.retry() },
            onOpenSite = {
                Saver.openInBrowser(
                    context,
                    if (mode.source == Sources.SOURCE_WALLPAPER) SITE_URL_DOIDUOYI else SITE_URL_360
                )
            }
        )
    }
}

private const val SITE_URL_DOIDUOYI = "https://www.doiduoyi.com/?app=WALLPAPER"
private const val SITE_URL_360 = "https://image.so.com/"

private data class WallpaperMode(
    val id: String,
    val label: String,
    val channel: String,
    val source: String,
    val query: String
)

private val MODES = listOf(
    WallpaperMode("phone", "手机壁纸", Sources.CH_PHONE, Sources.SOURCE_360, "手机壁纸"),
    WallpaperMode("pc", "电脑壁纸", Sources.CH_PC, Sources.SOURCE_360, "电脑壁纸"),
    WallpaperMode("ddy", "光影壁纸", Sources.CH_ALL, Sources.SOURCE_WALLPAPER, "doiduoyi-wallpaper")
)

@Composable
private fun WallpaperHeader(
    mode: WallpaperMode,
    modes: List<WallpaperMode>,
    loaded: Int,
    total: Int,
    loading: Boolean,
    onPick: (WallpaperMode) -> Unit,
    onRefresh: () -> Unit,
    onOpenSite: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(bottom = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(Accent, AccentWarm))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Wallpaper,
                    null,
                    tint = Color(0xFF1A0E06),
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    mode.label,
                    color = TextMain,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                val countText = when {
                    total > 0 -> "共 $total 张 · 已加载 $loaded 张"
                    loaded > 0 -> "已加载 $loaded 张 · 滑到底继续"
                    else -> "公开接口 · 无需登录"
                }
                Text(countText, color = TextSub, fontSize = 11.sp)
            }
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Surface2)
                    .clickable(enabled = !loading, onClick = onRefresh),
                contentAlignment = Alignment.Center
            ) {
                if (loading) {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = Accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp)
                    )
                } else {
                    Icon(
                        Icons.Rounded.Refresh,
                        "刷新",
                        tint = TextSub,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            modes.forEach { m ->
                val active = m.id == mode.id
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(if (active) Accent.copy(alpha = 0.16f) else Surface1)
                        .clickable { onPick(m) }
                        .padding(horizontal = 13.dp, vertical = 6.dp)
                ) {
                    Text(
                        m.label,
                        color = if (active) Accent else TextSub,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 源站信息条：说清楚图从哪来，也给一个「去原站看看」的出口
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Surface1)
                .clickable(onClick = onOpenSite)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                if (mode.source == Sources.SOURCE_WALLPAPER) {
                    "原图直链 · 无需登录 · 点按查看源站"
                } else {
                    "公开图片接口 · 按尺寸筛选 · 点按查看源站"
                },
                color = TextSub,
                fontSize = 11.5.sp,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Rounded.OpenInNew,
                null,
                tint = Accent,
                modifier = Modifier.size(14.dp)
            )
        }

        Spacer(Modifier.height(4.dp))
    }
}
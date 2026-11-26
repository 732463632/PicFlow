package com.picflow.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.picflow.app.data.PicItem

/** 从首页「查看更多」进入的频道页 */
data class ChannelTarget(val spec: HomeViewModel.SectionSpec)

/**
 * 频道图片页：不再复用搜索页，也不显示搜索框/图源/频道筛选。
 *
 * 首页每个板块的「查看更多」都会用**该板块自己的 channel + source + query** 新开这一页，
 * 每次进入都 `switchMode()` 强制刷新，所以不会出现「点了头像的查看更多，再点表情还是头像」
 * 这种沿用上一次搜索词的问题。
 */
@Composable
fun ChannelScreen(
    vm: FeedViewModel,
    target: ChannelTarget,
    onClose: () -> Unit,
    onOpen: (List<PicItem>, Int) -> Unit
) {
    LaunchedEffect(target.spec.id, target.spec.channel, target.spec.query, target.spec.source) {
        vm.switchMode(target.spec.channel, target.spec.source, target.spec.query)
    }

    Column(Modifier.fillMaxSize().background(Ink)) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Surface2)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.ArrowBack, "返回", tint = TextMain, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    target.spec.label,
                    color = TextMain,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (vm.items.isNotEmpty()) {
                        "${target.spec.subtitle} · 已加载 ${vm.items.size} 张"
                    } else {
                        target.spec.subtitle
                    },
                    color = TextSub,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Surface2)
                    .clickable(enabled = !vm.loading, onClick = { vm.retry() }),
                contentAlignment = Alignment.Center
            ) {
                if (vm.loading) {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = Accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp)
                    )
                } else {
                    Icon(Icons.Rounded.Refresh, "刷新", tint = TextSub, modifier = Modifier.size(17.dp))
                }
            }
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
            columns = 2,
            ratioRange = 0.55f..1.7f,
            modifier = Modifier.weight(1f)
        )
    }
}
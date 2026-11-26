package com.picflow.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.picflow.app.data.PicItem
import com.picflow.app.data.Sources

@Composable
fun DiscoverScreen(
    vm: FeedViewModel,
    onOpenSearch: () -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpen: (List<PicItem>, Int) -> Unit
) {
    var selected by rememberSaveable { mutableStateOf("精选") }
    var bing by remember { mutableStateOf<List<PicItem>>(emptyList()) }

    LaunchedEffect(Unit) {
        vm.bootstrap("精选")
        runCatching { Sources.bingDaily() }.onSuccess { bing = it }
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
        onRetryMore = { vm.retryMore() }
    ) {
        Column(Modifier.statusBarsPadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.padding(start = 2.dp)) {
                    Text("拾图", color = TextMain, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "原图下载 · 无需登录",
                        color = TextSub,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Row(
                    Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(Surface2)
                        .clickable(onClick = onOpenSearch)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, null, tint = TextSub, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("搜索图片、壁纸、插画", color = TextSub, fontSize = 12.5.sp)
                }
            }

            Spacer(Modifier.height(10.dp))
            BingStrip(bing) { index -> onOpen(bing, index) }
            ChannelStrip(onPick = onOpenChannel)
            CategoryRow(Sources.CATEGORIES, selected) {
                selected = it
                vm.refresh(it)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            ) {
                Text("「$selected」推荐", color = TextSub, fontSize = 12.sp)
            }
        }
    }
}

/**
 * 发现页的频道快捷入口：把原 App 的「手机壁纸 / 电脑壁纸 / 头像 / 表情 / 动图 / 免抠 / 图集」
 * 直接放到首页，点一下跳到搜索页并切好频道。
 */
@Composable
private fun ChannelStrip(onPick: (String) -> Unit) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 4.dp,
            end = 4.dp,
            top = 6.dp,
            bottom = 2.dp
        ),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
    ) {
        items(Sources.CHANNELS.filter { it.id != Sources.CH_ALL }) { ch ->
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(Surface2)
                    .clickable { onPick(ch.id) }
                    .padding(horizontal = 13.dp, vertical = 6.dp)
            ) {
                Text(ch.label, color = TextSub, fontSize = 12.sp)
            }
        }
    }
}

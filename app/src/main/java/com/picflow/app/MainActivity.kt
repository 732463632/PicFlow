package com.picflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.picflow.app.data.PicItem
import com.picflow.app.ui.Accent
import com.picflow.app.ui.DetailScreen
import com.picflow.app.ui.DetailTarget
import com.picflow.app.ui.AlbumScreen
import com.picflow.app.ui.AlbumViewModel
import com.picflow.app.ui.ChannelScreen
import com.picflow.app.ui.ChannelTarget
import com.picflow.app.ui.FeedViewModel
import com.picflow.app.ui.HomeScreen
import com.picflow.app.ui.HomeViewModel
import com.picflow.app.ui.Ink
import com.picflow.app.ui.PicFlowTheme
import com.picflow.app.ui.SearchScreen
import com.picflow.app.ui.Surface1
import com.picflow.app.ui.TextSub

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        setContent {
            var dark by remember { mutableStateOf(prefs.getBoolean(KEY_DARK, true)) }
            PicFlowTheme(darkTheme = dark) {
                App(
                    dark = dark,
                    onToggleTheme = {
                        dark = !dark
                        prefs.edit().putBoolean(KEY_DARK, dark).apply()
                    }
                )
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "picflow_prefs"
        const val KEY_DARK = "dark_theme"
    }
}

@Composable
private fun App(dark: Boolean, onToggleTheme: () -> Unit) {
    val searchVm: FeedViewModel = viewModel(key = "search")
    val homeVm: HomeViewModel = viewModel()
    val channelVm: FeedViewModel = viewModel(key = "channel")
    val albumVm: AlbumViewModel = viewModel(key = "album")

    var tab by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<DetailTarget?>(null) }
    var channelTarget by remember { mutableStateOf<ChannelTarget?>(null) }
    var albumTarget by remember { mutableStateOf<PicItem?>(null) }

    // 点图集卡片 -> 新开套图浏览页；普通图片 -> 全屏预览
    val open: (List<PicItem>, Int) -> Unit = { list, index ->
        val picked = list.getOrNull(index)
        if (picked != null && picked.galleryId?.startsWith("dt:") == true) {
            albumVm.open(picked)
            albumTarget = picked
        } else if (list.isNotEmpty()) {
            detail = DetailTarget(list, index)
        }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> HomeScreen(
                        vm = homeVm,
                        dark = dark,
                        onToggleTheme = onToggleTheme,
                        onOpenSearch = { tab = 1 },
                        onOpenChannel = { spec -> channelTarget = ChannelTarget(spec) },
                        onOpen = open
                    )

                    else -> SearchScreen(vm = searchVm, onOpen = open)
                }
            }
            BottomBar(tab) { tab = it }
        }

AnimatedVisibility(
            visible = channelTarget != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val target = channelTarget
            if (target != null) {
                ChannelScreen(
                    vm = channelVm,
                    target = target,
                    onClose = { channelTarget = null },
                    onOpen = open
                )
            }
        }

        AnimatedVisibility(
            visible = albumTarget != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            if (albumTarget != null) {
                AlbumScreen(
                    vm = albumVm,
                    onClose = { albumTarget = null },
                    onOpen = open
                )
            }
        }

        AnimatedVisibility(
            visible = detail != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val target = detail
            if (target != null) {
                DetailScreen(target = target, onClose = { detail = null })
            }
        }
    }

    BackHandler(enabled = detail != null || albumTarget != null || channelTarget != null) {
        // 返回层级：预览 -> 套图页 -> 频道页 -> 首页
        when {
            detail != null -> detail = null
            albumTarget != null -> albumTarget = null
            channelTarget != null -> channelTarget = null
        }
    }
}

@Composable
private fun BottomBar(current: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Surface1)
            .navigationBarsPadding()
            .height(58.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TabItem("发现", Icons.Rounded.Explore, current == 0, Modifier.weight(1f)) { onSelect(0) }
        TabItem("搜索", Icons.Rounded.Search, current == 1, Modifier.weight(1f)) { onSelect(1) }
    }
}

@Composable
private fun TabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        Icon(
            icon,
            label,
            tint = if (selected) Accent else TextSub,
            modifier = Modifier.size(22.dp)
        )
        Text(
            label,
            color = if (selected) Accent else TextSub,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Suppress("unused")
private val placeholder = Color.Transparent


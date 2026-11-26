package com.picflow.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.picflow.app.data.PicItem
import com.picflow.app.data.Sources
import kotlinx.coroutines.delay

import kotlinx.coroutines.launch

private fun findActivity(c: android.content.Context): android.app.Activity? {
    var ctx: android.content.Context = c
    while (ctx is android.content.ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private val HOT_TAGS = listOf(
    "风景壁纸", "猫", "赛博朋克", "二次元", "极简背景", "星空", "渐变", "汽车", "美食", "花", "4K高清", "ins风"
)

@Composable
fun SearchScreen(
    vm: FeedViewModel,
    onOpen: (List<PicItem>, Int) -> Unit
) {
    var text by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var fieldEnabled by remember { mutableStateOf(true) }

    fun hideIme() {
        keyboard?.hide()
        runCatching {
            val imm = view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        }
        // 最可靠的一层：直接让 WindowInsetsController 收起 IME 窗口。
        // 只调 IME 的 hide 时，Compose 的输入会话会在同一帧把键盘再拉起来。
        runCatching {
            val activity = findActivity(view.context) ?: return@runCatching
            WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                .hide(WindowInsetsCompat.Type.ime())
        }
    }

    // 搜索页默认用「全部」聚合；已切换过就保留用户选择
    LaunchedEffect(Unit) { vm.presetSource(Sources.DEFAULT_SEARCH_SOURCE) }

    // 发现页/频道入口改过关键词后，把输入框同步过来；并确保提交后 IME 真的收起
    LaunchedEffect(vm.query) {
        if (vm.query.isNotBlank() && vm.query != text) text = vm.query
        if (vm.query.isNotBlank()) {
            // IME 的 onSearch 回调里立刻 hide 会被输入法重新弹出，等一帧再收
            delay(150)
            focus.clearFocus(true)
            hideIme()
        }
    }

    fun submit(q: String) {
        val query = q.trim()
        if (query.isEmpty()) return
        text = query
        // 直接把输入框禁用几十毫秒：IME 会随焦点一起收起，之后恢复可输入状态。
        // 只 clearFocus 不够 —— Compose 的输入会话会在同一帧把键盘重新拉起来。
        fieldEnabled = false
        focus.clearFocus(true)
        hideIme()
        scope.launch {
            delay(120)
            fieldEnabled = true
        }
        vm.refresh(query)
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchField(
                    text = text,
                    onTextChange = { text = it },
                    onSubmit = { submit(text) },
                    enabled = fieldEnabled,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Accent)
                        .clickable { submit(text) }
                        .padding(horizontal = 16.dp, vertical = 11.dp)
                ) {
                    Text("搜索", color = Color(0xFF1A0E06), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // 图源：横向滚动，8 个源在小屏也不会挤成一团
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Text("图源", color = TextSub, fontSize = 11.sp)
                }
                items(Sources.SEARCH_SOURCES) { opt ->
                    val active = opt.id == vm.source
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(if (active) Surface3 else Surface1)
                            .clickable { vm.selectSource(opt.id) }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (active) {
                                Box(
                                    Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(Accent)
                                )
                                Spacer(Modifier.width(5.dp))
                            }
                            Text(
                                opt.label,
                                color = if (active) TextMain else TextSub,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(7.dp))

            // 频道/模块：复刻原 App 的手机壁纸 / 电脑壁纸 / 头像 / 表情 / 动图 / 免抠 / 图集
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Text("频道", color = TextSub, fontSize = 11.sp)
                }
                items(Sources.CHANNELS) { ch ->
                    val active = ch.id == vm.channel
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(if (active) Accent.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { vm.selectChannel(ch.id) }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            ch.label,
                            color = if (active) Accent else TextSub,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        // 瀑布流**始终挂载**。之前这里有个 if：items 为空且不在加载中就把整个列表换成热搜标签，
        // 于是任何一次失败/取消都会让列表直接消失 —— 用户看到的是「图片出不来」而不是「加载失败」。
        // 现在空态、错误态、加载态全部由列表内部的骨架和 footer 表达。
        val hints: (@Composable () -> Unit)? = when {
            // 首屏加载中：给一句明确的文案，不然一直看骨架会以为卡死了
            vm.items.isEmpty() && vm.loading -> {
                {
                    LoadingHint(
                        text = if (vm.query.isBlank()) "正在加载…" else "正在搜索「${vm.query}」…",
                        slow = vm.slow,
                        onSwitchSource = { vm.selectSource(Sources.SOURCE_360) }
                    )
                }
            }

            vm.items.isEmpty() && vm.error == null -> {
                { SearchHints(onPick = { submit(it) }) }
            }

            else -> null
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
            modifier = Modifier.weight(1f),
            header = hints
        )
    }
}

/**
 * 手写的搜索框。
 *
 * 之前用 M3 的 TextField + `height(46.dp)`：M3 的内容区最小高度是 56dp、上下内边距各 16dp，
 * 强压到 46dp 之后文字既显得比框还高、上下又被裁掉。这里改用 BasicTextField，
 * 高度、字号、内边距全部自己定，文字恒定垂直居中。
 */
@Composable
private fun SearchField(
    text: String,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val textStyle = TextStyle(
        color = TextMain,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 18.sp,
        textAlign = TextAlign.Start
    )
    BasicTextField(
        value = text,
        onValueChange = onTextChange,
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(Surface2),
        singleLine = true,
        enabled = enabled,
        textStyle = textStyle,
        cursorBrush = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        decorationBox = { innerTextField ->
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = TextSub, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (text.isEmpty()) {
                        Text(
                            "搜索图片、壁纸、插画",
                            color = TextSub,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
                if (text.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { onTextChange("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, null, tint = TextSub, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    )
}

/** 初始态的热搜标签（此时还没有任何搜索） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchHints(onPick: (String) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("大家都在搜", color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HOT_TAGS.forEach { tag ->
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Surface2)
                        .clickable { onPick(tag) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(tag, color = TextSub, fontSize = 12.5.sp)
                }
            }
        }
    }
}

/** 首屏加载中的提示条；等太久就给一个换源的出口 */
@Composable
private fun LoadingHint(
    text: String,
    slow: Boolean = false,
    onSwitchSource: (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            color = Accent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            if (slow) "Yandex 响应较慢（跨境线路，通常 10~30 秒）" else text,
            color = TextSub,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f)
        )
        if (slow && onSwitchSource != null) {
            TextButton(onClick = onSwitchSource) {
                Text("切到 360", color = Accent, fontSize = 12.sp)
            }
        }
    }
}

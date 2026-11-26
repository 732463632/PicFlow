package com.picflow.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.picflow.app.data.PicItem
import com.picflow.app.data.Sources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * 首页多板块的数据源。
 *
 * 布局对齐原 App 首页：顶部「首页 / 猜你喜欢 / 最新 / 精选」四个 Tab，
 * 下面每个板块是「标题 + 副标题 + 换一换」+ 2 列网格 + 「查看更多」。
 * 每个板块独立加载、独立失败重试，互不拖累。
 */
class HomeViewModel : ViewModel() {

    enum class Mode(val label: String) {
        HOME("首页"),
        LIKE("猜你喜欢"),
        NEW("最新"),
        PICK("精选")
    }

    data class SectionSpec(
        val id: String,
        val label: String,
        val subtitle: String,
        val channel: String,
        val source: String,
        val query: String,
        /** 2 列网格里单张卡片的高度（宽度由屏幕均分） */
        val cardHeight: Int
    )

    data class SectionState(
        val items: List<PicItem> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
        val loaded: Boolean = false,
        val page: Int = 0
    )

    var mode by mutableStateOf(Mode.HOME)
        private set

    private val baseSections = listOf(
        SectionSpec("bing", "今日精选", "必应每日 · 4K 原图", "bing", "bing", "bing", 110),
        SectionSpec("hot", "热门推荐", "高清热门，换一批试试", Sources.CH_ALL, Sources.SOURCE_DUITANG, "高清壁纸", 150),
        SectionSpec("phone", "手机壁纸", "高清壁纸新鲜出炉~快来尝鲜", Sources.CH_PHONE, Sources.SOURCE_DUITANG, "手机壁纸", 230),
        SectionSpec("pc", "电脑壁纸", "桌面大图，横屏更爽", Sources.CH_PC, Sources.SOURCE_DUITANG, "电脑壁纸", 115),
        SectionSpec("avatar", "精选头像", "再也不会没有头像慌了~", Sources.CH_AVATAR, Sources.SOURCE_DUITANG, "头像", 150),
        SectionSpec("meme", "斗图表情包", "斗图再也不怕输了~", Sources.CH_MEME, Sources.SOURCE_DUITANG, "表情包", 150),
        SectionSpec("gif", "动图", "会动的才有趣", Sources.CH_GIF, Sources.SOURCE_DUITANG, "动图", 150),
        SectionSpec("transparent", "免抠素材", "透明背景，随你搭配", Sources.CH_TRANSPARENT, Sources.SOURCE_DUITANG, "透明背景", 150),
        SectionSpec("album", "精选图集", "成套收藏，一次看够", Sources.CH_ALBUM, "duitangAlbum", "热门", 190),
        SectionSpec("huaban", "堆糖插画", "堆糖里的插画好图", Sources.CH_ALL, Sources.SOURCE_DUITANG, "插画", 190),
        SectionSpec("duitang", "堆糖精选", "堆糖里的小美好", Sources.CH_DUITANG, Sources.SOURCE_DUITANG, "壁纸", 190)
    )

    /** 当前 Tab 下的板块（Tab 会调整 360 类板块的检索词/源） */
    val sections: List<SectionSpec>
        get() = baseSections.map { tune(it) }

    val states = mutableStateMapOf<String, SectionState>()

    private val jobs = mutableMapOf<String, Job>()

    private fun tune(base: SectionSpec): SectionSpec {
        if (base.id == "bing" || base.channel == Sources.CH_ALBUM ||
            base.channel == Sources.CH_HUABAN || base.channel == Sources.CH_DUITANG
        ) {
            return base
        }
        return when (mode) {
            Mode.HOME -> base
            Mode.LIKE -> if (base.source == Sources.SOURCE_360) {
                base.copy(source = Sources.SOURCE_ALL)
            } else base
            Mode.NEW -> base.copy(query = "最新${base.query}")
            Mode.PICK -> base.copy(query = "${base.query}精选")
        }
    }

    fun keyFor(spec: SectionSpec): String = "${mode.name}|${spec.id}"

    fun stateOf(spec: SectionSpec): SectionState? = states[keyFor(spec)]

    fun selectMode(next: Mode) {
        if (next == mode) return
        mode = next
        refreshAll()
    }

    /** 板块进入可见区域时调用；已加载或正在加载则跳过 */
    fun ensure(spec: SectionSpec) {
        val cur = stateOf(spec)
        if (cur != null && (cur.loading || cur.loaded)) return
        load(spec, 0)
    }

    fun retry(spec: SectionSpec) {
        jobs.remove(keyFor(spec))?.cancel()
        states[keyFor(spec)] = SectionState()
        load(spec, 0)
    }

    /** 「换一换」：下一页（各源都支持 page） */
    fun shuffle(spec: SectionSpec) {
        val cur = stateOf(spec)
        jobs.remove(keyFor(spec))?.cancel()
        load(spec, (cur?.page ?: 0) + 1)
    }

    /** 下拉刷新 / 切 Tab：所有板块清空重来 */
    fun refreshAll() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        states.clear()
        sections.forEach { load(it, 0) }
    }

    private fun load(spec: SectionSpec, page: Int) {
        val key = keyFor(spec)
        states[key] = SectionState(loading = true, page = page)
        jobs[key] = viewModelScope.launch {
            try {
                val list = if (spec.id == "bing") {
                    Sources.bingDaily().take(24)
                } else {
                    Sources.feed(spec.channel, spec.source, spec.query, page).take(24)
                }
                states[key] = SectionState(items = list, loading = false, loaded = true, page = page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                states[key] = SectionState(loading = false, error = friendly(e), loaded = true, page = page)
            }
        }
    }

    private fun friendly(e: Throwable): String = when (e) {
        is SocketTimeoutException -> "网络超时"
        is UnknownHostException -> "网络不可用"
        is IOException -> e.message?.takeIf { it.isNotBlank() } ?: "加载失败"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "加载失败"
    }
}
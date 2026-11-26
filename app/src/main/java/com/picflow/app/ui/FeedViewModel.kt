package com.picflow.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.picflow.app.data.PicItem
import com.picflow.app.data.Sources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * 一个可复用的「分页列表」状态机。发现页和搜索页各持有一个实例。
 */
class FeedViewModel : ViewModel() {

    var query by mutableStateOf("")
        private set
    var items by mutableStateOf<List<PicItem>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var endReached by mutableStateOf(false)
        private set
    /** 首屏加载失败（列表为空时展示） */
    var error by mutableStateOf<String?>(null)
        private set
    /** 加载更多失败（列表已有内容，底部展示重试） */
    var moreError by mutableStateOf<String?>(null)
        private set
    /** 是否已经至少完成过一次加载 */
    var loadedOnce by mutableStateOf(false)
        private set
    /** 当前请求已经等了很久（Yandex 跨境拉页面慢），用来给用户一个「换源」出口 */
    var slow by mutableStateOf(false)
        private set

    /** 当前使用的图源 */
    var source by mutableStateOf(Sources.DEFAULT_SEARCH_SOURCE)
        private set

    /** 当前频道/模块（全部 / 手机壁纸 / 头像 / 动图 / 图集 …） */
    var channel by mutableStateOf(Sources.CH_ALL)
        private set

    private var sourceInited = false
    private var channelInited = false

    /** 首次进入时设置默认源（只在从未设置过时生效，避免切 Tab 回来重置用户选择） */
    fun presetSource(id: String) {
        if (sourceInited) return
        sourceInited = true
        source = id
    }

    fun selectSource(id: String) {
        if (id == source) return
        sourceInited = true
        source = id
        // 图集 / 花瓣 / 堆糖频道有自己的固定数据源，用户点「图源」说明想看搜索流，
        // 自动切回「全部」频道，否则点了没反应。
        val ch = Sources.channel(channel)
        if (ch.source != Sources.SOURCE_ALL && ch.source != id) channel = Sources.CH_ALL
        if (query.isNotBlank()) refresh(query)
    }

    /** 首次进入时设置默认频道 */
    fun presetChannel(id: String) {
        if (channelInited) return
        channelInited = true
        channel = id
    }

    /**
     * 切换频道。频道自带固定源时同步源选择（花瓣/堆糖）；图集频道没有对应搜索源，
     * 保留用户原来的源选择即可。
     */
    fun selectChannel(id: String) {
        if (id == channel) return
        channelInited = true
        channel = id
        val ch = Sources.channel(id)
        val q = query.ifBlank { ch.defaultQuery }
        refresh(q)
    }

    /** 壁纸页切换「手机 / 电脑 / 光影」用：同时改频道和源，再刷新 */
    fun switchMode(channelId: String, sourceId: String, q: String) {
        channelInited = true
        sourceInited = true
        channel = channelId
        source = sourceId
        refresh(q)
    }

    private var page = 0
    private var job: Job? = null
    private var slowJob: Job? = null
    private var booted = false

    /**
     * 请求世代号。
     *
     * Job.cancel() 是**异步**的：旧协程可能在新请求已经开始跑之后才走完自己的 catch / finally，
     * 那时它会做两件坏事：
     *   1. 把 CancellationException 当网络错误写进 error，用户看到 "StandaloneCoroutine was cancelled"；
     *   2. 在 finally 里把 loading 置回 false，而新请求其实还在飞 —— 搜索页于是判定「没结果」。
     * 修法：每次发起请求先 ++gen，协程内部所有状态写入前都比对世代号，过期的一律丢弃。
     */
    private var gen = 0

    // 下一页预取：一页 HTML 500KB 上下，跨境拉一次好几秒。
    // 当前页渲染完再悄悄把下一页拉回来，滑到底就不用干等。
    private var prefetchPage = -1
    private var prefetchJob: Job? = null
    private var prefetched: List<PicItem>? = null
    private var prefetchGen = 0

    /** 首次进入时加载默认分类 */
    fun bootstrap(defaultQuery: String) {
        if (booted) return
        booted = true
        refresh(defaultQuery)
    }

    fun refresh(q: String) {
        load(q, reset = true)
    }

    fun loadMore() {
        if (loading || endReached || items.isEmpty()) return
        load(query, reset = false)
    }

    /** 底部「加载失败，点击重试」 */
    fun retryMore() {
        if (loading) return
        moreError = null
        load(query, reset = false)
    }

    fun retry() {
        load(query, reset = true)
    }

    private fun clearPrefetch() {
        prefetchGen++          // 让在途预取的回调失效
        prefetchJob?.cancel()
        prefetchJob = null
        prefetched = null
        prefetchPage = -1
    }

    private fun launchPrefetch(q: String, targetPage: Int, delayMs: Long = 0L) {
        val myGen = ++prefetchGen
        prefetchPage = targetPage
        prefetched = null
        prefetchJob = viewModelScope.launch {
            try {
                // 错开首屏：同一条链路上两个 500KB 的页面抢带宽，反而会把首屏拖慢
                if (delayMs > 0) delay(delayMs)
                val list = Sources.feed(channel, source, Sources.normalizeQuery(q), targetPage)
                if (myGen == prefetchGen) prefetched = list
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 预取失败无所谓，loadMore 到时候会自己再打一次
                if (myGen == prefetchGen) prefetchPage = -1
            }
        }
    }

    private fun startPrefetch(q: String) {
        if (endReached) return
        val next = page
        if (next == prefetchPage && (prefetched != null || prefetchJob?.isActive == true)) return
        launchPrefetch(q, next, delayMs = 2500)
    }

    private fun load(q: String, reset: Boolean) {
        if (!reset && (loading || endReached)) return

        // 先自增世代，再取消旧 job：旧 job 醒来时发现世代已变，不会污染新状态
        val myGen = ++gen
        job?.cancel()

        if (reset) {
            page = 0
            endReached = false
            error = null
            items = emptyList()
            clearPrefetch()
        }
        moreError = null
        query = q
        loading = true
        val targetPage = page
        val before = items.size

        // Yandex 那一页 HTML 跨境要几秒到十几秒。等超过 8 秒就在界面提示「可切换图源」，
        // 免得用户对着骨架干等还以为卡死了。
        slowJob?.cancel()
        slow = false
        if (source == Sources.SOURCE_YANDEX && channel == Sources.CH_ALL) {
            slowJob = viewModelScope.launch {
                delay(8_000)
                if (myGen == gen && loading) slow = true
            }
        }

        job = viewModelScope.launch {
            try {
                // 命中预取就直接用，省掉一次几秒的来回
                var fresh: List<PicItem>? = null
                if (!reset && targetPage == prefetchPage) {
                    prefetchJob?.join()
                    if (myGen != gen) return@launch
                    fresh = prefetched
                    prefetched = null
                    prefetchPage = -1
                    prefetchJob = null
                }
                val result = fresh ?: Sources.feed(channel, source, Sources.normalizeQuery(q), targetPage)
                if (myGen != gen) return@launch

                if (result.isEmpty()) {
                    endReached = true
                } else {
                    page = targetPage + 1
                    val merged = if (reset) result else (items + result)
                    val deduped = merged.distinctBy { it.fullUrl }
                    items = deduped
                    // 整页都是重复内容（Yandex 偶尔会重发同一批），当作到底，避免死循环
                    if (!reset && deduped.size == before) endReached = true
                    if (result.size < Sources.MIN_PAGE_ITEMS) endReached = true
                }
                error = null
                startPrefetch(q)
            } catch (e: CancellationException) {
                // 取消不是错误：可能是用户改了关键词、切了图源、或者页面切走了。
                // 原样抛出交给协程框架，绝不能显示成「加载失败」。
                throw e
            } catch (e: Exception) {
                if (myGen != gen) return@launch
                val msg = friendly(e)
                if (reset || items.isEmpty()) error = msg else moreError = msg
            } finally {
                // 只有当前世代才允许改状态，否则会把新请求的 loading 提前关掉
                if (myGen == gen) {
                    loading = false
                    loadedOnce = true
                    slow = false
                    slowJob?.cancel()
                }
            }
        }
    }

    /** 把英文异常翻译成用户能看懂的话 */
    private fun friendly(e: Throwable): String = when (e) {
        is SocketTimeoutException -> "网络超时了，换个图源或稍后重试"
        is UnknownHostException -> "网络不可用，请检查连接"
        is IOException -> e.message?.takeIf { it.isNotBlank() } ?: "网络异常，请稍后重试"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "加载失败，请稍后重试"
    }
}

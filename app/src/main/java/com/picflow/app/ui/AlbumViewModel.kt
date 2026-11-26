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
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * 套图（堆糖专辑）浏览页的数据源。
 *
 * 点图集卡片时由 MainActivity 调 `open(item)`，这里按 galleryId 拉取专辑内的图片，
 * 每页 30 张、滚到底自动加载下一页。
 */
class AlbumViewModel : ViewModel() {

    var title by mutableStateOf("")
        private set
    var items by mutableStateOf<List<PicItem>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var endReached by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var galleryId: String? = null
    private var page = 0
    private var job: Job? = null
    private var gen = 0

    fun open(item: PicItem) {
        val gid = item.galleryId ?: return
        if (gid == galleryId && (items.isNotEmpty() || loading)) return
        galleryId = gid
        title = item.title.ifBlank { "套图" }
        page = 0
        items = emptyList()
        error = null
        endReached = false
        load()
    }

    fun loadMore() {
        if (loading || endReached || galleryId == null) return
        load()
    }

    fun retry() {
        if (galleryId == null) return
        page = 0
        items = emptyList()
        error = null
        endReached = false
        load()
    }

    private fun load() {
        val gid = galleryId ?: return
        val myGen = ++gen
        job?.cancel()
        loading = true
        error = null
        val p = page
        job = viewModelScope.launch {
            try {
                val list = Sources.albumPhotos(gid, p)
                if (myGen != gen) return@launch
                if (list.isEmpty()) {
                    endReached = true
                } else {
                    page = p + 1
                    items = (items + list).distinctBy { it.fullUrl }
                    if (list.size < 30) endReached = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (myGen == gen) error = e.message?.takeIf { it.isNotBlank() } ?: "套图加载失败"
            } finally {
                if (myGen == gen) loading = false
            }
        }
    }
}
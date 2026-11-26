package com.picflow.app.data

/**
 * 一张图片的抽象。所有图源都归一化成这个结构，UI 层不关心图源实现。
 */
data class PicItem(
    val id: String,
    val title: String,
    val thumbUrl: String,
    val fullUrl: String,
    val width: Int,
    val height: Int,
    val from: String = "",
    /** 主图加载失败时的备用地址，同时用作「看原图」的外站地址 */
    val fallbackUrl: String? = null,
    /**
     * width/height 是否来自图源的真实数据。
     * 壁纸源的接口不返回尺寸，列表里用的是 16:9 占位比例，预览页就不能把占位值当真实分辨率显示。
     */
    val sizeKnown: Boolean = true,
    /** 加载这张图需要的 Referer（堆糖 CDN 有防盗链，不带会 403） */
    val referer: String? = null,
    /**
     * 图集/画板 id。非空表示这一项是一个「图集入口」，详情页可以展开同图集的多张图。
     * 格式：`dt:<albumId>`（堆糖专辑）、`hb:<boardId>`（花瓣画板）。
     */
    val galleryId: String? = null,
    /** 图集里的图片数量，0 表示未知 */
    val galleryCount: Int = 0,
    /** 是否为动图（gif），用于列表角标和「动图」频道过滤 */
    val isGif: Boolean = false
) {
    /** 宽高比，用于瀑布流占位。异常数据回退到 3:4。 */
    val ratio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height.toFloat() else 0.75f

    val isAlbum: Boolean get() = !galleryId.isNullOrBlank()
}
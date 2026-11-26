package com.picflow.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/**
 * 图源实现。
 *
 * 这一版把原「搜图神器」里能公开访问的图源都接了回来：
 *
 * | id | 名称 | 接口 | 说明 |
 * | --- | --- | --- | --- |
 * | all | 全部 | 多源聚合 | 360 + 百度 + 花瓣 + 堆糖，交错合并 |
 * | 360 | 360 图片 | image.so.com/j | 国内直连最快，接口稳定 |
 * | baidu | 百度图片 | image.baidu.com/search/acjson | 需先拿 BAIDUID，objURL 要解密 |
 * | bing | 必应图片 | cn.bing.com/images/async | HTML 里嵌 JSON（m 属性） |
 * | toutiao | 头条图片 | so.toutiao.com/search | 服务端渲染 HTML 里嵌 JSON |
 * | huaban | 花瓣 | api.huaban.com/search | pins[]；画板可作多图图集 |
 * | duitang | 堆糖 | duitang.com/napi/blog/list/by_search | 图片 CDN 有防盗链，必须带 Referer |
 * | yandex | Yandex | yandex.ru/images/search | 保留 1.0 的实现，跨境较慢 |
 *
 * 原 App 还有搜狗 / 微博 / 夸克 / Pixiv / Unsplash / B 站图文 等渠道，实测这些接口
 * 现在分别需要登录态、签名或 client_id（详见 README「图源现状」），所以没有假装实现，
 * 也不会去碰原 App 的私有后端。加新源只需要实现「query + page → List<PicItem>」，
 * 再挂进 search() 与 CHANNELS，UI 层完全不用动。
 */
object Sources {

    /** 360 每页条数（接口的 rn 参数） */
    const val PAGE_SIZE = 30

    /**
     * 一页少于这个数就认为到底了。
     * 不能拿 PAGE_SIZE 比：Yandex 移动端会 302 到 touch 版页面，那边每页只有 20 条，
     * 用 30 判断会导致第一页之后就误判「没有更多」—— 这就是之前只出 20 张的原因。
     */
    const val MIN_PAGE_ITEMS = 8

    const val SOURCE_ALL = "all"
    const val SOURCE_360 = "360"
    const val SOURCE_BAIDU = "baidu"
    const val SOURCE_BING = "bing"
    const val SOURCE_TOUTIAO = "toutiao"
    const val SOURCE_HUABAN = "huaban"
    const val SOURCE_DUITANG = "duitang"
    const val SOURCE_YANDEX = "yandex"

    /** 独立模块：doiduoyi 壁纸（不是搜索源，走它自己的分页接口） */
    const val SOURCE_WALLPAPER = "doiduoyi"

    /** 搜索页默认源：堆糖（图片直链稳定、无需 Cookie，国内直连快） */
    const val DEFAULT_SEARCH_SOURCE = SOURCE_DUITANG

    data class SourceOption(val id: String, val label: String)

    /**
     * 搜索页可选的图源。只列当前真实可用的；不可用的（搜狗/微博/夸克/Pixiv）
     * 在 README 里说明原因，不放进 UI 骗点击。
     */
    val SEARCH_SOURCES = listOf(
        SourceOption(SOURCE_ALL, "全部"),
        SourceOption(SOURCE_DUITANG, "堆糖"),
        SourceOption(SOURCE_360, "360"),
        SourceOption(SOURCE_BAIDU, "百度"),
        SourceOption(SOURCE_BING, "必应"),
        SourceOption(SOURCE_TOUTIAO, "头条"),
        SourceOption(SOURCE_HUABAN, "花瓣"),
        SourceOption(SOURCE_YANDEX, "Yandex")
    )

    // ---------------------------------------------------------------- 频道（模块）

    /** 频道过滤规则，对应原 App 的横图/头像/表情/动图/免抠/手机壁纸/电脑壁纸等模块 */
    enum class Filter { NONE, PORTRAIT, LANDSCAPE, SQUARE, LARGE, GIF, TRANSPARENT }

    /**
     * 一个「模块」= 图源 + 默认检索词 + 结果过滤。
     * 原 App 的这些频道走的是私有聚合接口；这里用公开图源 + 规则过滤复刻同样的入口，
     * 不伪造数据，也不依赖账号态。
     */
    data class Channel(
        val id: String,
        val label: String,
        val source: String,
        val defaultQuery: String = "",
        val filter: Filter = Filter.NONE
    )

    const val CH_ALL = "all"
    const val CH_PHONE = "phone"
    const val CH_PC = "pc"
    const val CH_AVATAR = "avatar"
    const val CH_MEME = "meme"
    const val CH_GIF = "gif"
    const val CH_TRANSPARENT = "transparent"
    const val CH_ALBUM = "album"
    const val CH_HUABAN = "huaban"
    const val CH_DUITANG = "duitang"

    val CHANNELS = listOf(
        Channel(CH_ALL, "全部", SOURCE_ALL),
        Channel(CH_PHONE, "手机壁纸", SOURCE_360, "手机壁纸", Filter.PORTRAIT),
        Channel(CH_PC, "电脑壁纸", SOURCE_360, "电脑壁纸", Filter.LANDSCAPE),
        Channel(CH_AVATAR, "头像", SOURCE_360, "头像", Filter.SQUARE),
        Channel(CH_MEME, "表情", SOURCE_360, "表情包", Filter.SQUARE),
        Channel(CH_GIF, "动图", SOURCE_360, "动图", Filter.GIF),
        Channel(CH_TRANSPARENT, "免抠", SOURCE_360, "透明背景", Filter.TRANSPARENT),
        Channel(CH_ALBUM, "图集", "duitangAlbum", "热门"),
        Channel(CH_HUABAN, "花瓣", SOURCE_HUABAN, "壁纸"),
        Channel(CH_DUITANG, "堆糖", SOURCE_DUITANG, "壁纸")
    )

    fun channel(id: String): Channel = CHANNELS.firstOrNull { it.id == id } ?: CHANNELS.first()

    // ---------------------------------------------------------------- 统一入口

    /**
     * 搜索结果的会话内缓存。Yandex 那一页 HTML 有 500KB，跨境拉一次好几秒，
     * 返回上一页再点进来、或者改个词又改回来，都该是秒出的。
     */
    private const val CACHE_TTL_MS = 10 * 60 * 1000L

    private val cache = object : LinkedHashMap<String, Pair<Long, List<PicItem>>>(24, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, Pair<Long, List<PicItem>>>
        ) = size > 36
    }

    private fun cached(key: String): List<PicItem>? = synchronized(cache) {
        val hit = cache[key] ?: return null
        if (System.currentTimeMillis() - hit.first > CACHE_TTL_MS) {
            cache.remove(key)
            null
        } else hit.second
    }

    private fun putCache(key: String, items: List<PicItem>) {
        if (items.isEmpty()) return
        synchronized(cache) { cache[key] = System.currentTimeMillis() to items }
    }

    /** 供「换源 / 下拉刷新」用，强制走网络 */
    fun clearCache() = synchronized(cache) { cache.clear() }

    /** 1.0 兼容入口：只按图源搜索，频道固定为「全部」 */
    suspend fun search(source: String, query: String, page: Int): List<PicItem> =
        search(source, query, page, CH_ALL)

    suspend fun search(source: String, query: String, page: Int, channel: String): List<PicItem> {
        if (source == SOURCE_WALLPAPER) return doiduoyiWallpapers(page)
        val key = "$source|$channel|$query|$page"
        cached(key)?.let { return it }
        val fresh = when (source) {
            SOURCE_ALL -> aggregate(query, page, channel)
            SOURCE_BAIDU -> baiduSearch(query, page)
            SOURCE_BING -> bingSearch(query, page)
            SOURCE_TOUTIAO -> toutiaoSearch(query, page)
            SOURCE_HUABAN -> huabanSearch(query, page)
            SOURCE_DUITANG -> duitangSearch(query, page)
            SOURCE_YANDEX -> yandexSearch(query, page)
            else -> search360(query, page)
        }
        putCache(key, fresh)
        return fresh
    }

    /**
     * 频道入口。频道自带固定源（花瓣/堆糖/图集）时忽略用户选的源；
     * 「全部」频道则用用户当前选中的源。
     */
    suspend fun feed(channelId: String, source: String, query: String, page: Int): List<PicItem> {
        val ch = channel(channelId)
        return when (ch.id) {
            CH_ALBUM -> duitangAlbums(query, page)
            CH_HUABAN -> huabanSearch(query, page)
            CH_DUITANG -> duitangSearch(query, page)
            else -> {
                val effectiveSource = source
                val q = query.trim().ifBlank { ch.defaultQuery }
                val key = "ch|${ch.id}|$effectiveSource|$q|$page"
                cached(key)?.let { return it }
                val raw = search(effectiveSource, q, page, ch.id)
                val filtered = applyFilter(raw, ch.filter)
                putCache(key, filtered)
                filtered
            }
        }
    }

    /** 分类名 → 实际检索词 */
    fun normalizeQuery(query: String): String = CATEGORY_QUERY[query] ?: query

    private fun applyFilter(items: List<PicItem>, filter: Filter): List<PicItem> = when (filter) {
        Filter.NONE -> items
        Filter.PORTRAIT -> items.filter { it.ratio < 0.82f }
        Filter.LANDSCAPE -> items.filter { it.ratio > 1.2f }
        Filter.SQUARE -> items.filter { it.ratio in 0.82f..1.22f }
        Filter.LARGE -> items.filter { it.width >= 1200 || it.height >= 1200 }
        Filter.GIF -> items.filter { it.isGif }
        Filter.TRANSPARENT -> items.filter {
            it.isGif || it.fullUrl.contains(".png", true) || it.title.contains("透明")
        }
    }

    // ---------------------------------------------------------------- 多源聚合

    /**
     * 「全部」源：并发抓 360 / 百度 / 花瓣 / 堆糖，按轮次交错合并。
     * 单源失败不影响整体；只有四个源全挂才抛错。
     */
    private suspend fun aggregate(query: String, page: Int, channel: String): List<PicItem> {
        if (query.isBlank()) return emptyList()
        val lists = coroutineScope {
            listOf(
                async { runCatching { search360(query, page) }.getOrDefault(emptyList()) },
                async { runCatching { baiduSearch(query, page) }.getOrDefault(emptyList()) },
                async { runCatching { huabanSearch(query, page) }.getOrDefault(emptyList()) },
                async { runCatching { duitangSearch(query, page) }.getOrDefault(emptyList()) }
            ).awaitAll()
        }
        val usable = lists.filter { it.isNotEmpty() }
        if (usable.isEmpty()) {
            throw IOException("所有图源暂时都没有返回结果，换个关键词或稍后重试")
        }
        val out = ArrayList<PicItem>(64)
        val seen = HashSet<String>()
        var i = 0
        while (out.size < 64) {
            var added = false
            for (list in usable) {
                if (i < list.size) {
                    val item = list[i]
                    if (seen.add(item.fullUrl)) out.add(item)
                    added = true
                    if (out.size >= 64) break
                }
            }
            if (!added) break
            i++
        }
        return out
    }

    // ---------------------------------------------------------------- 360 图片

    suspend fun search360(query: String, page: Int): List<PicItem> {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://image.so.com/j?q=$q&pn=${page * PAGE_SIZE}&rn=$PAGE_SIZE&src=srp"
        val body = Http.get(
            url,
            referer = "https://image.so.com/",
            headers = mapOf("Accept" to "application/json, text/plain, */*")
        )
        val list = JSONObject(body).optJSONArray("list") ?: return emptyList()
        val out = ArrayList<PicItem>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            parse360(o)?.let { out.add(it) }
        }
        return out
    }

    private fun parse360(o: JSONObject): PicItem? {
        val key = str(o, "imgkey")
        val host = str(o, "https").ifBlank { "p5.ssl.qhimgs1.com" }

        val full = when {
            key.isNotBlank() && host.isNotBlank() -> "https://$host/$key"
            else -> str(o, "img").ifBlank { str(o, "thumb") }
        }
        if (!full.startsWith("http")) return null

        // 缩略图：360 CDN 支持 /sdr/_宽_/ 前缀做等比缩放
        val thumb = str(o, "_thumb").ifBlank {
            if (key.isNotBlank()) "https://$host/sdr/_480_/$key" else full
        }

        val w = str(o, "width").toIntOrNull() ?: 0
        val h = str(o, "height").toIntOrNull() ?: 0
        if (w in 1..299) return null

        val id = str(o, "id").ifBlank { key.ifBlank { full } }
        val title = str(o, "title").ifBlank { "无标题" }
        return PicItem(
            id = id,
            title = title,
            thumbUrl = thumb,
            fullUrl = full,
            width = w,
            height = h,
            from = "360图片",
            referer = "https://image.so.com/",
            isGif = full.contains(".gif", true)
        )
    }

    // ---------------------------------------------------------------- 百度图片

    @Volatile
    private var baiduCookieReady = false

    /**
     * 百度 acjson 有反爬：不带 BAIDUID 会直接返回
     * `{"antiFlag":1,"message":"Forbid spider access"}`。第一次先访问首页拿 cookie，
     * 之后由 Http 的内存 CookieJar 自动带上。
     */
    private suspend fun ensureBaiduCookie() {
        if (baiduCookieReady) return
        Http.warmUp("https://image.baidu.com/", referer = "https://image.baidu.com/")
        baiduCookieReady = true
    }

    suspend fun baiduSearch(query: String, page: Int): List<PicItem> = withContext(Dispatchers.IO) {
        ensureBaiduCookie()
        val q = URLEncoder.encode(query, "UTF-8")
        val ts = System.currentTimeMillis()
        val url = "https://image.baidu.com/search/acjson?tn=resultjson_com&ipn=rj" +
            "&word=$q&pn=${page * 30}&rn=30&queryWord=$q&cl=2&lm=-1&ie=utf-8&oe=utf-8" +
            "&st=-1&z=&ic=0&hd=&latest=&copyright=&s=&se=&tab=&width=&height=&face=0" +
            "&istype=2&qc=&nc=1&expermode=&nojc=&isAsync=&gsm=1e&$ts="
        val body = Http.get(
            url,
            referer = "https://image.baidu.com/",
            headers = mapOf("Accept" to "application/json, text/plain, */*")
        )
        val root = JSONObject(body)
        if (root.optInt("antiFlag", 0) == 1) {
            // cookie 过期：清掉标记，下次重新预热
            baiduCookieReady = false
            throw IOException("百度图片触发了反爬校验，请稍后重试或切到 360")
        }
        val arr = root.optJSONArray("data") ?: return@withContext emptyList()
        val out = ArrayList<PicItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            parseBaidu(o)?.let { out.add(it) }
        }
        out
    }

    private fun parseBaidu(o: JSONObject): PicItem? {
        val thumb = str(o, "thumbURL").ifBlank { str(o, "middleURL") }
        val middle = str(o, "middleURL").ifBlank { thumb }
        val large = str(o, "largeTnImageUrl")

        var origin = decodeBaiduUrl(str(o, "objURL"))
        val replace = o.optJSONArray("replaceUrl")
        if (origin == null && replace != null && replace.length() > 0) {
            val r = replace.optJSONObject(0)
            origin = r?.let {
                decodeBaiduUrl(str(it, "ObjUrl").ifBlank { str(it, "ObjURL") })
            }
        }
        if (origin == null) origin = large.takeIf { it.startsWith("http") }

        val full = origin ?: middle.takeIf { it.startsWith("http") } ?: return null
        if (thumb.isBlank() && full.isBlank()) return null

        val w = o.optInt("width", 0)
        val h = o.optInt("height", 0)
        if (w in 1..299 && h in 1..299) return null

        val host = str(o, "fromURLHost")
        return PicItem(
            id = "bd_${w}_${h}_${full.hashCode()}",
            title = host.ifBlank { "百度图片" },
            thumbUrl = thumb.ifBlank { middle }.ifBlank { full },
            fullUrl = full,
            width = w,
            height = h,
            from = "百度图片",
            fallbackUrl = middle.ifBlank { null },
            referer = "https://image.baidu.com/",
            isGif = o.optInt("is_gif", 0) == 1 || full.contains(".gif", true)
        )
    }

    /**
     * 百度 objURL 是 `ipprf_z2C$qAzdH3F...` 形式的混淆串，原 App 也做了同样的事。
     * 解密后协议头会被映射成 `kiit(s)`，这里直接按是否以 s 结尾还原 http/https。
     */
    private val BAIDU_MAP = mapOf(
        'w' to 'a', 'k' to 'b', 'v' to 'c', '1' to 'd', 'j' to 'e', 'u' to 'f',
        '2' to 'g', 'i' to 'h', 't' to 'i', '3' to 'j', 'h' to 'k', 's' to 'l',
        '4' to 'm', 'g' to 'n', '5' to 'o', 'r' to 'p', 'q' to 'q', '6' to 'r',
        'f' to 's', 'p' to 't', '7' to 'u', 'e' to 'v', 'o' to 'w', '8' to 'x',
        'd' to 'y', 'n' to 'z', '9' to 'A', 'c' to 'B', 'm' to 'C', '0' to 'D',
        'b' to 'E', 'l' to 'F', 'a' to 'G'
    )

    private fun decodeBaiduUrl(raw: String): String? {
        if (raw.isBlank() || raw == "null" || raw.startsWith("http")) {
            return raw.takeIf { it.startsWith("http") }
        }
        var s = raw.replace("_z2C\$q", ":").replace("_z&e3B", ".").replace("AzdH3F", "/")
        s = s.replace("ippr", "http")
        val mapped = buildString(s.length) { for (c in s) append(BAIDU_MAP[c] ?: c) }
        val schemeEnd = mapped.indexOf("://")
        if (schemeEnd <= 0) return null
        val rest = mapped.substring(schemeEnd + 3)
        val scheme = if (mapped.substring(0, schemeEnd).endsWith("s")) "https" else "http"
        val url = "$scheme://$rest"
        return url.takeIf { it.startsWith("http") && it.length > 12 }
    }

    // ---------------------------------------------------------------- 必应图片

    suspend fun bingSearch(query: String, page: Int): List<PicItem> {
        val q = URLEncoder.encode(query, "UTF-8")
        val first = page * 35 + 1
        val url = "https://cn.bing.com/images/async?q=$q&first=$first&count=35&mmasync=1&FORM=IRFLTR"
        val html = Http.get(
            url,
            referer = "https://cn.bing.com/images/search?q=$q",
            headers = mapOf("Accept" to "text/html,application/xhtml+xml")
        )
        // 每一项形如：<a class="iusc" m="{&quot;murl&quot;:&quot;...&quot;,&quot;turl&quot;:...}">
        val re = Regex("""m="(\{.*?\})\"""")
        val out = ArrayList<PicItem>()
        val seen = HashSet<String>()
        for (m in re.findAll(html)) {
            val json = unescapeHtml(m.groupValues[1])
            val obj = runCatching { JSONObject(json) }.getOrNull() ?: continue
            val murl = obj.optString("murl")
            val turl = obj.optString("turl")
            if (!murl.startsWith("http")) continue
            if (!seen.add(murl)) continue
            val w = obj.optInt("mw", 0)
            val h = obj.optInt("mh", 0)
            out.add(
                PicItem(
                    id = obj.optString("cid").ifBlank { "bing_${murl.hashCode()}" },
                    title = obj.optString("t").ifBlank { "必应图片" },
                    thumbUrl = turl.ifBlank { murl },
                    fullUrl = murl,
                    width = w,
                    height = h,
                    from = "必应图片",
                    fallbackUrl = obj.optString("purl").takeIf { it.startsWith("http") },
                    referer = "https://cn.bing.com/",
                    sizeKnown = w > 0 && h > 0,
                    isGif = murl.contains(".gif", true)
                )
            )
        }
        return out
    }

    // ---------------------------------------------------------------- 头条图片

    /**
     * 头条搜索是服务端渲染的 HTML，图集数据以 JSON 片段嵌在页面里：
     * `{"id":"...","img_url":"https://...","img_small_url":"...","width":400,"height":400}`
     * 没有公开 JSON 接口，这里按对象逐条截取，比整页 JSON.parse 稳。
     */
    suspend fun toutiaoSearch(query: String, page: Int): List<PicItem> {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://so.toutiao.com/search?keyword=$q&pd=atlas&dvpf=pc&aid=4916&page_num=$page"
        val html = Http.get(
            url,
            referer = "https://so.toutiao.com/",
            headers = mapOf("Accept" to "text/html,application/xhtml+xml")
        )
        val re = Regex(""""img_url":"([^"]+)"""")
        val out = ArrayList<PicItem>()
        val seen = HashSet<String>()
        for (m in re.findAll(html)) {
            val full = m.groupValues[1].replace("\\/", "/")
            if (!full.startsWith("http") || !seen.add(full)) continue
            val window = html.substring(m.range.last + 1, minOf(html.length, m.range.last + 1 + 1200))
            val small = Regex(""""img_small_url":"([^"]+)"""")
                .find(window)?.groupValues?.get(1)?.replace("\\/", "/").orEmpty()
            val w = Regex(""""width":(\d+)""").find(window)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val h = Regex(""""height":(\d+)""").find(window)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val title = Regex(""""title":"([^"]*)"""").find(window)?.groupValues?.get(1).orEmpty()
                .ifBlank { "头条图片" }
            if (w in 1..199 && h in 1..199) continue
            out.add(
                PicItem(
                    id = "tt_${full.hashCode()}",
                    title = unescapeHtml(title),
                    thumbUrl = small.ifBlank { full },
                    fullUrl = full,
                    width = w,
                    height = h,
                    from = "头条图片",
                    referer = "https://so.toutiao.com/",
                    sizeKnown = w > 0 && h > 0,
                    isGif = full.contains(".gif", true)
                )
            )
        }
        return out
    }
    // ---------------------------------------------------------------- 花瓣

    /**
     * 花瓣搜索。`pins[].file.url` 是带 auth_key 的原图直链，列表缩略图用
     * `https://gd-hbimg.huaban.com/<key>_fw236`（实测 200，比原图小很多）。
     * board 信息顺便带上：一个画板就是一个多图图集。
     */
    suspend fun huabanSearch(query: String, page: Int): List<PicItem> {
        if (query.isBlank()) return emptyList()
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.huaban.com/search?q=$q&sort=date&page=${page + 1}&per_page=20"
        val body = Http.get(
            url,
            referer = "https://huaban.com/",
            headers = mapOf("Accept" to "application/json, text/plain, */*")
        )
        val pins = JSONObject(body).optJSONArray("pins") ?: return emptyList()
        val out = ArrayList<PicItem>(pins.length())
        for (i in 0 until pins.length()) {
            val o = pins.optJSONObject(i) ?: continue
            parseHuabanPin(o)?.let { out.add(it) }
        }
        return out
    }

    private fun parseHuabanPin(o: JSONObject): PicItem? {
        val file = o.optJSONObject("file") ?: return null
        val key = str(file, "key")
        if (key.isBlank()) return null
        val full = str(file, "url").ifBlank { "https://gd-hbimg.huaban.com/$key" }
        val thumb = "https://gd-hbimg.huaban.com/${key}_fw236"
        val w = file.optInt("width", 0)
        val h = file.optInt("height", 0)
        val board = o.optJSONObject("board")
        val boardId = board?.optInt("board_id", 0) ?: 0
        val pinCount = board?.optInt("pin_count", 0) ?: 0
        val title = str(o, "raw_text").ifBlank {
            board?.optString("title").orEmpty().ifBlank { "花瓣" }
        }.let { unescapeHtml(it).take(80) }

        return PicItem(
            id = "hb_${o.optInt("pin_id", 0)}",
            title = title,
            thumbUrl = thumb,
            fullUrl = full,
            width = w,
            height = h,
            from = "花瓣",
            fallbackUrl = if (boardId > 0) "https://huaban.com/boards/$boardId" else null,
            referer = "https://huaban.com/",
            galleryId = if (boardId > 0 && pinCount > 1) "hb:$boardId" else null,
            galleryCount = pinCount,
            isGif = str(file, "type").contains("gif", true) || file.optInt("frames", 1) > 1
        )
    }

    /** 花瓣画板搜索：每一项是一个多图图集入口，封面取画板里的第一张 pin */
    suspend fun huabanBoards(query: String, page: Int): List<PicItem> {
        if (query.isBlank()) return emptyList()
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.huaban.com/search/boards?q=$q&page=${page + 1}&per_page=10"
        val body = Http.get(
            url,
            referer = "https://huaban.com/",
            headers = mapOf("Accept" to "application/json, text/plain, */*")
        )
        val boards = JSONObject(body).optJSONArray("boards") ?: return emptyList()
        val out = ArrayList<PicItem>(boards.length())
        for (i in 0 until boards.length()) {
            val b = boards.optJSONObject(i) ?: continue
            val id = b.optInt("board_id", 0)
            val pins = b.optJSONArray("pins")
            val first = pins?.optJSONObject(0)
            val file = first?.optJSONObject("file")
            val key = file?.optString("key").orEmpty()
            if (id <= 0 || key.isBlank()) continue
            val count = b.optInt("pin_count", 0)
            out.add(
                PicItem(
                    id = "hbb_$id",
                    title = b.optString("title").ifBlank { "花瓣画板" },
                    thumbUrl = "https://gd-hbimg.huaban.com/${key}_fw236",
                    fullUrl = file?.optString("url").orEmpty().ifBlank {
                        "https://gd-hbimg.huaban.com/$key"
                    },
                    width = file?.optInt("width", 1) ?: 1,
                    height = file?.optInt("height", 1) ?: 1,
                    from = "花瓣画板 · $count 图",
                    fallbackUrl = "https://huaban.com/boards/$id",
                    referer = "https://huaban.com/",
                    galleryId = "hb:$id",
                    galleryCount = count,
                    sizeKnown = false
                )
            )
        }
        return out
    }

    // ---------------------------------------------------------------- 堆糖

    suspend fun duitangSearch(query: String, page: Int): List<PicItem> {
        if (query.isBlank()) return emptyList()
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.duitang.com/napi/blog/list/by_search/?kw=$q&start=${page * 24}&limit=24"
        val body = Http.get(
            url,
            referer = "https://www.duitang.com/",
            headers = mapOf("Accept" to "application/json, text/plain, */*")
        )
        val list = JSONObject(body).optJSONObject("data")
            ?.optJSONArray("object_list") ?: return emptyList()
        val out = ArrayList<PicItem>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            parseDuitangBlog(o)?.let { out.add(it) }
        }
        return out
    }

    private fun parseDuitangBlog(o: JSONObject): PicItem? {
        val photo = o.optJSONObject("photo") ?: return null
        val full = str(photo, "path")
        if (!full.startsWith("http")) return null
        val w = photo.optInt("width", 0)
        val h = photo.optInt("height", 0)
        return PicItem(
            id = "dt_${o.optInt("id", 0)}",
            title = str(o, "msg").ifBlank { "堆糖" }.let { unescapeHtml(it).take(80) },
            // 堆糖 CDN 有防盗链，必须带 Referer；支持 imageView2 等比缩放，
            // 用 480 宽（原图 646KB → 295KB）铺列表，预览/下载仍用原图。
            thumbUrl = duitangThumb(full),
            fullUrl = full,
            width = w,
            height = h,
            from = "堆糖",
            fallbackUrl = full,
            referer = "https://www.duitang.com/",
            sizeKnown = w > 0 && h > 0,
            isGif = full.contains(".gif", true) || photo.optInt("file_type_code", 1) != 1
        )
    }

    /** 堆糖 CDN 的等比缩放（imageView2） */
    private fun duitangThumb(url: String, width: Int = 480): String {
        if (!url.contains("dtstatic.com")) return url
        if (url.contains("imageView2")) return url
        val sep = if (url.contains('?')) '&' else '?'
        return "$url${sep}imageView2/2/w/$width"
    }

    /** 堆糖专辑搜索：复刻原 App 的「热门图集 / 精选特集」模块 */
    suspend fun duitangAlbums(query: String, page: Int): List<PicItem> {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.duitang.com/napi/album/list/by_search/?kw=$q&start=${page * 20}&limit=20"
        val body = Http.get(
            url,
            referer = "https://www.duitang.com/",
            headers = mapOf("Accept" to "application/json, text/plain, */*")
        )
        val list = JSONObject(body).optJSONObject("data")
            ?.optJSONArray("object_list") ?: return emptyList()
        val out = ArrayList<PicItem>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val id = o.optInt("id", 0)
            val covers = o.optJSONArray("covers")
            val cover = covers?.optString(0).orEmpty()
            if (id <= 0 || !cover.startsWith("http")) continue
            val count = o.optInt("count", 0)
            out.add(
                PicItem(
                    id = "dta_$id",
                    title = o.optString("name").ifBlank { "堆糖专辑" },
                    thumbUrl = cover,
                    fullUrl = cover,
                    // 封面尺寸接口不返回，用 1:1 占位；sizeKnown=false，详情页不显示假分辨率
                    width = 1,
                    height = 1,
                    from = "堆糖图集 · $count 图",
                    fallbackUrl = "https://www.duitang.com/album/$id/",
                    referer = "https://www.duitang.com/",
                    galleryId = "dt:$id",
                    galleryCount = count,
                    sizeKnown = false
                )
            )
        }
        return out
    }

    /**
     * 图集展开：目前堆糖专辑有稳定的公开接口，花瓣画板的内页接口（/boards/{id}/pins）
     * 已经改成签名调用，实测 405，所以 `hb:` 返回空，详情页会提示去网页看。
     */
    suspend fun albumPhotos(galleryId: String, page: Int = 0): List<PicItem> {
        val (kind, id) = when {
            galleryId.startsWith("dt:") -> "dt" to galleryId.removePrefix("dt:")
            galleryId.startsWith("hb:") -> "hb" to galleryId.removePrefix("hb:")
            else -> return emptyList()
        }
        if (kind != "dt") return emptyList()
        val url = "https://www.duitang.com/napi/vienna/blog/by_album/" +
            "?album_id=$id&start=${page * 30}&limit=30"
        val body = Http.get(
            url,
            referer = "https://www.duitang.com/",
            headers = mapOf("Accept" to "application/json, text/plain, */*")
        )
        val list = JSONObject(body).optJSONObject("data")
            ?.optJSONArray("object_list") ?: return emptyList()
        val out = ArrayList<PicItem>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            parseDuitangBlog(o)?.let { out.add(it) }
        }
        return out
    }

    // ---------------------------------------------------------------- Yandex

    /**
     * Yandex 结果页把数据内嵌成 HTML 转义过的 JSON（entities 节点），
     * 先反转义、再按括号配对截取。
     *
     * 关于图片档位（实测，很重要）：
     *  - `?id=<id>&n=13` 是该图**原尺寸**档，几十 KB 到几 MB 不等；
     *  - `?id=<id>`（不带 n）是 84×150 的小图标档；
     *  - `&w=600` 之类的缩放参数 CDN 根本不认，加上也和原图一模一样；
     *  - `viewerData.thumb.url` 是 Yandex 预先生成的缩略图（180~480px，10~20KB）。
     *
     * @param page 0 起，对应 URL 的 p 参数
     */
    suspend fun yandexSearch(query: String, page: Int): List<PicItem> =
        withContext(Dispatchers.IO) {
            val q = URLEncoder.encode(query, "UTF-8")
            val url = "https://yandex.ru/images/search?text=$q&p=$page"
            val html = Http.get(url, referer = "https://yandex.ru/images/")
            if (html.contains("showcaptcha") || html.contains("smart-captcha")) {
                throw IOException("Yandex 触发了人机验证，稍后重试或切到 360 源")
            }
            val blob = extractEmbeddedObject(html, "entities") ?: return@withContext emptyList()
            val json = JSONObject(blob)
            val out = ArrayList<PicItem>(json.length())
            val keys = json.keys()
            while (keys.hasNext()) {
                val entity = json.optJSONObject(keys.next()) ?: continue
                parseYandex(entity)?.let { out.add(it) }
            }
            out
        }

    private fun parseYandex(e: JSONObject): PicItem? {
        val vd = e.optJSONObject("viewerData")
        val originUrl = str(e, "origUrl").takeIf { it.startsWith("http") }

        val thumbObj = vd?.optJSONObject("thumb")
        var thumb = thumbObj?.optString("url")?.let { absolute(it) }
        var pw = thumbObj?.optInt("w") ?: 0
        var ph = thumbObj?.optInt("h") ?: 0

        var previewId: String? = null
        var bestPreviewArea = Int.MAX_VALUE
        var bigPreviewId: String? = null
        var bigArea = 0
        val previews = vd?.optJSONArray("preview")
        if (previews != null) {
            for (i in 0 until previews.length()) {
                val p = previews.optJSONObject(i) ?: continue
                val id = avatarId(p.optString("url")) ?: continue
                val w = p.optInt("w")
                val h = p.optInt("h")
                val area = if (w > 0 && h > 0) w * h else 0
                if (area in 1 until bestPreviewArea) {
                    bestPreviewArea = area
                    previewId = id
                }
                if (area > bigArea) {
                    bigArea = area
                    bigPreviewId = id
                }
            }
        }
        if (thumb.isNullOrBlank() && previewId != null) {
            thumb = "https://avatars.mds.yandex.net/i?id=$previewId&n=13"
        }
        if (thumb.isNullOrBlank()) thumb = originUrl
        val thumbFinal = thumb?.takeIf { it.isNotBlank() } ?: return null

        val fullId = bigPreviewId ?: avatarId(e.optString("image"))
        val full = fullId?.let { "https://avatars.mds.yandex.net/i?id=$it&n=13" } ?: originUrl ?: thumbFinal

        val snippet = e.optJSONObject("snippet")
        val title = snippet?.optString("title").orEmpty().ifBlank {
            e.optString("alt").ifBlank { "Yandex 图片" }
        }
        val domain = snippet?.optString("domain").orEmpty()

        val ow = e.optInt("origWidth")
        val oh = e.optInt("origHeight")
        val w = if (ow > 0) ow else if (pw > 0) pw else e.optInt("width")
        val h = if (oh > 0) oh else if (ph > 0) ph else e.optInt("height")

        return PicItem(
            id = e.optString("id").ifBlank { full },
            title = title,
            thumbUrl = thumbFinal,
            fullUrl = full,
            width = w,
            height = h,
            from = if (domain.isNotBlank()) "Yandex · $domain" else "Yandex",
            fallbackUrl = originUrl,
            referer = "https://yandex.ru/images/"
        )
    }

    /** `//avatars...` → `https://avatars...` */
    private fun absolute(url: String): String = when {
        url.startsWith("//") -> "https:$url"
        else -> url
    }

    /** 从 //avatars.mds.yandex.net/i?id=XXX&n=13 里抠出 id */
    private fun avatarId(url: String): String? {
        if (url.isBlank()) return null
        val start = url.indexOf("id=")
        if (start < 0) return null
        val id = url.substring(start + 3).substringBefore('&').substringBefore('"')
        return id.ifBlank { null }
    }

    /**
     * 取出 HTML 里形如 "key":{...} 的 JSON 对象（原文用 &quot; 转义）。
     * 用括号配对扫描而不是正则，避免嵌套截断。
     */
    private fun extractEmbeddedObject(html: String, key: String): String? {
        val text = unescapeHtml(html)
        val anchor = text.indexOf("\"$key\":{")
        if (anchor < 0) return null
        val start = text.indexOf('{', anchor + key.length + 3)
        if (start < 0) return null

        var depth = 0
        var inStr = false
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            if (inStr) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inStr = false
                }
                continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private val ENTITIES = mapOf(
        "quot" to "\"", "amp" to "&", "lt" to "<", "gt" to ">",
        "#x27" to "'", "#39" to "'", "apos" to "'", "#x2F" to "/", "#47" to "/"
    )

    private fun unescapeHtml(s: String): String =
        Regex("&(quot|amp|lt|gt|#x27|#39|apos|#x2F|#47);").replace(s) { m ->
            ENTITIES[m.groupValues[1]] ?: m.value
        }

    /** JSON 里 NULL 会被 optString 变成 "null"，统一在这里吃掉 */
    private fun str(o: JSONObject, key: String): String {
        if (!o.has(key)) return ""
        val v = o.optString(key)
        return if (v == "null" || v == "undefined") "" else v
    }

    // ---------------------------------------------------------------- 必应每日

    suspend fun bingDaily(): List<PicItem> {
        val url = "https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=zh-CN"
        val body = Http.get(url, referer = "https://www.bing.com/")
        val images = JSONObject(body).optJSONArray("images") ?: return emptyList()
        val out = ArrayList<PicItem>(images.length())
        for (i in 0 until images.length()) {
            val o = images.optJSONObject(i) ?: continue
            val base = o.optString("urlbase")
            if (base.isBlank()) continue
            val rel = o.optString("url")
            val thumb =
                if (rel.isNotBlank()) "https://www.bing.com$rel" else "https://www.bing.com${base}_1920x1080.jpg"
            out.add(
                PicItem(
                    id = "bing_${o.optString("startdate").ifBlank { base }}",
                    title = o.optString("title").ifBlank { "必应精选" },
                    thumbUrl = thumb,
                    fullUrl = "https://www.bing.com${base}_UHD.jpg",
                    width = 3840,
                    height = 2160,
                    from = "必应壁纸",
                    referer = "https://www.bing.com/"
                )
            )
        }
        return out
    }

    // ---------------------------------------------------------------- doiduoyi 壁纸

    /**
     * doiduoyi.com 的壁纸模块（https://www.doiduoyi.com/?app=WALLPAPER）。
     *
     * 页面是 React SPA，「热门」列表直接调公开接口：
     *   GET https://game-server.doiduoyi.com/dt/wallpaper/page?pageIndex=1&pageSize=20
     * 无需登录、无需签名。
     *
     * 两个关键点（都跟内存有关）：
     *  1. `pageIndex` 是 1 起，跟本项目其它源（0 起）不一样，这里做过换算。
     *  2. 官方给的 thumbUrl 其实是跟原图同尺寸的整图，列表统一加
     *     `?imageMogr2/thumbnail/720x`（实测 214KB→52KB）。
     */
    const val WALLPAPER_PAGE_SIZE = 20

    /** 壁纸总数（接口返回的 totalCount），给页面标题展示用 */
    @Volatile
    var wallpaperTotal: Int = 0
        private set

    suspend fun doiduoyiWallpapers(page: Int): List<PicItem> = withContext(Dispatchers.IO) {
        val url = "https://game-server.doiduoyi.com/dt/wallpaper/page" +
            "?pageIndex=${page + 1}&pageSize=$WALLPAPER_PAGE_SIZE"
        val body = Http.get(url, referer = "https://www.doiduoyi.com/")
        val root = JSONObject(body)
        if (!root.optBoolean("success", true)) {
            throw IOException(root.optString("errMessage").ifBlank { "壁纸源返回失败" })
        }
        val total = root.optInt("totalCount", 0)
        if (total > 0) wallpaperTotal = total

        val arr = root.optJSONArray("data") ?: return@withContext emptyList()
        val out = ArrayList<PicItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            parseWallpaper(o)?.let { out.add(it) }
        }
        out
    }

    private fun parseWallpaper(o: JSONObject): PicItem? {
        val full = o.optString("wallpaperUrl").ifBlank { o.optString("thumbUrl") }
            .replace("://", "\u0000").replace("//", "/").replace("\u0000", "://")
        if (!full.startsWith("http")) return null

        val rawThumb = o.optString("thumbUrl").ifBlank { full }
            .replace("://", "\u0000").replace("//", "/").replace("\u0000", "://")
        val thumb = cosThumb(rawThumb)

        val author = o.optJSONObject("userDTO")?.optString("userName").orEmpty()
        val weight = o.optInt("weight", 0)
        val from = if (weight > 0) "doiduoyi · ♥$weight" else "doiduoyi"

        return PicItem(
            id = "ddy_${o.optInt("id")}",
            title = author.ifBlank { "doiduoyi 壁纸" },
            thumbUrl = thumb,
            fullUrl = full,
            // 接口不返回尺寸，官方列表也是按 16:9 铺的；sizeKnown=false 表示占位比例
            width = 1600,
            height = 900,
            from = from,
            referer = "https://www.doiduoyi.com/",
            sizeKnown = false
        )
    }

    /**
     * 单张图的真实宽高。COS 的 `?imageInfo` 只返回一行 JSON（几百字节），
     * 比把整张图下下来自己量便宜得多。拿不到就返回 null，界面不显示尺寸而已。
     */
    suspend fun imageInfo(url: String): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        if (!url.contains("myqcloud.com")) return@withContext null
        runCatching {
            val sep = if (url.contains('?')) '&' else '?'
            val json = JSONObject(
                Http.get("$url${sep}imageInfo", referer = "https://www.doiduoyi.com/")
            )
            val w = json.optString("width").toIntOrNull() ?: 0
            val h = json.optString("height").toIntOrNull() ?: 0
            if (w > 0 && h > 0) w to h else null
        }.getOrNull()
    }

    /** 腾讯云 COS 图片处理：把原图等比压到 720 宽，列表图内存和解码压力都降一个数量级 */
    private fun cosThumb(url: String, width: Int = 720): String {
        if (!url.contains("myqcloud.com")) return url
        if (url.contains("imageMogr2")) return url
        val sep = if (url.contains('?')) '&' else '?'
        return "$url${sep}imageMogr2/thumbnail/${width}x"
    }

    // ---------------------------------------------------------------- 推荐流

    /** 推荐 = 按分类关键词做检索流（默认走 360，中文分类命中率更高） */
    suspend fun feed(category: String, page: Int): List<PicItem> =
        feed(CH_ALL, SOURCE_360, normalizeQuery(category), page)

    val CATEGORIES = listOf("精选", "风景", "壁纸", "动漫", "萌宠", "插画", "星空", "美食", "汽车", "城市", "极简", "花卉")

    private val CATEGORY_QUERY = mapOf(
        "精选" to "高清壁纸",
        "风景" to "自然风景",
        "壁纸" to "手机壁纸",
        "动漫" to "动漫插画",
        "萌宠" to "萌宠动物",
        "插画" to "插画艺术",
        "星空" to "星空银河",
        "美食" to "美食摄影",
        "汽车" to "汽车摄影",
        "城市" to "城市夜景",
        "极简" to "极简背景",
        "花卉" to "花卉微距"
    )
}
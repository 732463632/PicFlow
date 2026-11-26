# 拾图 PicFlow

一个纯本地的图片浏览 / 搜索 / 下载 App。无登录、无会员、无广告、无内购。
Kotlin + Jetpack Compose，单 Activity、两个 Tab（发现 / 搜索）+ 全屏预览。支持手动切换明 / 暗主题。

> **接手这个工程的话，先读 [HANDOVER.md](HANDOVER.md)**：工程现状、代码地图、
> 各图源接口规格、架构硬约束、已知问题与缺口、调试命令、交接自检清单。
> 原「搜图神器」APK 的图源清单与迁移对照在 [SOURCES.md](SOURCES.md)。

## 软件截图

| 首页（暗色） | 首页（亮色） |
| --- | --- |
| ![首页·暗色](screenshots/01-home-dark.jpg) | ![首页·亮色](screenshots/02-home-light.jpg) |

| 搜索（默认堆糖） | 全屏预览 | 套图浏览页 |
| --- | --- | --- |
| ![搜索](screenshots/03-search.jpg) | ![预览](screenshots/04-preview.jpg) | ![套图](screenshots/05-album.jpg) |

## 2.2 做了什么

**首页完全对齐参考图 / 原 App 的结构**：

- 顶部「首页 / 猜你喜欢 / 最新 / 精选」四个 Tab，切换会换一组检索词/数据源
- 每个板块「标题 + 副标题 + 换一换」，下面 **2 列网格**预览 4 张，底部「查看更多 ›」
- 板块：今日精选（必应）、热门推荐、手机壁纸、电脑壁纸、精选头像、斗图表情包、动图、免抠素材、精选图集、花瓣精选、堆糖精选
- 滚动后右下角出现「返回顶部」悬浮按钮
- 板块进入可见区域才加载（首屏预热前 3 块），互不阻塞；「换一换」取下一页

**2.2 修复 / 增强**：

- **「查看更多」改为独立频道页**：不再跳搜索页，也没有搜索框/图源/频道筛选；每次进入都用该板块自己的 `channel + source + query` 强制刷新，修掉「点了精选头像的查看更多，再点表情还是头像」的问题
- **默认图源改为堆糖**（搜索页默认选中堆糖；首页「热门推荐」也走堆糖）
- **GIF 动图支持**：引入 `coil-gif` + `AnimatedImageDecoder`（API 28+）/ `GifDecoder`（24~27），列表与预览都会真正播放动图，不再只显示第一帧

**2.3 修复**：

- **预览返回回到频道页**：统一由 `MainActivity` 的 `BackHandler` 处理返回优先级（先关预览 → 回到频道页；再关频道页 → 回首页），删除频道页里常开的 `BackHandler`，避免和预览页抢返回
- **预览页去掉顶部阴影**：移除顶部信息栏的黑色渐变，只保留底部操作栏渐变；标题/尺寸文字改用文字阴影（不遮挡图片）
- **首页所有板块默认源统一堆糖**：`Sources.feed()` 之前会强制用频道自带的 `SOURCE_360`，导致 `avatar/phone/pc/meme/gif/transparent` 即便传了堆糖也被改回 360；现在频道过滤只认调用方传入的 `source`，首页除「今日精选（必应）」外全部走堆糖（原「花瓣精选」改为「堆糖插画」）

**2.4 变更**：

- **去掉底部「壁纸」Tab**：底部导航只剩「发现 / 搜索」；壁纸入口保留在首页「手机壁纸 / 电脑壁纸」板块和频道页里
- **支持手动切换明 / 暗主题**：首页右上角「太阳 / 月亮」按钮切换，选择写入 `SharedPreferences`，重启 App 后保持；状态栏/导航栏图标颜色跟随主题（亮色深字、暗色白字）
- 颜色改为 `CompositionLocal` 动态调色板，`Ink / Surface1 / Accent / TextMain…` 这组名字在明暗两套色板下自动取值，页面代码无需改动

**2.5 修复**：

- **图集卡片点开直接是套图**：以前点「精选图集」里的卡片只显示封面，还要再点一次详情页的「图集」按钮；现在点开自动拉取同专辑的所有图片，标题显示「图集 · 专辑名」、计数 `1/N`，可左右滑动看完整套图
- 自动展开的套图不拦截返回：按返回直接回到图集频道页（手动点「图集」展开的才先收起）

**2.6 变更**：

- **点「套图」卡片新开套图浏览页**：新增 `AlbumScreen` + `AlbumViewModel`，点带「图集 N」的卡片不再直接进单图预览，而是打开一页双列网格的套图浏览页（标题为专辑名，副标题「套图 · 已加载 N 张」，滚到底自动加载下一页）
- 在套图页里点某张图才进入全屏预览；返回层级为：预览 → 套图页 → 图集频道 → 首页

| 功能 | 实现 |
| --- | --- |
| **多板块首页** | 复刻原 App：顶部 4 个 Tab；今日精选/热门推荐/手机壁纸/电脑壁纸/精选头像/斗图表情包/动图/免抠素材/精选图集/花瓣精选/堆糖精选 11 个板块，2 列网格 + 换一换 + 查看更多 + 返回顶部；「查看更多」进入独立频道页（无搜索框） |
| **多图源搜索** | 7 个真实可用的图源：**全部（多源聚合）/ 堆糖（默认）/ 360 / 百度 / 必应 / 头条 / 花瓣**；另保留 Yandex |
| **GIF 动图** | coil-gif + AnimatedImageDecoder/GifDecoder，列表和预览都会播放，不只第一帧 |
| **明 / 暗主题** | 首页右上角一键切换，SharedPreferences 持久化，状态栏图标跟随 |
| **频道 / 模块** | 全部、手机壁纸、电脑壁纸、头像、表情、动图、免抠、图集、花瓣、堆糖 |
| **多图图集** | 堆糖专辑可展开 24+ 张图；花瓣画板给角标并跳转网页；列表显示「图集 N」角标 |
| **搜索 - 预览 - 下载链** | 搜索 → 瀑布流 → 全屏预览（横滑/缩放）→ 下载原图（**带百分比进度**）→ 相册 |
| 推荐流 | 12 个中文分类，双列瀑布流无限翻页 |
| 今日精选 | 必应每日壁纸公开接口，8 张 16:9 卡片 + 4K 原图 |
| 壁纸模块 | 手机壁纸（竖图）/ 电脑壁纸（横图）/ 光影壁纸（doiduoyi 113 张） |
| 下载兜底 | 原图 403/失效时自动退回备用地址重下一次 |
| 安全 | 不碰原 App 的私有后端、不伪造登录态、不绕付费墙 |

## 实机验证（Android 14 模拟器）

- 搜索 `cat` / `dog` / `fish`：全部、360、百度、必应、头条、花瓣、堆糖都实际出图
- 图集频道：6 个堆糖专辑，角标 `图集 456 / 837 / 541…`；点开加载 24 张，预览计数 `1/24`
- 壁纸：手机壁纸过滤出竖图 12+ 张；电脑壁纸 97 张横图；光影壁纸 `共 113 张 · 已加载 20 张`
- 下载：`/sdcard/Pictures/PicFlow/two_cat_figurines_sitting_on_top.jpg`（46 KB，MediaStore 写入）
- 提交搜索后 IME 自动收起（`fieldEnabled` + `WindowInsetsController.hide(ime)` 双保险）

## 图源现状

完整清单与「原 App 有、但公开接口已不可用」的对照见 [SOURCES.md](SOURCES.md)。

### 可用（已实测）

| 源 | 接口 | 关键点 |
| --- | --- | --- |
| 全部 | 360+百度+花瓣+堆糖并发 | 交错合并、去重、单源失败不影响整体 |
| 360 | `image.so.com/j?q=&pn=&rn=` | JSON；缩略图用 CDN `/sdr/_480_/` |
| 百度 | `image.baidu.com/search/acjson` | 必须先访问首页拿 `BAIDUID`，否则 `antiFlag:1`；`objURL` 用映射表解密 |
| 必应 | `cn.bing.com/images/async` | HTML 里 `m="{&quot;murl&quot;…}"`，反转义后取 JSON |
| 头条 | `so.toutiao.com/search?pd=atlas` | SSR HTML 里的 JSON 片段，按 `img_url` 窗口截取 |
| 花瓣 | `api.huaban.com/search` | `file.url` 是带 auth_key 的原图；`_fw236` 做缩略 |
| 堆糖 | `duitang.com/napi/blog/list/by_search` | CDN 防盗链，必须带 `Referer: https://www.duitang.com/`；`imageView2/2/w/480` 缩略 |
| Yandex | `yandex.ru/images/search` | 跨境慢，列表用 `viewerData.thumb.url` |
| 图集 | `duitang.com/napi/album/list/by_search` + `/napi/vienna/blog/by_album` | 专辑封面 → 展开多图 |

### 不可用（没有假装实现）

| 原 App 渠道 | 实测结果 | 原因 |
| --- | --- | --- |
| 搜狗 / 搜狗以图搜图 | `{"status":1,"info":"forbid"}`，wap 接口 410 | 需要登录 cookie / 风控 |
| 微博 | 302 到 `passport.weibo.com/sso/signin` | 登录墙 |
| 夸克 | 私有接口 + 签名 | 无法公开调用 |
| Pixiv | `app-api.pixiv.net` 无 token 403；直连超时 | 需要 OAuth token / 网络 |
| Unsplash | `unsplash.com/napi/search` 401 | 需要 client_id |
| B 站图文 | `api.bilibili.com/x/web-interface/search/type` 403 | 需要 WBI 签名 / cookie |
| 热门推荐 / 动态 / 全网综合 / 最新 / 超清壁纸 / AI 搜图 / 动态壁纸 / 图文专栏 | 走原 App 私有聚合后端（`bizhi.soutushenqi.com` 等） | 带账号态与签名，**不在本项目复刻范围** |

原 App 的「频道」是用私有接口切不同数据视图。本项目用公开源 + 规则过滤复刻入口：
手机壁纸 = 竖图过滤，电脑壁纸 = 横图过滤，头像/表情 = 方形过滤，动图 = GIF 过滤，
免抠 = PNG/透明关键词，图集 = 堆糖专辑，花瓣/堆糖 = 对应源。数据不是伪造的，
只是来源换成了公开接口。

## 架构与踩坑（仍然有效）

### 分页：为什么曾经只能刷出 20 张

1. Yandex touch 版每页 20 条；
2. `endReached` 用 `size < PAGE_SIZE(30)` 判断，20 < 30 → 第一页就「没有更多」。

现在阈值是 `MIN_PAGE_ITEMS(8)`，加载更多由 `snapshotFlow` 监听真实滚动位置触发。

### 搜索页整页空白的两个真 bug

1. **把协程取消当网络错误**：`catch (Exception)` 连 `CancellationException` 一起吃掉，
   旧请求在 `finally` 里把新请求的 `loading` 关掉。修法：取消原样抛出 + 请求世代号 `gen`。
2. **瀑布流被条件卸载**：`if (items.isEmpty()) 热搜标签 else 瀑布流`，任何失败都表现为
   「图片出不来」。修法：瀑布流常驻，空态/错误态交给列表内部表达。

### 网络层

`Http.get` 用 `enqueue + suspendCancellableCoroutine`，取消即 `call.cancel()`。
2.0 增加：

- **内存 CookieJar**：百度 `BAIDUID`、花瓣/堆糖的部分 cookie 自动带上
- **自定义 Header**：堆糖 CDN 必须带 Referer，否则 403
- **流式下载**：`Http.download()` 每 64KB 回调，写临时文件再入相册，不把大图读进堆

### 内存

- 列表只解码 480/720px 缩略图（360 `/sdr/`、堆糖 `imageView2`、花瓣 `_fw236`、COS `imageMogr2`）
- 预览 `ImageRequest.size(屏宽, 屏高)` 封顶，避免无限约束按原图解码
- 设壁纸先 `inSampleSize` 降采样
- 卡片图片 `onSuccess` 后停掉呼吸动画

### UI 约定

- 固定高度输入框不要用 M3 `TextField`：用 `BasicTextField` + `decorationBox`（见 `SearchField`）
- 颜色只用 `Theme.kt` 常量
- 文案硬编码中文

## 目录

```
app/src/main/java/com/picflow/app/
├── MainActivity.kt          // 单 Activity，三 Tab + 预览浮层
├── PicFlowApp.kt            // Coil 并发/缓存预算
├── data/
│   ├── PicItem.kt           // 统一图片模型（含 referer / galleryId / isGif）
│   ├── Http.kt              // OkHttp + CookieJar + 流式下载
│   └── Sources.kt           // 所有图源、频道、图集、聚合
├── ui/
│   ├── Theme.kt
│   ├── FeedViewModel.kt     // 分页状态机（source + channel + 世代号）
│   ├── HomeViewModel.kt     // 首页多板块加载（每个板块独立 loading/error）
│   ├── HomeScreen.kt        // 多板块首页（横滑预览 + 更多跳转）
│   ├── Components.kt        // 瀑布流、卡片（图集/GIF 角标、三态兜底）
│   ├── DiscoverScreen.kt    // 必应精选 + 频道入口 + 分类
│   ├── WallpaperScreen.kt   // 壁纸模块源码（底部 Tab 已移除，入口改到首页板块/频道页）
│   ├── SearchScreen.kt      // 图源 + 频道 + 搜索框
│   └── DetailScreen.kt      // 预览/缩放/图集展开/下载进度
└── util/Saver.kt            // 相册写入（进度）、壁纸、分享
```

## 编译

AGP 8.7.3 / Gradle 8.9 / Kotlin 2.0.21 / JDK 17 / compileSdk 35。

```bash
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` 的 `sdk.dir` 指向本机 SDK。

## 说明

- 图源是第三方公开接口，仅供个人学习/自用；图片版权归原作者，请勿商业分发。
- 不在这个工程里加登录、付费墙或破解逻辑——它不是为此设计的。
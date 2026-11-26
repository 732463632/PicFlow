# 交接说明 · 拾图 PicFlow 2.0

> 给接手这个工程的 agent / 开发者：**先读完这一页**，再动代码。
> 原「搜图神器」APK 的图源还原与迁移对照在 [`SOURCES.md`](SOURCES.md)；
> 功能与实测结论在 [`README.md`](README.md)。

---

## 0. 三十秒版本

一个纯本地的 Android 图片浏览 / 搜索 / 下载 App，Kotlin + Jetpack Compose，单 Activity、
两个 Tab（发现 / 搜索）+ 全屏预览浮层，支持明 / 暗主题切换。无登录、无会员、无广告、无内购、无自建后端，
所有数据来自第三方**公开免鉴权**接口。

| 项 | 值 |
| --- | --- |
| 包名 / 应用名 | `com.picflow.app` / 拾图 |
| 版本 | versionCode 8 · versionName 2.6（仅 debug 构建，未配 release 签名） |
| 技术栈 | AGP 8.7.3 · Gradle 8.9 · Kotlin 2.0.21 · Compose BOM 2024.10.01 · JDK 17 |
| SDK | compileSdk 35 / minSdk 24 / targetSdk 34 |
| 第三方库 | Coil 2.7.0、OkHttp 4.12.0、kotlinx-coroutines 1.8.1（**没有** Room / Hilt / Retrofit） |
| 代码量 | 18 个 Kotlin 文件，约 4600 行 |
| 当前状态 | 可运行、可编译；2 列网格多板块首页（全部板块默认堆糖源 + 4 Tab + 换一换 + 独立频道页 + 返回顶部）+ GIF 动图 + 7 个公开图源 + 图集 + 下载进度均实机验证 |

**这个工程不允许被改成"破解版"**：它的存在前提是不碰任何付费墙、不伪造账号态、不复用私有后端。
详见第 8 节。

---

## 1. 包内有什么

```
PicFlow/
├── HANDOVER.md              ← 你正在读的
├── README.md                ← 功能清单 + 图源现状 + 踩坑记录
├── SOURCES.md               ← 原 APK 的 30 个 Tab / 6 个站点与迁移对照
├── app/src/main/            ← 全部源码 + 资源
├── gradle/wrapper/
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

不含 `app/build/`、`.gradle/`、`.kotlin/`（构建产物与缓存）。

---

## 2. 五分钟跑起来

### 前置

- JDK 17 或以上（AGP 8.7 要求）
- Android SDK，且 `compileSdk 35` 平台包已安装

### 方式 A：Android Studio

1. `File → Open` 选含 `settings.gradle.kts` 的根目录
2. Sync，然后 Run

### 方式 B：命令行

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.picflow.app/.MainActivity
```

首次构建 2–4 分钟（下载依赖）；之后增量 10–30 秒。

---

## 3. 代码地图

包根：`app/src/main/java/com/picflow/app/`

| 文件 | 职责 | 改这里的场景 |
| --- | --- | --- |
| `MainActivity.kt` | 单 Activity；三 Tab + 预览浮层；频道跳转 | 加 Tab、改导航 |
| `PicFlowApp.kt` | Coil 并发/缓存预算 | 调加载速度、内存 |
| `data/PicItem.kt` | 统一图片模型：`thumbUrl`/`fullUrl`/`referer`/`galleryId`/`isGif` | 加字段 |
| `data/Http.kt` | OkHttp + 内存 CookieJar + 自定义 Header + 流式下载 | 加 Header、代理、超时 |
| `data/Sources.kt` | **所有图源**、频道、图集、聚合、缓存 | 加图源、修解析（改得最多） |
| `ui/FeedViewModel.kt` | 分页状态机：`source` + `channel` + 世代号 + 预取 | 改分页逻辑 |
| `ui/HomeViewModel.kt` | 首页多板块：每个板块独立加载/失败重试 | 加/减首页板块 |
| `ui/HomeScreen.kt` | 多板块首页：2 列网格、4 Tab、换一换、查看更多、返回顶部 | 改首页样式 |
| `ui/ChannelScreen.kt` | 首页「查看更多」进入的独立频道页（无搜索框，强制刷新） | 改频道页 |
| `ui/AlbumScreen.kt` | 点「套图」卡片进入的套图浏览页（双列网格、分页） | 改套图页 |
| `ui/AlbumViewModel.kt` | 套图数据：按 galleryId 分页加载 albumPhotos | 改套图加载 |
| `ui/Components.kt` | `PicWaterfall`、`PicCard`（图集/GIF 角标、三态兜底） | 改列表外观 |
| `ui/DiscoverScreen.kt` | 必应精选 + 频道入口 + 12 分类 | — |
| `ui/WallpaperScreen.kt` | 壁纸模块源码（底部 Tab 已移除，入口在首页板块/频道页） | 参考或复用 |
| `ui/Theme.kt` | 明 / 暗两套调色板 + CompositionLocal（`Ink/Surface1/Accent…` 自动取值） | 改主题、加色 |
| `ui/SearchScreen.kt` | 搜索框 + 图源行 + 频道行 + 常驻瀑布流 | 改搜索交互 |
| `ui/DetailScreen.kt` | 预览 pager + 缩放 + 图集展开 + 下载进度 | 改手势、加操作 |
| `util/Saver.kt` | 相册写入（流式+进度）、设壁纸、分享 | 加保存逻辑 |

### 三个 ViewModel 实例

```kotlin
val searchVm: FeedViewModel = viewModel(key = "search")   // 搜索页
val homeVm: HomeViewModel = viewModel()                  // 首页多板块
val channelVm: FeedViewModel = viewModel(key = "channel") // 查看更多频道页
```

进程被杀就全丢（没有 SavedStateHandle / 数据库）。这是最明显的缺口，见第 7 节。

---

## 4. 数据源规格（改之前必读）

所有图源在 `data/Sources.kt`。加新源只需要写「query + page → List<PicItem>」并挂进 `search()`。

### 4.1 全部（聚合）

并发抓 360 / 百度 / 花瓣 / 堆糖，按轮次交错合并，去重，最多 64 条。
单源失败 `runCatching` 吃掉；四个全挂才抛 `IOException`。

### 4.2 360

```
GET https://image.so.com/j?q=<urlencoded>&pn=<page*30>&rn=30&src=srp
```

JSON `list[]`：`imgkey` + `https`(CDN host) 拼原图；`width`/`height` 是字符串。
缩略图用 `/sdr/_480_/<imgkey>`。过滤 `width < 300`。

### 4.3 百度

```
GET https://image.baidu.com/
GET https://image.baidu.com/search/acjson?tn=resultjson_com&ipn=rj&word=…&pn=<page*30>&rn=30…
```

- 必须先访问首页拿 `BAIDUID`，否则返回 `{"antiFlag":1,"message":"Forbid spider access"}`。
  `Http` 的 CookieJar 自动保存；失败时把 `baiduCookieReady = false`，下次重新预热。
- `objURL` 是 `ipprf_z2C$qAzdH3F…` 混淆串，`decodeBaiduUrl()` 用映射表解密，
  协议头会变成 `kiit(s)`，按末尾是否有 `s` 还原 http/https。
- 原图可能指向已失效外站，`fallbackUrl` 存 750px 的 `middleURL`，卡片与下载都会兜底。
- `is_gif` → `isGif`。

### 4.4 必应图片

```
GET https://cn.bing.com/images/async?q=…&first=<page*35+1>&count=35&mmasync=1
```

HTML 里每项：`m="{&quot;murl&quot;:&quot;…&quot;,&quot;turl&quot;:…}"`。
先 `&quot;`/`&amp;` 反转义，再 `JSONObject`。`mw/mh` 通常不存在 → `sizeKnown=false`。

### 4.5 头条

```
GET https://so.toutiao.com/search?keyword=…&pd=atlas&dvpf=pc&aid=4916&page_num=<page>
```

服务端渲染 HTML，JSON 片段形如
`{"id":"…","img_url":"…","img_small_url":"…","width":400,"height":400}`。
按 `"img_url"` 逐个匹配，再在后续 1200 字符窗口里取 small/尺寸/标题。
**注意**：`cat` 会命中品牌 CAT（挖掘机），这是头条搜索本身的词义歧义。

### 4.6 花瓣

```
GET https://api.huaban.com/search?q=…&sort=date&page=<page+1>&per_page=20
GET https://api.huaban.com/search/boards?q=…&page=<page+1>&per_page=10
```

`pins[].file.url` 是带 `auth_key` 的原图直链；缩略图 `https://gd-hbimg.huaban.com/<key>_fw236`。
`board.board_id/pin_count` → `galleryId="hb:<id>"`，卡片显示「图集 N」。
画板内页 `/boards/{id}/pins` 现在 405（签名调用），详情页点「图集」会提示去网页看。

### 4.7 堆糖

```
GET https://www.duitang.com/napi/blog/list/by_search/?kw=…&start=<page*24>&limit=24
GET https://www.duitang.com/napi/album/list/by_search/?kw=…&start=<page*20>&limit=20
GET https://www.duitang.com/napi/vienna/blog/by_album/?album_id=…&start=<page*30>&limit=30
```

- 图片 CDN `dtstatic.com` **有防盗链**：Coil / 下载都必须带 `Referer: https://www.duitang.com/`，
  否则 403。`PicItem.referer` + `Http.refererFor()` 统一处理。
- 缩略图用 `?imageView2/2/w/480`（646KB → 295KB）。
- 专辑：`covers[0]` 做封面，`galleryId="dt:<id>"`；详情页点「图集」加载 `/napi/vienna/blog/by_album`。

### 4.8 Yandex（保留 1.0）

```
GET https://yandex.ru/images/search?text=…&p=<page>
```

结果页没有 JSON 接口，数据以 HTML 转义 JSON 内嵌在 `entities`：先实体反转义，再括号配对扫描。
列表用 `viewerData.thumb.url`（12–22KB），预览/下载用 `preview` 里最大档。
`&w=600` 会被 CDN 忽略，别以为能现压小图。跨境慢，8 秒后提示「切到 360」。

### 4.9 必应每日 / doiduoyi 壁纸

```
GET https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=zh-CN
GET https://game-server.doiduoyi.com/dt/wallpaper/page?pageIndex=<page+1>&pageSize=20
```

doiduoyi：`pageIndex` 1 起；`thumbUrl` 其实是原图，列表加 `?imageMogr2/thumbnail/720x`；
尺寸不返回，`sizeKnown=false`，详情页按需 `?imageInfo`。

---

## 5. 架构硬约束（别"顺手优化"掉）

1. **`catch (CancellationException) { throw e }` 必须在所有协程 catch 之前。**
   协程取消不是网络错误。

2. **`FeedViewModel.gen` 世代号不能省。**
   每次请求 `++gen`，状态写入前比对；否则旧请求的 `finally { loading = false }` 会关掉新请求。

3. **`Http` 必须 `enqueue` + `suspendCancellableCoroutine`。**
   取消时 `call.cancel()`。

4. **瀑布流必须常驻，不能按 `items.isEmpty()` 条件挂载。**

5. **分页触发用 `snapshotFlow` 监听真实滚动位置。**

6. **预览手势用 `awaitEachGesture` 自己判。**
   1x 单指不消费（交给 Pager）；双指或已放大才消费。

7. **图片一律显式给尺寸约束。**
   列表有 `aspectRatio`，预览 `size(屏宽, 屏高)`，设壁纸 `inSampleSize`。

8. **堆糖图片必须带 Referer。**
   漏了就是整页 403 灰块。

9. **百度搜索前必须先拿 cookie。**
   直接打 acjson 一定 `antiFlag:1`。

---

## 6. 已知问题与雷区

### 6.1 脆弱点

| 位置 | 风险 | 表现 |
| --- | --- | --- |
| 百度 `decodeBaiduUrl` | 映射表/前缀变化 | 原图地址错，卡片退回 `middleURL`（不会白屏） |
| 百度 cookie | 过期 | 抛「触发反爬校验」，切 360 |
| 头条 HTML 结构 | 改版 | 静默空列表 |
| 必应 `m` 属性 | 改版 | 静默空列表 |
| 花瓣 `_fw236` | 改参数 | 缩略图退回 auth_key 原图（慢，但能看） |
| 花瓣画板内页 | 405 | 图集按钮 toast 提示去网页 |
| 堆糖 `imageView2` | 关闭 | 缩略图退回原图 |
| doiduoyi | 下架模块 | 抛错，界面有提示 |

### 6.2 性能

- 堆糖原图 1–2MB，已用 `imageView2/2/w/480`；花瓣 `_fw236` 仍可能偏大。
- 百度原图指向外站，跨境/失效会慢；卡片三态兜底（thumb → full → fallback）。
- 聚合首屏会并发 4 个请求；慢网下等待时间取决于最慢源。
- Yandex 跨境 10–30 秒，这是网络现实，不是代码 bug。

### 6.3 内存

Coil 内存缓存 = min(堆 15%, 48MB)，磁盘 200MB；列表只解码 480/720px；
预览 `size()` 封顶；设壁纸降采样；卡片 `onSuccess` 后停动画。

### 6.4 UI 约定

- 固定高度输入框不要用 M3 `TextField`，用 `BasicTextField` + `decorationBox`。
- 颜色只用 `Theme.kt` 常量。
- 文案硬编码中文，没有多语言。
- 搜索提交后收起 IME 用了三层：`fieldEnabled=false` 120ms、`WindowInsetsController.hide(ime)`、
  `InputMethodManager.hideSoftInputFromWindow`。只 clearFocus 不够。

### 6.5 调试命令

```bash
# 模拟器（本机 AVD：poc34）
~/AppData/Local/Android/Sdk/emulator/emulator.exe -avd poc34 \
  -no-snapshot-load -no-boot-anim -gpu swiftshader_indirect -no-audio

# 截图：PowerShell 直接用 > 会损坏 PNG，用 cmd 重定向
cmd /c "adb exec-out screencap -p > shot.png"

# 内存
adb shell dumpsys meminfo com.picflow.app | grep -E "Java Heap|Native Heap|TOTAL PSS"

# 崩溃 / 图片加载失败
adb logcat -d | grep -E "FATAL|AndroidRuntime|load fail" | tail -30

# 清掉搜索缓存重测
adb shell pm clear com.picflow.app

# UI 坐标（Compose 节点有 text / content-desc）
adb shell uiautomator dump /sdcard/ui.xml
adb pull /sdcard/ui.xml
```

**注意**：`pm clear` 后立刻 `am start` 偶发 `Process … failed to attach` 黑屏，
等 2 秒或 `am force-stop` 再启动即可。

---

## 7. 明确的缺口（接手可以做的）

1. **收藏 / 历史** —— 没有持久化。建议 Room 或 DataStore + 详情页心形按钮 + 「我的」Tab。
2. **图集分页** —— 详情页展开图集只取第一页 30 张；`duitang` 有 `next_start`，可以继续加载。
3. **花瓣画板内页** —— 405，需要签名；如果找到公开替代（例如 huaban 网页 SSR 解析）可补。
4. **release 构建** —— 没有 `signingConfig`，`isMinifyEnabled = false`。
5. **测试** —— 零单测。最容易做的是 `Sources` 解析：固定 HTML/JSON fixture 断言条数与字段。
6. **以图搜图** —— 需要上传/鉴权，和当前公开接口边界不同，应单独立项。
7. **targetSdk 34 → 35** —— 注意 Android 15 edge-to-edge（`MainActivity` 已手动处理）。

---

## 8. 边界：不要做的事

- **不要**加绕过付费墙 / 会员校验 / 内购破解的逻辑。
- **不要**伪造登录态、复用任何 App 的私有后端（原 App 的 `bizhi.soutushenqi.com`、
  `acg.soutushenqi.com`、`community-backend.soutushenqi.com` 带账号态与签名，不可用）。
- **不要**把第三方公开接口说成"官方 API"，它们无 SLA、随时可能变、随时可能限流。
- 图片版权归原作者。这个 App 适合**个人自用/学习**，不要商业化分发，不要在应用商店上架。

---

## 9. 交接自检清单

- [ ] `./gradlew assembleDebug` 成功
- [ ] 三个 Tab：发现 / 壁纸 / 搜索
- [ ] 发现页（首页）：一屏多个板块横向预览；向下滚动依次出现头像/表情/动图/免抠/图集/花瓣精选/堆糖精选
- [ ] 首页点某板块图片能进预览；点板块标题「查看更多」进入独立频道页（无搜索框），返回后再点别的板块不会残留上一个频道
- [ ] 从频道页点图预览后，按一次返回回到该频道页（不是直接回首页），再按一次才回首页
- [ ] 预览页顶部没有黑色渐变阴影，只有底部操作栏有阴影
- [ ] 首页除「今日精选（必应）」外，各板块图片都来自堆糖
- [ ] 搜索页默认图源是堆糖，搜 `cat` 正常出图
- [ ] 点「精选图集」里的卡片，进入**套图浏览页**（双列网格、标题专辑名、已加载 N 张），再从套图页点图进预览；返回依次是 预览 → 套图页 → 图集频道 → 首页
- [ ] 「动图」频道里的 GIF 会动（不是只显示第一帧）
- [ ] 发现页：必应横滑条有图，各板块能加载
- [ ] 壁纸页：手机壁纸是竖图、电脑壁纸是横图、光影壁纸显示「共 113 张」
- [ ] 搜索页：输 `cat` 回车，键盘收起，全部源出图
- [ ] 切 360 / 百度 / 必应 / 头条 / 花瓣 / 堆糖，各自出图
- [ ] 切「图集」频道：出现带「图集 N」角标的堆糖专辑
- [ ] 点专辑 → 预览 → 点「图集」→ 计数变成 `1/24`
- [ ] 预览：横滑翻页、双击放大、再双击复位
- [ ] 下载：按钮显示百分比，`adb shell ls /sdcard/Pictures/PicFlow/` 有新文件
- [ ] 设壁纸：`dumpsys wallpaper` 的 id 变化
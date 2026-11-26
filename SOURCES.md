# 原「搜图神器」图源清单与迁移对照

> 原工程源码已损坏，只留下 `搜图神器.apk`（versionName 5.5.9，
> `com.example.administrator.searchpicturetool`）。本文件是从 APK 里还原出来的图源清单，
> 以及 PicFlow 2.0 的对应实现。

## 怎么还原的

1. 解包 APK，读 `assets/default_srarch_tab_info.json`：搜索页的 30 个 Tab 类型（`SEARCH_*`）。
2. 读 `assets/default_site.json`：6 个「站点」渠道（PIXIV / ArtStation / Unsplash / KonaChan /
   Pexels / AnimePicture）。
3. 解析 `classes*.dex` 的字符串表与类方法常量，定位每个渠道的请求地址；
   关键类集中在 `com.wander.android.searchpicturetool.search.*`、`tab.*`、`model.*`。
4. 对每个候选接口做真实请求验证（2026-11），只保留能公开访问的。

还原出的接口（节选）：

```
http://image.baidu.com/search/acjson            # 百度图片
http://image.baidu.com/wiseshitu                # 百度以图搜图
https://image.so.com/j                          # 360 图片
https://pic.sogou.com/risapi/wap/ris            # 搜狗
https://so.toutiao.com/search                   # 头条图集
https://m.weibo.cn/api/container/getIndex       # 微博
https://api.huaban.com                          # 花瓣
https://www.duitang.com/napi/blog/list/by_search/
https://www.duitang.com/napi/album/list/by_search/
https://app-api.pixiv.net/v1/search/illust      # Pixiv
https://unsplash.com/napi/search/photos         # Unsplash
https://cn.bing.com/images/async                # 必应
https://bizhi.soutushenqi.com/                  # 原 App 私有壁纸后端（未使用）
https://acg.soutushenqi.com/                    # 原 App 私有图集后端（未使用）
```

## 30 个搜索 Tab → PicFlow 对应

| 原 Tab（`type`） | 原实现 | PicFlow 2.0 |
| --- | --- | --- |
| 全部 `SEARCH_ALL` | 私有聚合 | 「全部」源：360+百度+花瓣+堆糖并发交错 |
| 热门推荐 `SEARCH_ALIYUN_COMMON` | 私有推荐 | 发现页「精选」+ 12 分类（360） |
| 热门动态 `SEARCH_DYNAMIC` | 私有动态 | 未复刻（需要账号态） |
| 全网综合 `SEARCH_MIX_SEARCH` | 私有聚合 | 「全部」源 |
| 全网最新 `SEARCH_MIX_SEARCH_NEW` | 私有聚合 | 「全部」源（sort=date） |
| 花瓣综合 `SEARCH_HUA_BAN` | 花瓣 | ✅ 花瓣源 |
| 花瓣最新 `SEARCH_HUA_BAN_NEW` | 花瓣 | ✅ 花瓣源（sort=date） |
| 堆糖综合 `SEARCH_DUI_TANG` | 堆糖 | ✅ 堆糖源 |
| 堆糖最新 `SEARCH_DUI_TANG2` | 堆糖 | ✅ 堆糖源 |
| 手机壁纸 `SEARCH_SELF_SUPPORT_PHONE_WRAPPER` | 私有壁纸 | ✅ 壁纸页「手机壁纸」竖图过滤 |
| 超清壁纸 `SEARCH_CHAO_QING_WALLPAPER` | 私有壁纸 | ✅ 壁纸页（大图源） |
| 电脑壁纸 `SEARCH_PC_PAPER` | 私有壁纸 | ✅ 壁纸页「电脑壁纸」横图过滤 |
| 热门图集 `SEARCH_HUA_BAN_BOARD` | 花瓣画板 | ✅ 图集角标 + 网页入口 |
| 推荐图集 `SEARCH_HUA_BAN_BOARD_RECOMMEND` | 花瓣画板 | ✅ 同上 |
| 最新图集 `SEARCH_HUA_BAN_BOARD_NEW` | 花瓣画板 | ✅ 同上 |
| 精选特集 `SEARCH_DUI_TANG_BOARD` | 堆糖专辑 | ✅ 「图集」频道（堆糖专辑） |
| AI 搜图 `SEARCH_AI_SEARCH` | 私有 AI | 未复刻（私有模型） |
| 横图 `SEARCH_SELF_SUPPORT_COVER` | 私有过滤 | ✅ 电脑壁纸（横图） |
| 头像 `SEARCH_AVATAR` | 私有过滤 | ✅ 「头像」频道（方形过滤） |
| 表情 `SEARCH_MEME` | 私有过滤 | ✅ 「表情」频道 |
| 动图 `SEARCH_GIF_IMAGE` | 私有过滤 | ✅ 「动图」频道（GIF 过滤） |
| 免抠 `SEARCH_TRANSPARENT_IMAGE` | 私有过滤 | ✅ 「免抠」频道（PNG/透明） |
| 搜狗 `SEARCH_SOU_GOU` | 搜狗 | ❌ 接口 `forbid` / 410，需登录 |
| 微博 `SEARCH_WEI_BO` | 微博 | ❌ 302 登录墙 |
| 百度 `SEARCH_BAI_DU3` | 百度 | ✅ 百度源（objURL 解密） |
| 夸克 `SEARCH_QUARK` | 夸克 | ❌ 私有签名 |
| 360 `SEARCH_360` | 360 | ✅ 360 源 |
| 平板 `SEARCH_PAD__IMAGE` | 私有过滤 | ✅ 横图/电脑壁纸（近似） |
| 方图 `SEARCH_SQUARE` | 私有过滤 | ✅ 头像/表情（方形过滤） |
| 免版权 `SEARCH_ROYALTY_FREE_WALLPAPER` | Unsplash/Pexels | ❌ 需要 client_id（401） |
| 动态壁纸 `SEARCH_VIDEO` | 私有视频 | 未复刻（视频源） |
| 精选图集 `SEARCH_ALBUM_ATLAS` | 私有图集 | ✅ 堆糖专辑 |
| 图文专栏 `SEARCH_BILI_GRAPHIC` | B 站 | ❌ 403（WBI 签名） |
| 更多渠道 `SEARCH_WEB` | WebView 站点 | ✅ `default_site.json` 里的 6 个站点可在浏览器打开 |

## 6 个站点渠道

| 站点 | PicFlow |
| --- | --- |
| PIXIV | ❌ token / 网络不可达 |
| ArtStation | 未接入（可浏览器） |
| Unsplash | ❌ 401 |
| KonaChan | 未接入（可浏览器） |
| Pexels | ❌ 需要 API key |
| AnimePicture | 未接入（可浏览器） |

## 明确未做的事

- 没有调用 `bizhi.soutushenqi.com` / `acg.soutushenqi.com` / `community-backend.soutushenqi.com`
  等原 App 私有后端（带账号态与签名）。
- 没有复刻会员、付费、AI 绘图、以图搜图上传、动态壁纸视频等依赖私有服务的能力。
- 没有伪造任何登录态。

如果后续要补「以图搜图」，公开可用的路线是百度 `wiseshitu` 或 Bing Visual Search，
都需要额外上传/鉴权，和当前「公开免鉴权接口」的边界不同，应单独立项。
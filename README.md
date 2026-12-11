# cloudMusic

[![Build APK](https://github.com/user175-ui/cloudMusic/actions/workflows/build-apk.yml/badge.svg)](https://github.com/user175-ui/cloudMusic/actions/workflows/build-apk.yml)
[![GitHub Release](https://img.shields.io/github/v/release/user175-ui/cloudMusic?display_name=tag&color=black)](https://github.com/user175-ui/cloudMusic/releases)
![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--35)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.0-7F52FF?logo=kotlin&logoColor=white)

一款基于 **Kotlin + Jetpack Compose + Media3** 构建的纯净 Android 原生网易云音乐第三方客户端。采用 **Apple WWDC 2025 Liquid Glass（液态玻璃）** 视觉设计与黑白极简图标，客户端直连网易云官方接口（**无需自建后端服务，安装即用**），彻底去除原版开屏广告、直播、播客、社区与商城等冗余入口，回归纯粹听歌体验。

## 下载安装

前往 [**GitHub Releases**](https://github.com/user175-ui/cloudMusic/releases) 页面下载最新版本的 `cloudMusic-v*.apk` 安装即可（要求 Android 8.0 及以上系统，推荐 Android 13+ 以获得完整 GPU 液态玻璃折射效果）。

## 核心特性

- **Liquid Glass 液态玻璃美学**
  - 集成 [`Kyant0/AndroidLiquidGlass`](https://github.com/Kyant0/AndroidLiquidGlass)（`io.github.kyant0:backdrop`），在 Android 13+ 上通过 GPU AGSL 着色器实现实时背景采样、边缘透镜折射与色散高光；Android 8.0–12 自动平滑降级为半透毛玻璃质感。
  - 支持**深色暗夜 / 浅色冰透**双主题实时切换、专辑封面动态取色流体背景（静止零重绘优化）及可开关的冷启动手写流光动画。
- **四图标果冻水滴导航栏**
  - 底部纯图标导航按「**心动 → 发现 → 搜索 → 音乐库**」排列，支持点击液态水滴放大弹簧回弹与手势左右拖拽实时形变吸附。
- **启动直达「心动」无限推歌**
  - 冷启动默认进入独立「心动」整页，融合**心动模式 + 私人漫游**双推荐流无限下拉续播，与全屏播放页共用统一的经典黑胶/歌词视觉模板与大圆角防误触播控。
- **全功能沉浸播放与后台控制**
  - 支持旋转黑胶封面与**逐字卡拉 OK 歌词 / 双语翻译 / 罗马音**切换（支持译文开关与点击歌词行跳转进度）。
  - 支持**超清母带 / 沉浸环绕声 / 高清臻音 / Hi-Res / 无损 SQ / 极高 HQ / 标准**全七档音质切换与离线下载，内置 **5 段图形均衡器**与**定时关闭**。
  - **全功能互动评论区与三级缓存**：支持**最热 / 最新**评论切换、游标分页无限滚动加载、**楼中楼回复浏览与分页**、单条评论乐观点赞、发表歌曲评论与回复楼主/层主；内置「切歌预取（L0）+ 会话级分页 LRU 内存缓存（L1）+ 磁盘首屏快照 SWR 刷新（L2）」三级缓存，切歌点开即秒显、切 Tab 不丢进度。
  - 支持红心收藏、相似歌曲一键接力、真随机洗牌、播放队列持久化、无版权/异常曲目自动容错预载与跳过。
  - 基于 Media3 `MediaSessionService` 实现后台常驻播放，完整支持**系统通知栏、锁屏媒体卡片与蓝牙耳机**上下首切歌，并可开启**与其他应用同时播放**（不抢占游戏或视频音频焦点）。
- **发现、全维搜索与歌单管理**
  - **发现页**：提供轮播 Banner、推荐卡片流、每日推荐单曲、新歌速递、排行榜与精选推荐歌单。
  - **搜索页**：支持**单曲 / 歌手 / 歌单**三路并发搜索、本地搜索历史与网易云实时热搜榜；支持深入浏览**歌手主页**（热门单曲、简介、专辑列表）与**专辑详情页**。
  - **音乐库**：集中管理我喜欢的音乐、自建歌单与收藏歌单（支持**新建歌单、删除自建歌单、收藏/取消收藏歌单、将歌曲添加或移出歌单**），并提供云端听歌排行、最近播放（云端 300 首融合同步）与本机今日/累计听歌时长统计。
- **多级页面/评论缓存与动态边播边存**
  - **两级页面缓存 + 三级评论缓存**：采用内存 LRU / `ConcurrentHashMap` + 磁盘 JSON 快照，切换页面零闪烁、冷启动秒级恢复上次快照并后台静默刷新；评论快照自动按上限淘汰旧文件防止磁盘膨胀。
  - **动态边播边存与离线下载**：支持单曲离线下载管理，边播边存缓存支持运行期动态切换 **512 MB / 1 GB / 3 GB / 5 GB** 四档 LRU 容量上限（无需重启实时生效）与一键清理。
- **零配置直连与多方式登录**
  - 客户端内置网易云 `weapi` / `eapi` 加密与持久化 Cookie 存储，支持**二维码扫码登录**（可一键保存二维码至系统相册供本机网易云扫码）、**`MUSIC_U` Cookie 导入**兜底及免登录游客浏览。

## 技术栈

| 模块 | 技术选型 |
| :--- | :--- |
| 语言与编译环境 | Kotlin `2.3.0`、AGP `8.10.0`、Gradle `8.14.2`、JDK `17`（`minSdk 26` / `targetSdk 35`） |
| 界面与视觉动效 | Jetpack Compose（Material 3）、`io.github.kyant0:backdrop:1.0.3`、AndroidX Palette、Coil 3 |
| 音频播放与缓存 | AndroidX Media3 `1.6.1`（ExoPlayer、`MediaSessionService`、`SimpleCache` 动态 LRU 淘汰） |
| 网络与加密通信 | OkHttp `4.12.0`、Kotlinx Serialization JSON、自研 `weapi`/`eapi` 加密客户端、ZXing 二维码 |
| 本地持久化 | Room `2.7.1`（KSP）、DataStore Preferences、内存 + 磁盘双级页面快照缓存 |

## 目录结构

```text
app/src/main/java/com/cloudpulse/music/
├── data/
│   ├── api/            # 网易云 weapi/eapi 加密、接口客户端、双语 LRC 歌词解析与持久化 Cookie
│   ├── local/          # Room 数据库、DataStore 偏好、动态 LRU 音频缓存、离线下载与两级页面缓存
│   ├── model/          # 单曲、歌手、专辑、歌单、评论与音质等核心数据模型
│   └── MusicRepository.kt
├── player/
│   ├── EqualizerAudioProcessor.kt  # 5 段图形均衡器音频处理管线
│   ├── PlaybackQueueLogic.kt       # 真随机洗牌与队列容错调度逻辑
│   ├── PlaybackService.kt          # 后台媒体会话服务（通知栏/锁屏卡片、蓝牙播控、音频焦点共存）
│   └── PlayerController.kt         # 播放队列、心动/漫游无限续流、预载容错与定时关闭编排
└── ui/
    ├── components/     # Liquid Glass 修饰符、果冻水滴导航栏、逐字卡拉 OK 歌词、均衡器面板与流体背景
    ├── screens/        # 心动页、发现页、搜索页、歌手/专辑详情、音乐库、全屏播放页（含评论与楼中楼）、登录与设置页
    ├── theme/          # 深浅双色液态玻璃主题与封面主色提取
    └── CloudPulseRoot.kt
```

## 构建与发布

- **本地构建**
  1. 安装 **JDK 17** 与 **Android SDK 35**（可直接通过 Android Studio 打开本工程）。
  2. 运行单元测试：`gradle testDebugUnitTest`
  3. 打包安装包：`gradle assembleDebug`（产物位于 `app/build/outputs/apk/debug/app-debug.apk`）
- **GitHub Actions 自动构建与 Release**
  - 推送代码至 `main` / `master` 分支或手动触发 `Build CloudPulse Android APK` 工作流，将自动执行单元测试并在 Artifacts 中生成 `cloudmusic-apk`。
  - 推送 `v*` 版本标签（例如 `git tag v2.2.0 && git push origin v2.2.0`）时，工作流将自动打包 `cloudMusic-v*.apk` 并发布至 GitHub Releases。

## 免责声明

本项目仅供 Android 原生开发（Kotlin / Jetpack Compose / Media3 / AGSL 着色器）技术学习与交流使用，不提供任何商业服务。项目内涉及的所有音频、封面、歌词等数据版权均归网易云音乐及相关版权方所有，请支持正版音乐。

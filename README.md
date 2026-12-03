# 云澜音乐 CloudPulse

一款基于 **Kotlin + Jetpack Compose + Media3** 开发的 Android 原生网易云音乐第三方客户端。采用 **Apple WWDC 2025 Liquid Glass（液态玻璃）** 视觉美学，通过客户端直连网易云接口（无需自建服务器，安装即用），彻底去除原版广告、社区、播客与商城等冗余入口。

## 核心特性

- **Liquid Glass 液态玻璃设计**：集成 `Kyant0/AndroidLiquidGlass`（`io.github.kyant0:backdrop`），在 Android 13+ 上通过 GPU AGSL 着色器实现真实背景采样、边缘透镜折射与色散，并支持深色暗夜 / 浅色冰透双主题。
- **果冻滑动三 Tab 导航栏**：底部按「发现 → 搜索 → 音乐库」排列，支持点击弹簧果冻回弹与手势左右拖拽实时形变吸附。
- **网易云直连与稳定登录**：内置 `weapi`/`eapi` 加密与 Cookie 持久化，支持二维码扫码登录（可一键保存到系统相册本机扫码）、`MUSIC_U` Cookie 导入兜底及游客浏览。
- **完整听歌体验**：
  - 发现页（右上角圆形液态玻璃搜索入口、每日推荐、心动模式、精选歌单）
  - 搜索页（搜索历史、网易云实时热搜榜、单曲/歌单搜索）
  - 音乐库（红心歌单详情、自建/收藏歌单、云端听歌排行与本机实时听歌时长统计）
  - 全屏沉浸播放页（封面动态取色流体背景、双语滚动歌词点击跳转、相似歌曲一键接力、网易云热评、标准/极高/无损音质切换、后台播放与通知栏/锁屏/蓝牙控制、离线下载与缓存管理）

## 构建说明

- **GitHub Actions 自动打包**：推送代码至 `main` / `master` 分支或手动触发 `Build CloudPulse Android APK` 工作流，即可自动运行单元测试并在 Artifacts 中下载 `app-debug.apk`。
- **本地构建**：使用 Android Studio 打开本目录，或配置好 Android SDK 35 后执行 `gradle assembleDebug`。

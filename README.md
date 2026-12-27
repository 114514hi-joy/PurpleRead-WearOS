# 紫阅阅读（PurpleRead）

面向 **Wear OS / Android 设备（Android 7.1 – Android 15，API 25–35）** 打造的纯黑 AMOLED 小说、漫画与有声听书阅读器，采用官方 **Jetpack Compose for Wear OS（Material 3 Expressive）** 组件构建，R8 精简发布包约 **4.25 MB（`armeabi-v7a`）**。

> 当前版本：**`v2.4.4-compose`（`versionCode = 12`）**  
> 开源仓库：<https://github.com/114514hi-joy/PurpleRead-WearOS>  
> 在线发布页：<https://114514hi-joy.github.io/#case-9>

## 核心功能

- **官方 Wear OS Material 3 Expressive 体验**：基于 `AppScaffold`、`TimeText`、`SwipeDismissableNavHost`、`TransformingLazyColumn`、`Slider`、`SwitchButton`、`CheckboxButton`，支持表冠滚动、右滑返回与弧形滚动条。
- **旗舰视觉体验 & 4 步极光新手引导**：
  - 首页重构为紫色径向微光 + 带真实封面「正在读」Hero 大卡（一键继续阅读 + 右侧快捷听书圆钮）+ 发现/漫画/搜索/资源 **2×2 彩色微光磁贴宫格** + 底部历史/设置紧凑双列。
  - 4 步引导采用紫韵极光背景、呼吸品牌徽章、弹性步骤点阵、**弹簧变形的圆/方表动态手表线框**、真实迷你书卡缩放预览与四色图标手势微卡片（含轻触震动反馈）。
  - 书详页新增氛围光与胶囊标签（书源/章数/缓存）；自动从详情接口回填并永久持久化真实封面至首页、书详页与阅读历史页；小说正文新增顶部防时钟遮挡渐变遮罩。
  - 全应用列表页、小说正文及长按菜单、漫画底部按钮与重置悬浮钮、加载/报错遮罩及下载进度页全面接入圆表防切角安全边距；设置页可随时切换形态或重进引导。
- **多书源小说 & 漫画**：
  - 内置番茄内核（FqCore）、MyACG / Venera JS 书源（QuickJS 运行时 + Jsoup），并支持导入 Legado JSON 订阅链接。
  - 「发现」页按书源独立抓取推荐与分类筛选，保留本地目录缓存；支持本地 TXT 自动分章导入与书签管理。
  - 漫画竖向连看，支持离线缓存降采样（`720px`）、双指缩放与四向拖拽边界限制。
- **双端阅读增强 & 精确断点记忆**：
  - 小说与漫画均按 `sourceId|bookId|chapterId` 持久化滚动偏移量（LRU 上限 120 条）；漫画支持图片异步加载撑开后自动还原位置。
  - 小说支持轻点上下半屏翻页，长按呼出快捷菜单就地调节字号（`A- / A+`）、三套主题（纯黑 / 暗灰 / 护眼纸）与轻点翻页开关。
- **番茄官方 CENC 解密听书、前台服务与定时关闭**：
  - 内置纯 Java CENC（AES-128-CTR）MP4 解密器（`CencDecryptor.java`），支持番茄官方 Opus 音频流直解与离线缓存播放。
  - 音色严格按 `toneId` 分离缓存，支持切换真人讲书 / 智能朗读音色并保留播放进度，提供 8 档记忆倍速（`0.8x–3.0x`）与系统 TTS 离线兜底。
  - 前台服务（`AudioPlaybackService`）+ 原生 `MediaSession` + `PARTIAL_WAKE_LOCK`，支持息屏/退回表盘持续播放、系统媒体控制面板与蓝牙耳机切章/暂停。
  - 睡前定时关闭：`15 / 30 / 60 分钟` 与 `播完本章`（官方音频与系统 TTS 通用）。
- **批量自选下载 & 应用内自动更新**：
  - 小说、漫画、听书三端通用选章下载：输入范围直下、长按首尾连选、选本页与实时环形进度条（支持随时取消）。
  - 下载管理页展示「音色名 · 大小 · 书名」及顶部暂停/继续控制条，长按删除。
  - 设置页内置「检查更新」与启动自动检查更新，默认读取 `downloads/purpleread-version.json`（同时兼容 GitHub Releases API），支持下载进度与拉起系统安装器。

## 项目结构

```text
purple-reader/
├── compose-app/
│   ├── build.gradle.kts              # Compose M3 + R8 release 构建配置
│   ├── proguard-rules.pro            # JNI / QuickJS / Jsoup / Service 混淆保留规则
│   └── src/main/
│       ├── AndroidManifest.xml       # 权限、FileProvider、AudioPlaybackService
│       ├── java/com/gemini/purplereader/
│       │   ├── AudioEngine.java      # 番茄官方音频解析与 MediaPlayer 封装
│       │   ├── CencDecryptor.java    # 纯 Java CENC (AES-128-CTR) MP4 解密
│       │   ├── BookSourceManager.java# 多书源管理与 Legado JSON 导入
│       │   ├── JsSourceEngine.java   # QuickJS 书源运行桥接
│       │   ├── LocalStore.java       # 书架、目录/章节/音频/漫画离线缓存
│       │   ├── SpeechPlayer.java     # 系统 TTS 离线朗读兜底
│       │   └── ...
│       └── kotlin/com/gemini/purplereader/
│           ├── ComposeMainActivity.kt
│           ├── ReaderController.kt   # 全局响应式状态与业务逻辑
│           ├── AudioPlaybackService.kt# 前台服务与原生 MediaSession
│           ├── WearApp.kt            # 导航宿主、首页、发现、搜索
│           ├── WearOnboardingScreen.kt# 4 步首次启动新手引导
│           ├── WearReaderScreens.kt  # 小说/漫画阅读、目录、书详、历史、书签、TXT 导入
│           ├── WearAudioAndSettingsScreens.kt # 听书、音色、选章下载、下载管理、书源、设置、关于
│           └── AppUpdater.kt         # 应用内版本检查与安装
├── assets/                           # 内置书源与 fqcore 资源
├── lib/                              # armeabi-v7a 原生库
├── res/                              # 图标、字符串与 XML 资源
└── libs/                             # jsoup-1.18.1.jar
```

## 编译说明

- **环境要求**：JDK 17、Android SDK (`compileSdk 35`, `minSdk 25`, `targetSdk 35`)、Gradle 8.9。
- **构建 Release APK**（低内存机器推荐单 Worker + SerialGC）：

```powershell
$env:JAVA_HOME = '<你的 JDK 17 路径>'
$env:ANDROID_HOME = '<你的 Android SDK 路径>'
gradle :compose-app:assembleRelease --no-daemon --max-workers=1
```

- **可选自定义签名**：在项目根目录创建 `keystore.properties`（已加入 `.gitignore`，切勿提交）：

```properties
storeFile=path/to/your.p12
storeType=PKCS12
storePassword=your_store_password
keyAlias=your_alias
keyPassword=your_key_password
```

也可通过环境变量 `PURPLE_KEYSTORE_PATH`、`PURPLE_KEYSTORE_TYPE`、`PURPLE_KEYSTORE_PASS`、`PURPLE_KEY_ALIAS`、`PURPLE_KEY_PASS` 传入；若未配置，则自动回退到默认 `debug` 签名，确保克隆仓库即可直接编译运行。

## 致谢与许可

- 本项目遵循 **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)** 开源。
- 鸣谢上游开源项目 [ch6vip/novel-sound](https://github.com/ch6vip/novel-sound)（`fqcore` 及接口契约，GPL-3.0）、QuickJS、Jsoup 与 Jetpack Compose for Wear OS。

## 免责声明

紫阅阅读仅作为本地阅读与音频播放工具，不内置或分发受版权保护的书籍内容；所有书源内容均归原站点与作者所有，请仅限个人学习与研究使用，遵守当地法律法规与原站点条款。

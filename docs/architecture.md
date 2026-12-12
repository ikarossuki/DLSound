# DL Sound 的端内架构

这是一款 Android 本地播放器。音频、字幕、目录授权、进度和个人修正都留在设备上。这里的后端负责读取文件、组织作品、处理字幕、控制播放和保存状态。用户主动检查发行版时才需要访问 GitHub。播放不依赖服务器、账号或联网词典。

## 分层与取舍

AstraDemo 采用 UI 层、领域用例、数据层与平台适配的分工。把作品库和字幕中能独立验证的业务规则拆成两个 Kotlin/JVM 模块。可复用的算法只处理普通数据。播放器、文件选择器、Room 和 Android 服务分别在它们已有的边界上工作。

划分参考 [Android 应用架构建议](https://developer.android.com/topic/architecture/recommendations)、[领域层用例](https://developer.android.com/topic/architecture/domain-layer)与[模块化模式](https://developer.android.com/topic/modularization/patterns)。这里保留原生 Kotlin、Compose、Room、Dagger 和既有播放器。屏幕用 StateFlow 管理状态，沿用播放服务的 RxJava 事件流。新的一次性操作通过挂起函数调用，取消会向上传递。没有为这次页面调整引入第二套播放器或新的发布基础设施。

下图只列手机端这条路径的主要编译依赖。箭头从使用方指向被依赖的模块。核心模块互相独立，领域层通过既有仓储接口访问平台能力。

```mermaid
flowchart TD
    lite[":app:lite · 手机安装包"] --> app[":app · UI、状态和依赖装配"]
    app --> lib[":core:library · 作品和曲库规则"]
    app --> sub[":core:subtitles · 字幕和读音规则"]
    app --> domain[":domain · 播放、队列及歌单用例"]
    app --> data[":data · Android 仓储与平台实现"]
    data --> domain
    data --> sub
    data --> lib
```

| 模块或包 | 负责的变化 | 关键入口 |
| --- | --- | --- |
| [作品核心](../android/core/library/src/main/kotlin/com/github/anrimian/musicplayer/core/library) | 作品识别、版本、声优和社团分组、目录、歌单、排序、文件身份、续听规则 | `Bookshelf`、`BrowseLibrary`、`ResolveResumePoint`、`LibraryCatalog` |
| [字幕核心](../android/core/subtitles/src/main/kotlin/com/github/anrimian/musicplayer/core/subtitles) | VTT、LRC、SRT、双文件匹配、时间轴、读音来源、查找和逐句范围 | `TimedTextDecoder`、`SubtitlePair`、`ReadingEngine`、`LyricTimeline`、`DialogueSearch` |
| [播放领域](../android/domain/src/main/java/com/github/anrimian/musicplayer/domain/interactors) | 切换音源、播放与暂停、区间复听、睡眠定时、队列和歌单命令 | `PlayerInteractor`、`LibraryPlayerInteractor`、`ListeningQueue`、`ListeningPlaylists`、`PracticeRequest` |
| [本地数据](../android/data/src/main/java/com/github/anrimian/musicplayer/data/listening) | MediaStore、授权目录、文件读取、封面解码、Room 查询、偏好、旧数据迁移、备份、许可和版本查询 | `CatalogRepository`、`ListeningRepository`、`BackupRepository`、`VoiceRootAccess`、`LearningStore`、`PlayerSettingsStore`、`AppInformationRepository` |
| [装配](../android/app/src/main/java/com/github/anrimian/musicplayer/di/listening/ListeningGraph.kt) | 从已有 Dagger 组件取得实例，向手机播放器和学习模型传入依赖 | `ListeningGraph` |
| [屏幕与状态](../android/app/src/main/java/com/github/anrimian/musicplayer/ui/v12) | 生命周期、系统选择器、导航、展示、触摸与无障碍语义 | `PlayerV12Activity`、`PlayerViewModel`、`LibrarySession`、`NativePlayerScreen`、`PlayerNavigation` |
| [学习与排版](../android/app/src/main/java/com/github/anrimian/musicplayer/ui/learning) | 字幕加载、词典适配与用户修正 | `LearningViewModel`、`OfflineJapaneseReadings`，播放页的 `NativeLyrics` 绘制 Ruby |

## 关键数据流

### 选目录、建索引、找作品

1. 系统目录选择器返回 URI。`VoiceRootAccess` 负责持久授权与释放，区分别处仍在使用的授权。`VoiceRootScanner` 读取用户选中的目录，包括被 `.nomedia` 隐藏的音频。
2. `CatalogRepository` 关联系统曲库与文档目录，生成一次曲库快照。`LibraryCatalog` 按文件实际身份合并重复入口，保留旧 ID 的别名。目录层级和音轨顺序只在曲库变化时重建。
3. `LibrarySession` 管理目录刷新与队列订阅。`PlayerViewModel` 只在曲库或作品资料变化后重算 `Bookshelf`。分组、筛选和目录查询使用后台线程，列表只绘制可见条目。进度刷新不会触发整库扫描。
4. 作品根目录的直接音轨和每个一级子目录分别成组。遇到嵌套的独立作品时停止向下收集，避免把别的作品混入队列。手动编辑的资料优先，搜索使用作品名、RJ 编号、声优和社团。

### 从首页继续收听

`ResolveResumePoint` 依赖 `ListeningHistory`，由 `ListeningRepository` 实现。正在播放且属于目标集合时直接使用当前进度。否则合并可见 ID 和旧别名，每 400 个 ID 查询一次最近记录，再按收听时间和音轨 ID 选择结果。`Bookshelf.resume` 把记录映射为作品、实际版本、队列、索引和偏移。

首页查询整个作品库，详情页只查选中版本。两者都不改写偏好版本。遇到已结束或越界的偏移从零开始，失联音轨不生成可播放方案。返回同一首正在播放的音轨时保留队列。更换作品时由 `ListeningQueue` 设置队列、等待目标音源就绪，再定位。

队列和歌单编辑按条目 ID 操作，音源识别按音轨 ID 操作。一个歌单可以重复收录同一文件。过滤丢失的文件或查找结果时要同时保留每个条目的对应关系。

### 字幕、读音与复听

读取文件、词典计算和屏幕绘制分开。核心模块决定时间轴、语言和读音来源。平台负责授权、读文件、缓存和调用离线词典。`NativeLyrics` 负责测量汉字与假名宽度、行间留白、当前句和滚动位置。点击搜索结果前再次核对音轨和字幕文档，避免切歌后误定位。日文、中文和双语独立于显示读音的开关。

`SubtitleCue.audioRange` 把字幕时间转换成音轨上的起止位置，先应用偏移，再裁到音轨长度。单句复听和逐句复听共享这个规则。缺失结束时间时读到音轨末尾，整句在音轨范围之外就跳过。高亮和读音修正都先检查实际播放位置，再换算字幕时间。

领域层用 `PracticeRequest` 分别表示停止、单段和逐句练习。打开书签前验证范围，提交时在播放协调器的锁内核对音源。曲库音源以音轨 ID 标识，外部音源由适配器提供 URI 字符串。领域层无需读取 Android URI。

播放器在前台或复听区间内按 50 ms 跟踪，普通后台播放按 1 秒跟踪。屏幕展示和存储检查点分别限频。暂停时单独读取解码器位置，后续手动定位会取消过时读数。音轨切换、暂停、复听结束和自然结束分别处理。

### 导出和恢复

`PlayerBackupFlow` 负责发起选择、驱动核对页和显示结果。`BackupRepository` 在 I/O 调度器中读取文档、保存匹配草稿、合并收藏和进度。`LibraryBackup` 保留既有 JSON 备份格式，`RestoreDraft` 保存待补选的来源和条目。`PlayerSettingsStore` 负责目录位置、布局、排序、收藏和权限请求记录等本机状态。合并收藏时读取最新选择，避免覆盖打开文件选择器后的修改。备份 JSON 和外部字幕是两种不同的输入。播放器只接受 VTT、LRC 和 SRT 外部字幕。

恢复依赖本机音频已存在且重新授权，按文件身份和路径匹配。多个同名候选留给用户确认。部分恢复后，含待匹配项的歌单暂缓，等补齐后恢复曲序。再次打开草稿不会重复应用已经恢复的偏好。保留现有 Room 表、授权键、偏好键和旧安装数据的迁移路径。

### 查看许可和检查更新

「关于」页通过 `AppInformationRepository` 读取安装包内的许可文件。点「检查更新」时才调用正式发行版接口。版本比较使用主、次、修订三个整数，体验包的后缀不影响正式版本的比较。网络异常不会阻碍本地播放。

## 代码变更与验证

| 要改的功能 | 先动哪里 | 最少核对 |
| --- | --- | --- |
| 目录解析、作品版本或搜索 | `:core:library` | 嵌套目录、同名版本、旧 ID、重复歌单条目和空结果 |
| 字幕规则、时间轴、读音 | `:core:subtitles` | 日／中／双、场景行、缺失翻译、时间偏移和错配 |
| 队列、暂停、定时或复听 | `:domain` | 切歌竞态、前后台切换、取点后拖动、区间末尾 |
| 授权、封面、收藏与备份 | `:data` | 无整库权限、重复授权、恢复草稿、原文件不变 |
| 页面、按钮与设置 | `:app` | 普通宽度、窄屏大字、深浅主题、键盘和系统返回 |

仓库根目录运行 `python -B tools/check_architecture.py`。这项静态检查覆盖模块声明和常见越层引用。从仓库根目录运行 `python -B -m unittest discover -s tools -p "test*.py"`，可用小型模拟项目验证架构检查，也会运行设备工具测试。编译、设备行为和实际排版仍需分别验收。界面交互目标参考 [Compose 无障碍默认行为](https://developer.android.com/develop/ui/compose/accessibility/api-defaults)。

在已有依赖和词典的环境中，从 `android/` 运行下列命令。Windows 将 `./gradlew` 换成 `gradlew.bat`。发布签名和本地测试数据不进入源码仓库。

```sh
./gradlew --offline :core:library:test :core:subtitles:test :domain:test
./gradlew --offline :data:testModernDebugUnitTest :app:testNowearModernDebugUnitTest
./gradlew --offline :app:lite:assembleNowearModernDebug :app:lite:assembleNowearModernRelease
```

在已缓存 Android 测试依赖的机器上运行完整检查。包括手机应用、安装包和数据层。

```sh
./gradlew --offline :app:lintNowearModernDebug :app:lite:lintNowearModernDebug :data:lintModernDebug
```

部分上游设备测试和电脑上的 Lint 需要额外的测试制品。离线模式下可在项目根目录的 `downloads/qa-maven/` 复用已核验的 Maven 仓库缓存。普通联网构建不使用这个可选目录，仓库中不分发缓存文件。应用模块按 Android Lint 默认行为处理错误，发现错误时检查失败。检查后还可查看各模块的 `build/reports/lint-results-*.xml`，区分错误、警告和提示。

[构建环境与依赖](../README.md) · [页面设计](product-design.md) · [设备走查与整页对照](validation.md)

# DL Sound · 本地音声与双语字幕播放器

**继续听上次的作品，或从封面挑一部。** DL Sound 会在 Android 设备上整理你选择的本地音频，记住每个版本听到哪里。想听清一句话时，可以打开日中双语字幕，看汉字上方的假名，轻点台词回听，或收藏一段反复听。

> <ruby>明日<rp>（</rp><rt>あした</rt><rp>）</rp></ruby>、また。<br>
> 明天见。

**这里是 AstraDemo 开发分支。** 当前正式版为 [DL Sound 1.5.0](https://github.com/ikarossuki/DLSound/releases/tag/v1.5.0)，在 Assets 中下载 `DLSound-1.5.0.apk`。正式版用户可阅读 [1.5.0 的操作说明](https://github.com/ikarossuki/DLSound/blob/v1.5.0/docs/usage.md)。下文介绍本分支的新界面，支持 Android 8.0 及以上。调试包在桌面上显示为「DL Sound Astra」，可与正式版并存，曲库与进度分开保存。

[使用说明](docs/usage.md) · [产品设计与页面关系](docs/product-design.md) · [端内架构](docs/architecture.md) · [回归指南](docs/validation.md) · [字幕规范](docs/subtitle-format.md)

## 第一次使用

1. 把同名音轨和字幕放在一起，如 `散步.wav` 和 `散步.vtt`。MP3、LRC 和 SRT 也可使用。字幕文件请以 UTF-8 保存。
2. 在「作品」选择音声目录。已添加过目录时，点右上角的加号。即使目录里有 `.nomedia` 也能读取。可以只授予指定目录的访问权。
3. 点封面查看作品，选好版本后播放。下次打开可以直接续听。听普通音乐时，可在「我的 → 设置 → 外观」切换成传统音乐库。
4. 在播放器顶部点「歌词」，或从封面向左滑。点「日」「中」「双」选择语言。可在字幕显示中单独开关假名，长按一句修正读音。

播放、注音和作品整理都在设备上完成。应用保留原文件，个人修正和历史单独保存。你也可以从系统文件管理器只打开一首音频。

## 哪种字幕适合我？

| 你手里的字幕 | 怎么用 |
| --- | --- |
| VTT | 普通 VTT 可以直接播放。双语字幕可用 `<lang ja>` 和 `<lang zh>` 区分日中两行，用 `<ruby>明日<rt>あした</rt></ruby>` 指定汉字读音。 |
| LRC | 普通时间轴歌词可以直接播放。双语 LRC 用全角 `｜` 分隔原文和译文，例如 `[00:01.25]{明日\|あした}、また。｜明天见。`。 |
| SRT | 按时间同步显示原文，保留多行和停顿。 |

没有标读音的日文也支持离线自动注音。遇到人名等特殊读法，可以在播放器里修正。你也可以按文件夹或专辑找歌、创建歌单、调整播放速度和设置睡眠定时。[完整使用说明](docs/usage.md) · [可复制的双语字幕示例](docs/subtitle-format.md)

<details>
<summary>从早期本地 1.3.3 正式版升级</summary>

GitHub 发布的 1.3.4 使用新签名，无法覆盖安装早期本地 1.3.3 正式版。卸载旧版会清除其私有歌单、设置和播放记录。调试版使用独立包名，可与正式版并存。

</details>

## 从源码构建

<details>
<summary>展开构建环境、依赖与命令</summary>

使用 JDK 21、Android SDK Platform 37、Build Tools 37.0.0 和仓库中的 Gradle 9.5.1 Wrapper。作品库和字幕引擎是两个独立的 Kotlin/JVM 模块，应用模块负责原生交互与排版。

把 Maven Central 的 [kuromoji-core 0.9.0](https://repo.maven.apache.org/maven2/com/atilika/kuromoji/kuromoji-core/0.9.0/kuromoji-core-0.9.0.jar) 和 [kuromoji-ipadic 0.9.0](https://repo.maven.apache.org/maven2/com/atilika/kuromoji/kuromoji-ipadic/0.9.0/kuromoji-ipadic-0.9.0.jar) 放在仓库根目录的 `downloads/kuromoji/` 下，保留原文件名。两份 JAR 的 SHA-256 分别为 `9dec317cab2879474d39bffea4f3f481288d87952c9b5e19d6897b0d5e0d3613` 和 `24909fd751c0b439f7af5131b080eb65bc85062f0c4977ca4a71c76abe74e0b6`。

在 `android/` 运行以下命令。Windows 使用 `gradlew.bat`。调试 APK 位于 `app/lite/build/outputs/apk/nowearModern/debug/`，正式变体由发布者自行签名。

```sh
./gradlew :core:library:test :core:subtitles:test :domain:test
./gradlew :data:testModernDebugUnitTest :app:testNowearModernDebugUnitTest :app:lite:assembleNowearModernDebug
./gradlew :app:lite:assembleNowearModernRelease
```

</details>

## 开源声明

播放器基于 [Anrimian/music-player v1.0.3](https://github.com/Anrimian/music-player/tree/5b373722e4fea18b37317e74c424a98bcea3f01c)，遵循 [GPL-3.0-or-later](android/LICENSE)。[Kuromoji 许可证](licenses/kuromoji/LICENSE.md)及[词典声明](licenses/kuromoji/NOTICE.md)随源码和安装包提供。测试用静音 MP3 由合成帧生成。

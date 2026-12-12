# AstraDemo 回归指南

先在独立测试模拟器准备音频与字幕。普通开发用「DL Sound Astra」（`local.dlsound.player.debug`），它与正式版的授权、进度、歌单分开。覆盖升级测试需要使用同一签名、同一包名，先留存基线 APK 及备份。不要在日常使用的设备上清空数据或运行恢复测试。

## 先确定要保留的状态

选一部至少有 WAV、MP3 两个版本的测试作品，再放入同名音轨和带上方假名的日中字幕。准备另一部没有封面的作品、一个只经 Android 目录选择器授权的 `.nomedia` 目录，以及一条没有字幕的音轨。音频可以用本地生成的短测试音。记录版本、队列顺序、书签时间、收藏和测试前的文件摘要。

1. 打开应用，首次只授权一个目录。核对首屏能选作品，文件夹仍可逐级浏览。打开同一作品的 WAV，暂停在一个非零位置。进详情选 MP3 后返回，不播放它。
2. 停止进程再启动。点首页封面应该打开暂停中的 WAV，点「继续收听」应从刚才的位置播放。详情的默认选择仍是 MP3。返回分组或搜索时应保留结果。
3. 播放时锁屏，用系统媒体控制暂停和继续。暂停后记录播放器时间和系统媒体会话位置，再回应用核对。拖动定位后立即暂停也要检查。
4. 在歌词页切换「日」「中」「双」，分别打开和关闭假名。点原句回听，拖动字幕后回到当前句，查找台词并跳转。长按修正读音，重开后核对，再恢复原读音。
5. 设置 A、B 两点，分别试有限次数、循环、保存片段和从书签回听。核对末尾的暂停或续播行为。检查倒计时、曲终停止和主动取消定时。
6. 导出测试备份，使用异名、同名和缺失音轨逐项核对。先部分恢复，重开后补选，检查含重复条目的歌单顺序。重复导入，检查收藏和书签不重复。比对音频与字幕文件摘要。

## 自动走查页面

[架构文档](architecture.md)列出了离线构建、单元测试和模块检查命令。另有一个 Windows 设备脚本 [smoke_astra.py](../tools/smoke_astra.py)，通过 [WindowProbe](../tools/native-ui/WindowProbe.java) 读取当前窗口的可访问性节点。设备工具只操作 `emulator-5588` 上名为 `Himitsu_API37` 的测试实例。需要本机 Python 3、JDK、Android SDK 平台和构建工具，设置 `ANDROID_SDK_ROOT` 或 `ANDROID_HOME`。

在该模拟器安装调试包，解锁，回到「作品」首页，收起软键盘和弹层。从仓库根目录运行下列命令。第二条要求已经有一条暂停中的本地曲库音轨。两条可独立运行。

```powershell
python -B tools/smoke_astra.py
python -B tools/smoke_astra.py --player --capture phone-light
```

脚本依次打开添加作品、文件夹菜单、歌单、书签和设置子页与本地许可，并检查返回路径。`--player` 增加播放器、队列、倍速、定时、歌词、本曲字幕、字幕显示、复听及暂停状态检查。脚本还会比较「音轨操作」各行文字在屏幕上的左边距和纵向顺序，避免只校验外层按钮的触摸区域。如果当前暂停的版本也是作品详情选中的版本，可用 `--current-work "Aya · Circle"` 替代 `--player`，把示例换成当前作品在首页唯一可见的声优与社团副标题。这会额外检查详情页的续听与队列按钮，避免迷你播放器重复出现。测试签名包时追加 `--package local.dlsound.player`。`--capture` 在 `artifacts/astra-smoke/` 下新建目录，名称不可重复。截图会包含当前作品与书签信息，应留在本地。

## 验证数据库升级和歌单读写

在 `android/` 中执行 `./gradlew --offline :data:assembleModernDebugAndroidTest`。数据层的设备测试有自己的包名和数据库。使用隔离的测试模拟器，先核对设备号和 AVD 名称。下列 PowerShell 命令从仓库根目录运行，按源文件列出迁移、DAO 和存储提供器的测试类，避免测试运行器逐一加载 APK 中的所有类。

```powershell
$serial = 'emulator-5588'
if ((adb -s $serial emu avd name) -notcontains 'Himitsu_API37') { throw '请确认测试模拟器' }
$classes = Get-ChildItem android/data/src/androidTest -Recurse -File |
    Where-Object { $_.Name -match 'Test\.(kt|java)$' } |
    ForEach-Object {
        $package = Select-String -LiteralPath $_.FullName -Pattern '^package\s+([\w.]+)'
        "$($package.Matches[0].Groups[1].Value).$($_.BaseName)"
    }
$apk = 'android/data/build/outputs/apk/androidTest/modern/debug/data-modern-debug-androidTest.apk'
adb -s $serial install -r -t $apk
if ($LASTEXITCODE -ne 0 -or !$classes) { throw '请检查设备测试包和测试类' }
adb -s $serial shell am instrument -w -e runnerBuilder de.mannodermaus.junit5.AndroidJUnit5Builder `
    -e class ($classes -join ',') com.github.anrimian.musicplayer.data.test/androidx.test.runner.AndroidJUnitRunner
```

核对输出的类名、执行总数和最后一行 `OK`。这些测试覆盖测试数据库及存储适配逻辑。应用授权目录和实际播放仍要通过上面的设备走查验证。

## 在设备上复现读音修正

使用独立测试目录，放入一条 WAV 和同名 VTT。首句包含 `<ruby>明日<rt>あした</rt></ruby>、また。`，时间覆盖开头十几秒。先在调试版内完成目录授权，选择日文或双语，打开假名，确认没有已保存的个人修正。使用专用测试音轨，这个用例会写入临时读音，结束时尝试恢复字幕自带读音。

在 `android/` 目录执行 `./gradlew --offline :app:lite:assembleNowearModernDebugAndroidTest`，安装同一版本的调试包。进入仓库根目录，设置 `$uri` 为该音轨已获授权的 Android 文档 URI，路径中的空格、非 ASCII 字符等使用百分号编码。随后在 PowerShell 中执行这条命令。

```powershell
./qa/run-reading-smoke.ps1 -Serial emulator-5588 -EvidenceName reading-demo -AudioUri $uri
```

[设备脚本](../qa/run-reading-smoke.ps1)安装测试包，分三次启动验证修改、持久化和恢复。记录位于 `artifacts/device-qa/`。用例失败时检查恢复日志和实际字幕。仅检查上方假名的位置时，直接观察签名包即可。

## 重复验证手工导入与队列

在同一个测试模拟器的 `Music/DLSoundMatrix/` 目录准备 `DLMatrix-mp3-vtt.mp3` 和 `DLMatrix-wav-vtt.wav`，以及各自同名的 VTT。允许调试包读取音频，再从「作品」右上角的加号授权这个测试目录，确保能读取同名字幕。等系统媒体库和应用曲库都显示这两条音轨。执行下列命令前准备好上节的设备测试包。

```powershell
./qa/run-reading-smoke.ps1 -Serial emulator-5588 -EvidenceName review-first -Review
./qa/run-reading-smoke.ps1 -Serial emulator-5588 -EvidenceName review-second -Review
```

每轮验证旧数据迁移、进度、队列、重复歌单项，以及在两条音轨上手工导入相同的 1,600 句带假名字幕。测试为字幕绑定和缓存分配独立空间，结束时释放，并移除本轮创建的临时歌单。两轮结束后从文件夹依次播放这两条音轨，检查同名 VTT 仍然生效。如果测试前已有手工绑定，应保持该选择。

## 签名包的整页对照

在同一设备使用相同曲库、当前音轨、暂停位置、偏好和显示设置。先拍正式包，再安装候选包。每组记录版本、签名校验、APK 摘要、屏幕像素、密度和字体比例。保留完整截图，特别检查以下相邻元素。

| 场景 | 要看的内容 |
| --- | --- |
| 首页和作品详情 | 封面裁切、无图占位、版本选择、续听入口和迷你播放器是否互相遮挡或重复 |
| 文件夹、歌单、我的和设置 | 标题、搜索、更多、导航选中态、末行与键盘、底部安全区 |
| 播放器、歌词和队列 | 进度条、主播放按钮、当前项、假名对齐、译文换行、高亮和滚动 |
| 复听、字幕显示和本曲字幕 | 面板能滚动和关闭，关闭后仍在原音轨，保存和取消在大字下可操作 |
| 横屏及 320 dp 窄屏 | 短屏、1.3 倍及更大字体、深浅主题下的标题和弹窗，特别检查输入法弹出后 |

最后在签名包重复受影响的路径。截图可以证明布局，无法代替实际的播放、暂停、恢复和错误处理。记录实际测试的设备和未覆盖的环境。

[产品设计](product-design.md) · [使用说明](usage.md) · [端内架构](architecture.md)

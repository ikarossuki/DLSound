"""Walk the AstraDemo phone layout without starting playback or mutating the test library."""
import argparse
from pathlib import Path
import re
import time

from native_ui_qa import Device, PACKAGE, ROOT


def check_track_actions(nodes, package, require_work=False):
    """Check the visible text, not the full-width clickable row surrounding each label."""
    labels = {"本曲字幕", "收藏音轨", "取消收藏", "加入歌单", "查看作品"}
    bounds = {}
    for node in nodes:
        text = node.get("text")
        if node.get("package") == package and text in labels:
            bounds[text] = tuple(map(int, re.findall(r"-?\d+", node.get("bounds", ""))))
    expected = ["本曲字幕", "取消收藏" if "取消收藏" in bounds else "收藏音轨", "加入歌单"]
    if require_work or "查看作品" in bounds:
        expected.append("查看作品")
    rectangles = [bounds.get(label, ()) for label in expected]
    if any(len(r) != 4 or r[0] >= r[2] or r[1] >= r[3] for r in rectangles):
        raise AssertionError(f"Missing track actions: {bounds}")
    if any(a[3] > b[1] for a, b in zip(rectangles, rectangles[1:])):
        raise AssertionError(f"Track actions out of order or overlapping: {bounds}")
    starts = [r[0] for r in rectangles]
    if max(starts) - min(starts) > 1:
        raise AssertionError(f"Misaligned track action labels: {bounds}")


def walk(device, output, check_player=False, current_work=None):
    """Start on the Works tab, with no keyboard, dialog or notification over the app."""
    def check(name, label, attribute="text"):
        device.find(label, attribute)
        if output:
            time.sleep(.45)
            device.screenshot(Path(output) / (name + ".png"), label, attribute)
        print("PASS", name, flush=True)

    def tap(label, attribute="desc"):
        device.tap(label, attribute)
        time.sleep(.45)

    def back():
        device.shell("input", "keyevent", "KEYCODE_BACK")
        time.sleep(.55)

    check("library", "作品库")
    tap("添加作品")
    check("add", "选择音声目录")
    tap("关闭面板")
    tap("文件夹")
    check("folders", "更多", "desc")
    tap("更多")
    check("folder-menu", "手选音频文件夹")
    back()
    tap("歌单")
    check("playlists", "我的收藏")
    tap("我的")
    check("profile", "关于 DL Sound")
    tap("关于 DL Sound", "text")
    check("about", "开源许可")
    tap("开源许可", "text")
    check("licenses", "Kuromoji")
    tap("Kuromoji", "text")
    check("license", "Kuromoji 许可证")
    deadline = time.monotonic() + 8
    while not any("Apache License" in n.get("text", "") for n in device.snapshot()
                  if n.get("package") == device.package):
        if time.monotonic() >= deadline:
            raise AssertionError("Bundled license text unavailable")
        time.sleep(.2)
    back()
    back()
    back()
    tap("我的书签", "text")
    check("bookmarks", "返回上一页", "desc")
    back()
    tap("设置", "text")
    check("settings", "字幕与读音")
    for name, page, marker in [
        ("playback", "播放", "播放顺序"),
        ("subtitles", "字幕与读音", "字幕语言"),
        ("appearance", "外观", "界面模式"),
        ("files", "文件与曲库", "音声根目录"),
    ]:
        tap(page, "text")
        check(name, marker)
        tap("返回上一页")
    back()
    tap("作品")
    device.find("作品库", "text")

    if check_player:
        # The same track may be presented by the continue card or the mini player.
        # Opening the cover must preserve a paused session.
        device.find("播放", "desc")
        time.sleep(.6)
        if current_work:
            tap(current_work, "text")
            check("edition", "作品详情")
            device.find("打开播放队列", "desc")
            time.sleep(.5)
            nodes = [n for n in device.snapshot() if n.get("package") == device.package]
            if not any(n.get("text", "").startswith("继续收听 · ") for n in nodes):
                raise AssertionError("Select the edition with the paused track and leave its controls visible")
            if any(n.get("desc") in ("播放", "暂停") for n in nodes):
                raise AssertionError("The mini player is duplicating the edition controls")
            tap("打开播放队列")
            check("edition-queue", "播放队列")
            back()
            device.find("作品详情", "text")
            back()
            device.find("作品库", "text")
            time.sleep(.6)
        players = [node for node in device.snapshot() if node.get("package") == device.package
                   and node.get("desc", "").startswith("打开播放器，")]
        if len(players) != 1:
            raise AssertionError(f"Expected one player entry, got {len(players)}")
        tap(players[0].get("desc"))
        tap("封面", "text")
        check("player", "播放", "desc")
        tap("打开播放队列")
        check("queue", "播放队列")
        back()
        tap("调整播放速度")
        check("speed", "播放速度")
        back()
        tap("睡眠定时")
        check("timer", "睡眠定时")
        back()
        tap("歌词", "text")
        check("lyrics", "字幕显示", "desc")
        tap("音轨操作")
        check("actions", "加入歌单")
        check_track_actions(device.snapshot(), device.package, require_work=bool(current_work))
        print("PASS track action alignment", flush=True)
        tap("本曲字幕", "text")
        check("track-subtitles", "本曲字幕")
        back()
        tap("字幕显示")
        check("appearance-sheet", "字幕显示")
        back()
        tap("复听与书签")
        check("practice", "播放遍数")
        back()
        device.find("播放", "desc")
        back()
        device.find("作品库", "text")
        print("PASS paused player and back navigation", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--package", choices=[PACKAGE, PACKAGE + ".debug"], default=PACKAGE + ".debug")
    parser.add_argument("--player", action="store_true", help="Also inspect the paused library track")
    parser.add_argument("--current-work", help="Unique visible credit on the card of the selected, paused edition")
    parser.add_argument("--capture", help="New subdirectory name under artifacts/astra-smoke")
    args = parser.parse_args()
    output = None
    if args.capture:
        if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_-]{0,63}", args.capture):
            parser.error("Use a short alphanumeric capture name")
        output = ROOT / "artifacts" / "astra-smoke" / args.capture
        output.resolve().relative_to(ROOT)
        output.mkdir(parents=True, exist_ok=False)
    device = Device(args.package)
    device.prepare()
    walk(device, output, args.player or bool(args.current_work), args.current_work)


if __name__ == "__main__":
    main()

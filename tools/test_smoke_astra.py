import unittest
from xml.etree.ElementTree import Element

from native_ui_qa import PACKAGE
from smoke_astra import check_track_actions


def button(label, top, left=148, package=PACKAGE):
    return Element("node", text=label, package=package, bounds=f"[{left},{top}][802,{top + 80}]")


class TrackActionsTest(unittest.TestCase):
    def test_edition_and_plain_track_actions(self):
        nodes = [button("本曲字幕", 270), button("取消收藏", 400, 147), button("加入歌单", 530)]
        check_track_actions(nodes, PACKAGE)
        check_track_actions(nodes + [button("查看作品", 660)], PACKAGE, require_work=True)

    def test_previous_missing_icon_alignment_is_detected(self):
        nodes = [button("本曲字幕", 270), button("收藏音轨", 400),
                 button("加入歌单", 530), button("查看作品", 660, 72)]
        with self.assertRaisesRegex(AssertionError, "Misaligned"):
            check_track_actions(nodes, PACKAGE, require_work=True)

    def test_wrong_window_and_overlapping_entries_do_not_pass(self):
        nodes = [button("本曲字幕", 270), button("收藏音轨", 400), button("加入歌单", 530)]
        with self.assertRaisesRegex(AssertionError, "Missing"):
            check_track_actions(nodes + [button("查看作品", 660, package="android")], PACKAGE, require_work=True)
        with self.assertRaisesRegex(AssertionError, "overlapping"):
            check_track_actions(nodes + [button("查看作品", 602)], PACKAGE, require_work=True)

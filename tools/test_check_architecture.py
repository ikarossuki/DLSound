"""Boundary checks should reject a shortcut without needing Gradle or an Android SDK."""
import tempfile
import unittest
from pathlib import Path

from check_architecture import APP_PATH, CORE, violations


class ArchitectureRulesTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory(dir=Path(__file__).resolve().parent)
        self.addCleanup(tmp.cleanup)
        self.android = Path(tmp.name)
        for core in CORE:
            self.write(core.replace(":", "/") + "/build.gradle.kts", 'plugins { id("kotlin") }')
            self.write(core.replace(":", "/") + "/src/main/kotlin/Core.kt", "import java.io.Reader")
        deps = "\n".join(f'implementation(project(":{core}"))' for core in CORE)
        self.write("domain/build.gradle.kts", "")
        self.write("app/build.gradle.kts", deps)
        self.write("data/build.gradle.kts", deps)
        self.ui = Path("app/src/main/java") / APP_PATH / "ui"
        self.write(self.ui / "learning/LearningViewModel.kt", "class LearningViewModel")

    def write(self, name, body):
        path = self.android / name
        path.parent.mkdir(exist_ok=True, parents=True)
        path.write_text(body, encoding="utf-8")

    def test_clean_modules(self):
        self.assertEqual([], list(violations(self.android)))

    def test_core_cannot_read_android_or_depend_on_app(self):
        self.write("core/library/src/main/kotlin/Core.kt", "import android.os.Bundle")
        self.write("core/subtitles/build.gradle.kts", 'plugins { id("kotlin") }\napi(project(":app"))')
        reasons = "\n".join(violations(self.android))
        self.assertIn("unexpected platform", reasons)
        self.assertIn("may not depend", reasons)

    def test_domain_cannot_select_android_storage(self):
        self.write("domain/build.gradle.kts", 'implementation(project(":data"))')
        self.write("domain/src/main/kotlin/UseCase.kt", "import android.net.Uri")
        reasons = "\n".join(violations(self.android))
        self.assertIn(":domain must not depend", reasons)
        self.assertIn("implementation import in domain", reasons)

    def test_phone_screens_cannot_look_up_storage(self):
        self.write(self.ui / "v12/Screen.kt", "Components.getAppComponent()\ngetSharedPreferences(name, 0)")
        reasons = "\n".join(violations(self.android))
        self.assertIn("ListeningGraph", reasons)
        self.assertIn("player keys", reasons)

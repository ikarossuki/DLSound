"""Check DL Sound module boundaries using only the Python standard library."""
from pathlib import Path
import re

ANDROID = Path(__file__).resolve().parents[1] / "android"
APP_PACKAGE = "com.github.anrimian.musicplayer"
APP_PATH = Path(*APP_PACKAGE.split("."))
CORE = ("core:library", "core:subtitles")


def sources(directory):
    for path in sorted(directory.rglob("*")):
        if path.suffix in (".kt", ".java"):
            yield path


def violations(android=ANDROID):
    def manifest(module):
        return (android.joinpath(*module.split(":")) / "build.gradle.kts").read_text(encoding="utf-8-sig")

    def dependencies(module):
        return set(re.findall(r'project\(\s*":([^"]+)"\s*\)', manifest(module)))

    def check(files, forbidden):
        for path in files:
            for line_number, line in enumerate(path.read_text(encoding="utf-8-sig").splitlines(), 1):
                for pattern, reason in forbidden:
                    if re.search(pattern, line):
                        yield f"{path.relative_to(android)}:{line_number}: {reason}"

    for name in CORE:
        code = list(sources(android.joinpath(*name.split(":")) / "src/main"))
        if not code or 'id("kotlin")' not in manifest(name):
            yield f":{name} needs Kotlin/JVM production sources"
        if dependencies(name):
            yield f":{name} may not depend on other application modules"
        package = re.escape(APP_PACKAGE + "." + name.replace(":", ".") + ".")
        yield from check(code, [
            (rf"^\s*import\s+(?!java\.|kotlin\.|{package})", "unexpected platform or application import in pure Kotlin"),
            (r"\b(?:android|androidx)\.(?:content|app|database|compose|graphics|media|net|room|view)\.", "Android API in pure Kotlin"),
        ])

    for module in ("app", "data"):
        for core in CORE:
            if core not in dependencies(module):
                yield f":{module} should declare its direct dependency on :{core}"
    for name, forbidden in (("data", {"app"}), ("domain", {"app", "data"})):
        invalid = dependencies(name) & forbidden
        if invalid:
            yield f":{name} must not depend on {sorted(invalid)}"
    root = re.escape(APP_PACKAGE)
    yield from check(sources(android / "domain/src/main"), [
        (rf"^\s*import\s+(?:androidx?\.|{root}\.(?:data|ui|di)\.)", "platform or implementation import in domain"),
    ])
    yield from check(sources(android / "data/src/main/java" / APP_PATH / "data/listening"), [
        (rf"\b{root}\.(?:ui|di)\.|Components\.getAppComponent\(", "data depends on the phone application"),
    ])
    ui = android / "app/src/main/java" / APP_PATH / "ui"
    yield from check(sources(ui / "v12"), [
        (r"Components\.get|\.compositionsDao\(|\bdata\.database\.", "wire storage and services in ListeningGraph"),
        (r"\.open(?:Input|Output)Stream\(|android\.database\.", "raw data access in presentation"),
        (r"\b(?:openConnection|assets\.open)\(", "load releases and notices through the data layer"),
        (r"\b(?:getSharedPreferences|SharedPreferences|PreferenceManager)\b", "store player keys in the data layer"),
    ])
    yield from check([ui / "learning/LearningViewModel.kt"], [
        (r"Components\.get|\.compositionsDao\(", "inject dependencies in the learning model"),
    ])


if __name__ == "__main__":
    problems = list(violations())
    if problems:
        raise SystemExit("\n".join(problems))
    print("DL Sound architecture checks passed")

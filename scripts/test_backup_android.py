#!/usr/bin/env python3
"""Run Gather's isolated Android instrumentation on an explicit emulator."""

import argparse
import os
import shutil
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = "com.qianwang.privatewealth"
SUITES = {
    "backup": ("BackupLifecycle",),
    "background": ("BackgroundResume", "Background"),
    "reopen": ("Reopen",),
    "calendar": ("Calendar",),
    "calendarrefresh": ("CalendarRefresh",),
    "screenrefresh": ("ScreenRefresh",),
    "settings": ("Settings",),
    "distribution": ("Distribution",),
    "refinement": ("Refinement",),
    "themes": ("Theme",),
}
NS = "http://schemas.android.com/apk/res/android"


def run(*args, **kwargs):
    return subprocess.run([str(arg) for arg in args], check=True, **kwargs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="Explicit emulator serial")
    sdk = Path.home() / "Library/Android/sdk"
    if not sdk.is_dir() and (ROOT / ".local/android-sdk").is_dir():
        sdk = ROOT / ".local/android-sdk"
    for name in ("GUILONG_ANDROID_SDK", "ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(name):
            sdk = Path(os.environ[name])
            break
    parser.add_argument("--adb", default=str(sdk / "platform-tools/adb"))
    parser.add_argument("--adb-port", type=int, default=5041)
    parser.add_argument("--suite", choices=SUITES, default="backup")
    parser.add_argument(
        "--captures", type=Path, help="Save synthetic theme screenshots locally"
    )
    args = parser.parse_args()
    if args.captures and args.suite != "themes":
        parser.error("--captures requires --suite themes")
    if not args.serial.startswith("emulator-"):
        raise SystemExit("Use an isolated emulator for synthetic checks.")
    package = f"{APP}.selftest.{args.suite}qa"
    tests = [name + "Instrumentation" for name in SUITES[args.suite]]
    work = ROOT / ".local/android-selftest" / args.suite
    source = work / "app/src/main"
    source.mkdir(parents=True, exist_ok=True)
    for name in ("java", "res", "assets"):
        target = source / name
        if target.exists():
            shutil.rmtree(target)
        shutil.copytree(ROOT / "app/src/main" / name, target)
    ET.register_namespace("android", NS)
    manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml")
    if args.suite == "reopen":
        # Isolate Activity.onResume from JobScheduler, boot and package broadcasts.
        # Only this disposable test application has these declarations removed.
        application = manifest.getroot().find("application")
        for child in list(application):
            if child.tag in {"service", "receiver"}:
                application.remove(child)
        for permission in manifest.getroot().findall("uses-permission"):
            if permission.get("{" + NS + "}name") == "android.permission.INTERNET":
                manifest.getroot().remove(permission)
    for element in manifest.iter():
        name = element.get("{" + NS + "}name", "")
        if name.startswith("."):
            element.set("{" + NS + "}name", APP + name)
    for test in tests:
        shutil.copy2(
            ROOT / "tests" / f"{test}.java", source / "java/com/qianwang/privatewealth"
        )
        ET.SubElement(
            manifest.getroot(),
            "instrumentation",
            {
                "{" + NS + "}name": f"{APP}.{test}",
                "{" + NS + "}targetPackage": package,
            },
        )
    manifest.write(
        source / "AndroidManifest.xml", encoding="utf-8", xml_declaration=True
    )
    scripts = work / "scripts"
    scripts.mkdir(exist_ok=True)
    builder = (
        (ROOT / "scripts/build_apk.py")
        .read_text()
        .replace(f'PACKAGE = "{APP}"', f'PACKAGE = "{package}"')
    )
    if f'PACKAGE = "{package}"' not in builder:
        raise SystemExit("QA package override failed")
    (scripts / "build_apk.py").write_text(builder)
    env = dict(os.environ)
    env.setdefault("ANDROID_TOOLS_HOME", str(ROOT / ".local/toolchain"))
    build = work / "app/build"
    if build.exists():
        shutil.rmtree(build)
    run("python3", scripts / "build_apk.py", env=env)
    apks = list((work / "app/build/outputs/apk/debug").glob("*.apk"))
    if len(apks) != 1:
        raise SystemExit("Expected exactly one QA APK")
    adb = [args.adb, "-P", str(args.adb_port), "-s", args.serial]
    run(*adb, "install", "-r", apks[0])
    try:
        for test in tests:
            result = run(
                *adb,
                "shell",
                "am",
                "instrument",
                "-w",
                *(["-e", "capture", "yes"] if args.captures else []),
                f"{package}/{APP}.{test}",
                capture_output=True,
                text=True,
                timeout=120,
            )
            print(result.stdout)
            if "PASS " not in result.stdout or "FAIL " in result.stdout:
                raise SystemExit(f"Android {test} checks failed")
        if args.captures:
            args.captures.mkdir(parents=True, exist_ok=True)
            tools = [*adb, "exec-out", "run-as", package]
            names = run(
                *tools,
                "ls",
                "-1",
                "files/theme-captures",
                capture_output=True,
                text=True,
            )
            for name in names.stdout.splitlines():
                if Path(name).name != name or not name.endswith(".png"):
                    raise SystemExit("Unexpected synthetic screenshot name")
                shot = run(
                    *tools, "cat", f"files/theme-captures/{name}", capture_output=True
                )
                if not shot.stdout.startswith(b"\x89PNG\r\n\x1a\n"):
                    raise SystemExit(f"Invalid screenshot {name}")
                (args.captures / name).write_bytes(shot.stdout)
    finally:
        run(*adb, "uninstall", package)


if __name__ == "__main__":
    main()

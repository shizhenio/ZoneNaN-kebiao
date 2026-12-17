"""Exercise the school and check-in adapters on synthetic, offline pages in Chromium."""
from pathlib import Path
import os
import re
import shutil
import subprocess
import tempfile

TESTS = Path(__file__).resolve().parent
ASSETS = TESTS.parent / "app/src/main/assets"


def browser():
    if os.environ.get("BROWSER_TEST_EXE"):
        return os.environ["BROWSER_TEST_EXE"]
    for name in ("google-chrome", "chromium", "chromium-browser", "msedge", "chrome"):
        if path := shutil.which(name):
            return path
    for base in ("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA"):
        if base in os.environ:
            for exe in ("Microsoft/Edge/Application/msedge.exe", "Google/Chrome/Application/chrome.exe"):
                path = Path(os.environ[base]) / exe
                if path.is_file():
                    return str(path)
    for name in ("Google Chrome", "Microsoft Edge", "Chromium"):
        path = Path("/Applications") / (name + ".app") / "Contents/MacOS" / name
        if path.is_file():
            return str(path)
    raise SystemExit("Set BROWSER_TEST_EXE to the Chrome, Chromium or Edge executable.")


def main():
    fixture = (TESTS / "checkin-fixture.html").read_text(encoding="utf-8")
    adapter = (ASSETS / "checkin.js").read_text(encoding="utf-8")
    scheduled = (ASSETS / "auto-duty.js").read_text(encoding="utf-8")
    js = adapter[adapter.index("(function (showCalendar,"):].strip()
    auto = scheduled[scheduled.index("(function(read,"):].strip()
    forbidden = r"\b(fetch|XMLHttpRequest|localStorage|sessionStorage|cookie|password)\b"
    if (js.count(".click(") != 1 or auto.count(".click(") != 3 or
            re.search(forbidden, js + "\n" + auto) or re.search(r"\bsubmit\b", js) or
            re.search(r"\b(latitude|longitude|geolocation)\b", auto)):
        raise SystemExit("Adapter capability check failed")
    school = (ASSETS / "school.js").read_text(encoding="utf-8")
    timetable = (TESTS / "school-fixture.html").read_text(encoding="utf-8")
    if re.search(forbidden, school) or school.count("__TASK__") != 1:
        raise SystemExit("School adapter capability check failed")
    run("check-in", fixture.replace("/* BUILT_ADAPTER */", js).replace("/* AUTO_ADAPTER */", auto))
    run("school", timetable.replace("/* SCHOOL_ADAPTER */", school.replace("__TASK__", "task")))


def run(name, source):
    with tempfile.TemporaryDirectory(prefix="zonenan-test-") as tmp:
        html = Path(tmp) / "test.html"
        html.write_text(source, encoding="utf-8")
        result = subprocess.run([
            browser(), "--headless=new", "--disable-gpu", "--disable-extensions",
            "--disable-component-update", "--disable-background-networking",
            "--no-first-run", "--no-default-browser-check",
            "--user-data-dir=" + str(Path(tmp) / "browser"), "--dump-dom", html.as_uri()
        ], capture_output=True, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0), timeout=60)
        match = re.search(rb"<body>(PASSED \d+|FAIL [^<]+)\s*</body>", result.stdout)
        if not match:
            raise SystemExit("No test result from the browser")
        message = match.group(1).decode("utf-8")
        if result.returncode or not message.startswith("PASSED "):
            raise SystemExit(message)
        print(name, message)


if __name__ == "__main__":
    main()

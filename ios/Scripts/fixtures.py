"""Assemble the same offline pages the Android regression tests use."""
from pathlib import Path
import sys

root = Path(__file__).resolve().parents[2]
out = Path(sys.argv[1])
assets = root / "app/src/main/assets"


def read(name):
    return (assets / name).read_text(encoding="utf-8")


def write(name, replacements):
    page = (root / "tests" / (name + "-fixture.html")).read_text(encoding="utf-8")
    if "connect-src 'none'" not in page:
        raise ValueError("offline content policy missing")
    for key, value in replacements.items():
        marker = "/* " + key + "_ADAPTER */"
        if page.count(marker) != 1:
            raise ValueError("missing marker " + key)
        page = page.replace(marker, value)
    (out / (name + ".html")).write_text(page, encoding="utf-8")


adapt = read("checkin.js")
auto = read("auto-duty.js")
write("checkin", {
    "BUILT": adapt[adapt.index("(function (showCalendar,"):].strip(),
    "AUTO": auto[auto.index("(function(read,"):].strip(),
})
write("school", {"SCHOOL": read("school.js").replace("__TASK__", "task")})

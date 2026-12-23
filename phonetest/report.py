"""Turns what the virtual phone logged into a short report, and fails if a test did."""
import pathlib
import re
import sys

api, out = sys.argv[1], pathlib.Path(sys.argv[2])
lines, failed, passed = [], 0, 0
for name in ("logcat-1.txt", "logcat-2.txt"):
    log = out / name
    if not log.exists():
        lines.append(f"{name} is missing")
        failed += 1
        continue
    text = log.read_text(errors="replace")
    for line in text.splitlines():
        found = re.search(r"PhoneTest\s*: (.*)", line)
        if found and not found.group(1).startswith("START"):
            lines.append(found.group(1))
            passed += found.group(1).startswith("PASS")
            failed += found.group(1).startswith("FAIL")
    # Only WCMP's own crashes
    for crash in re.finditer(r"FATAL EXCEPTION.*\n.*Process: com\.numan\.wcmp,.*\n(?:.*AndroidRuntime.*\n){0,14}", text):
        failed += 1
        lines.append("WCMP CRASHED")
        lines += [re.sub(r".*AndroidRuntime: ", "  | ", part) for part in crash.group(0).splitlines()]
for result in sorted(out.glob("[0-9]*-*.txt")):
    text = result.read_text(errors="replace")
    if "OK (" not in text and "FAILURES!!!" not in text:
        failed += 1
        lines += [f"{result.stem} did not finish"] + ["  | " + part for part in text.splitlines()[-15:]]

title = f"API {api}: {passed} passed, {failed} failed"
report = "\n".join([title, *lines])
(out / "report.txt").write_text(report)
print(report)

# Notes can be read without signing in to GitHub. Each may hold about 4 KB
chunk, chunks = "", []
for line in report.splitlines():
    if len(chunk) + len(line) > 3500:
        chunks.append(chunk)
        chunk = ""
    chunk += line[:900] + "\n"
chunks.append(chunk)
for number, part in enumerate(chunks[:9], 1):
    body = part.replace("%", "%25").replace("\r", "").replace("\n", "%0A")
    print(f"::notice title=API {api} part {number}::{body}")
sys.exit(1 if failed or not passed else 0)

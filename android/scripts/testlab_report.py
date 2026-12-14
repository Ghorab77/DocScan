"""Turn Firebase Test Lab results into GitHub annotations and a step summary.

usage: testlab_report.py <title> <gcloud log> [results dir]

The gcloud log gives the outcome per device; the results dir (downloaded from the
Test Lab bucket) holds JUnit XML per device with the failure messages.
GitHub keeps at most 10 error annotations per step, so failures are grouped by test.
"""
import os
import re
import sys
import xml.etree.ElementTree as ET
from collections import OrderedDict


def esc(s):
    return s.replace("%", "%25").replace("\r", "").replace("\n", "%0A")


def main():
    title, log_path = sys.argv[1], sys.argv[2]
    results = sys.argv[3] if len(sys.argv) > 3 else None
    log = open(log_path, encoding="utf-8", errors="replace").read()

    # Outcome table rows look like: | Failed | MediumPhone.arm-34-ar-portrait | 2 test cases failed, 20 passed |
    rows = []
    for line in log.splitlines():
        cells = [c.strip() for c in re.split(r"[│|]", line) if c.strip()]
        if len(cells) >= 3 and cells[0] in ("Passed", "Failed", "Inconclusive", "Skipped", "Flaky"):
            rows.append(cells[:3])

    failures = OrderedDict()  # test -> {"devices": [...], "message": str}
    totals = {"tests": 0, "failed": 0}
    if results and os.path.isdir(results):
        for root, _, files in os.walk(results):
            for f in files:
                if not (f.startswith("test_result") and f.endswith(".xml")):
                    continue
                dev = os.path.relpath(root, results).split(os.sep)
                dev = next((p for p in reversed(dev) if "-" in p), dev[-1])
                try:
                    tree = ET.parse(os.path.join(root, f))
                except ET.ParseError:
                    continue
                for case in tree.iter("testcase"):
                    totals["tests"] += 1
                    bad = case.find("failure")
                    if bad is None:
                        bad = case.find("error")
                    if bad is None:
                        continue
                    totals["failed"] += 1
                    name = f"{case.get('classname', '').split('.')[-1]}.{case.get('name')}"
                    text = (bad.get("message") or "") + "\n" + (bad.text or "")
                    # Keep the message and the first app frames.
                    keep = [l for l in text.strip().splitlines() if "com.docscan" in l or not l.strip().startswith("at ")]
                    # A crash with no app frame (inside a library) is only traceable by its own frames.
                    if not any("com.docscan" in l for l in keep) and "Exception" in text:
                        keep = text.strip().splitlines()
                    entry = failures.setdefault(name, {"devices": [], "message": "\n".join(keep[:14])[:1800]})
                    entry["devices"].append(dev)

    summary = [f"## {title}", ""]
    if rows:
        summary += ["| Outcome | Device | Details |", "|---|---|---|"] + [f"| {a} | {b} | {c} |" for a, b, c in rows]
    if totals["tests"]:
        summary += ["", f"{totals['tests']} test runs, {totals['failed']} failed."]
    for line in log.splitlines():
        if "console.firebase.google.com" in line:
            summary += ["", line.strip()]
            break
    with open(os.environ.get("GITHUB_STEP_SUMMARY", os.devnull), "a", encoding="utf-8") as out:
        out.write("\n".join(summary) + "\n")
        for name, e in failures.items():
            out.write(f"\n### {name}\nDevices: {', '.join(e['devices'])}\n```\n{e['message']}\n```\n")

    for a, b, c in rows:
        print(f"::notice::{esc(f'{title}: {a} on {b}: {c}')}")
    items = list(failures.items())
    for name, e in items[:9]:
        print(f"::error title={esc(name)}::{esc(name + ' failed on ' + ', '.join(e['devices']) + chr(10) + e['message'])}")
    if len(items) > 9:
        rest = "; ".join(f"{n} ({', '.join(e['devices'])}): {e['message'].splitlines()[0] if e['message'] else ''}" for n, e in items[9:])
        print(f"::error title=More failures::{esc(rest[:3000])}")
    if any(r[0] == "Failed" for r in rows) and not items:
        print(f"::error::{esc(title + ': failed on a device (crash or timeout); see the Test Lab console link in the run summary')}")


if __name__ == "__main__":
    main()

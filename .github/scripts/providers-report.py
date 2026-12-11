#!/usr/bin/env python3
"""Summarise live provider test results (surefire XML) as markdown + GitHub annotations.

Usage: providers-report.py [output.md]
Always exits 0: broken providers are reported, never fail the job.
"""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

MARKER = "<!-- skraper-providers-report -->"
REPORTS = "skrapers/target/surefire-reports/TEST-*.xml"
PROVIDER_RE = re.compile(r"^ru\.sokomishalov\.skraper\.provider\.([^.]+)\.[^.]*SkraperTest$")


def provider_name(classname):
    m = PROVIDER_RE.match(classname)
    return m.group(1) if m else classname.rsplit(".", 1)[-1]


def first_line(text, limit=200):
    line = next((l.strip() for l in (text or "").splitlines() if l.strip()), "")
    line = line.replace("|", "\\|").replace("<", "&lt;").replace(">", "&gt;")
    return line if len(line) <= limit else line[: limit - 1] + "..."


def collect():
    providers = {}
    for path in sorted(glob.glob(REPORTS)):
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError:
            continue
        for tc in root.iter("testcase"):
            cls = tc.get("classname") or root.get("name") or "unknown"
            p = providers.setdefault(provider_name(cls), {"passed": 0, "failed": 0, "skipped": 0, "failures": []})
            bad = tc.find("failure")
            if bad is None:
                bad = tc.find("error")
            if bad is not None:
                p["failed"] += 1
                msg = bad.get("message") or bad.text or bad.get("type") or ""
                p["failures"].append((tc.get("name") or "?", first_line(msg)))
            elif tc.find("skipped") is not None:
                p["skipped"] += 1
            else:
                p["passed"] += 1
    return providers


def render(providers):
    lines = [MARKER, "## Provider health (live tests)", ""]
    if not providers:
        lines.append("No live test reports found (the build may have failed before tests ran).")
        return "\n".join(lines) + "\n"

    def status(p):
        if p["failed"]:
            return "broken"
        return "ok" if p["passed"] else "skipped"

    rank = {"broken": 0, "skipped": 1, "ok": 2}
    names = sorted(providers, key=lambda n: (rank[status(providers[n])], n.lower()))
    ok = sum(status(providers[n]) == "ok" for n in names)
    broken = sum(status(providers[n]) == "broken" for n in names)
    skipped = sum(status(providers[n]) == "skipped" for n in names)
    lines += [f"**{ok}** providers OK, **{broken}** broken, **{skipped}** skipped-only.", ""]
    lines += ["| provider | status | passed | failed | skipped |", "|---|---|---|---|---|"]
    icons = {"ok": "✅ ok", "broken": "❌ broken", "skipped": "⏭️ skipped"}
    for n in names:
        p = providers[n]
        lines.append(f"| {n} | {icons[status(p)]} | {p['passed']} | {p['failed']} | {p['skipped']} |")
    for n in names:
        p = providers[n]
        if not p["failed"]:
            continue
        lines += ["", f"<details><summary>{n}: {p['failed']} failing test(s)</summary>", ""]
        for test, msg in p["failures"]:
            test = test.replace("|", "\\|")
            lines.append(f"- `{test}`: {msg}")
        lines += ["", "</details>"]
    return "\n".join(lines) + "\n"


def main():
    providers = collect()
    if not providers:
        print("::warning title=Providers report::no surefire reports found")
    for n, p in sorted(providers.items()):
        if p["failed"]:
            print(f"::warning title=Provider broken: {n}::{p['failed']} failing test(s)")
    md = render(providers)
    targets = [t for t in (os.environ.get("GITHUB_STEP_SUMMARY"), sys.argv[1] if len(sys.argv) > 1 else None) if t]
    for t in targets:
        with open(t, "a" if t == os.environ.get("GITHUB_STEP_SUMMARY") else "w", encoding="utf-8") as f:
            f.write(md)
    if not targets:
        print(md)


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # never fail the job
        print(f"::warning title=Providers report::report script error: {e}")
    sys.exit(0)

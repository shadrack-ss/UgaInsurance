#!/usr/bin/env python3
"""Counts the Must requirements in DEVELOPMENT_PLAN.md Appendix A by how fully they are delivered.

A row is `| ID | Pri | Requirement | When |`. The When column decides the class:
  Partial  - contains "Partial"
  Later    - starts with "Later"
  Full     - anything else that names a build day (D1..D10), including "(Mock ...)" ones, which work against a mock
Run it from the repository root. It exits 1 if a Must row has no When, so the table cannot silently rot.
"""
import re
import sys
from collections import Counter

rows = []
for line in open("DEVELOPMENT_PLAN.md", encoding="utf-8"):
    m = re.match(r"^\|\s*((?:FR|NFR|EIR)-[A-Z]+-\d+)\s*\|\s*([MSC])\s*\|(.*)\|\s*([^|]*?)\s*\|\s*$", line)
    if m:
        rows.append((m.group(1), m.group(2), m.group(3).strip(), m.group(4).strip()))

def klass(when):
    w = when.replace("*", "").lower()
    if not w:
        return "missing"
    if "partial" in w:
        return "partial"
    if w.startswith("later"):
        return "later"
    return "full" if re.search(r"\bd(10|[1-9])\b", w) else "other"

missing = 0
for label, prefix in (("Functional (FR)", "FR"), ("Non-functional and interface (NFR, EIR)", None)):
    musts = [r for r in rows if r[1] == "M" and ((r[0].startswith("FR-")) if prefix else not r[0].startswith("FR-"))]
    count = Counter(klass(r[3]) for r in musts)
    missing += count["missing"]
    full = count["full"]
    print(f"{label} Musts: {len(musts)}   full {full} ({100 * full // max(1, len(musts))}%)   partial {count['partial']}   later {count['later']}   other {count['other']}")
    for k in ("partial", "later", "other", "missing"):
        for r in musts:
            if klass(r[3]) == k:
                print(f"    {k:8} {r[0]:10} {r[2][:58]:58} [{r[3].replace('*', '')[:40]}]")
print("All rows:", len(rows), dict(Counter(r[1] for r in rows)))
sys.exit(1 if missing else 0)

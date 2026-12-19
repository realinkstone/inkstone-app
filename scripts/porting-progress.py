#!/usr/bin/env python3
"""Counts the feature tracker in docs/PORTING.md: done and partial features, in total and per area."""
import re
from collections import OrderedDict
from pathlib import Path

rows = re.findall(r"^\| ([A-Za-z ]+) \| (.+?) \| (done|partial|todo) \|$", Path(__file__).parent.parent.joinpath("docs/PORTING.md").read_text(), re.M)
areas = OrderedDict()
for area, _feature, state in rows:
    areas.setdefault(area, {"done": 0, "partial": 0, "todo": 0})[state] += 1

def percent(counts):
    total = sum(counts.values())
    return 100 * (counts["done"] + 0.5 * counts["partial"]) / total

total = {"done": 0, "partial": 0, "todo": 0}
for area, counts in areas.items():
    print(f"{area:<11} {counts['done']:>2} done {counts['partial']:>2} partial {counts['todo']:>2} todo  {percent(counts):5.1f}%")
    for state, n in counts.items():
        total[state] += n
print(f"{'All':<11} {total['done']:>2} done {total['partial']:>2} partial {total['todo']:>2} todo  {percent(total):5.1f}%")

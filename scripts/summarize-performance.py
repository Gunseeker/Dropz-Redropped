#!/usr/bin/env python3
"""Summarize warmed Dropz GameTest measurement windows."""
import argparse
import re
import statistics
from pathlib import Path

FIELDS = (
    "round", "ticks", "median", "p95", "serverCpu", "workerCpu",
    "serverBytes", "workerBytes", "gc", "active", "sleeping", "substeps",
)
SAMPLE = re.compile(r"DROPZ SAMPLE ([\w_]+) " + " ".join(
    rf"{key}=(-?[\d.]+)" for key in FIELDS
))


def read_run(path):
    samples = {}
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        match = SAMPLE.search(line)
        if not match:
            continue
        workload, *data = match.groups()
        row = dict(zip(FIELDS, map(float, data)))
        if row["round"] >= 0:
            samples.setdefault(workload, []).append(row)
    if not samples or any(len(rows) != 3 for rows in samples.values()):
        raise ValueError(f"Incomplete measured rounds in {path}")
    return samples


def merge_runs(root, names):
    merged = {}
    for name in names:
        for workload, rows in read_run(root / name / "logs" / "latest.log").items():
            merged.setdefault(workload, []).extend(rows)
    return merged


def summarize(rows, key):
    values = [row[key] for row in rows]
    return f"{statistics.median(values):.2f} [{min(values):.2f}..{max(values):.2f}]"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("groups", nargs="+", help="label=run1,run2")
    args = parser.parse_args()
    print("Group/workload | n | tick median ms | tick p95 ms | server CPU ms/tick | worker CPU ms/tick | server bytes/tick | worker bytes/tick | worker substeps/tick | end active | end sleeping")
    print("--- | --- | --- | --- | --- | --- | --- | --- | --- | --- | ---")
    for group in args.groups:
        label, names = group.split("=", 1)
        for workload, rows in sorted(merge_runs(args.root, names.split(",")).items()):
            for row in rows:
                row["substeps"] /= row["ticks"]
            metrics = ("median", "p95", "serverCpu", "workerCpu", "serverBytes", "workerBytes",
                       "substeps", "active", "sleeping")
            print(" | ".join([f"{label}/{workload}", str(len(rows))] + [
                summarize(rows, key) for key in metrics
            ]))


if __name__ == "__main__":
    main()

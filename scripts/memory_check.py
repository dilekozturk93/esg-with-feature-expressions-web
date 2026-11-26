#!/usr/bin/env python3
"""
Repeats one sampled-products request against a local instance and records,
after each request, how long it took, what it returned, and how much heap is
still live once a full GC has run.

    python3 scripts/memory_check.py http://localhost:8080 --pid <java pid> --runs 5

The request is Experiment C's Tesla enumeration cell from scripts/experiment.py
(sample size 10, seed 42, event-couple coverage), so a heap that keeps growing
from one request to the next shows up as a rising "live after GC" column.
`jcmd <pid> GC.class_histogram` forces a full GC before it counts, so its total
is the live heap; the top of each histogram is written next to --out so that
two runs can be compared class by class.
"""
import argparse
import json
import os
import re
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from experiment import Client, source_of  # noqa: E402


def histogram(pid, top):
    text = subprocess.run(["jcmd", str(pid), "GC.class_histogram"], capture_output=True,
                          text=True, check=True).stdout
    total = re.search(r"^Total\s+(\d+)\s+(\d+)", text, re.M)
    lines = [line for line in text.splitlines() if re.match(r"\s*\d+:", line)][:top]
    return int(total.group(2)) if total else None, lines


def cpu_percent(pid):
    out = subprocess.run(["ps", "-o", "%cpu=", "-p", str(pid)], capture_output=True, text=True).stdout
    return float(out.strip() or 0)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base_url")
    parser.add_argument("--pid", type=int, required=True, help="the server's JVM, for jcmd")
    parser.add_argument("--runs", type=int, default=5)
    parser.add_argument("--model", default="Tesla")
    parser.add_argument("--sampler", default="enumeration")
    parser.add_argument("--sample-size", type=int, default=10)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--coverage-length", type=int, default=2)
    parser.add_argument("--top", type=int, default=25, help="histogram rows kept per snapshot")
    parser.add_argument("--out", default="memory_check.log")
    args = parser.parse_args(argv)

    client = Client(args.base_url)
    body = dict(source_of(args.model), sampleSize=args.sample_size, seed=args.seed,
                sampler=args.sampler, coverageLength=args.coverage_length)

    log = open(args.out, "w")

    def snapshot(label):
        live, lines = histogram(args.pid, args.top)
        log.write(f"=== {label}: live after GC = {live} bytes\n" + "\n".join(lines) + "\n\n")
        log.flush()
        return live

    baseline = snapshot("before any request")
    print(f"live heap before any request: {baseline / 2**20:.1f} MiB", flush=True)
    print("run  status  wall_s   products  sequences  live_after_GC_MiB  cpu%_10s_later", flush=True)

    for run in range(1, args.runs + 1):
        # Longer than any server-side limit, so the client never gives up first.
        status, payload, wall = client.post("/api/generate/sampled", body, timeout=1200)
        products = payload.get("products") if isinstance(payload, dict) else None
        ids = [p["productId"] for p in products] if products else []
        sequences = sum(p["sequenceCount"] for p in products) if products else None
        time.sleep(10)
        cpu = cpu_percent(args.pid)
        live = snapshot(f"after request {run} (HTTP {status}, {wall:.1f} s)")
        detail = "" if status == 200 else "  " + json.dumps(payload)[:300]
        print(f"{run:>3}  {status!s:>6}  {wall:7.1f}  {len(ids):>8}  {sequences!s:>9}  "
              f"{live / 2**20:17.1f}  {cpu:14.1f}{detail}", flush=True)
        if ids:
            print(f"     products: {' '.join(map(str, ids))}", flush=True)
        log.write(f"request {run}: HTTP {status} {wall:.3f}s products={ids} sequences={sequences}"
                  f" serverTotalTimeMs={payload.get('totalTimeMs') if isinstance(payload, dict) else None}\n\n")
        log.flush()


if __name__ == "__main__":
    main()

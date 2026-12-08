#!/usr/bin/env python3
"""
Samples of 400 products on the Tesla Web Configurator, with each sampler.

A companion to scripts/experiment.py, whose Experiment C measures samples of
ten. The protocol is the same: one untimed warm-up request, then 11 timed
requests; the median is reported and every single time is written out.

    python3 scripts/experiment_tesla400.py http://localhost:8080 --out tesla-400.csv
"""
import argparse
import csv
import statistics
import sys

import experiment

SAMPLE_SIZE = 400
SEED = 42
COVERAGE_LENGTH = 2
CLIENT_TIMEOUT_S = 330  # above the server's own 300 s limit, so the server decides


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base_url")
    parser.add_argument("--out", default="tesla-400.csv")
    args = parser.parse_args(argv)
    client = experiment.Client(args.base_url)

    # The same global warm-up as experiment.py.
    client.get("/")
    selection = experiment.a_valid_selection(client, "El")
    for length in experiment.LENGTHS:
        client.post("/api/generate", dict(experiment.source_of("El"),
                    featureSelection=selection, coverageLength=length))
    client.post("/api/generate/all", dict(experiment.source_of("El"), coverageLength=2))

    with open(args.out, "w", newline="") as out:
        writer = csv.writer(out)
        writer.writerow(["model", "sampler", "sample_size", "seed", "coverage", "run",
                         "wall_s", "products", "sequences", "total_events",
                         "min_coverage_pct", "status"])
        for sampler in ("enumeration", "unigen"):
            body = dict(experiment.source_of("Tesla"), sampleSize=SAMPLE_SIZE, seed=SEED,
                        sampler=sampler, coverageLength=COVERAGE_LENGTH)
            times = []
            for run in range(experiment.RUNS + 1):
                status, payload, wall = client.post("/api/generate/sampled", body, CLIENT_TIMEOUT_S)
                products = payload.get("products", []) if status == 200 else []
                label = "warm-up" if run == 0 else str(run)
                writer.writerow(["Tesla", sampler, SAMPLE_SIZE, SEED,
                                 experiment.COVERAGE[COVERAGE_LENGTH], label, round(wall, 3),
                                 len(products),
                                 sum(p["sequenceCount"] for p in products),
                                 sum(p["totalEventCount"] for p in products),
                                 min((p["coveragePercentage"] for p in products), default=""),
                                 "ok" if status == 200 else f"HTTP {status}: {str(payload.get('error', ''))[:80]}"])
                out.flush()
                print(f"  {sampler:12} {label:8} {wall:8.3f} s  {len(products)} products", flush=True)
                if status != 200:
                    break
                if run > 0:
                    times.append(wall)
            if len(times) == experiment.RUNS:
                writer.writerow(["Tesla", sampler, SAMPLE_SIZE, SEED,
                                 experiment.COVERAGE[COVERAGE_LENGTH], "median",
                                 round(statistics.median(times), 3), "", "", "", "", "ok"])
                print(f"  {sampler:12} median   {statistics.median(times):8.3f} s", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""
Suite sizes as the page shows them, for the settings scripts/experiment.py times.

The engine reports a test sequence at event-triple and event-quadruple coverage
as a walk over tuples ("pay:change -> change:soda"), and its event count is the
number of tuples. The page, and the CSV it exports, show every sequence as the
events a tester runs. This script requests the same suites as experiment.py
(same models, same product for the single-product cells, same samples) and
counts sequences and events that way. It times nothing.

    python3 scripts/suite_sizes.py http://localhost:8080 --out suite-sizes.csv
"""
import argparse
import csv
import re
import sys

import experiment

SUFFIX = re.compile(r"_\d+$")


def event_walk(sequence):
    """The events of one sequence: the port of eventWalkOf in static/app.js."""
    tuples = [[SUFFIX.sub("", part) for part in token.split(":")] for token in sequence]
    if not tuples:
        return []
    walk = list(tuples[0])
    for previous, current in zip(tuples, tuples[1:]):
        if len(current) > 1 and previous[1:] == current[:-1]:
            walk.append(current[-1])
        else:
            walk.extend(current)
    return walk


def size_of(products):
    sequences = sum(len(p["testSequences"]) for p in products)
    events = sum(len(event_walk(s)) for p in products for s in p["testSequences"])
    coverage = min(p["coveragePercentage"] for p in products)
    return sequences, events, coverage


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base_url")
    parser.add_argument("--out", default="suite-sizes.csv")
    args = parser.parse_args(argv)
    client = experiment.Client(args.base_url)

    with open(args.out, "w", newline="") as out:
        writer = csv.writer(out)
        writer.writerow(["setting", "model", "coverage", "products", "sequences",
                         "events", "min_coverage_pct", "product_features"])

        def record(setting, model, length, products, features=""):
            sequences, events, coverage = size_of(products)
            writer.writerow([setting, model, experiment.COVERAGE[length], len(products),
                             sequences, events, coverage, features])
            out.flush()
            print(f"  {setting:22} {model:6} {experiment.COVERAGE[length]:16} "
                  f"{len(products):5} products {sequences:7} sequences {events:8} events "
                  f"min {coverage}%", flush=True)

        for name in experiment.MODEL_ORDER:
            selection = experiment.a_valid_selection(client, name)
            chosen = " ".join(sorted(f for f, on in selection.items() if on))
            for length in experiment.LENGTHS:
                status, payload, _ = client.post("/api/generate", dict(
                    experiment.source_of(name), featureSelection=selection, coverageLength=length))
                if status != 200:
                    sys.exit(f"{name} single {length}: HTTP {status} {payload}")
                record("single", name, length, [payload], chosen)

        for name in experiment.MODEL_ORDER:
            for length in experiment.LENGTHS:
                status, payload, _ = client.post("/api/generate/all", dict(
                    experiment.source_of(name), coverageLength=length), timeout=330)
                if status != 200:
                    print(f"  all                    {name:6} not run: {payload.get('error', status)}")
                    break
                record("all", name, length, payload["products"])

        for name, sample_size in (("El", 10), ("Tesla", 10), ("Tesla", 400)):
            for sampler in ("enumeration", "unigen"):
                status, payload, _ = client.post("/api/generate/sampled", dict(
                    experiment.source_of(name), sampleSize=sample_size, seed=42,
                    sampler=sampler, coverageLength=2), timeout=330)
                if status != 200:
                    sys.exit(f"{name} {sampler} {sample_size}: HTTP {status} {payload}")
                products = payload["products"]
                record(f"sample {sample_size} {sampler}", name, 2, products,
                       "ids " + " ".join(str(p["productId"]) for p in products[:10]))
    return 0


if __name__ == "__main__":
    sys.exit(main())

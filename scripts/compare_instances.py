#!/usr/bin/env python3
"""
Checks that two running instances generate the same suites.

    python3 scripts/compare_instances.py http://localhost:8090 http://localhost:8091

Meant for a change that should not alter what the tool generates: run the
build before the change on one port and the build after it on another, and
every mode is asked the same questions of both on the three bundled lines —
all products, sampled by enumeration, a single product and a multi-product set,
at each coverage length. Everything in the answers is compared except the
timings.
"""
import argparse
import sys
import os

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from experiment import Client, source_of  # noqa: E402

MODELS = ["SVM", "eM", "El"]
LENGTHS = [1, 2, 3, 4]
TIMINGS = {"generationTimeMs", "totalTimeMs"}


def without_timings(value):
    if isinstance(value, dict):
        return {k: without_timings(v) for k, v in value.items() if k not in TIMINGS}
    if isinstance(value, list):
        return [without_timings(v) for v in value]
    return value


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("before")
    parser.add_argument("after")
    args = parser.parse_args(argv)
    clients = [Client(args.before), Client(args.after)]

    def ask(path, body):
        answers = [c.post(path, body, timeout=400) for c in clients]
        return [(status, without_timings(payload)) for status, payload, _ in answers]

    cases = failures = 0

    def check(label, answers):
        nonlocal cases, failures
        cases += 1
        (s1, p1), (s2, p2) = answers
        same = s1 == s2 and p1 == p2
        failures += not same
        size = len(p1.get("products", [])) if isinstance(p1, dict) and "products" in p1 else 1
        print(f"{'same' if same else 'DIFFERENT':9}  {label:44} HTTP {s1}/{s2}  products={size}", flush=True)
        return p1

    for name in MODELS:
        src = source_of(name)
        for length in LENGTHS:
            everything = check(f"{name} all products L={length}",
                               ask("/api/generate/all", dict(src, coverageLength=length)))
            check(f"{name} sampled enumeration n=5 seed=42 L={length}",
                  ask("/api/generate/sampled", dict(src, sampleSize=5, seed=42,
                                                    sampler="enumeration", coverageLength=length)))
            selections = [p["featureSelection"] for p in everything.get("products", [])]
            if selections:
                check(f"{name} single product (first) L={length}",
                      ask("/api/generate", dict(src, featureSelection=selections[0],
                                                coverageLength=length)))
                check(f"{name} multi product (first three) L={length}",
                      ask("/api/generate/multi", dict(src, products=selections[:3],
                                                      coverageLength=length)))

    print(f"\n{cases - failures}/{cases} identical")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()

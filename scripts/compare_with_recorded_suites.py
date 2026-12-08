#!/usr/bin/env python3
"""
Compares the suites a running instance generates with suites recorded by the
research pipeline of the engine repository.

The records are the per-product files the experiment drivers write,
<records>/**/Cases/<SPL folder>/testsequences/L<k>/P<nnnn>_L<k>.txt, one line
per sequence ("7 : pay, change, soda, ...") and a last line with the coverage,
next to <SPL>_ProductConfigurations.txt, which gives the features of each
product. A collected run has one such tree per node; a product recorded on
several nodes must have the same record on each.

For every recorded product and coverage level the same product is requested
from the instance, its sequences are written as events (as the page shows
them), and the two suites are compared as multisets of sequences, together
with the coverage.

    python3 scripts/compare_with_recorded_suites.py http://localhost:8080 <records>
"""
import argparse
import collections
import glob
import os
import re
import sys

import experiment
from suite_sizes import event_walk

FOLDERS = {"SVM": "SodaVendingMachine", "eM": "eMail", "El": "Elevator"}
CONFIG_LINE = re.compile(r"^(P\d+): <(.*)>:\d+ features")


def normalise(event):
    return event.strip().replace(" ", "_")


def read_record(path):
    sequences, coverage = [], None
    for line in open(path, encoding="utf-8"):
        line = line.rstrip("\n")
        if not line.strip():
            continue
        match = re.match(r"^L\d is ([\d.]+)%", line)
        if match:
            coverage = float(match.group(1))
            continue
        length, _, events = line.partition(" : ")
        events = [normalise(e) for e in events.split(", ")]
        if int(length) != len(events):
            sys.exit(f"{path}: line says {length} events, has {len(events)}")
        sequences.append(tuple(events))
    return sequences, coverage


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base_url")
    parser.add_argument("records")
    args = parser.parse_args(argv)
    client = experiment.Client(args.base_url)

    total = agree = 0
    for name, folder in FOLDERS.items():
        trees = sorted(glob.glob(os.path.join(args.records, "**", "Cases", folder), recursive=True))
        configurations, records = {}, {}
        for tree in trees:
            for listing in glob.glob(os.path.join(tree, "*_ProductConfigurations.txt")):
                for line in open(listing, encoding="utf-8"):
                    match = CONFIG_LINE.match(line)
                    if match:
                        chosen = frozenset(f.strip() for f in match.group(2).split(",") if f.strip())
                        if configurations.setdefault(match.group(1), chosen) != chosen:
                            sys.exit(f"{name} {match.group(1)}: two different configurations recorded")
            for path in glob.glob(os.path.join(tree, "testsequences", "L[1-4]", "P*_L[1-4].txt")):
                product, level = re.match(r"(P\d+)_L(\d)\.txt", os.path.basename(path)).groups()
                record = read_record(path)
                if records.setdefault((product, int(level)), record) != record:
                    sys.exit(f"{name} {product} L{level}: the nodes recorded different suites")

        features = client.get("/api/example/" + name.lower())["features"]
        products = sorted({product for product, _ in records})
        differing = []
        for (product, level), (recorded, recorded_coverage) in sorted(records.items()):
            selection = {feature: feature in configurations[product] for feature in features}
            unknown = configurations[product] - set(features)
            if unknown:
                sys.exit(f"{name} {product}: features the instance does not know: {sorted(unknown)}")
            status, payload, _ = client.post("/api/generate", dict(
                splName=name, featureSelection=selection, coverageLength=level))
            total += 1
            if status != 200:
                differing.append(f"{product} L{level}: HTTP {status} {payload.get('error', '')}")
                continue
            generated = [tuple(normalise(e) for e in event_walk(s)) for s in payload["testSequences"]]
            same_suite = collections.Counter(generated) == collections.Counter(recorded)
            same_coverage = (recorded_coverage is None
                             or abs(payload["coveragePercentage"] - recorded_coverage) < 0.01)
            if same_suite and same_coverage:
                agree += 1
            else:
                differing.append(f"{product} L{level}: suite {'same' if same_suite else 'differs'} "
                                 f"({len(generated)} generated, {len(recorded)} recorded), coverage "
                                 f"{payload['coveragePercentage']} against {recorded_coverage}")
        print(f"{name}: {len(products)} products, {len(records)} recorded suites, "
              f"{len(records) - len(differing)} agree")
        for line in differing[:10]:
            print("   " + line)
    print(f"{agree} of {total} cases agree")
    return 0 if agree == total else 1


if __name__ == "__main__":
    sys.exit(main())

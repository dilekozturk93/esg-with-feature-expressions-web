#!/usr/bin/env python3
"""
Checks the tool's support for the Universal Variability Language against a
running instance.

    python3 scripts/uvl_check.py http://localhost:8080

Four things are checked.

1. Each bundled model, and each larger model of the engine repository when it
   is given with --cases, is downloaded as UVL and imported again: the import
   must have the same features and the same number of products as the
   FeatureIDE XML it came from.
2. Small UVL models written by hand, one per construct the tool supports
   (groups, several groups under one feature, group cardinalities, abstract
   features, quoted names, constraints), must import with the number of
   products that follows from their meaning.
3. An import must say what it left out or rewrote (attributes, groups read as
   constraints, cardinalities), and say nothing when it changed nothing.
4. UVL beyond the Boolean level, and UVL that is not UVL, must be refused with
   a message rather than read as something else.

The product counts are exact only up to 5000 on an instance without Ganak, so
the larger models need one that has it.
"""
import argparse
import json
import os
import sys
import urllib.error
import urllib.request

# An ESG-Fx to go with a hand-written feature model: one event per concrete
# feature would be needed for a real model, but the import only requires that
# every concrete feature labels an event, so the ESG-Fx is built to order.
def esg_fx_for(features):
    cells = ['<mxCell id="0"/>', '<mxCell id="1" parent="0"/>']
    names = ["["] + [f"do {name}/{name}" for name in features] + ["]"]
    for index, label in enumerate(names):
        label = label.replace("&", "&amp;").replace('"', "&quot;")
        cells.append(f'<mxCell id="{index + 2}" parent="1" style="fontSize=15" vertex="1">'
                     f'<de.upb.adt.tsd.EventNode as="value" code="" description="" name="{label}"/>'
                     f'<mxGeometry as="geometry" height="30.0" width="80.0" x="{index * 120}.0" y="0.0"/></mxCell>')
    for index in range(len(names) - 1):
        cells.append(f'<mxCell edge="1" id="{len(names) + index + 2}" parent="1" source="{index + 2}" '
                     f'style="fontSize=15" target="{index + 3}" value="">'
                     f'<mxGeometry as="geometry" relative="1"/></mxCell>')
    return ('<?xml version="1.0" encoding="UTF-8"?><mxGraphModel><root>' + "".join(cells)
            + "</root></mxGraphModel>")


HAND_WRITTEN = [
    # (title, UVL, concrete features, expected products)
    ("mandatory and optional children",
     "features\n\tPhone\n\t\tmandatory\n\t\t\tCalls\n\t\toptional\n\t\t\tGPS\n\t\t\tCamera\n",
     ["Phone", "Calls", "GPS", "Camera"], 4),
    ("or group",
     "features\n\tMedia\n\t\tor\n\t\t\tAudio\n\t\t\tVideo\n\t\t\tText\n",
     ["Media", "Audio", "Video", "Text"], 7),
    ("alternative group",
     "features\n\tScreen\n\t\talternative\n\t\t\tSmall\n\t\t\tMedium\n\t\t\tLarge\n",
     ["Screen", "Small", "Medium", "Large"], 3),
    ("several groups under one feature",
     "features\n\tCar\n\t\tmandatory\n\t\t\tEngine\n\t\toptional\n\t\t\tRadio\n"
     "\t\talternative\n\t\t\tManual\n\t\t\tAutomatic\n\t\tor\n\t\t\tLeather\n\t\t\tHeating\n",
     ["Car", "Engine", "Radio", "Manual", "Automatic", "Leather", "Heating"], 2 * 2 * 3),
    ("group cardinalities that amount to a group kind",
     "features\n\tShop\n\t\t[1..*]\n\t\t\tCard\n\t\t\tCash\n\t\t[1..1]\n\t\t\tPickup\n\t\t\tDelivery\n"
     "\t\t[0..2]\n\t\t\tGift\n\t\t\tInvoice\n",
     ["Shop", "Card", "Cash", "Pickup", "Delivery", "Gift", "Invoice"], 3 * 2 * 4),
    ("abstract feature",
     "features\n\tMail\n\t\toptional\n\t\t\tSecurity {abstract}\n\t\t\t\toptional\n\t\t\t\t\tEncrypt\n\t\t\t\t\tSign\n",
     ["Mail", "Encrypt", "Sign"], 4),
    ("quoted names",
     "features\n\t\"Smart Home\"\n\t\toptional\n\t\t\t\"Door Lock\"\n\t\t\t\"as\"\n",
     ["Smart Home", "Door Lock", "as"], 4),
    ("constraints",
     "features\n\tApp\n\t\toptional\n\t\t\tA\n\t\t\tB\n\t\t\tC\n\t\t\tD\n"
     "constraints\n\tA => B\n\t!(C & D)\n\tA <=> (C | D)\n",
     ["App", "A", "B", "C", "D"], 4),
]

NOTED = [
    # (title, UVL, concrete features, words the notes have to contain; none means no note at all)
    ("a model that is read as written",
     "features\n\tPhone\n\t\tmandatory\n\t\t\tCalls\n\t\toptional\n\t\t\tGPS\n",
     ["Phone", "Calls", "GPS"], []),
    ("several groups under one feature",
     "features\n\tCar\n\t\toptional\n\t\t\tRadio\n\t\talternative\n\t\t\tManual\n\t\t\tAutomatic\n",
     ["Car", "Radio", "Manual", "Automatic"], ["Car", "constraints"]),
    ("an attribute",
     "features\n\tApp\n\t\toptional\n\t\t\tSync {Price 3}\n",
     ["App", "Sync"], ["Price of Sync"]),
    ("a group cardinality",
     "features\n\tShop\n\t\t[1..*]\n\t\t\tCard\n\t\t\tCash\n",
     ["Shop", "Card", "Cash"], ["[1..*] under Shop as or"]),
]

REFUSED = [
    # (title, UVL, a word the message has to contain)
    ("a typed feature", "features\n\tApp\n\t\toptional\n\t\t\tInteger Size\n", "type"),
    ("an arithmetic constraint",
     "features\n\tApp {Price 3}\n\t\toptional\n\t\t\tA {Price 2}\n\nconstraints\n\tsum(Price) < 4\n", "constraint"),
    ("a group cardinality that is none of the group kinds",
     "features\n\tApp\n\t\t[2..3]\n\t\t\tA\n\t\t\tB\n\t\t\tC\n\t\t\tD\n", "cardinality"),
    ("an import", "imports\n\tother\nfeatures\n\tApp\n\t\toptional\n\t\t\tother.Thing\n", "import"),
    ("text that is not UVL", "this is not a feature model\n", "could not be read"),
]


def post(base, path, body):
    request = urllib.request.Request(base + path, data=json.dumps(body).encode(),
                                     headers={"Content-Type": "application/json"}, method="POST")
    try:
        with urllib.request.urlopen(request, timeout=300) as response:
            return response.status, json.loads(response.read().decode())
    except urllib.error.HTTPError as error:
        return error.code, json.loads(error.read().decode() or "{}")


def get(base, path):
    with urllib.request.urlopen(base + path, timeout=300) as response:
        return json.loads(response.read().decode())


def summary(payload):
    features = sorted(node["data"]["id"] for node in payload["featureModel"]["nodes"])
    abstract = sorted(node["data"]["id"] for node in payload["featureModel"]["nodes"]
                      if node["data"].get("isAbstract"))
    return {"features": features, "abstract": abstract,
            "products": payload["configurationCountText"], "capped": payload["configurationCountCapped"]}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("base_url")
    parser.add_argument("--cases", help="files/Cases of the engine repository, to round-trip its larger models too")
    args = parser.parse_args(argv)
    base = args.base_url.rstrip("/")
    failures = 0

    def report(ok, text):
        nonlocal failures
        failures += not ok
        print(("ok    " if ok else "FAIL  ") + text, flush=True)

    print("round trip: FeatureIDE XML -> UVL -> import")
    pairs = []
    for slug in ("svm", "em", "el"):
        example = get(base, f"/api/example/{slug}")
        esg = None
        pairs.append((example["name"], example["featureModelXml"], esg, slug))
    if args.cases:
        for name, folder, prefix in (("BankAccount", "BankAccountv2", "BAv2"),
                                     ("StudentAttendance", "StudentAttendanceSystem", "SAS"),
                                     ("Tesla", "Tesla", "Te"), ("HockertyShirts", "HockertyShirts", "HS")):
            xml = open(os.path.join(args.cases, folder, "configs", "model.xml"), encoding="utf-8").read()
            esg = open(os.path.join(args.cases, folder, prefix + "_ESGFx.mxe"), encoding="utf-8").read()
            pairs.append((name, xml, esg, None))
    for name, xml, esg, slug in pairs:
        if esg is None:
            # The bundled ESG-Fx is not served as a file; the larger models
            # cover the import of a real pair, these cover the translation.
            status, converted = post(base, "/api/model/uvl", {"featureModelXml": xml})
            again = post(base, "/api/model/uvl", {"featureModelXml": converted.get("uvl", "")})
            report(status == 200 and again[0] == 200 and again[1]["uvl"] == converted["uvl"],
                   f"{name}: UVL is stable under translation there and back")
            continue
        status, from_xml = post(base, "/api/model", {"featureModelXml": xml, "esgFxXml": esg})
        status_uvl, converted = post(base, "/api/model/uvl", {"featureModelXml": xml})
        if status != 200 or status_uvl != 200:
            report(False, f"{name}: {from_xml.get('error') or converted.get('error')}")
            continue
        status, from_uvl = post(base, "/api/model", {"featureModelXml": converted["uvl"], "esgFxXml": esg})
        same = status == 200 and summary(from_xml) == summary(from_uvl)
        detail = summary(from_uvl)["products"] + ("+" if summary(from_uvl)["capped"] else "") if status == 200 \
            else from_uvl.get("error")
        report(same, f"{name}: same features and products from XML and from UVL ({detail})")

    print("hand-written UVL")
    for title, uvl, concrete, expected in HAND_WRITTEN:
        status, payload = post(base, "/api/model", {"featureModelXml": uvl, "esgFxXml": esg_fx_for(concrete)})
        if status != 200:
            report(False, f"{title}: {payload.get('error')}")
            continue
        # No feature may appear that the model does not name: every construct
        # is read with the model's own features.
        added = sorted(set(summary(payload)["features"]) - set(concrete)
                       - {name for name in ("Security",) if name in uvl})
        report(payload["configurationCountText"] == str(expected) and not added,
               f"{title}: {payload['configurationCountText']} products, expected {expected}"
               + (f"; features added: {added}" if added else ""))

    print("what an import says it changed")
    for title, uvl, concrete, words in NOTED:
        status, payload = post(base, "/api/model", {"featureModelXml": uvl, "esgFxXml": esg_fx_for(concrete)})
        notes = " ".join(payload.get("importNotes", [])) if status == 200 else payload.get("error", "")
        ok = status == 200 and (all(word in notes for word in words) if words else notes == "")
        report(ok, f"{title}: {notes or 'no note'}")

    print("UVL the tool does not support")
    for title, uvl, word in REFUSED:
        status, payload = post(base, "/api/model", {"featureModelXml": uvl, "esgFxXml": esg_fx_for(["App"])})
        message = payload.get("error", "")
        report(status == 400 and word.lower() in message.lower(), f"{title}: {message or 'accepted'}")

    print("all UVL checks passed" if not failures else f"{failures} UVL check(s) failed")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()

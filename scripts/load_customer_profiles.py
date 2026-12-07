#!/usr/bin/env python3
"""Create 10 synthetic Customer Profile cards in CPS v0.1 using Faker."""

import argparse
import json
import random
import sys
import traceback
from pathlib import Path
from datetime import date
import requests
from faker import Faker

CPS_DEFAULT = "http://localhost:8090"
fake = Faker("ru_RU")


def attr(value, source="FAKER", confidence=1.0):
    return {"value": value, "source": source, "confidence": confidence}


def passport():
    return {
        "type": "PASSPORT_RF",
        "series": f"{random.randint(1000, 9999)}",
        "number": f"{random.randint(100000, 999999)}",
        "issuedBy": fake.company(),
        "issuedDate": fake.date_between(start_date="-20y", end_date="-1y").isoformat(),
    }


def make_person(index):
    birth = fake.date_of_birth(minimum_age=1, maximum_age=85)
    attrs = {
        "fullName": attr(fake.name()),
        "birthDate": attr(birth.isoformat()),
        "phone": attr(fake.phone_number(), confidence=0.95),
        "email": attr(fake.email(), confidence=0.9),
        "document": attr(passport()),
        "address": attr({
            "type": "REGISTRATION",
            "postalCode": fake.postcode(),
            "value": fake.address().replace("\n", ", "),
        }, confidence=0.9),
    }

    # Deliberately vary the profile shape to exercise append-only attributes/projection.
    if index % 3 == 0:
        attrs["snils"] = attr(f"{random.randint(100,999)}-{random.randint(100,999)}-{random.randint(100,999)} {random.randint(10,99)}", confidence=0.85)
    if index % 4 == 0:
        attrs["preferredContact"] = attr(random.choice(["PHONE", "EMAIL"]))

    return {"partyType": "PERSON", "attributes": attrs}


def make_legal_entity(index):
    attrs = {
        "name": attr(fake.company()),
        "inn": attr(str(random.randint(10**9, 10**10 - 1))),
        "kpp": attr(str(random.randint(10**8, 10**9 - 1))),
        "ogrn": attr(str(random.randint(10**12, 10**13 - 1))),
        "phone": attr(fake.phone_number(), confidence=0.95),
        "email": attr(fake.company_email(), confidence=0.9),
        "legalAddress": attr(fake.address().replace("\n", ", ")),
    }
    return {"partyType": "LEGAL_ENTITY", "attributes": attrs}


def request_json(method, url, payload=None):
    r = requests.request(method, url, json=payload, timeout=15)
    if not r.ok:
        raise RuntimeError(f"{method} {url} -> HTTP {r.status_code}; body={r.text[:2000]}")
    return r.json()


def expected_profile(payload):
    return {k: v["value"] for k, v in payload["attributes"].items()}


def validate(created, fetched, payload):
    errors = []
    if created.get("partyId") != fetched.get("partyId"):
        errors.append("partyId differs between POST and GET")
    if fetched.get("partyType") != payload["partyType"]:
        errors.append(f"partyType expected={payload['partyType']}, actual={fetched.get('partyType')}")
    if fetched.get("status") != "CANDIDATE":
        errors.append(f"status expected=CANDIDATE, actual={fetched.get('status')}")

    actual = fetched.get("profile") or {}
    for key, value in expected_profile(payload).items():
        if actual.get(key) != value:
            errors.append(f"profile.{key} mismatch: expected={value!r}, actual={actual.get(key)!r}")
    return errors


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--cps", default=CPS_DEFAULT)
    p.add_argument("--count", type=int, default=10)
    p.add_argument("--legal-entities", type=int, default=2,
                   help="How many of the cards should be LEGAL_ENTITY (default: 2)")
    p.add_argument("--seed", type=int, default=20261002)
    p.add_argument("--output", default="customer-profiles.generated.json")
    p.add_argument("--report", default="customer-profiles.report.json")
    p.add_argument("--generate-only", action="store_true")
    args = p.parse_args()

    if args.count < 1 or not 0 <= args.legal_entities <= args.count:
        raise SystemExit("Invalid --count/--legal-entities")

    Faker.seed(args.seed)
    random.seed(args.seed)

    payloads = []
    persons = args.count - args.legal_entities
    for i in range(persons):
        payloads.append(make_person(i))
    for i in range(args.legal_entities):
        payloads.append(make_legal_entity(i))
    random.shuffle(payloads)

    Path(args.output).write_text(
        json.dumps(payloads, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(f"Generated {len(payloads)} cards -> {args.output}")

    if args.generate_only:
        return

    report = []
    ok_count = 0

    for i, payload in enumerate(payloads, 1):
        item = {"index": i, "partyType": payload["partyType"], "payload": payload}
        try:
            created = request_json("POST", f"{args.cps}/api/parties", payload)
            party_id = created["partyId"]
            item["partyId"] = party_id
            item["created"] = created

            fetched = request_json("GET", f"{args.cps}/api/parties/{party_id}")
            item["fetched"] = fetched

            errors = validate(created, fetched, payload)
            item["errors"] = errors
            item["ok"] = not errors

            if item["ok"]:
                ok_count += 1

            print(
                f"{i:02d}/{len(payloads):02d} "
                f"{payload['partyType']:12s} {party_id} "
                f"{'OK' if item['ok'] else 'FAIL'}"
            )
            for error in errors:
                print(f"  - {error}")

        except Exception as e:
            item["ok"] = False
            item["error"] = f"{type(e).__name__}: {e}"
            item["traceback"] = traceback.format_exc()
            print(f"{i:02d}/{len(payloads):02d} {payload['partyType']:12s} - FAIL")
            print(f"  - {item['error']}")

        report.append(item)

    Path(args.report).write_text(
        json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    print(f"\nSummary: {ok_count} OK, {len(payloads) - ok_count} FAIL")
    print(f"Report: {args.report}")

    if ok_count != len(payloads):
        sys.exit(1)


if __name__ == "__main__":
    main()

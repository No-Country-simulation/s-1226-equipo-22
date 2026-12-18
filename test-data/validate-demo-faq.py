#!/usr/bin/env python3
"""Validate consistency and acceptance rules for demo FAQ and prototype notices (issue #9).

Canonical source: test-data/demo-faq-and-notices.json
Derived views:    test-data/load-demo-faq.sql and docs/product/demo-faq-and-notices.md

Checks:
- Deterministic UUIDv7 identifiers (RFC 9562 version 7, variant 2) with no duplicates.
- Exact parity between JSON and SQL (id, question, answer, country_scope, published).
- Presence of all FAQ ids and questions in docs/product/demo-faq-and-notices.md.
- Demo scope and anti-greenwashing rules from ARCHITECTURE.md v1.6 and issue #9:
  - Single enabled country MX / currency MXN.
  - Prototype notices identify the prototype, MX/MXN, test payments, and estimated figures.
  - No forbidden greenwashing phrases, no unsupported countries, no legal/return policies.
  - No raw URLs or HTML tags inside faq_entries answers.

Usage:
    python test-data/validate-demo-faq.py
Exit code: 0 if all checks pass, 1 otherwise.
"""

from __future__ import annotations

import json
import re
import sys
import uuid
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO_ROOT = HERE.parent
JSON_PATH = HERE / "demo-faq-and-notices.json"
SQL_PATH = HERE / "load-demo-faq.sql"
DOC_PATH = REPO_ROOT / "docs" / "product" / "demo-faq-and-notices.md"

REQUIRED_TOPICS = {
    "catalog",
    "methodology_impact",
    "test_checkout",
    "contact_assistant",
}

FORBIDDEN_PHRASES = [
    "libre de co2",
    "cero emisiones",
    "promedio de la categoría",
    "promedio de la categoria",
    "colombia",
    "argentina",
    "cop",
    "ars",
    "política de devoluciones",
    "politica de devoluciones",
    "factura fiscal",
]

LINK_OR_HTML_RE = re.compile(r"<[^>]+>|(?:https?|ftp)://|www\.", re.IGNORECASE)

SQL_ROW_RE = re.compile(
    r"\(\s*'([0-9a-f-]+)'::uuid,\s*'((?:''|[^'])*)',\s*'((?:''|[^'])*)',\s*'([A-Z]{2})',\s*(true|false)\s*\)",
    re.DOTALL,
)


def check_uuid_v7(raw_id: str, errors: list[str]) -> None:
    try:
        parsed = uuid.UUID(raw_id)
    except ValueError:
        errors.append(f"Invalid UUID: {raw_id}")
        return
    if parsed.version != 7 or parsed.variant != uuid.RFC_4122:
        errors.append(f"UUID is not RFC 9562 v7: {raw_id}")


def check_forbidden_text(label: str, text: str, errors: list[str]) -> None:
    lowered = text.lower()
    for phrase in FORBIDDEN_PHRASES:
        pattern = rf"\b{re.escape(phrase)}\b"
        if re.search(pattern, lowered):
            errors.append(f"{label} contains forbidden phrase '{phrase}'")


def main() -> int:
    errors: list[str] = []

    data = json.loads(JSON_PATH.read_text(encoding="utf-8"))
    sql_text = SQL_PATH.read_text(encoding="utf-8")
    doc_text = DOC_PATH.read_text(encoding="utf-8")

    if data.get("country") != "MX" or data.get("currency") != "MXN":
        errors.append("Demo country/currency must be MX/MXN")

    if data.get("factor_set_version") != "2026.1":
        errors.append("factor_set_version must be 2026.1")

    notice = data.get("prototype_notice", {})
    for key in ("banner", "footer", "chat_privacy"):
        value = notice.get(key, "")
        if not value.strip():
            errors.append(f"Missing prototype_notice.{key}")
        else:
            check_forbidden_text(f"prototype_notice.{key}", value, errors)

    banner_lower = notice.get("banner", "").lower()
    for token in ("prototipo", "méxico", "mxn", "prueba", "estimaciones"):
        if token not in banner_lower:
            errors.append(f"prototype_notice.banner must mention '{token}'")

    sources_by_id = {src["id"]: src for src in data.get("sources", [])}
    if "defra_2026_collection" not in sources_by_id:
        errors.append("Missing DEFRA 2026 source in sources[]")

    faqs = data.get("faq_entries", [])
    if not faqs:
        errors.append("faq_entries must not be empty")

    seen_ids: set[str] = set()
    seen_topics: set[str] = set()
    json_rows: list[tuple[str, str, str, str, bool]] = []

    for entry in faqs:
        faq_id = entry["id"]
        check_uuid_v7(faq_id, errors)
        if faq_id in seen_ids:
            errors.append(f"Duplicate FAQ id: {faq_id}")
        seen_ids.add(faq_id)

        seen_topics.add(entry["topic"])

        if entry["country_scope"] != "MX":
            errors.append(f"FAQ {faq_id} must use country_scope 'MX'")
        if entry["published"] is not True:
            errors.append(f"FAQ {faq_id} must have published=true")

        for src_id in entry.get("source_ids", []):
            if src_id not in sources_by_id:
                errors.append(f"FAQ {faq_id} references unknown source_id '{src_id}'")
        if not entry.get("source_ids"):
            errors.append(f"FAQ {faq_id} must cite at least one source_id")

        question = entry["question"]
        answer = entry["answer"]
        check_forbidden_text(f"FAQ {faq_id} question", question, errors)
        check_forbidden_text(f"FAQ {faq_id} answer", answer, errors)

        if LINK_OR_HTML_RE.search(answer):
            errors.append(f"FAQ {faq_id} answer must be plain text without raw URLs or HTML")

        if faq_id not in doc_text or question not in doc_text or answer not in doc_text:
            errors.append(
                f"FAQ {faq_id} (id, question, or answer) is missing from {DOC_PATH.name}"
            )

        json_rows.append((faq_id, question, answer, entry["country_scope"], entry["published"]))

    missing_topics = REQUIRED_TOPICS - seen_topics
    if missing_topics:
        errors.append(f"Missing required demo script topics: {sorted(missing_topics)}")

    sql_rows = [
        (
            match.group(1),
            match.group(2).replace("''", "'"),
            match.group(3).replace("''", "'"),
            match.group(4),
            match.group(5) == "true",
        )
        for match in SQL_ROW_RE.finditer(sql_text)
    ]

    if sql_rows != json_rows:
        errors.append(
            f"SQL rows ({len(sql_rows)}) do not match JSON faq_entries ({len(json_rows)})"
        )

    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        return 1

    print(f"OK: {len(faqs)} demo FAQs and prototype notices validated (JSON <-> SQL <-> Docs).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

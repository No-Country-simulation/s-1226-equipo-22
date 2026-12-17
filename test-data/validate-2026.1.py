#!/usr/bin/env python3
"""Valida la correspondencia del set 2026.1 entre el JSON canonico y sus vistas.

Fuente canonica: environmental-factors-2026.1.json.
Vistas derivadas: los CSV de test-data/ y las listas embebidas en
load-and-verify-2026.1.sql (INSERT de carga y aserciones del paso 10).

El SQL por si solo no lee el JSON: repite los valores a mano. Este script cierra
esa brecha comprobando que las representaciones coinciden en identificadores,
codigos, tipos, unidades, valores, fuentes y notas. Termina con codigo distinto
de cero ante cualquier discrepancia.

Alcance de las comparaciones:
- JSON <-> CSV: todos los campos de datos (incluye nombres y notas).
- JSON <-> SQL: id, codigo, tipo, unidad, valor, source_name, source_year y notes
  de los factores; nombre de categoria; metadatos del conjunto; fuente de las
  lineas base. Los nombres de materiales se comparan sin acentos (el SQL puede
  transcribirlos en ASCII).

Uso:
    python test-data/validate-2026.1.py
Salida: 0 si todo corresponde; 1 con la lista de discrepancias si no.
"""

from __future__ import annotations

import csv
import json
import re
import sys
import unicodedata
import uuid
from decimal import Decimal
from pathlib import Path

HERE = Path(__file__).resolve().parent
JSON_PATH = HERE / "environmental-factors-2026.1.json"
SQL_PATH = HERE / "load-and-verify-2026.1.sql"
SET_VERSION = "2026.1"

errors: list[str] = []


def dec(value: object) -> Decimal:
    """Decimal del valor; la igualdad numerica ignora ceros finales (0.823190 == 0.82319)."""
    return Decimal(str(value))


def fold(text: str) -> str:
    """Quita acentos para comparar nombres que el SQL transcribe en ASCII."""
    decomposed = unicodedata.normalize("NFD", text)
    return "".join(ch for ch in decomposed if unicodedata.category(ch) != "Mn")


def check(cond: bool, message: str) -> None:
    if not cond:
        errors.append(message)


def compare_sets(label: str, expected: set, actual: set) -> None:
    missing = expected - actual
    extra = actual - expected
    if missing:
        errors.append(f"{label}: faltan en el artefacto -> {sorted(missing, key=str)}")
    if extra:
        errors.append(f"{label}: sobran en el artefacto -> {sorted(extra, key=str)}")


def duplicates(keys: list) -> list:
    """Valores que aparecen mas de una vez (se comparan como str para soportar tuplas)."""
    counts: dict[str, int] = {}
    for k in keys:
        ks = str(k)
        counts[ks] = counts.get(ks, 0) + 1
    return sorted(k for k, c in counts.items() if c > 1)


def check_unique(label: str, keys: list) -> None:
    dups = duplicates(keys)
    if dups:
        errors.append(f"{label}: claves duplicadas -> {dups}")


def check_count(label: str, expected: int, actual: int) -> None:
    if expected != actual:
        errors.append(f"{label}: conteo esperado {expected}, obtenido {actual}")


def load_json() -> dict:
    return json.loads(JSON_PATH.read_text(encoding="utf-8"))


def load_csv(name: str) -> list[dict]:
    with (HERE / name).open(encoding="utf-8-sig", newline="") as fh:
        return list(csv.DictReader(fh))


# --- Comparaciones JSON <-> CSV -------------------------------------------------

def validate_csv(data: dict) -> None:
    jm = data["materials"]
    cm = load_csv("materials-catalog.csv")
    check_count("materials-catalog.csv: filas", len(jm), len(cm))
    check_unique("materials-catalog.csv: id", [r["id"] for r in cm])
    check_unique("materials-catalog.csv: code", [r["code"] for r in cm])
    compare_sets("materials-catalog.csv vs JSON",
                 {(m["id"], m["code"], m["name_es"], m["kind"]) for m in jm},
                 {(r["id"], r["code"], r["name_es"], r["kind"]) for r in cm})

    jc = data["categories"]
    cc = load_csv("categories-catalog.csv")
    check_count("categories-catalog.csv: filas", len(jc), len(cc))
    check_unique("categories-catalog.csv: id", [r["id"] for r in cc])
    check_unique("categories-catalog.csv: slug", [r["slug"] for r in cc])
    compare_sets("categories-catalog.csv vs JSON",
                 {(c["id"], c["slug"], c["name"], c["parent_id"] or "") for c in jc},
                 {(r["id"], r["slug"], r["name"], r["parent_id"] or "") for r in cc})

    jf = data["emission_factors"]
    cf = load_csv("emission-factors-2026.1.csv")
    check_count("emission-factors-2026.1.csv: filas", len(jf), len(cf))
    check_unique("emission-factors-2026.1.csv: id", [r["id"] for r in cf])
    check_unique("emission-factors-2026.1.csv: (set_version,code,kind)",
                 [(r["set_version"], r["code"], r["kind"]) for r in cf])
    compare_sets("emission-factors-2026.1.csv vs JSON",
                 {(f["id"], f["set_version"], f["code"], f["kind"], f["unit"], dec(f["value"]),
                   f["source_name"], str(f["source_year"]), f["notes"]) for f in jf},
                 {(r["id"], r["set_version"], r["code"], r["kind"], r["unit"], dec(r["value"]),
                   r["source_name"], str(r["source_year"]), r["notes"]) for r in cf})

    jb = data["category_baselines"]
    cb = load_csv("category-baselines-2026.1.csv")
    check_count("category-baselines-2026.1.csv: filas", len(jb), len(cb))
    check_unique("category-baselines-2026.1.csv: id", [r["id"] for r in cb])
    check_unique("category-baselines-2026.1.csv: category_id", [r["category_id"] for r in cb])
    compare_sets("category-baselines-2026.1.csv vs JSON",
                 {(b["id"], b["category_id"], b["factor_set_version"], dec(b["kg_co2e_per_unit"]),
                   b["source_name"], str(b["source_year"])) for b in jb},
                 {(r["id"], r["category_id"], r["factor_set_version"], dec(r["kg_co2e_per_unit"]),
                   r["source_name"], str(r["source_year"])) for r in cb})

    jd = data["country_distances"]
    cd = load_csv("country-distances.csv")
    check_count("country-distances.csv: filas", len(jd), len(cd))
    check_unique("country-distances.csv: id", [r["id"] for r in cd])
    check_unique("country-distances.csv: (origin,dest,mode)",
                 [(r["origin_country"], r["destination_country"], r["mode"]) for r in cd])
    compare_sets("country-distances.csv vs JSON",
                 {(d["id"], d["origin_country"], d["destination_country"], d["mode"],
                   dec(d["distance_km"])) for d in jd},
                 {(r["id"], r["origin_country"], r["destination_country"], r["mode"],
                   dec(r["distance_km"])) for r in cd})


# --- Comparaciones JSON <-> SQL (campos semanticos) -----------------------------

def validate_sql(data: dict) -> None:
    sql = SQL_PATH.read_text(encoding="utf-8")

    def find_all(pattern: str) -> list:
        # Lista (no set) para conservar la multiplicidad y detectar duplicados.
        return [m.groups() for m in re.finditer(pattern, sql)]

    # Paso 1: metadatos del conjunto (id, version, status, published_at).
    # country y notes del JSON no son columnas de emission_factor_sets.
    sql_sets = find_all(
        r"\('([0-9a-f-]{36})', '2026\.1', '(ACTIVE|DRAFT|RETIRED)', '([^']+)'::timestamptz\)"
    )
    factor_set = data["factor_set"]
    check_count("SQL carga (paso 1): factor_set", 1, len(sql_sets))
    compare_sets(
        "SQL carga (paso 1) vs JSON: factor_set",
        {(factor_set["id"], factor_set["status"], factor_set["published_at"])},
        {(g[0], g[1], g[2]) for g in sql_sets},
    )

    # Paso 4: INSERT de factores (id, code, kind, unit, value, source, notes).
    sql_factors = find_all(
        r"\('([0-9a-f-]{36})','2026\.1','([A-Z_]+)','(MATERIAL|TRANSPORT)',"
        r"'([^']+)',([0-9.]+),'([^']*)',(\d+),'([^']*)'\)"
    )
    check_count("SQL carga (paso 4): factores", len(data["emission_factors"]), len(sql_factors))
    check_unique("SQL carga (paso 4): id de factores", [g[0] for g in sql_factors])
    compare_sets("SQL carga (paso 4) vs JSON: factores",
                 {(f["id"], f["code"], f["kind"], f["unit"], dec(f["value"]),
                   f["source_name"], str(f["source_year"]), f["notes"])
                  for f in data["emission_factors"]},
                 {(g[0], g[1], g[2], g[3], dec(g[4]), g[5], g[6], g[7]) for g in sql_factors})

    # Paso 10: lista esperada (code, kind, unit, value, source_name, source_year).
    sql_expected = find_all(
        r"\('([A-Z_]+)','(MATERIAL|TRANSPORT)','([^']+)',([0-9.]+)::numeric,'([^']*)',(\d+)\)"
    )
    check_count("SQL asercion (paso 10): factores", len(data["emission_factors"]), len(sql_expected))
    check_unique("SQL asercion (paso 10): code de factores", [g[0] for g in sql_expected])
    compare_sets("SQL asercion (paso 10) vs JSON: factores",
                 {(f["code"], f["kind"], f["unit"], dec(f["value"]),
                   f["source_name"], str(f["source_year"]))
                  for f in data["emission_factors"]},
                 {(g[0], g[1], g[2], dec(g[3]), g[4], g[5]) for g in sql_expected})

    # Paso 3: INSERT de materiales. El nombre se compara sin acentos.
    sql_materials = find_all(
        r"\('([0-9a-f-]{36})', '([A-Z_]+)', '([^']*)', '([A-Z]+)'\)"
    )
    check_count("SQL carga (paso 3): materiales", len(data["materials"]), len(sql_materials))
    check_unique("SQL carga (paso 3): id de materiales", [g[0] for g in sql_materials])
    compare_sets("SQL carga (paso 3) vs JSON: materiales",
                 {(m["id"], m["code"], fold(m["name_es"]), m["kind"]) for m in data["materials"]},
                 {(g[0], g[1], fold(g[2]), g[3]) for g in sql_materials})

    # Paso 2: INSERT de categorias (id, slug, name, parent_id nulo).
    sql_categories = find_all(r"\('([0-9a-f-]{36})', '([a-z-]+)', '([^']*)', NULL\)")
    check_count("SQL carga (paso 2): categorias", len(data["categories"]), len(sql_categories))
    check_unique("SQL carga (paso 2): id de categorias", [g[0] for g in sql_categories])
    compare_sets("SQL carga (paso 2) vs JSON: categorias",
                 {(c["id"], c["slug"], c["name"], c["parent_id"]) for c in data["categories"]},
                 {(g[0], g[1], g[2], None) for g in sql_categories})

    # Paso 7: INSERT de lineas base (id, slug, value). El SQL usa slug; el JSON category_id.
    slug_by_id = {c["id"]: c["slug"] for c in data["categories"]}
    sql_baselines = find_all(
        r"\('([0-9a-f-]{36})'::uuid, '([a-z-]+)',\s*([0-9.]+)::numeric\)"
    )
    check_count("SQL carga (paso 7): lineas base", len(data["category_baselines"]), len(sql_baselines))
    check_unique("SQL carga (paso 7): id de lineas base", [g[0] for g in sql_baselines])
    compare_sets("SQL carga (paso 7) vs JSON: lineas base",
                 {(b["id"], slug_by_id.get(b["category_id"], "?"), dec(b["kg_co2e_per_unit"]))
                  for b in data["category_baselines"]},
                 {(g[0], g[1], dec(g[2])) for g in sql_baselines})
    select_sources = re.findall(r"v\.kg_co2e_per_unit, '([^']*)', (\d+)", sql)
    step10_sources = re.findall(
        r"source_name IS DISTINCT FROM '([^']*)'\s+OR source_year IS DISTINCT FROM (\d+)",
        sql,
    )
    expected_source = {
        (b["source_name"], str(b["source_year"])) for b in data["category_baselines"]
    }
    check(len(select_sources) == 1, "SQL carga (paso 7): falta la fuente de las lineas base")
    check(len(step10_sources) == 1, "SQL asercion (paso 10): falta la fuente de las lineas base")
    compare_sets(
        "SQL carga (paso 7) vs JSON: fuente de lineas base",
        expected_source,
        set(select_sources),
    )
    compare_sets(
        "SQL asercion (paso 10) vs JSON: fuente de lineas base",
        expected_source,
        set(step10_sources),
    )

    # Paso 5: distancia (id, origin, destination, mode, distance).
    sql_distances = find_all(
        r"\('([0-9a-f-]{36})','([A-Z]{2})','([A-Z]{2})','([A-Z]+)',([0-9.]+)\)"
    )
    check_count("SQL carga (paso 5): distancias", len(data["country_distances"]), len(sql_distances))
    check_unique("SQL carga (paso 5): id de distancias", [g[0] for g in sql_distances])
    compare_sets("SQL carga (paso 5) vs JSON: distancias",
                 {(d["id"], d["origin_country"], d["destination_country"], d["mode"],
                   dec(d["distance_km"])) for d in data["country_distances"]},
                 {(g[0], g[1], g[2], g[3], dec(g[4])) for g in sql_distances})

    # Paso 6: impact_config (id, key, value).
    sql_config = find_all(r"\('([0-9a-f-]{36})','([A-Z_]+)','([0-9.]+)'\)")
    check_count("SQL carga (paso 6): impact_config", len(data["impact_config"]), len(sql_config))
    check_unique("SQL carga (paso 6): id de impact_config", [g[0] for g in sql_config])
    compare_sets("SQL carga (paso 6) vs JSON: impact_config",
                 {(c["id"], c["key"], dec(c["value"])) for c in data["impact_config"]},
                 {(g[0], g[1], dec(g[2])) for g in sql_config})


# --- Integridad interna del JSON ------------------------------------------------

def validate_integrity(data: dict) -> None:
    # UUID del paquete: UUIDv7 válido con timestamp de publicación del set.
    expected_timestamp_ms = 0x01A27C261400

    def check_package_ids(records: list[dict], label: str) -> None:
        for record in records:
            identifier = record.get("id")
            try:
                parsed = uuid.UUID(identifier)
            except (ValueError, AttributeError, TypeError):
                check(False, f"{label}: UUID inválido {identifier!r}")
                continue
            check(
                parsed.version == 7
                and parsed.variant == uuid.RFC_4122
                and parsed.int >> 80 == expected_timestamp_ms,
                f"{label}: se esperaba UUIDv7 con timestamp 2026-12-16T00:00:00Z: {identifier}",
            )

    check_package_ids([data["factor_set"]], "factor_set.id")
    for collection in (
        "impact_config", "materials", "emission_factors", "categories",
        "category_baselines", "country_distances",
    ):
        check_package_ids(data[collection], f"{collection}.id")

    # Unicidad de IDs y claves naturales en el JSON canonico.
    check_unique("JSON materials: id", [m["id"] for m in data["materials"]])
    check_unique("JSON materials: code", [m["code"] for m in data["materials"]])
    check_unique("JSON categories: id", [c["id"] for c in data["categories"]])
    check_unique("JSON categories: slug", [c["slug"] for c in data["categories"]])
    check_unique("JSON emission_factors: id", [f["id"] for f in data["emission_factors"]])
    check_unique("JSON emission_factors: (code,kind)",
                 [(f["code"], f["kind"]) for f in data["emission_factors"]])
    check_unique("JSON category_baselines: id", [b["id"] for b in data["category_baselines"]])
    check_unique("JSON category_baselines: category_id",
                 [b["category_id"] for b in data["category_baselines"]])
    check_unique("JSON country_distances: id", [d["id"] for d in data["country_distances"]])
    check_unique("JSON impact_config: id", [c["id"] for c in data["impact_config"]])

    category_ids = {c["id"] for c in data["categories"]}
    material_codes = {m["code"] for m in data["materials"]}
    factor_codes = {f["code"] for f in data["emission_factors"]}

    for b in data["category_baselines"]:
        check(
            b["category_id"] in category_ids,
            f"linea base {b['id']} referencia una categoria inexistente: {b['category_id']}",
        )
    for f in data["emission_factors"]:
        if f["kind"] == "MATERIAL":
            check(
                f["code"] in material_codes,
                f"factor MATERIAL {f['code']} no tiene material en el catalogo",
            )
    check(
        not any(c.startswith("ALUMINIUM") for c in factor_codes),
        "quedan factores de aluminio (deben estar retirados)",
    )
    transports = {f["code"] for f in data["emission_factors"] if f["kind"] == "TRANSPORT"}
    check(
        transports == {"ROAD", "RAIL", "SEA", "AIR"},
        f"codigos de transporte inesperados: {sorted(transports)}",
    )
    check(
        data["factor_set"]["version"] == SET_VERSION,
        f"version del set inesperada: {data['factor_set']['version']}",
    )


def main() -> int:
    data = load_json()
    validate_integrity(data)
    validate_csv(data)
    validate_sql(data)

    if errors:
        print(f"VALIDACION FALLIDA: {len(errors)} discrepancia(s)\n", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    print(
        "OK: JSON canonico = CSV = SQL (16 materiales, 20 factores, 5 categorias, "
        "5 lineas base, 1 distancia, 2 impact_config)."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())

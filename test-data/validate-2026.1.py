#!/usr/bin/env python3
"""Valida la correspondencia del set 2026.1 entre el JSON canonico y sus vistas.

Fuente canonica: environmental-factors-2026.1.json.
Vistas derivadas: los CSV de test-data/ y las listas embebidas en
load-and-verify-2026.1.sql (INSERT de carga y aserciones del paso 10).

El SQL por si solo no lee el JSON: repite los valores a mano. Este script cierra
esa brecha comprobando que las representaciones coinciden en identificadores,
codigos, tipos, unidades y valores. Termina con codigo distinto de cero ante
cualquier discrepancia.

Alcance de las comparaciones:
- JSON <-> CSV: todos los campos de datos (incluye nombres y notas).
- JSON <-> SQL: campos semanticos (id, codigo, tipo, unidad, valor). El SQL usa
  texto ASCII a proposito para nombres y notas, por lo que no se comparan.

Uso:
    python test-data/validate-2026.1.py
Salida: 0 si todo corresponde; 1 con la lista de discrepancias si no.
"""

from __future__ import annotations

import csv
import json
import re
import sys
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


def load_json() -> dict:
    return json.loads(JSON_PATH.read_text(encoding="utf-8"))


def load_csv(name: str) -> list[dict]:
    with (HERE / name).open(encoding="utf-8-sig", newline="") as fh:
        return list(csv.DictReader(fh))


# --- Comparaciones JSON <-> CSV -------------------------------------------------

def validate_csv(data: dict) -> None:
    expected = {(m["id"], m["code"], m["name_es"], m["kind"]) for m in data["materials"]}
    actual = {
        (r["id"], r["code"], r["name_es"], r["kind"])
        for r in load_csv("materials-catalog.csv")
    }
    compare_sets("materials-catalog.csv vs JSON", expected, actual)

    expected = {
        (c["id"], c["slug"], c["name"], c["parent_id"] or "") for c in data["categories"]
    }
    actual = {
        (r["id"], r["slug"], r["name"], r["parent_id"] or "")
        for r in load_csv("categories-catalog.csv")
    }
    compare_sets("categories-catalog.csv vs JSON", expected, actual)

    expected = {
        (f["id"], f["set_version"], f["code"], f["kind"], f["unit"], dec(f["value"]),
         f["source_name"], str(f["source_year"]), f["notes"])
        for f in data["emission_factors"]
    }
    actual = {
        (r["id"], r["set_version"], r["code"], r["kind"], r["unit"], dec(r["value"]),
         r["source_name"], str(r["source_year"]), r["notes"])
        for r in load_csv("emission-factors-2026.1.csv")
    }
    compare_sets("emission-factors-2026.1.csv vs JSON", expected, actual)

    expected = {
        (b["id"], b["category_id"], b["factor_set_version"], dec(b["kg_co2e_per_unit"]),
         b["source_name"], str(b["source_year"]))
        for b in data["category_baselines"]
    }
    actual = {
        (r["id"], r["category_id"], r["factor_set_version"], dec(r["kg_co2e_per_unit"]),
         r["source_name"], str(r["source_year"]))
        for r in load_csv("category-baselines-2026.1.csv")
    }
    compare_sets("category-baselines-2026.1.csv vs JSON", expected, actual)

    expected = {
        (d["id"], d["origin_country"], d["destination_country"], d["mode"],
         dec(d["distance_km"]))
        for d in data["country_distances"]
    }
    actual = {
        (r["id"], r["origin_country"], r["destination_country"], r["mode"],
         dec(r["distance_km"]))
        for r in load_csv("country-distances.csv")
    }
    compare_sets("country-distances.csv vs JSON", expected, actual)


# --- Comparaciones JSON <-> SQL (campos semanticos) -----------------------------

def validate_sql(data: dict) -> None:
    sql = SQL_PATH.read_text(encoding="utf-8")

    def find_all(pattern: str) -> set:
        return {m.groups() for m in re.finditer(pattern, sql)}

    # Paso 4: INSERT de factores (id, code, kind, unit, value).
    sql_factors = {
        (g[0], g[1], g[2], g[3], dec(g[4]))
        for g in find_all(
            r"\('([0-9a-f-]{36})','2026\.1','([A-Z_]+)','(MATERIAL|TRANSPORT)',"
            r"'([^']+)',([0-9.]+),"
        )
    }
    json_factors = {
        (f["id"], f["code"], f["kind"], f["unit"], dec(f["value"]))
        for f in data["emission_factors"]
    }
    compare_sets("SQL carga (paso 4) vs JSON: factores", json_factors, sql_factors)

    # Paso 10: lista esperada de aserciones (code, kind, unit, value).
    sql_expected = {
        (g[0], g[1], g[2], dec(g[3]))
        for g in find_all(
            r"\('([A-Z_]+)','(MATERIAL|TRANSPORT)','([^']+)',([0-9.]+)::numeric\)"
        )
    }
    json_expected = {
        (f["code"], f["kind"], f["unit"], dec(f["value"]))
        for f in data["emission_factors"]
    }
    compare_sets("SQL asercion (paso 10) vs JSON: factores", json_expected, sql_expected)

    # Paso 3: INSERT de materiales (id, code, kind). Se omite el nombre (ASCII en el SQL).
    sql_materials = {
        (g[0], g[1], g[2])
        for g in find_all(r"\('([0-9a-f-]{36})', '([A-Z_]+)', '[^']*', '([A-Z]+)'\)")
    }
    json_materials = {(m["id"], m["code"], m["kind"]) for m in data["materials"]}
    compare_sets("SQL carga (paso 3) vs JSON: materiales", json_materials, sql_materials)

    # Paso 2: INSERT de categorias (id, slug).
    sql_categories = {
        (g[0], g[1])
        for g in find_all(r"\('([0-9a-f-]{36})', '([a-z-]+)', '[^']*', NULL\)")
    }
    json_categories = {(c["id"], c["slug"]) for c in data["categories"]}
    compare_sets("SQL carga (paso 2) vs JSON: categorias", json_categories, sql_categories)

    # Paso 7: INSERT de lineas base (id, slug, value). El SQL usa slug; el JSON category_id.
    slug_by_id = {c["id"]: c["slug"] for c in data["categories"]}
    sql_baselines = {
        (g[0], g[1], dec(g[2]))
        for g in find_all(
            r"\('([0-9a-f-]{36})'::uuid, '([a-z-]+)',\s*([0-9.]+)::numeric\)"
        )
    }
    json_baselines = {
        (b["id"], slug_by_id.get(b["category_id"], "?"), dec(b["kg_co2e_per_unit"]))
        for b in data["category_baselines"]
    }
    compare_sets("SQL carga (paso 7) vs JSON: lineas base", json_baselines, sql_baselines)

    # Paso 5: distancia (id, origin, destination, mode, distance).
    sql_distances = {
        (g[0], g[1], g[2], g[3], dec(g[4]))
        for g in find_all(
            r"\('([0-9a-f-]{36})','([A-Z]{2})','([A-Z]{2})','([A-Z]+)',([0-9.]+)\)"
        )
    }
    json_distances = {
        (d["id"], d["origin_country"], d["destination_country"], d["mode"],
         dec(d["distance_km"]))
        for d in data["country_distances"]
    }
    compare_sets("SQL carga (paso 5) vs JSON: distancias", json_distances, sql_distances)

    # Paso 6: impact_config (id, key, value).
    sql_config = {
        (g[0], g[1], dec(g[2]))
        for g in find_all(r"\('([0-9a-f-]{36})','([A-Z_]+)','([0-9.]+)'\)")
    }
    json_config = {(c["id"], c["key"], dec(c["value"])) for c in data["impact_config"]}
    compare_sets("SQL carga (paso 6) vs JSON: impact_config", json_config, sql_config)


# --- Integridad interna del JSON ------------------------------------------------

def validate_integrity(data: dict) -> None:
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

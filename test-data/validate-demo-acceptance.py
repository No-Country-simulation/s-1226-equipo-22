"""Comprueba la coherencia del registro de aceptación sin usar servicios externos."""

import argparse
import csv
import re
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_MATRIX = ROOT / "docs/product/demo-acceptance/matrix.csv"
FIELDS = {
    "id", "area", "scenario", "steps", "expected", "evidence_expected",
    "fallback", "owner", "dependencies", "priority", "status", "evidence_ref",
    "defect_issue", "decision", "decision_note", "reviewed_by", "reviewed_at",
}
STATUSES = {"PENDING", "PASS", "FAIL", "BLOCKED", "NOT_APPLICABLE"}
DECISIONS = {"PENDING", "CONTINUE", "BLOCK", "NOT_APPLICABLE"}
ISSUE = re.compile(r"(?:#[1-9][0-9]*|https://github\.com/[^/]+/[^/]+/issues/[1-9][0-9]*)")
REQUIRED = {f"D{number:02}" for number in range(1, 46)}
REVIEW_CASES = {"D37", "D38", "D39", "D40", "D41", "D42", "D44"}


def validate(path: Path, gate: bool = False) -> list[str]:
    errors = []
    try:
        with path.open(encoding="utf-8-sig", newline="") as stream:
            reader = csv.DictReader(stream, strict=True)
            headers = reader.fieldnames or []
            if len(headers) != len(set(headers)) or not FIELDS.issubset(headers):
                return ["Faltan columnas obligatorias o hay encabezados duplicados"]
            rows = list(reader)
    except (OSError, UnicodeError, csv.Error) as exc:
        return [f"No se pudo leer la matriz: {exc}"]

    ids = set()
    for line, row in enumerate(rows, start=2):
        if None in row or any(row.get(field) is None for field in FIELDS):
            errors.append(f"Fila {line}: cantidad de columnas inválida")
            continue
        case_id = row["id"].strip()
        if not case_id or case_id in ids:
            errors.append(f"ID vacío o duplicado: {case_id}")
        ids.add(case_id)
        for field in ("area", "scenario", "steps", "expected", "evidence_expected",
                      "fallback", "owner", "dependencies"):
            if not row[field].strip():
                errors.append(f"{case_id}: falta {field}")
        status, decision, priority = row["status"], row["decision"], row["priority"]
        if status not in STATUSES or decision not in DECISIONS or priority not in {"BLOCKER", "REVIEW"}:
            errors.append(f"{case_id}: estado, decisión o prioridad inválidos")
            continue
        expected_priority = "REVIEW" if case_id in REVIEW_CASES else "BLOCKER"
        if case_id in REQUIRED and priority != expected_priority:
            errors.append(f"{case_id}: prioridad distinta de la matriz de referencia")
        if status == "PENDING":
            if decision != "PENDING":
                errors.append(f"{case_id}: un caso pendiente requiere decisión PENDING")
        else:
            for field in ("evidence_ref", "reviewed_by", "reviewed_at", "decision_note"):
                if not row[field].strip():
                    errors.append(f"{case_id}: falta {field}")
            try:
                date.fromisoformat(row["reviewed_at"])
            except ValueError:
                errors.append(f"{case_id}: fecha inválida")
        if status == "PASS" and decision != "CONTINUE":
            errors.append(f"{case_id}: PASS requiere CONTINUE")
        if status == "NOT_APPLICABLE" and decision != "NOT_APPLICABLE":
            errors.append(f"{case_id}: falta decisión NOT_APPLICABLE")
        if status in {"FAIL", "BLOCKED"}:
            if not ISSUE.fullmatch(row["defect_issue"]):
                errors.append(f"{case_id}: falta issue válido")
            if decision not in {"CONTINUE", "BLOCK"}:
                errors.append(f"{case_id}: falta decisión explícita")
        if gate and (
            status in {"PENDING", "BLOCKED"} or decision in {"PENDING", "BLOCK"}
            or (priority == "BLOCKER" and status != "PASS")
        ):
            errors.append(f"{case_id}: impide aceptar la demo completa")
    if REQUIRED - ids:
        errors.append("Casos faltantes: " + ", ".join(sorted(REQUIRED - ids)))
    if ids - REQUIRED:
        errors.append("Casos desconocidos: " + ", ".join(sorted(ids - REQUIRED)))
    return errors


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--matrix", type=Path, default=DEFAULT_MATRIX)
    parser.add_argument("--gate", action="store_true", help="Exigir aceptación completa")
    args = parser.parse_args()
    errors = validate(args.matrix, args.gate)
    for error in errors:
        print(error)
    if errors:
        return 1
    print("Matriz coherente" + (" y sin bloqueos registrados" if args.gate else ""))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

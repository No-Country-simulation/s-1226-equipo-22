"""Pruebas locales del validador de la matriz de aceptación."""

import csv
import importlib.util
import tempfile
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location(
    "demo_acceptance", Path(__file__).with_name("validate-demo-acceptance.py")
)
validator = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(validator)


class AcceptanceTests(unittest.TestCase):
    def setUp(self):
        with validator.DEFAULT_MATRIX.open(encoding="utf-8-sig", newline="") as stream:
            reader = csv.DictReader(stream)
            self.fields = reader.fieldnames
            self.rows = list(reader)
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name) / "matrix.csv"

    def check(self, gate=False):
        with self.path.open("w", encoding="utf-8", newline="") as stream:
            writer = csv.DictWriter(stream, fieldnames=self.fields)
            writer.writeheader()
            writer.writerows(self.rows)
        return validator.validate(self.path, gate)

    def test_pending_matrix_is_valid_but_not_accepted(self):
        self.assertEqual(self.check(), [])
        self.assertTrue(self.check(gate=True))

    def test_complete_documented_passes(self):
        for row in self.rows:
            row.update(status="PASS", decision="CONTINUE", evidence_ref="evidence/test",
                       reviewed_by="test", reviewed_at="2026-12-26", decision_note="Verificado")
        self.assertEqual(self.check(gate=True), [])

    def test_pass_requires_evidence_and_date(self):
        self.rows[0].update(status="PASS", decision="CONTINUE", reviewed_at="invalid")
        errors = self.check()
        self.assertTrue(any("evidence_ref" in error for error in errors))
        self.assertTrue(any("fecha inválida" in error for error in errors))

    def test_blocker_cannot_be_accepted_with_fallback(self):
        self.rows[0].update(status="BLOCKED", decision="CONTINUE", defect_issue="#31",
                            evidence_ref="evidence/test", reviewed_by="test",
                            reviewed_at="2026-12-26", decision_note="Recorrido parcial")
        self.assertEqual(self.check(), [])
        self.assertTrue(self.check(gate=True))

    def test_failure_requires_issue(self):
        self.rows[0].update(status="FAIL", decision="BLOCK", evidence_ref="evidence/test",
                            reviewed_by="test", reviewed_at="2026-12-26", decision_note="Falla")
        self.assertTrue(any("issue" in error for error in self.check()))

    def test_missing_and_duplicate_cases(self):
        self.rows[0]["id"] = self.rows[1]["id"]
        errors = self.check()
        self.assertTrue(any("duplicado" in error for error in errors))
        self.assertTrue(any("faltantes" in error for error in errors))

    def test_pending_cannot_have_final_decision(self):
        self.rows[0]["decision"] = "CONTINUE"
        self.assertTrue(any("pendiente" in error for error in self.check()))

    def test_priority_cannot_be_downgraded(self):
        self.rows[0]["priority"] = "REVIEW"
        self.assertTrue(any("prioridad distinta" in error for error in self.check()))

    def test_blocked_review_cannot_pass_gate(self):
        row = next(row for row in self.rows if row["id"] == "D37")
        row.update(status="BLOCKED", decision="CONTINUE", defect_issue="#30",
                   evidence_ref="evidence/test", reviewed_by="test",
                   reviewed_at="2026-12-26", decision_note="Sin entorno")
        self.assertEqual(self.check(), [])
        self.assertTrue(any("D37" in error for error in self.check(gate=True)))


if __name__ == "__main__":
    unittest.main()

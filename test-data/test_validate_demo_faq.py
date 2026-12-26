"""Pruebas de correspondencia documental para la demo del issue #9."""

import copy
import json
import runpy
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
VALIDATOR = runpy.run_path(str(HERE / "validate-demo-faq.py"))
DATA = json.loads((HERE / "demo-faq-and-notices.json").read_text(encoding="utf-8"))
DOC = (HERE.parent / "docs/product/demo-faq-and-notices.md").read_text(encoding="utf-8")


class DocumentationValidationTests(unittest.TestCase):
    def errors(self, data, doc):
        errors = []
        VALIDATOR["validate_documentation"](data, doc, errors)
        return errors

    def test_current_documentation(self):
        self.assertEqual(self.errors(DATA, DOC), [])

    def test_each_notice_must_match(self):
        for key in ("banner", "footer", "chat_privacy"):
            with self.subTest(key=key):
                data = copy.deepcopy(DATA)
                data["prototype_notice"][key] += " Texto cambiado."
                self.assertTrue(any(key in error for error in self.errors(data, DOC)))

    def test_source_catalog_and_references_must_match(self):
        data = copy.deepcopy(DATA)
        data["sources"][0]["url"] = "https://example.com/changed"
        self.assertTrue(self.errors(data, DOC))
        data = copy.deepcopy(DATA)
        data["faq_entries"][2]["source_ids"].remove("product_calculation_examples_2026_1")
        self.assertTrue(self.errors(data, DOC))
        data = copy.deepcopy(DATA)
        data["sources"].append(data["sources"][0])
        self.assertTrue(self.errors(data, DOC))

    def test_faq_text_must_match_its_own_section(self):
        data = copy.deepcopy(DATA)
        data["faq_entries"][0]["question"] = data["faq_entries"][1]["question"]
        self.assertTrue(self.errors(data, DOC))


if __name__ == "__main__":
    unittest.main()

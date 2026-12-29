import pytest

from evals import check_backend_contract as contract


def write_report(path, skipped=None, omitted=None):
    cases = []
    for name in sorted(contract.EXPECTED_TESTS):
        if name == omitted:
            continue
        result = "<skipped/>" if name == skipped else ""
        cases.append(f'<testcase name="{name}">{result}</testcase>')
    path.write_text("<testsuite>" + "".join(cases) + "</testsuite>", encoding="utf-8")


def test_report_requires_all_contract_tests(tmp_path, monkeypatch):
    report = tmp_path / "report.xml"
    monkeypatch.setattr(contract, "REPORT", report)
    with pytest.raises(RuntimeError):
        contract.verify_report()
    name = next(iter(contract.EXPECTED_TESTS))
    write_report(report, skipped=name)
    with pytest.raises(RuntimeError):
        contract.verify_report()
    write_report(report, omitted=name)
    with pytest.raises(RuntimeError):
        contract.verify_report()
    write_report(report)
    contract.verify_report()

"""Ejecuta el cliente Java contra el punto de entrada operativo (gemini_main) del #28.

Arranca `app.gemini_main:app` —el mismo punto de entrada que consume Backend— con un
proveedor simulado, de modo que el contrato comprueba la protección real y no una
aplicación alternativa.

Requiere Python con requirements-dev.txt y requirements-gemini.txt, JDK 25 y Docker.
"""

import os
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REPORT = ROOT / "backend/target/surefire-reports/TEST-app.ecoshop.backend.agent.SecurityHttpContractTest.xml"
EXPECTED_TESTS = {
    "acceptsGroundedResponseFromSecureEntryPoint",
    "refusesInjectionBeforeCallingProvider",
    "invalidProviderOutputIsReported",
    "unavailableProviderIsReported",
    "timeoutIsReported",
}


def verify_report():
    if not REPORT.is_file():
        raise RuntimeError("No se generó el informe del contrato HTTP de seguridad")
    cases = ET.parse(REPORT).getroot().findall("testcase")
    names = {case.attrib["name"] for case in cases}
    if len(cases) != len(EXPECTED_TESTS) or names != EXPECTED_TESTS or any(
        case.find(tag) is not None
        for case in cases for tag in ("skipped", "failure", "error")
    ):
        raise RuntimeError("El contrato HTTP de seguridad no ejecutó todas las pruebas correctamente")


def main():
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    url = f"http://127.0.0.1:{port}"
    env = os.environ.copy()
    env.update(INTERNAL_API_KEY="contract-test", DEMO_COUNTRY="MX", SECURITY_CONTRACT_URL=url)
    server = subprocess.Popen(
        [sys.executable, "-m", "uvicorn", "gemini_http_fixture:app", "--app-dir", "tests",
         "--host", "127.0.0.1", "--port", str(port)],
        cwd=ROOT / "ai-core", env=env,
    )
    try:
        for _ in range(100):
            if server.poll() is not None:
                raise RuntimeError("IA Core terminó antes de iniciar")
            try:
                with urllib.request.urlopen(url + "/health/live", timeout=1):
                    break
            except (OSError, urllib.error.URLError):
                time.sleep(0.1)
        else:
            raise RuntimeError("IA Core no inició a tiempo")
        wrapper = str(ROOT / "backend" / ("mvnw.cmd" if os.name == "nt" else "mvnw"))
        REPORT.unlink(missing_ok=True)
        result = subprocess.call(
            [wrapper, "-Dtest=SecurityHttpContractTest", "test"], cwd=ROOT / "backend", env=env
        )
        if result != 0:
            return result
        verify_report()
        return 0
    finally:
        server.terminate()
        try:
            server.wait(timeout=5)
        except subprocess.TimeoutExpired:
            server.kill()
            server.wait()


if __name__ == "__main__":
    sys.exit(main())

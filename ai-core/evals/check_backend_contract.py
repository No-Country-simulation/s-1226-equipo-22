"""Ejecuta el cliente Java contra el punto de entrada Gemini con un proveedor simulado.

Requiere Python con requirements-dev.txt y requirements-gemini.txt, JDK 25 y Docker.
"""

import os
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def main():
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    url = f"http://127.0.0.1:{port}"
    env = os.environ.copy()
    env.update(INTERNAL_API_KEY="contract-test", DEMO_COUNTRY="MX", GEMINI_CONTRACT_URL=url)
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
        return subprocess.call(
            [wrapper, "-Dtest=GeminiHttpContractTest", "test"], cwd=ROOT / "backend", env=env
        )
    finally:
        server.terminate()
        try:
            server.wait(timeout=5)
        except subprocess.TimeoutExpired:
            server.kill()
            server.wait()


if __name__ == "__main__":
    sys.exit(main())

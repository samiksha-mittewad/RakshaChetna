"""Run model and API verification and write one JSON report."""
import argparse
import json
import platform
import unittest
from importlib.metadata import version
from pathlib import Path

from ai_ml.tests import test_deployment_v2, verify_models


class CheckResults(unittest.TextTestResult):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        self.passed = []

    def addSuccess(self, test):
        super().addSuccess(test)
        self.passed.append(test.id())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", action="store_true")
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()

    models = verify_models.verify(full=not args.runtime)
    suite = unittest.defaultTestLoader.loadTestsFromModule(test_deployment_v2)
    runner = unittest.TextTestRunner(verbosity=2, resultclass=CheckResults)
    result = runner.run(suite) if models["passed"] else None

    requirements = Path(__file__).resolve().parents[1] / "requirements-inference.txt"
    packages = [line.split("==")[0] for line in requirements.read_text(encoding="utf-8-sig").splitlines()
                if "==" in line]
    report = {
        "python": platform.python_version(),
        "packages": {package: version(package) for package in packages},
        "model_verification": models,
        "tests": {
            "run": result.testsRun,
            "passed": result.passed,
            "failures": [{"test": test.id(), "detail": detail} for test, detail in result.failures],
            "errors": [{"test": test.id(), "detail": detail} for test, detail in result.errors],
        } if result else {"skipped": "Model verification failed"},
        "passed": bool(result and result.wasSuccessful() and models["passed"]),
    }
    args.report.write_text(json.dumps(report, indent=2, allow_nan=False) + "\n", encoding="utf-8")
    print(f"Report written to {args.report}")
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())

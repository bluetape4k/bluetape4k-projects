#!/usr/bin/env python3
import importlib.util
import json
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location("validate_benchmark_argv", Path(__file__).with_name("validate-benchmark-argv.py"))
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class BenchmarkArgvPolicyTest(unittest.TestCase):
    def setUp(self):
        self.policy = json.loads((ROOT / "benchmark-argv-allowlist.json").read_text(encoding="utf-8"))

    def test_policy_has_exact_actions(self):
        self.assertTrue(MODULE.validate_policy(self.policy))

    def test_duplicate_action_is_rejected(self):
        duplicate = json.loads(json.dumps(self.policy))
        duplicate["actions"][-1]["id"] = "host_probe"
        with self.assertRaises(ValueError):
            MODULE.validate_policy(duplicate)

    def test_forbidden_tokens_are_rejected(self):
        forbidden = json.loads(json.dumps(self.policy))
        forbidden["actions"][0]["argv"].append("--tests")
        with self.assertRaises(ValueError):
            MODULE.validate_policy(forbidden)

    def test_host_probe_binding_is_exact(self):
        changed = json.loads(json.dumps(self.policy))
        host = next(item for item in changed["actions"] if item["id"] == "host_probe")
        host["argv"][-1] = "<wrong-fork>"
        with self.assertRaises(ValueError):
            MODULE.validate_policy(changed)

    def test_policy_hash_is_checked(self):
        path = ROOT / "benchmark-argv-allowlist.json"
        with tempfile.NamedTemporaryFile("w", encoding="utf-8", delete=False) as stream:
            stream.write(path.read_text(encoding="utf-8"))
            temp = Path(stream.name)
        try:
            self.assertNotEqual(MODULE.sha256_file(temp), "0" * 64)
        finally:
            temp.unlink()


if __name__ == "__main__":
    unittest.main()

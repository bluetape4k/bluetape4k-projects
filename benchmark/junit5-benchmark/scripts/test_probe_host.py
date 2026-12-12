#!/usr/bin/env python3
import importlib.util
import io
import json
import unittest
from contextlib import redirect_stdout
from pathlib import Path


SPEC = importlib.util.spec_from_file_location("probe_host", Path(__file__).with_name("probe-host.py"))
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class ProbeHostTest(unittest.TestCase):
    def test_schema_and_binding_fields_are_emitted(self):
        output = io.StringIO()
        with redirect_stdout(output):
            self.assertEqual(
                MODULE.main([
                    "--schema", "v1", "--runner-id", "run-1", "--side", "B",
                    "--pair", "1", "--phase", "before", "--fork", "2",
                ]),
                0,
            )
        record = json.loads(output.getvalue())
        self.assertEqual(record["schemaVersion"], "v1")
        self.assertEqual(record["runnerId"], "run-1")
        self.assertEqual(record["side"], "B")
        self.assertEqual(record["pair"], "1")
        self.assertEqual(record["phase"], "before")
        self.assertEqual(record["fork"], "2")

    def test_invalid_identifier_fails_closed(self):
        with self.assertRaises(ValueError):
            MODULE.main([
                "--schema", "v1", "--runner-id", "bad id", "--side", "B",
                "--pair", "1", "--phase", "before", "--fork", "1",
            ])


if __name__ == "__main__":
    unittest.main()

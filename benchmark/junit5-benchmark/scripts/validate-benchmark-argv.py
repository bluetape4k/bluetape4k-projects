#!/usr/bin/env python3
"""Fail-closed validation for the issue #1949 benchmark command policy."""

import argparse
import hashlib
import json
import re
from pathlib import Path


ACTION_IDS = {
    "task_inventory",
    "compile_and_package",
    "java_identity",
    "host_probe",
    "jmh_sample",
    "jmh_parallel_throughput",
    "gitleaks_raw",
    "gitleaks_public",
}
FORBIDDEN_EXACT = {"--tests", "-jvmArgsAppend"}
ALLOWED_SYSTEM_PROPERTY = "-Dfile.encoding=UTF-8"


def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def _fail(message):
    raise ValueError(message)


def validate_policy(document):
    if not isinstance(document, dict) or set(document) != {"version", "actions"}:
        _fail("root must contain exactly version and actions")
    if document["version"] != 1:
        _fail("version must be 1")
    actions = document["actions"]
    if not isinstance(actions, list) or len(actions) != len(ACTION_IDS):
        _fail("actions must contain exactly eight entries")
    seen = set()
    for action in actions:
        if not isinstance(action, dict) or set(action) != {"id", "executable", "sha256", "argv"}:
            _fail("action has unexpected or missing keys")
        action_id = action["id"]
        if action_id not in ACTION_IDS or action_id in seen:
            _fail("action id is missing, extra, or duplicated: %r" % action_id)
        seen.add(action_id)
        if not isinstance(action["executable"], str) or not action["executable"]:
            _fail("action executable must be non-empty")
        if not isinstance(action["sha256"], str) or not action["sha256"]:
            _fail("action sha256 must be non-empty")
        argv = action["argv"]
        if not isinstance(argv, list) or not argv or not all(isinstance(item, str) and item for item in argv):
            _fail("action argv must be a non-empty string array")
        if any(token in FORBIDDEN_EXACT or token.startswith("-P") for token in argv):
            _fail("forbidden argv token in %s" % action_id)
        if any(token.startswith("-D") and token != ALLOWED_SYSTEM_PROPERTY for token in argv):
            _fail("unlisted system property in %s" % action_id)
        if any(any(marker in token for marker in (";", "&&", "||", "`")) for token in argv):
            _fail("shell syntax in argv for %s" % action_id)
        if action_id == "host_probe":
            expected = [
                "<verified-python>", "scripts/probe-host.py", "--schema", "v1",
                "--runner-id", "<run-id>", "--side", "<side>", "--pair", "<pair>",
                "--phase", "<phase>", "--fork", "<fork>",
            ]
            if argv != expected:
                _fail("host_probe argv is not the exact contract")
        if action_id in {"jmh_sample", "jmh_parallel_throughput"}:
            if "-rff" not in argv or "<partial-path>" not in argv or "-jvmArgsAppend" in argv:
                _fail("JMH action must use reserved .partial output and -jvmArgs")
        if action_id in {"gitleaks_raw", "gitleaks_public"}:
            if argv[1:] != ["dir", "--config", "<verified-config>", "<validated-root>"]:
                _fail("gitleaks action must use the exact dir/config/root contract")
    if seen != ACTION_IDS:
        _fail("action set is incomplete")
    return True


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("policy", type=Path)
    parser.add_argument("--expected-sha256")
    args = parser.parse_args(argv)
    if args.expected_sha256 and sha256_file(args.policy) != args.expected_sha256:
        _fail("policy SHA-256 mismatch")
    document = json.loads(args.policy.read_text(encoding="utf-8"))
    validate_policy(document)
    print(json.dumps({"ok": True, "version": 1, "actions": sorted(ACTION_IDS)}, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, UnicodeError, json.JSONDecodeError, ValueError) as error:
        raise SystemExit("validate-benchmark-argv: %s" % error)

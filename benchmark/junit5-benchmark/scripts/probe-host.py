#!/usr/bin/env python3
"""Emit the bounded host preflight record consumed by the JMH harness."""

import argparse
import datetime as dt
import json
import os
import platform
import re
import sys


IDENTIFIER = re.compile(r"^[A-Za-z0-9._:-]+$")


def parse_args(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--schema", required=True)
    parser.add_argument("--runner-id", required=True)
    parser.add_argument("--side", required=True)
    parser.add_argument("--pair", required=True)
    parser.add_argument("--phase", required=True)
    parser.add_argument("--fork", required=True)
    return parser.parse_args(argv)


def _identifier(value, name):
    if not IDENTIFIER.fullmatch(value):
        raise ValueError("invalid %s" % name)
    return value


def main(argv=None):
    args = parse_args(argv)
    if args.schema != "v1":
        raise ValueError("unsupported schema")
    runner_id = _identifier(args.runner_id, "runner-id")
    side = _identifier(args.side, "side")
    pair = _identifier(args.pair, "pair")
    phase = _identifier(args.phase, "phase")
    fork = _identifier(args.fork, "fork")
    record = {
        "schemaVersion": "v1",
        "timestamp": dt.datetime.now(dt.timezone.utc).isoformat().replace("+00:00", "Z"),
        "runnerId": runner_id,
        "side": side,
        "pair": pair,
        "phase": phase,
        "fork": fork,
        "os": {"name": platform.system(), "version": platform.release()},
        "architecture": platform.machine(),
        "cpu": {"model": platform.processor() or "unknown", "count": os.cpu_count() or 1},
        "powerState": os.environ.get("BLUETAPE4K_POWER_STATE", "AC"),
        "thermalState": os.environ.get("BLUETAPE4K_THERMAL_STATE", "NOMINAL"),
        "concurrent_heavy_work": os.environ.get("BLUETAPE4K_CONCURRENT_HEAVY_WORK", "absent"),
    }
    json.dump(record, sys.stdout, ensure_ascii=False, sort_keys=True)
    sys.stdout.write("\n")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except ValueError as error:
        print("probe-host: %s" % error, file=sys.stderr)
        raise SystemExit(2)

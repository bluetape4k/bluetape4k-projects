# JUnit 5 Random Seed Benchmark

English | [한국어](./README.ko.md)

This unpublished benchmark module measures the `testing/junit5` random-value extension with a deterministic JUnit
launcher fixture. It is a diagnostic gate for issue #1949, not a product SLA or a public performance claim.

## Build and contract checks

```bash
./gradlew :junit5-benchmark:tasks --all
./gradlew :junit5-benchmark:compileBenchmarkKotlin :junit5-benchmark:benchmarkBenchmarkJar --no-configuration-cache
python3 benchmark/junit5-benchmark/scripts/test_validate_benchmark_argv.py
python3 benchmark/junit5-benchmark/scripts/test_probe_host.py
python3 benchmark/junit5-benchmark/scripts/validate-benchmark-argv.py \
  benchmark/junit5-benchmark/benchmark-argv-allowlist.json
```

The policy contains exactly eight actions. Commands are argv arrays, never shell strings. JMH uses one fork per process,
an exclusive `.partial` result reservation, and a verified no-clobber promotion to `.json`; failed or orphaned output is
quarantined as `.incomplete`. `host_probe` binds `run-id`, `side`, `pair`, `phase`, and `fork` in both argv and output.

## Method matrix

The generated JMH selectors are `parameterString`, `parameterRecord`, `parameterList2`, `parameterList10`,
`perClassFieldRefresh`, `perMethodLauncher`, and `perClassLauncher`. Keep the same fixture source, seed, JDK 25
identity, JVM flags, and parser contract for baseline and candidate runs. Do not publish raw output, full environment,
or generated seed logs.

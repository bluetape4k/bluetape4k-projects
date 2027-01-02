# JUnit 5 랜덤 seed benchmark

[English](./README.md) | 한국어

이 모듈은 공개 라이브러리가 아닌 JUnit 랜덤 값 확장의 진단용 JMH fixture입니다. Issue #1949의 invocation 격리,
parameter 주입, `PER_METHOD`/`PER_CLASS` 수명주기 비용을 같은 fixture로 비교하며 제품 SLA나 공개 성능 주장을
대신하지 않습니다.

## 빌드와 계약 검증

```bash
./gradlew :junit5-benchmark:tasks --all
./gradlew :junit5-benchmark:test --no-configuration-cache
./gradlew :junit5-benchmark:compileBenchmarkKotlin :junit5-benchmark:benchmarkBenchmarkJar --no-configuration-cache
python3 benchmark/junit5-benchmark/scripts/test_validate_benchmark_argv.py
python3 benchmark/junit5-benchmark/scripts/test_probe_host.py
python3 benchmark/junit5-benchmark/scripts/validate-benchmark-argv.py \
  benchmark/junit5-benchmark/benchmark-argv-allowlist.json
```

allowlist는 정확히 여덟 개 action만 허용한다. 모든 명령은 shell 문자열이 아닌 argv 배열로 실행한다. JMH는
process마다 fork 하나를 실행하고 `.partial`을 배타적으로 예약한 뒤 검증된 결과만 기존 파일을 덮어쓰지 않는
`.json`으로 승격한다. 실패·중단·고아 staging은 `.incomplete`로 격리한다. `host_probe`는 `run-id`, `side`,
`pair`, `phase`, `fork`를 argv와 결과에 함께 기록한다.

## 측정 matrix

JMH selector는 `parameterString`, `parameterRecord`, `parameterList2`, `parameterList10`, `perClassFieldRefresh`,
`perMethodLauncher`, `perClassLauncher`다. baseline과 candidate는 동일한 fixture source, seed, JDK 25 identity,
JVM flag, parser 계약으로 실행한다. raw 결과, 전체 환경, 생성 seed log를 PR에 올리지 않는다.

## 측정값 채택 조건

`perClassFieldRefresh`는 한 번의 JMH 연산에서 같은 인스턴스로 테스트를 두 번 실행합니다.
고정 seed 42에서 각 호출 전 `@RandomValue` 필드에 새 객체가 주입되고 호출 후 원래 객체가 복원되는지 참조로 확인합니다.
기존 매개변수 주입 방식의 결과와 직접 비교할 수 없습니다. 매개변수 주입은 `parameterRecord`로 측정합니다.

나머지 여섯 시나리오는 연산당 테스트 한 건을 실행합니다. 발견·시작·성공 건수가 각각 기대값과 일치하고
건너뜀·중단·실패가 없어야 측정이 진행됩니다. 조건을 충족하지 못하면 클래스 이름과 건수를 포함한 예외가 발생합니다.

# #1956 Avro 허용 목록과 실행 증거 입력

## 맥락

#1956은 serializer benchmark의 공통 fixture 검증에서 Avro를 분리하고, 전용 allocation benchmark는 유지한다. #1957은 pinned manual 문서 assertion을 `documentationTest`로 옮기고 NearJCache 런타임 예제는 기본 `test` suite에 남긴다. 두 변경을 검증하면서 Avro 1.12.2의 class allowlist와 `bluetape-flow.py` 입력 형식도 확인했다.

Avro의 Java 직렬화 class allowlist는 [Avro 1.12.2 release notes](https://www.mail-archive.com/commits%40avro.apache.org/msg13388.html)에 기술된 보안 정책 변경에 맞춘다. 저장소 기준은 `benchmark/serializer-benchmark/src/main/kotlin/io/bluetape4k/benchmark/serializer/SerializerBenchmarkPayload.kt`와 `benchmark/serializer-benchmark/build.gradle.kts`다.

## 실패한 가정과 근거

- Avro 1.12.2는 schema 검증에서 신뢰되지 않은 Java class를 허용하지 않는다. `SerializerBenchmarkPayload`만 allowlist에 넣었을 때는 fixture 직렬화가 계속 실패했다. payload의 `tags: List<String>`까지 포함하려면 `java.util.List`도 명시해야 했다.
- JMH 플러그인이 `benchmarkBenchmark`를 뒤늦게 등록하므로 빌드 스크립트 구성 시점의 `tasks.named<JavaExec>("benchmarkBenchmark")` 조회는 실패했다. `tasks.withType<JavaExec>().configureEach`에서 task 이름을 확인하면 등록 시점에 맞춰 설정할 수 있다.
- NearJCache 문서 테스트 클래스에 `@Disabled`가 있으면 pinned manual이 필요한 문서 assertion뿐 아니라 manual을 사용하지 않는 Caffeine/JMX 런타임 예제도 함께 건너뛴다.
- workflow helper의 인자는 명령별로 다르다. `--expected-head`에 Git SHA를 넣거나, JSON 목록 파일을 받는 `--evidence`에 요약 문자열을 넘기거나, 해당 명령에서 지원하지 않는 `--evidence-summary`를 사용하면 receipt 변경이 거부된다. 기존 receipt checksum 교훈은 [`2026-10-12-issue-1826-workflow-receipt-bootstrap.md`](2026-10-12-issue-1826-workflow-receipt-bootstrap.md)에 있다.

## 결정과 결과

- `org.apache.avro.SERIALIZABLE_CLASSES`는 `SerializerBenchmarkPayload,java.util.List` 두 class로 제한하고 serializer-benchmark의 `Test` JVM과 `benchmarkBenchmark` JMH JVM에만 적용한다. wildcard나 다른 모듈의 JVM에는 전파하지 않는다.
- 공통 fixture 검증은 Binary와 JSON fixture만 순회한다. Avro는 직접 검증하고 전용 allocation benchmark 목록에는 남긴다. 회귀 테스트는 round-trip 의미와 입력 `ByteBuffer`의 position/limit 보존을 확인한다.
- NearJCache 문서 테스트는 `documentation` tag와 `documentationTest` task로 분리한다. 런타임 management 예제는 별도 테스트 클래스로 옮겨 기본 `test` suite에서 계속 실행한다. CI와 Nightly는 pinned manual을 지정해 문서 task를 실행한다.
- workflow helper를 바꾸기 전에는 해당 명령의 `--help`를 확인한다. `--evidence`를 요구하는 명령에는 JSON 배열 파일을 전달하고, `--evidence-summary`는 그 옵션을 선언한 명령에서만 사용한다.

## 검증

- `:serializer-benchmark:test`: 7개 테스트 통과. `benchmarkBenchmarkJar` 생성과 JMH task의 JVM property 설정을 확인했다. 실제 성능 측정은 다시 실행하지 않았다.
- `:bluetape4k-cache-core:test`: 715개 통과, skip/failure/error 0. `:bluetape4k-cache-core:documentationTest`: 5개 통과, skip/failure/error 0.
- `python3 -m unittest scripts/test_central_manual_contract.py -v`: 10개 통과. `actionlint -ignore SC2337 .github/workflows/ci.yml .github/workflows/nightly-tests.yml`, `git diff --check`, workflow `validate-contracts.py`, self-audit도 통과했다.

## 향후 지침

- Java serialization allowlist는 실제 직렬화 객체 그래프를 검사해 필요한 class만 추가한다. payload class 하나만 허용하고 통과했다고 가정하지 않는다. benchmark 전용 정책은 benchmark module의 테스트 및 JMH JVM에 한정한다.
- 플러그인이 나중에 등록하는 Gradle task는 `configureEach`로 지연 구성한다. task 이름을 필터링해 대상 task만 설정하고, task 생성 여부는 `--dry-run` 또는 task 실행으로 확인한다.
- 문서 assertion과 런타임 동작 예제가 같은 테스트 클래스에 있더라도 하나의 `@Disabled`로 함께 끄지 않는다. 외부 문서 의존성만 tag/task로 분리하고 런타임 회귀 검증은 기본 suite에 남긴다.
- helper 호출 전에 각 하위 명령의 입력 schema를 확인하고, 매 receipt mutation 직전에 최신 checksum을 다시 읽는다. evidence path를 받는 명령에는 요구된 JSON 형태를 그대로 전달한다.

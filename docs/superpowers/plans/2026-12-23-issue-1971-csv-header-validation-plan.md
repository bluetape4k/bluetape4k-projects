# CSV 헤더 검증 구현 계획

[#1971](https://github.com/bluetape4k/bluetape4k-projects/issues/1971)의 [설계](../specs/2026-12-23-issue-1971-csv-header-validation-design.md)를 io/csv에 적용한다. Kotlin 규칙은 bluetape-kotlin-patterns를 따른다. 아래 경로는 모듈의 io.bluetape4k.csv 패키지 기준이다.

1. 테스트(중간) — CsvHeaderValidationTest.kt에 필수 누락, 중복, 미등록, 순서와 선택 열, 설정 복사와 모순, 빈 입력과 헤더 전용 입력, skipHeaders=false, 기본값, 행 너비를 추가한다. 동기·suspend·Flow에서 전달 0건과 닫힘, 취소 전파, 진단 길이와 제어 문자 차단, 데이터 값 비노출, 기존 V1 TSV 테스트와 V2 TSV 공통 검증을 확인한다. `./gradlew :bluetape4k-csv:test --tests '*CsvHeaderValidationTest'`에서 새 API가 없어 실패하는지 본다.
2. 설정(높음) — CsvHeaderValidation.kt에 이름 집합 복사와 공통 검사를 두고 CsvSettings.kt에 선택형 정책과 기존 생성자·copy 호환 경로를 둔다. v2/CsvReaderConfig.kt로 전달한다. 변경 전 javap 결과와 공개 시그니처를 대조하고 미리 컴파일한 ConsumerKt를 실행한다.
3. 파서(중간) — internal/CsvLexer.kt와 internal/OkioCsvLexer.kt에서 use 안의 첫 hasNext 호출 시 데이터 파싱 전에 검증한다. 실패 후 재시도로 우회할 수 없도록 한다. 기존 HeaderIndex를 재사용해 데이터 행마다 집합을 만들지 않는다. 1번 검사를 재실행한다.
4. 문서와 검증(낮음) — 한국어 KDoc, README.md와 README.ko.md에 strictRowWidth 병용 예제를 넣는다. `./gradlew :bluetape4k-csv:test :bluetape4k-csv:detekt :bluetape4k-csv:build --continue`와 `git diff --check`로 회귀와 변경 파일 지적을 확인한다. 모듈·의존성·CI·다이어그램·AGENTS 변경은 없고 변경 이력은 릴리스 단계에서 다룬다.
5. 실패하면 해당 단계부터 다시 검증한다. 호출자는 정책을 null로 되돌려 기존 동작을 복원한다. 독립 리뷰 후 교훈을 기록하고 승인된 develop 대상 PR의 CI를 확인한다. 머지는 별도 승인 대상이다.

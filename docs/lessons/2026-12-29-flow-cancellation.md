# 비동기 Flow의 계산 수와 취소 전파

## 결정

- [#2160](https://github.com/bluetape4k/bluetape4k-projects/issues/2160) 계산에 외부 Job을 넘기면 수집자의 취소가 전달되지 않을 수 있다. Flow.async 호출 시 Job을 거부하고 디스패처와 이름은 유지한다. 이 함수는 inline이므로 기존 소비자는 새 검사를 적용하려면 다시 컴파일해야 한다.
- [#2161](https://github.com/bluetape4k/bluetape4k-projects/issues/2161) CONFLATED에서 이미 시작한 Deferred를 버리면 계산은 계속된다. 계산 전에 최신 입력 한 개만 대기시키고 진행 중인 계산과 결과 전달은 끝까지 기다린다. 모든 입력의 부수 효과가 필요하면 일반 버퍼를 사용한다.
- [#2162](https://github.com/bluetape4k/bluetape4k-projects/issues/2162) 자식 작업의 독립 취소는 부모에게 자동 전파되지 않는다. 수집 범위가 활성 상태일 때만 해당 원인으로 전체 작업을 취소한다. 이미 방출된 값은 회수하지 않는다.

## 재현과 검증

AsyncFlowConflationTest에서 첫 계산을 시작한 뒤 신호로 멈추고 총 1,000개의 입력을 공급했다. 단일 테스트 스케줄러에서 신호 해제 전 활성 계산 수와 전체 계산 진입 횟수를 측정했다.

| 측정 항목 | 기존 | 변경 후 |
|---|---:|---:|
| 최대 활성 입력 계산 수 | 1,000 | 1 |
| 계산 블록 진입 횟수 | 1,000 | 2 |

입력 1과 1,000이 순서대로 계산됐다. 이 측정은 해당 스케줄에서의 논리적 동시성을 확인하며 CPU 처리량이나 스레드 수를 뜻하지 않는다. 첫 계산이 시작되기 전에 입력이 몰리면 첫 입력도 대체될 수 있다.

AsyncFlowOwnershipTest로 컨텍스트 유지와 실패, 수집 취소 후 정리를 확인한다. ParallelFlowCancellationTest로 취소 예외, 자체 취소, 일반 실패, 외부 취소와 take 종료를 구분한다.

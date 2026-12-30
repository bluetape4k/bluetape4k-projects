# Near Cache의 일괄 조회와 쓰기 실패 검증

## 조회 범위와 전면 적재를 구분한다

[#2407](https://github.com/bluetape4k/bluetape4k-projects/issues/2407)에서
`SuspendNearJCache.getAll(keys)`가 전면 캐시만 읽어 후면에 있는 값이 누락됐다.
키가 지정되면 전면 적중 항목을 먼저 내보내고 남은 키만 후면에 요청한다.
인자 없는 순회는 계속 전면만 읽는다. 후면에서 찾은 일괄 조회 결과를 전면에 저장하지 않으므로
같은 Flow를 다시 수집하면 후면을 다시 조회할 수 있다.

`SuspendNearJCacheTest`에서 전면과 후면에 다른 값을 넣고 우선순위를 확인한다.
후면 키 1,000개를 조회한 뒤 하나를 삭제하고 같은 Flow를 다시 수집해 결과 수와 전면 적재량을 확인한다.
첫 항목에서 수집을 끝낸 경우에는 후면 호출이 없어야 하며 후면의 취소는 호출자에게 전달해야 한다.

## 쓰기 실패 후에는 후면의 실제 값을 다시 읽는다

[#2409](https://github.com/bluetape4k/bluetape4k-projects/issues/2409)에서
Hazelcast가 쓰기를 거부해도 전면에 먼저 저장한 값이 남았다.
`putAll`이 일부 키만 저장하고 실패하면 이전 값을 일괄 복원해도 후면과 어긋난다.
따라서 동기·suspend 구현 모두 IMap 쓰기가 성공한 뒤 전면을 갱신한다.
실패하거나 취소되면 대상 키를 전면에서 무효화하고 예외를 전파한다.
이 처리는 원격 쓰기를 롤백하거나 동시 쓰기의 순서를 보장하지 않는다.

`HazelcastNearCacheWriteTest`는 IMap 모의 객체로 전체 실패와 일부 반영 후 실패를 구분한다.
실제 클러스터의 장애를 유도하지 않는다. 모듈의 JUnit 기본 설정이 `per_class`이므로
가변 저장소를 사용하는 이 테스트에는 `PER_METHOD`를 지정한다.
코루틴 경계에서 예외 객체가 달라질 수 있어 예외 타입과 메시지, 실패 후 조회 값을 함께 검증한다.

## 재검증

두 모듈을 다음 순서로 실행한다. 쓰기 수정 시 같은 형태의 전면 저장 코드가 있는
`getAll`의 적중·실패 집계까지 바뀌지 않았는지 메서드별로 차이를 검토한다.

```shell
./gradlew :bluetape4k-cache-core:test :bluetape4k-cache-core:build
./gradlew :bluetape4k-cache-hazelcast:test :bluetape4k-cache-hazelcast:build
```

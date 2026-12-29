# Subject의 구독 수명과 종료 신호

## 문제와 결정

- [#2163](https://github.com/bluetape4k/bluetape4k-projects/issues/2163) 구독자 등록에 성공한 뒤 전체 수집 루프를 `try/finally`로 감싼다. 단일 구독은 취소 시 큐를 비우고, 작업을 인계하는 구독은 남은 큐를 보존한다.
- [#2164](https://github.com/bluetape4k/bluetape4k-projects/issues/2164) 두 Unicast 구현에서 첫 종료 신호만 CAS로 확정한다. `emitError(null)`은 정상 완료다.
- [#2165](https://github.com/bluetape4k/bluetape4k-projects/issues/2165) 초기 구독자 수 충족과 종료 중 어느 쪽이 먼저 일어나도 모든 생산자가 대기에서 벗어나야 한다. 종료 경로에서는 구독자 배열을 종료 상태로 교체한 후 대기 신호를 완료한다.
- [#2504](https://github.com/bluetape4k/bluetape4k-projects/issues/2504) 제한 버퍼에서 시작 링크와 값 노드를 분리한다. 다음 노드가 없을 때만 비어 있으며 실제 null도 크기와 만료 계산에 포함한다.

## 검증과 향후 지침

구독 대기와 값 전달 중 취소를 따로 검증한다. 종료 경쟁에서는 최초 관찰한 결과가 후속 구독에서도 유지되는지 확인한다. 여러 생산자를 먼저 대기시킨 뒤 정상 등록, 완료, 오류를 구분해 검사한다. 만료 경계는 주입한 시계로 고정하고 재생 순서와 마지막 오류를 함께 확인한다.

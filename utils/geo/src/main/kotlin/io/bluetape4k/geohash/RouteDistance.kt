package io.bluetape4k.geohash

/**
 * 입력 순서대로 이웃한 좌표 사이의 거리(미터)를 목록으로 반환합니다.
 *
 * 좌표가 두 개 미만이면 빈 목록을 반환하며 마지막 좌표와 첫 좌표를 연결하지 않습니다.
 * [distanceInMeters]가 수렴하지 않은 구간은 [Double.NaN]으로 유지합니다.
 */
fun Iterable<WGS84Point>.segmentDistancesInMeters(): List<Double> =
    zipWithNext { start, end -> start.distanceInMeters(end) }

/**
 * 입력 순서대로 이웃한 좌표 사이의 거리(미터)를 지연 계산합니다.
 *
 * 첫 구간에는 좌표 두 개, 이후 각 구간에는 새 좌표 한 개만 필요합니다.
 * 좌표가 두 개 미만이면 빈 시퀀스를 반환하며 마지막 좌표와 첫 좌표를 연결하지 않습니다.
 * [distanceInMeters]가 수렴하지 않은 구간은 [Double.NaN]으로 유지합니다.
 */
fun Sequence<WGS84Point>.segmentDistancesInMeters(): Sequence<Double> =
    zipWithNext { start, end -> start.distanceInMeters(end) }

/**
 * 이웃한 좌표 사이의 거리(미터)를 중간 목록 없이 한 번의 순회로 합산합니다.
 * 좌표가 두 개 미만이면 0.0을, 수렴하지 않은 구간이 있으면 [Double.NaN]을 반환합니다.
 */
fun Iterable<WGS84Point>.totalDistanceInMeters(): Double =
    asSequence().totalDistanceInMeters()

/**
 * [segmentDistancesInMeters]의 결과를 한 번의 순회로 합산해 총거리(미터)를 반환합니다.
 * 좌표가 두 개 미만이면 0.0을, 수렴하지 않은 구간이 있으면 [Double.NaN]을 반환합니다.
 */
fun Sequence<WGS84Point>.totalDistanceInMeters(): Double =
    segmentDistancesInMeters().sum()

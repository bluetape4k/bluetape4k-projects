package io.bluetape4k.geohash

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNear
import org.junit.jupiter.api.Test

class RouteDistanceTest {

    private val a = wgs84PointOf(37.5665, 126.9780)
    private val b = wgs84PointOf(37.5547, 126.9707)
    private val c = wgs84PointOf(37.4979, 127.0276)

    @Test
    fun `좌표가 두 개 미만이면 구간이 없고 총거리는 0이다`() {
        for (route in listOf(emptyList(), listOf(a))) {
            route.segmentDistancesInMeters().shouldBeEqualTo(emptyList<Double>())
            route.totalDistanceInMeters().shouldBeEqualTo(0.0)
            route.asSequence().segmentDistancesInMeters().none().shouldBeEqualTo(true)
            route.asSequence().totalDistanceInMeters().shouldBeEqualTo(0.0)
        }
    }

    @Test
    fun `이웃한 구간만 입력 순서로 계산하고 출발점으로 돌아가지 않는다`() {
        val route = listOf(a, b, c)
        val ab = a.distanceInMeters(b)
        val bc = b.distanceInMeters(c)

        route.segmentDistancesInMeters().shouldBeEqualTo(listOf(ab, bc))
        route.asSequence().constrainOnce().segmentDistancesInMeters().toList().shouldBeEqualTo(listOf(ab, bc))
        route.totalDistanceInMeters().shouldBeNear(ab + bc, 1e-6)
        route.asSequence().constrainOnce().totalDistanceInMeters().shouldBeNear(ab + bc, 1e-6)
    }

    @Test
    fun `연속해서 같은 위치를 기록하면 길이가 0인 구간을 유지한다`() {
        listOf(a, a.copy(), b).segmentDistancesInMeters().shouldBeEqualTo(listOf(0.0, a.distanceInMeters(b)))
    }

    @Test
    fun `날짜변경선을 가로지르는 적도 경로는 짧은 쪽 거리를 사용한다`() {
        val route = listOf(wgs84PointOf(0.0, 179.9), wgs84PointOf(0.0, -179.9))

        route.segmentDistancesInMeters().single().shouldBeNear(22_263.898, 0.01)
        route.asSequence().totalDistanceInMeters().shouldBeNear(22_263.898, 0.01)
    }

    @Test
    fun `수렴하지 않는 구간은 NaN으로 남고 총거리에도 전파된다`() {
        val route = listOf(wgs84PointOf(0.0, 0.0), wgs84PointOf(0.0, 179.9), b)
        val segments = route.segmentDistancesInMeters()

        segments.first().isNaN().shouldBeEqualTo(true)
        segments[1].shouldBeEqualTo(route[1].distanceInMeters(b))
        route.totalDistanceInMeters().isNaN().shouldBeEqualTo(true)
        route.asSequence().totalDistanceInMeters().isNaN().shouldBeEqualTo(true)
    }

    @Test
    fun `첫 구간만 요청하면 한 번만 순회 가능한 입력에서 두 좌표만 읽는다`() {
        var reads = 0
        val route = sequenceOf(a, b, c).constrainOnce().onEach { reads++ }

        val distances = route.segmentDistancesInMeters()
        reads.shouldBeEqualTo(0)
        distances.first().shouldBeEqualTo(a.distanceInMeters(b))
        reads.shouldBeEqualTo(2)
    }
}

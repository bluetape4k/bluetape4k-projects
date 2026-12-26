# Module bluetape4k-geo

[English](./README.md) | 한국어

지리 정보 처리를 위한 단일 통합 모듈입니다. Geocode, GeoHash, GeoIP2 기능을 제공합니다.

> 구 `utils/geocode`, `utils/geohash`, `utils/geoip2` 모듈이 이 모듈로 통합되었습니다.

## 아키텍처

### 모듈 구성

![geo Architecture diagram](../../docs/images/readme-diagrams/utils-geo-diagram-01.png)

### 클래스 다이어그램

![Geo Class Structure diagram](../../docs/images/readme-diagrams/utils-geo-diagram-02.png)

### GeoHash 인코딩/디코딩 흐름

![GeoHash / diagram](../../docs/images/readme-diagrams/utils-geo-sequence-01.png)

## 제공 기능

### Geocode (구 `utils/geocode`)

- Google Maps Services 기반 주소 ↔ 좌표 변환
- Bing Maps API 연동 지원
- Feign HTTP 클라이언트 기반 비동기 요청
- Coroutines 확장 (선택적)

### GeoHash

- 위도/경도 좌표를 Base32 문자열로 인코딩
- GeoHash 디코딩 및 이웃 셀 계산
- 반경 내 GeoHash 목록 생성
- 정밀도 제어 (1~12자리)

### GeoIP2 (구 `utils/geoip2`)

- MaxMind GeoIP2 데이터베이스 기반 IP → 지리 정보 변환
- City, Country, ASN 조회 지원
- Coroutines 확장 (선택적)

## 사용 예시

### GeoHash 인코딩/디코딩

```kotlin
import io.bluetape4k.geohash.geoHashOfString
import io.bluetape4k.geohash.geoHashWithCharacters
import io.bluetape4k.geohash.getAdjacent

// 좌표 → GeoHash (9자리 정밀도)
val hash = geoHashWithCharacters(latitude = 37.5665, longitude = 126.9780, numberOfChars = 9)
val base32 = hash.toBase32()
// 예: "wydm9mufd"

// GeoHash → 좌표
val point = geoHashOfString(base32).originatingPoint
println("lat=${point.latitude}, lon=${point.longitude}")

// 이웃 GeoHash
val neighbors = hash.getAdjacent().map { it.toBase32() }
```

`GeoHashCircleQuery` 제약:

- 반경 (`radius`)은 meter 단위이며 0 이상이어야 합니다.
- 음수 반경은 `IllegalArgumentException`으로 즉시 거부됩니다.

### 배송 경로의 구간 거리와 총거리

GPS 기록 세 개를 시간순으로 전달하면 첫 번째와 두 번째, 두 번째와 세 번째 위치 사이의 거리를 미터로 계산합니다. 출발점으로 돌아오는 구간이 필요하면 마지막에 출발점을 한 번 더 넣으세요.

```kotlin
import io.bluetape4k.geohash.segmentDistancesInMeters
import io.bluetape4k.geohash.totalDistanceInMeters
import io.bluetape4k.geohash.wgs84PointOf

val stops = listOf(
    wgs84PointOf(37.5665, 126.9780),
    wgs84PointOf(37.5547, 126.9707),
    wgs84PointOf(37.4979, 127.0276),
)
val legs = stops.segmentDistancesInMeters()
val total = stops.totalDistanceInMeters()
val firstLeg = stops.asSequence().segmentDistancesInMeters().first()
```

좌표가 두 개 미만이면 구간은 없고 총거리는 0입니다. 같은 위치가 이어지면 해당 구간의 거리는 0입니다.
날짜변경선을 건널 때도 기존 `distanceInMeters`로 짧은 쪽 거리를 계산합니다. 거의 지구 반대편에 있는 두 점처럼 Vincenty 계산이 수렴하지 않으면 해당 구간과 총거리는 `NaN`입니다.

`Iterable`은 구간 목록을 반환하고 `Sequence`는 요청한 구간만 계산합니다. 총거리는 두 경우 모두 중간 목록 없이 한 번에 계산합니다.
한 번만 읽을 수 있는 입력에서 구간과 합계가 모두 필요하면 `segmentDistancesInMeters()`를 순회하면서 거리를 더하세요.

### Geocode (Google Maps)

Google/Bing Geocode API 키는 리소스 파일에 두지 않고 환경변수로 제공합니다.

```bash
export GOOGLE_GEOCODE_API_KEY="YOUR_GOOGLE_API_KEY"
export BING_GEOCODE_API_KEY="YOUR_BING_API_KEY"
```

```kotlin
import io.bluetape4k.geocode.Geocode
import io.bluetape4k.geocode.google.GoogleAddressFinder

val finder = GoogleAddressFinder(apiKey = System.getenv("GOOGLE_GEOCODE_API_KEY"))

// 좌표 → 주소 (역지오코딩)
val address = finder.findAddress(Geocode(37.5665, 126.9780), language = "ko")
println("국가=${address?.country}, 도시=${address?.city}")
```

### GeoIP2

```kotlin
import io.bluetape4k.geoip2.Geoip
import io.bluetape4k.geoip2.tryFindCity
import java.net.InetAddress

// GeoLite2-City.mmdb 파일을 애플리케이션 classpath에 둡니다.
val ipAddress = InetAddress.getByName("8.8.8.8")
val cityResponse = Geoip.cityDatabase.tryFindCity(ipAddress).getOrNull()

println("국가: ${cityResponse?.country()?.name()}")
println("도시: ${cityResponse?.city()?.name()}")
println("위도: ${cityResponse?.location()?.latitude()}")
println("경도: ${cityResponse?.location()?.longitude()}")
```

## 설치

각 기능은 `compileOnly`로 선언되어 있으므로, 사용할 라이브러리를 런타임 의존성으로 추가해야 합니다.

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-geo:${bluetape4kVersion}")

    // Geocode (Google Maps) 사용 시
    implementation("io.github.bluetape4k:bluetape4k-feign:${bluetape4kVersion}")
    implementation("io.github.bluetape4k:bluetape4k-jackson3:${bluetape4kVersion}")
    implementation("io.github.bluetape4k:bluetape4k-resilience4j:${bluetape4kVersion}")
    implementation("com.google.maps:google-maps-services:2.2.0")
    implementation("io.github.openfeign:feign-core:13.13")
    implementation("io.github.openfeign:feign-kotlin:13.13")
    implementation("io.github.openfeign:feign-slf4j:13.13")
    implementation("io.github.openfeign:feign-jackson:13.13")
    implementation("org.apache.httpcomponents.client5:httpclient5:5.6.3")
    implementation("org.apache.httpcomponents.client5:httpclient5-cache:5.6.3")

    // GeoIP2 사용 시
    implementation("com.maxmind.geoip2:geoip2:5.0.2")
}
```

## 실패와 생명주기 계약

BoundingBox는 현재 좌표로 자오선 교차 여부를 계산합니다. 생성자와 copy는 좌표 범위를 검증합니다. 공개 변경 가능 프로퍼티는 유지하며 직접 변경 후 공간 연산과 직렬화에서 좌표를 검증합니다. setter 대입 자체의 원자적 검증이나 동시 변경의 안전성을 보장하지 않습니다.

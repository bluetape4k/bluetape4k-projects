package io.bluetape4k.junit5.random

import org.junit.jupiter.api.extension.ExtendWith

/**
 * 테스트 invocation에 사용할 결정적인 random seed를 지정합니다.
 *
 * 클래스 seed는 생성자·초기 field·class lifecycle에 사용되고, 메소드 seed는
 * 해당 invocation에 우선 적용됩니다. 값은 테스트용 합성 데이터에만 사용하며
 * 인증 정보나 보안용 nonce로 사용해서는 안 됩니다.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@MustBeDocumented
@ExtendWith(RandomExtension::class)
annotation class RandomSeed(val seed: Long)

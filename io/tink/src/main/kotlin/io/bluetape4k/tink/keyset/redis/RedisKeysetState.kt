package io.bluetape4k.tink.keyset.redis

import io.bluetape4k.tink.keyset.VersionedKeysetHandle
import io.bluetape4k.tink.keyset.VersionedKeysetStore

/** 잠금 밖에서 초기화 또는 회전 중인 상태를 만나면 잠금 안에서 다시 읽는다. */
internal inline fun VersionedKeysetStore.readActiveKeyset(
    rawVersion: String?,
    locked: Boolean,
    hasHistory: () -> Boolean,
    hasVersion: (String) -> Boolean,
): VersionedKeysetHandle? {
    if (rawVersion == null) {
        check(!locked || !hasHistory()) { "활성 버전 없이 Keyset 이력이 남아 있습니다." }
        return null
    }

    val version = rawVersion.toLongOrNull()
    check(version != null && version > 0 && version.toString() == rawVersion) {
        "Keyset 활성 버전이 올바르지 않습니다."
    }
    val active = checkNotNull(find(version)) { "활성 Keyset 또는 생성 시각이 누락되었거나 잘못되었습니다." }
    return if (version < Long.MAX_VALUE && hasVersion((version + 1).toString())) {
        check(!locked) { "다음 버전에 이미 Keyset 이력이 있습니다." }
        null
    } else {
        active
    }
}

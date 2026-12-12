package io.bluetape4k.junit5.random;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

@RandomSeed(seed = 42L)
class RandomSeedJavaContractTest {

    @Test
    void javaCanConsumeRandomSeedAndRandomValue(@RandomValue String value) {
        assertNotNull(value);
    }

    @Test
    void publicNoArgConstructorRemainsAvailable() {
        assertNotNull(new RandomExtension());
    }
}

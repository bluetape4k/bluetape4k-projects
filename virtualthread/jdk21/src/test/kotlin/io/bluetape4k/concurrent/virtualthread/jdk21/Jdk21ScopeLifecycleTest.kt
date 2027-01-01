package io.bluetape4k.concurrent.virtualthread.jdk21

import io.bluetape4k.concurrent.virtualthread.api.ScopeLifecycleContractTest

class Jdk21ScopeLifecycleTest: ScopeLifecycleContractTest(Jdk21StructuredTaskScopeProvider(), jdk21 = true)

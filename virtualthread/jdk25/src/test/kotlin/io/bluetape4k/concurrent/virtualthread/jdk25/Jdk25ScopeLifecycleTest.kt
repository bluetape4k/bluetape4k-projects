package io.bluetape4k.concurrent.virtualthread.jdk25

import io.bluetape4k.concurrent.virtualthread.api.ScopeLifecycleContractTest

class Jdk25ScopeLifecycleTest: ScopeLifecycleContractTest(Jdk25StructuredTaskScopeProvider(), jdk21 = false)

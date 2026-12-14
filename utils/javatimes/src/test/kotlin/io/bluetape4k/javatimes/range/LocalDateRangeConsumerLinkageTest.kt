package io.bluetape4k.javatimes.range

import io.bluetape4k.assertions.shouldBeEqualTo
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.net.URL
import java.net.URLClassLoader

class LocalDateRangeConsumerLinkageTest {
    private class ConsumerClassLoader(
        urls: Array<URL>,
        private val consumerNames: Set<String>,
        parent: ClassLoader,
    ): URLClassLoader(urls, parent) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> =
            synchronized(getClassLoadingLock(name)) {
                findLoadedClass(name)?.also { if (resolve) resolveClass(it) }
                    ?: if (name in consumerNames) {
                        findClass(name).also { if (resolve) resolveClass(it) }
                    } else {
                        super.loadClass(name, resolve)
                    }
            }

        override fun getResource(name: String): URL? = findResource(name) ?: super.getResource(name)
    }

    @Test
    fun `baseline and feature consumers link against their intended outputs`() {
        val outputValue = System.getenv("ISSUE1952_CONSUMER_OUTPUT")
        assumeTrue(
            !outputValue.isNullOrBlank(),
            "ISSUE1952_CONSUMER_OUTPUT is required for the external consumer check",
        )

        val outputs = outputValue!!.split(File.pathSeparator).map(::File)
        require(outputs.size == 2) { "ISSUE1952_CONSUMER_OUTPUT must contain BASE_OUT and FEATURE_OUT" }
        val baseOutput = outputs[0].canonicalFile
        val featureOutput = outputs[1].canonicalFile
        val parent = javaClass.classLoader

        checkExistingConsumers(parent, baseOutput)
        checkExistingConsumers(parent, featureOutput)
        checkLocalDateConsumers(parent, featureOutput)
    }

    private fun checkExistingConsumers(parent: ClassLoader, output: File) {
        val names = setOf(
            "io.bluetape4k.javatimes.range.ExistingRangeKotlinConsumerKt",
            "io.bluetape4k.javatimes.range.ExistingRangeJavaConsumer",
        )
        ConsumerClassLoader(arrayOf(output.toURI().toURL()), names, parent).use { loader ->
            assertConsumerOrigin(loader, names, output)
            invoke(loader, "io.bluetape4k.javatimes.range.ExistingRangeKotlinConsumerKt", "existingKotlinConsumer")
                .shouldBeEqualTo("existing-consumer-ok")
            invoke(loader, "io.bluetape4k.javatimes.range.ExistingRangeJavaConsumer", "run")
                .shouldBeEqualTo("existing-consumer-ok")
        }
    }

    private fun checkLocalDateConsumers(parent: ClassLoader, output: File) {
        val names = setOf(
            "io.bluetape4k.javatimes.range.LocalDateRangeKotlinConsumerKt",
            "io.bluetape4k.javatimes.range.LocalDateRangeJavaConsumer",
        )
        ConsumerClassLoader(arrayOf(output.toURI().toURL()), names, parent).use { loader ->
            assertConsumerOrigin(loader, names, output)
            invoke(loader, "io.bluetape4k.javatimes.range.LocalDateRangeKotlinConsumerKt", "localDateKotlinConsumer")
                .shouldBeEqualTo("localdate-consumer-ok")
            invoke(loader, "io.bluetape4k.javatimes.range.LocalDateRangeJavaConsumer", "run")
                .shouldBeEqualTo("localdate-consumer-ok")
        }
    }

    private fun assertConsumerOrigin(loader: ClassLoader, names: Set<String>, output: File) {
        names.forEach { name ->
            val resourceName = name.replace('.', '/') + ".class"
            val resource = requireNotNull(loader.getResource(resourceName)) { "Missing $resourceName" }
            resource.toURI().let { uri ->
                check(File(uri).canonicalFile == output.resolve(resourceName).canonicalFile) {
                    "Resource $name was loaded from ${File(uri)} instead of $output"
                }
            }
            val loaded = loader.loadClass(name)
            val codeSource = requireNotNull(loaded.protectionDomain.codeSource) { "Missing code source for $name" }
            check(File(codeSource.location.toURI()).canonicalFile == output) {
                "Class $name was loaded from ${codeSource.location} instead of $output"
            }
        }
    }

    private fun invoke(loader: ClassLoader, className: String, methodName: String): String =
        loader.loadClass(className).getDeclaredMethod(methodName).invoke(null) as String
}

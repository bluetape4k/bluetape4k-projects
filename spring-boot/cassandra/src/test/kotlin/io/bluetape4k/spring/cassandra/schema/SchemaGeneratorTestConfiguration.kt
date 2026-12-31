package io.bluetape4k.spring.cassandra.schema

import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.bluetape4k.spring.cassandra.AbstractCassandraTestConfiguration
import io.bluetape4k.spring.cassandra.domain.model.AllPossibleTypes
import org.springframework.boot.persistence.autoconfigure.EntityScan
import org.springframework.data.cassandra.config.SchemaAction

@EntityScan(basePackageClasses = [AllPossibleTypes::class])
class SchemaGeneratorTestConfiguration: AbstractCassandraTestConfiguration() {

    companion object: KLoggingChannel()

    // 스키마가 먼저 만들어지면 SchemaGenerator의 실제 생성 경로를 검증할 수 없다.
    override fun getSchemaAction(): SchemaAction = SchemaAction.NONE
}

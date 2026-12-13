package io.bluetape4k.r2dbc.pool;

import io.r2dbc.pool.ConnectionPool;
import io.r2dbc.spi.ConnectionFactory;

/** Compile-only consumer for the published dynamic tenant pool registry surface. */
final class DynamicTenantConnectionPoolRegistryJavaCompatibilityTest {

    private DynamicTenantConnectionPoolRegistryJavaCompatibilityTest() {
    }

    static ConnectionFactory compileConsumer(ConnectionPool pool) {
        DynamicTenantConnectionPoolRegistry<String> registry =
                new DynamicTenantConnectionPoolRegistry<>();
        TenantConnectionPoolEntry entry = TenantConnectionPoolEntry.Companion.owned(pool);
        registry.register("tenant-a", entry);
        TenantConnectionPoolLease lease = registry.acquire("tenant-a");
        return lease.getConnectionFactory();
    }
}

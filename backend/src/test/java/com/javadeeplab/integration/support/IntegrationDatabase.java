package com.javadeeplab.integration.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The PostgreSQL every integration test context runs against.
 *
 * <p>By default a Testcontainers PostgreSQL, shared by all test classes, so CI needs no setup. With
 * {@code ./mvnw test -Plocal-db} (issue #5) the local {@code javadeeplab_test} database instead, see
 * {@link LocalTestDatabase}, so the dev machine does not need Docker.
 */
public final class IntegrationDatabase {

    /** Null in local-db mode, where the connection comes from the local test database instead. */
    private static final PostgreSQLContainer POSTGRES =
            LocalTestDatabase.enabled() ? null : new PostgreSQLContainer("postgres:18-alpine");

    private IntegrationDatabase() {}

    /**
     * Registers the datasource before a context starts; call it from a {@code @DynamicPropertySource} method. In
     * local-db mode this also wipes the test database's schema (guard-checked: only a {@code *_test} database that is
     * not the application database is accepted); the auto-configured Flyway migrates the clean schema on startup.
     */
    public static void register(DynamicPropertyRegistry registry) {
        if (LocalTestDatabase.enabled()) {
            LocalTestDatabase.Jdbc jdbc = LocalTestDatabase.resolve();
            LocalTestDatabase.resetSchema(jdbc);
            registry.add("spring.datasource.url", jdbc::url);
            registry.add("spring.datasource.username", jdbc::username);
            registry.add("spring.datasource.password", jdbc::password);
        } else {
            POSTGRES.start();
            registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
            registry.add("spring.datasource.username", POSTGRES::getUsername);
            registry.add("spring.datasource.password", POSTGRES::getPassword);
        }
    }
}

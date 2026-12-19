package com.javadeeplab.integration.support;

import org.flywaydb.core.Flyway;

/**
 * Dockerless backend tests (issue #5): {@code ./mvnw test -Plocal-db} runs the integration tests against a
 * dedicated local PostgreSQL database instead of Testcontainers, so the dev machine does not need Docker.
 *
 * <p>The Maven {@code local-db} profile passes {@code -Dtest.db=local} to the test JVM. The test database
 * name defaults to {@code <JDL_DB_NAME>_test} (e.g. {@code javadeeplab_test}) and can be overridden with
 * {@code JDL_TEST_DB_NAME}. Connection host, port and credentials reuse the {@code JDL_DB_*} variables.
 *
 * <p>{@link #requireTestDatabase} guards the profile: a name that is not suffixed with {@code _test}, or
 * that equals the application database, is rejected — {@link #resetSchema} drops the whole schema, so it
 * must never run against the development database.
 */
public final class LocalTestDatabase {

    static final String TEST_DATABASE_SUFFIX = "_test";

    private static final String DEFAULT_DATABASE = "javadeeplab";

    private LocalTestDatabase() {}

    /** True when the test JVM runs in local-db mode ({@code -Dtest.db=local}, set by the local-db Maven profile). */
    public static boolean enabled() {
        return "local".equals(System.getProperty("test.db"));
    }

    /** Connection details for the local test database (guard-checked database name). */
    public record Jdbc(String url, String username, String password) {}

    /** Resolves the local test database connection, refusing unsafe database names (see class docs). */
    public static Jdbc resolve() {
        String host = envOrDefault("JDL_DB_HOST", "localhost");
        String port = envOrDefault("JDL_DB_PORT", "5432");
        String username = envOrDefault("JDL_DB_USER", DEFAULT_DATABASE);
        String password = envOrDefault("JDL_DB_PASSWORD", DEFAULT_DATABASE);
        String applicationDatabase = envOrDefault("JDL_DB_NAME", DEFAULT_DATABASE);
        String testDatabase = envOrDefault("JDL_TEST_DB_NAME", defaultTestDatabase(applicationDatabase));
        requireTestDatabase(testDatabase, applicationDatabase);
        return new Jdbc("jdbc:postgresql://%s:%s/%s".formatted(host, port, testDatabase), username, password);
    }

    static String defaultTestDatabase(String applicationDatabase) {
        return applicationDatabase + TEST_DATABASE_SUFFIX;
    }

    /**
     * Guard (issue #5 acceptance): the local-db profile must never point at the application database,
     * because {@link #resetSchema} drops its whole schema.
     */
    static void requireTestDatabase(String testDatabase, String applicationDatabase) {
        if (!testDatabase.endsWith(TEST_DATABASE_SUFFIX) || TEST_DATABASE_SUFFIX.equals(testDatabase)) {
            throw new IllegalStateException(("Local test database '%s' must have a name ending with '%s' "
                            + "(override with JDL_TEST_DB_NAME).")
                    .formatted(testDatabase, TEST_DATABASE_SUFFIX));
        }
        if (testDatabase.equals(applicationDatabase)) {
            throw new IllegalStateException(("Local test database '%s' is the application database; "
                            + "resetSchema would wipe it. Point JDL_TEST_DB_NAME at a '*%s' database.")
                    .formatted(testDatabase, TEST_DATABASE_SUFFIX));
        }
    }

    /**
     * Drops the schema on the test database (guard-checked in {@link #resolve()}). Called before the Spring
     * context starts; the auto-configured Flyway then migrates the clean schema on startup, so every test
     * context begins from a fresh schema. Never runs against the application or development database.
     */
    public static void resetSchema(Jdbc jdbc) {
        Flyway.configure()
                .dataSource(jdbc.url(), jdbc.username(), jdbc.password())
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load()
                .clean();
    }

    private static String envOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
